package de.digital7even.safehome.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import de.digital7even.safehome.graph
import de.digital7even.safehome.location.LocationTracker
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Variante A: Dauerverbindung zu Home Assistant im Hintergrund.
 * - empfängt Push-Nachrichten über den lokalen Push-Kanal der Integration „Mobile App“
 * - meldet einen Alarm sofort aus dem Live-Zustand (Vollbild auf dem Sperrbildschirm)
 * Läuft nur, wenn „Alarm-Benachrichtigungen“ in der App eingeschaltet ist – sonst gar nicht.
 */
class ConnectionService : Service() {
    private var unsubscribe: (() -> Unit)? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val g = graph
        if (!g.prefs.pushEnabled || !g.prefs.isLoggedIn) {
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, Notifications.ID_SERVICE, Notifications.serviceNotification(this), type)
        } catch (e: Exception) {
            Log.w("SafeHome", "startForeground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (unsubscribe == null) {
            g.socket.acquire()
            g.scope.launch {
                val webhook = try { g.mobileApp.ensureRegistered() } catch (e: Exception) { null } ?: return@launch
                unsubscribe = g.socket.subscribe(
                    {
                        JSONObject()
                            .put("type", "mobile_app/push_notification_channel")
                            .put("webhook_id", webhook)
                            .put("support_confirm", true)
                    },
                    { ev ->
                        // Empfang bestätigen, sonst versucht Home Assistant es erneut
                        ev.optString("hass_confirm_id").takeIf { it.isNotEmpty() }?.let { cid ->
                            g.socket.sendRaw(
                                JSONObject()
                                    .put("type", "mobile_app/push_notification_confirm")
                                    .put("webhook_id", webhook)
                                    .put("confirm_id", cid),
                            )
                        }
                        Notifications.showPush(applicationContext, ev)
                    },
                )
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        unsubscribe?.invoke()
        if (unsubscribe != null) graph.socket.release()
        unsubscribe = null
        super.onDestroy()
    }

    companion object {
        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, ConnectionService::class.java))
            } catch (e: Exception) {
                Log.w("SafeHome", "start service", e)
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, ConnectionService::class.java))
        }
    }
}

/** Nach dem Neustart des Geräts oder einem App-Update die Hintergrundfunktionen wieder starten. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val g = context.graph
                if (!g.prefs.isLoggedIn || !g.prefs.onboarded) return
                if (g.prefs.pushEnabled) ConnectionService.start(context)
                if (g.prefs.trackerEnabled) LocationTracker.start(context)
            }
        }
    }
}

/** Tasten in Benachrichtigungen: Ereignis an Home Assistant (Safe Home reagiert darauf). */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.getStringExtra(EXTRA_ACTION) ?: return
        val extra = buildMap {
            intent.getStringExtra(EXTRA_TAG)?.let { put("tag", it) }
            intent.getStringExtra(EXTRA_TITLE)?.let { put("title", it) }
            intent.getStringExtra(EXTRA_MESSAGE)?.let { put("message", it) }
        }
        val pending = goAsync()
        val g = context.graph
        g.scope.launch {
            try {
                g.mobileApp.notificationAction(action, extra)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_ACTION = "action"
        const val EXTRA_TAG = "tag"
        const val EXTRA_TITLE = "title"
        const val EXTRA_MESSAGE = "message"

        /**
         * Tasten mit authenticationRequired (z. B. „Entschärfen“) laufen über die App:
         * Sie öffnet sich erst nach dem Entsperren des Geräts und sendet dann das Ereignis.
         */
        fun intent(ctx: Context, action: String, auth: Boolean, tag: String?, title: String, message: String): android.app.PendingIntent {
            val code = (action + (tag ?: "")).hashCode()
            return if (auth) {
                val i = Intent(ctx, de.digital7even.safehome.ui.MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_ACTION, action)
                    .putExtra(EXTRA_TAG, tag)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_MESSAGE, message)
                android.app.PendingIntent.getActivity(ctx, code, i, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
            } else {
                val i = Intent(ctx, NotificationActionReceiver::class.java)
                    .putExtra(EXTRA_ACTION, action)
                    .putExtra(EXTRA_TAG, tag)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_MESSAGE, message)
                android.app.PendingIntent.getBroadcast(ctx, code, i, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
            }
        }
    }
}
