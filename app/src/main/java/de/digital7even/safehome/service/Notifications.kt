package de.digital7even.safehome.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.digital7even.safehome.R
import de.digital7even.safehome.data.Alarm
import de.digital7even.safehome.data.Http
import de.digital7even.safehome.graph
import de.digital7even.safehome.ui.MainActivity
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONObject

object Notifications {
    const val CH_ALARM = "alarm"
    const val CH_MESSAGES = "messages"
    const val CH_SERVICE = "connection"
    const val ID_SERVICE = 1
    const val ID_ALARM = 2

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val alarm = NotificationChannel(CH_ALARM, ctx.getString(R.string.ch_alarm), NotificationManager.IMPORTANCE_HIGH).apply {
            description = ctx.getString(R.string.ch_alarm_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 400, 800, 400, 800)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        val messages = NotificationChannel(CH_MESSAGES, ctx.getString(R.string.ch_messages), NotificationManager.IMPORTANCE_HIGH).apply {
            description = ctx.getString(R.string.ch_messages_desc)
        }
        val service = NotificationChannel(CH_SERVICE, ctx.getString(R.string.ch_service), NotificationManager.IMPORTANCE_MIN).apply {
            description = ctx.getString(R.string.ch_service_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannels(listOf(alarm, messages, service))
    }

    fun openAppIntent(ctx: Context, alarm: Boolean = false): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_ALARM, alarm)
        return PendingIntent.getActivity(ctx, if (alarm) 11 else 10, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun canPost(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /**
     * Push-Nachricht von Home Assistant (notify.mobile_app_<gerät>) anzeigen – gleiches Format wie bei der Companion App:
     * title, message, data.tag, data.image, data.actions, data.channel/priority/push.interruption-level.
     */
    fun showPush(ctx: Context, event: JSONObject) {
        val message = event.optString("message")
        val data = event.optJSONObject("data") ?: JSONObject()
        val tag = data.optString("tag").takeIf { it.isNotEmpty() }
        val nm = NotificationManagerCompat.from(ctx)
        if (message == "clear_notification") {
            if (tag != null) nm.cancel(tag, 0)
            return
        }
        if (message == "request_location_update") {
            de.digital7even.safehome.location.LocationTracker.sendNow(ctx)
            return
        }
        if (!canPost(ctx)) return
        val critical = data.optString("channel") == "alarm_stream" ||
            data.optJSONObject("push")?.optString("interruption-level") == "critical" ||
            data.optString("ttl") == "0"
        val title = event.optString("title").takeIf { it.isNotEmpty() } ?: "Safe Home"
        val b = NotificationCompat.Builder(ctx, if (critical) CH_ALARM else CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_safehome)
            .setColor(0xFF3B7BFF.toInt())
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(ctx, critical))
            .setPriority(if (critical) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (critical) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (critical) {
            b.setFullScreenIntent(openAppIntent(ctx, true), true)
            b.setColor(0xFFEF2945.toInt())
        }
        // Tasten (z. B. „Sirene stumm“, „Entschärfen“ von Safe Home)
        data.optJSONArray("actions")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 3)) {
                val a = arr.optJSONObject(i) ?: continue
                val id = a.optString("action")
                if (id.isEmpty()) continue
                b.addAction(0, a.optString("title", id), NotificationActionReceiver.intent(ctx, id, a.optBoolean("authenticationRequired"), tag, title, message))
            }
        }
        val notifId = if (critical) ID_ALARM else 0
        val notifTag = if (critical) null else tag ?: "msg_${System.currentTimeMillis()}"
        post(ctx, notifTag, notifId, b)
        // Kamerabild nachladen (über die Anmeldung der App)
        val image = data.optString("image").takeIf { it.isNotEmpty() }
        if (image != null) {
            ctx.graph.scope.launch {
                loadImage(ctx, image)?.let { bmp ->
                    b.setStyle(NotificationCompat.BigPictureStyle().bigPicture(bmp).setSummaryText(message)).setLargeIcon(bmp)
                    post(ctx, notifTag, notifId, b)
                }
            }
        }
    }

    @Suppress("MissingPermission")
    private fun post(ctx: Context, tag: String?, id: Int, b: NotificationCompat.Builder) {
        if (!canPost(ctx)) return
        try {
            NotificationManagerCompat.from(ctx).notify(tag, id, b.build())
        } catch (_: SecurityException) {
        }
    }

    private suspend fun loadImage(ctx: Context, path: String): Bitmap? {
        val g = ctx.graph
        val base = g.prefs.baseUrl ?: return null
        val url = if (path.startsWith("http")) path else base + (if (path.startsWith("/")) path else "/$path")
        return try {
            val token = g.auth.accessToken() ?: return null
            val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
            Http.client.newCall(req).execute().use { r -> if (r.isSuccessful) BitmapFactory.decodeStream(r.body?.byteStream()) else null }
        } catch (_: Exception) {
            null
        }
    }

    /** Eigene Alarm-Meldung aus dem Live-Zustand (falls Safe Home dieses Gerät nicht benachrichtigt). */
    fun showAlarm(ctx: Context, alarm: Alarm) {
        if (!canPost(ctx)) return
        val zone = alarm.zones.firstOrNull { it.state == "triggered" }
        val text = when {
            alarm.state == "triggered" -> alarm.cause ?: ctx.getString(R.string.alarm_intrusion)
            zone != null -> "${zone.name}: ${zone.cause ?: ctx.getString(R.string.alarm_intrusion)}"
            else -> ctx.getString(R.string.alarm_intrusion)
        }
        val b = NotificationCompat.Builder(ctx, CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat_safehome)
            .setColor(0xFFEF2945.toInt())
            .setContentTitle(ctx.getString(R.string.alarm_title, alarm.name))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(openAppIntent(ctx, true))
            .setFullScreenIntent(openAppIntent(ctx, true), true)
        post(ctx, null, ID_ALARM, b)
    }

    fun cancelAlarm(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID_ALARM)

    fun serviceNotification(ctx: Context, push: Boolean = true): android.app.Notification =
        NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_safehome)
            .setContentTitle(ctx.getString(R.string.service_title))
            .setContentText(ctx.getString(if (push) R.string.service_text else R.string.service_text_widgets))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openAppIntent(ctx))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
}

/** Meldet einen Alarm einmalig, sobald er beginnt – und räumt beim Entschärfen auf. */
object AlarmNotifier {
    fun onAlarmChanged(ctx: Context, now: Alarm, before: Alarm?) {
        val g = ctx.graph
        if (!g.prefs.pushEnabled) return
        if (now.isAlarm && before?.isAlarm != true) Notifications.showAlarm(ctx, now)
        if (!now.isAlarm && before?.isAlarm == true) Notifications.cancelAlarm(ctx)
    }
}
