package de.digital7even.safehome.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import de.digital7even.safehome.graph
import de.digital7even.safehome.location.LocationTracker
import de.digital7even.safehome.widget.SafeHomeWidgets
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Dauerverbindung zu Home Assistant im Hintergrund – läuft nur, wenn sie gebraucht wird:
 * - **Alarm-Benachrichtigungen** (Variante A, abschaltbar): Push-Nachrichten über den lokalen Push-Kanal der Integration
 *   „Mobile App“ und sofortiger Vollbild-Alarm aus dem Live-Zustand. Die Verbindung bleibt dann immer offen.
 * - **Widgets live** (abschaltbar): Solange der Bildschirm an ist, zeigen die Widgets jede Änderung sofort und laden
 *   zusätzlich alle 10 Sekunden nach; beim Einschalten des Bildschirms sofort. Bei ausgeschaltetem Bildschirm ruht die Verbindung.
 */
class ConnectionService : Service() {
    private var unsubscribe: (() -> Unit)? = null
    private var socketHeld = false
    private var screenReceiver: BroadcastReceiver? = null
    private var ticker: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val g = graph
        if (!needed(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, Notifications.ID_SERVICE, Notifications.serviceNotification(this, g.prefs.pushEnabled), type)
        } catch (e: Exception) {
            Log.w("SafeHome", "startForeground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        val pm = getSystemService(PowerManager::class.java)
        // Verbindung: bei Push immer, sonst nur bei eingeschaltetem Bildschirm
        if (g.prefs.pushEnabled || pm.isInteractive) hold(true)
        if (g.prefs.pushEnabled) startPush() else stopPush()
        watchScreen()
        if (pm.isInteractive) onScreenOn()
        return START_STICKY
    }

    private fun hold(on: Boolean) {
        val g = graph
        if (on && !socketHeld) {
            g.socket.acquire()
            socketHeld = true
        } else if (!on && socketHeld) {
            g.socket.release()
            socketHeld = false
        }
    }

    private fun startPush() {
        if (unsubscribe != null) return
        val g = graph
        g.scope.launch {
            val webhook = try { g.mobileApp.ensureRegistered() } catch (e: Exception) { null } ?: return@launch
            if (unsubscribe != null || !g.prefs.pushEnabled) return@launch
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

    private fun stopPush() {
        unsubscribe?.invoke()
        unsubscribe = null
    }

    /** Bildschirm an/aus beobachten (geht nur, solange der Dienst läuft). */
    private fun watchScreen() {
        if (screenReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> onScreenOn()
                    Intent.ACTION_SCREEN_OFF -> onScreenOff()
                }
            }
        }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, r, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        screenReceiver = r
    }

    /** Bildschirm an: Widgets sofort aktualisieren, Verbindung öffnen, danach alle 10 Sekunden nachladen. */
    private fun onScreenOn() {
        val g = graph
        if (!SafeHomeWidgets.hasWidgets(this)) return
        if (g.prefs.widgetLive || g.prefs.pushEnabled) hold(true)
        g.scope.launch { SafeHomeWidgets.refresh(applicationContext) }
        if (ticker?.isActive == true) return
        val pm = getSystemService(PowerManager::class.java)
        ticker = g.scope.launch {
            while (isActive) {
                delay(10_000)
                if (!pm.isInteractive || !SafeHomeWidgets.hasWidgets(applicationContext)) break
                SafeHomeWidgets.refresh(applicationContext)
            }
        }
    }

    /** Bildschirm aus: Nachladen anhalten; ohne Push auch die Verbindung schließen (spart Akku). */
    private fun onScreenOff() {
        ticker?.cancel()
        ticker = null
        if (!graph.prefs.pushEnabled) hold(false)
    }

    override fun onDestroy() {
        ticker?.cancel()
        screenReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        screenReceiver = null
        stopPush()
        hold(false)
        super.onDestroy()
    }

    companion object {
        /** Wird die Verbindung gebraucht? (Push an – oder Widgets live an und mindestens ein Widget vorhanden) */
        fun needed(ctx: Context): Boolean {
            val p = ctx.graph.prefs
            if (!p.isLoggedIn || !p.onboarded) return false
            return p.pushEnabled || (p.widgetLive && SafeHomeWidgets.hasWidgets(ctx))
        }

        /** Dienst starten oder beenden – je nachdem, ob er gebraucht wird. */
        fun sync(ctx: Context) {
            if (needed(ctx)) start(ctx) else stop(ctx)
        }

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
                ConnectionService.sync(context)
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
