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
    /** Alarm mit eigenem Warnton (der Ton kommt von AlarmSound, der Kanal selbst ist still). */
    const val CH_LOUD = "alarm_loud"
    const val CH_LOUD_DND = "alarm_loud_dnd"
    /** Vollbild-Meldung ohne Ton (Push-Benachrichtigungen ohne akustische Warnung). */
    const val CH_SILENT = "alarm_fullscreen_silent"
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
        val loud = NotificationChannel(CH_LOUD, ctx.getString(R.string.ch_loud), NotificationManager.IMPORTANCE_HIGH).apply {
            description = ctx.getString(R.string.ch_loud_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        val silent = NotificationChannel(CH_SILENT, ctx.getString(R.string.ch_silent), NotificationManager.IMPORTANCE_HIGH).apply {
            description = ctx.getString(R.string.ch_silent_desc)
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannels(listOf(alarm, messages, service, loud, silent))
        ensureDndChannel(ctx)
    }

    /** Mit „Zugriff auf Nicht stören“: eigener Kanal, der „Nicht stören“ übergeht (geht nur beim Anlegen). */
    fun ensureDndChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted || nm.getNotificationChannel(CH_LOUD_DND) != null) return
        val ch = NotificationChannel(CH_LOUD_DND, ctx.getString(R.string.ch_loud), NotificationManager.IMPORTANCE_HIGH).apply {
            description = ctx.getString(R.string.ch_loud_desc)
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        try { nm.createNotificationChannel(ch) } catch (_: Exception) {}
    }

    private fun loudChannel(ctx: Context): String {
        ensureDndChannel(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        return if (nm.getNotificationChannel(CH_LOUD_DND) != null) CH_LOUD_DND else CH_LOUD
    }

    /** Taste „Warnton aus“ in der Alarm-Meldung. */
    private fun stopSoundIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 12, Intent(ctx, SoundStopReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * Alarm im Vollbild mit Warnton – auch im Stumm-Modus (Audiokanal „Wecker“).
     * Die Meldung bleibt stehen, bis der Alarm endet; „Warnton aus“ schaltet nur den Ton ab.
     */
    fun showLoud(ctx: Context, title: String, text: String) {
        val b = NotificationCompat.Builder(ctx, loudChannel(ctx))
            .setSmallIcon(R.drawable.ic_stat_safehome)
            .setColor(0xFFEF2945.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent(ctx, true))
            .setFullScreenIntent(openAppIntent(ctx, true), true)
            .addAction(0, ctx.getString(R.string.loud_stop), stopSoundIntent(ctx))
        post(ctx, null, ID_ALARM, b)
        AlarmSound.start(ctx)
    }

    /**
     * Vollbild-Meldung ohne Ton – für Arten mit der Einstellung „Vollbild“
     * (z. B. Eingangsverzögerung), auch für „Mit Ton“ außerhalb der gewählten Modi und Zeiten.
     */
    fun showSilent(ctx: Context, title: String, text: String, ongoing: Boolean = true) {
        val b = NotificationCompat.Builder(ctx, CH_SILENT)
            .setSmallIcon(R.drawable.ic_stat_safehome)
            .setColor(0xFFEF2945.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setContentIntent(openAppIntent(ctx, true))
            .setFullScreenIntent(openAppIntent(ctx, true), true)
        post(ctx, null, ID_ALARM, b)
    }

    /** Ohne Vollbild: normale Meldung (Einstellung „Nachricht“). */
    fun showPlain(ctx: Context, title: String, text: String) {
        val b = NotificationCompat.Builder(ctx, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_safehome)
            .setColor(0xFFEF2945.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(ctx, true))
        post(ctx, null, ID_ALARM, b)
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
        // Meldungen von Safe Home (ab 1.30.0) nennen ihre Art – dann gilt die Einstellung dieser Art,
        // sonst bei kritischen Nachrichten „Andere kritische Nachrichten“
        val type = when (data.optString("safe_home_event")) {
            "alarm" -> if (data.has("safe_home_zone")) AlarmSound.T_ZONE else AlarmSound.T_ALARM
            "household" -> AlarmSound.T_HOUSEHOLD
            else -> if (critical) AlarmSound.T_CRITICAL else null
        }
        val level = type?.let { ctx.graph.prefs.alarmLevel(it) }
        if (level == 0) return // auf diesem Handy ausgeschaltet
        // Kein neuer Ton, wenn er für diesen Alarm schon ausgeschaltet wurde oder der Teilbereich ohne Ton gewählt ist
        val loud = type != null && AlarmSound.wanted(ctx, type) && !AlarmNotifier.isAcknowledged(type) &&
            data.optString("safe_home_zone") !in ctx.graph.prefs.loudZonesOff
        val full = loud || (level != null && level >= 2)
        val own = type != null && type != AlarmSound.T_CRITICAL
        val b = NotificationCompat.Builder(ctx, if (full) CH_SILENT else CH_MESSAGES)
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
        if (critical) b.setColor(0xFFEF2945.toInt())
        if (full) b.setFullScreenIntent(openAppIntent(ctx, true), true)
        if (loud) {
            b.setChannelId(loudChannel(ctx)).setSilent(true)
            b.addAction(0, ctx.getString(R.string.loud_stop), stopSoundIntent(ctx))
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
        // Gleiche Nummer wie die Meldung aus dem Live-Zustand: Ein Alarm erscheint nur einmal
        val notifId = if (full || own) ID_ALARM else 0
        val notifTag = if (full || own) null else tag ?: "msg_${System.currentTimeMillis()}"
        post(ctx, notifTag, notifId, b)
        if (loud) AlarmSound.start(ctx)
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

    fun cancelAlarm(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(ID_ALARM)
        AlarmSound.stop(ctx)
    }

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

/**
 * Meldet Alarme aus dem Live-Zustand (läuft mit der Dauerverbindung):
 * je Art (Einbruch, Teilbereich, Eingangsverzögerung, Haushalt) als Nachricht, im Vollbild oder im Vollbild mit Warnton –
 * so, wie unter „Alarme auf diesem Handy“ eingestellt.
 * Endet der Alarm, verschwinden Meldung und Ton.
 */
object AlarmNotifier {
    /** Arten, für die der Ton schon ausgeschaltet wurde – bis sie enden, kein neuer Ton. */
    private val acked = mutableSetOf<String>()
    private var lastHousehold: Set<String> = emptySet()

    private fun reasons(a: Alarm?): Set<String> {
        if (a == null) return emptySet()
        return buildSet {
            if (a.state == "triggered") add(AlarmSound.T_ALARM)
            if (a.anyZoneAlarm) add(AlarmSound.T_ZONE)
            if (a.state == "pending" || a.zones.any { it.state == "pending" }) add(AlarmSound.T_PENDING)
            if (a.household.isNotEmpty()) add(AlarmSound.T_HOUSEHOLD)
        }
    }

    /** „Warnton aus“: aktuelle Arten als erledigt merken. */
    fun acknowledge() {
        synchronized(acked) { acked.addAll(current) }
    }

    fun isAcknowledged(type: String): Boolean = synchronized(acked) { type in acked }

    @Volatile
    private var current: Set<String> = emptySet()

    fun onAlarmChanged(ctx: Context, now: Alarm, before: Alarm?) {
        val g = ctx.graph
        if (!g.prefs.pushEnabled) return
        val nowR = reasons(now)
        // Beim Start der App bestehende Haushalts-Meldungen nicht erneut als Alarm melden
        val beforeR = if (before == null) nowR.intersect(setOf(AlarmSound.T_HOUSEHOLD)) else reasons(before)
        current = nowR
        synchronized(acked) { acked.retainAll(nowR) }
        // Neue Haushalts-Meldung (weiterer Sensor) zählt als neuer Alarm
        val newHousehold = if (before == null) emptySet() else now.household.toSet() - lastHousehold
        lastHousehold = now.household.toSet()
        if (newHousehold.isNotEmpty()) synchronized(acked) { acked.remove(AlarmSound.T_HOUSEHOLD) }

        // Neu hinzugekommene Arten (in Reihenfolge: Einbruch, Teilbereich, Eingangsverzögerung, Haushalt)
        val fresh = AlarmSound.ALL_TYPES.filter { r ->
            r in nowR && (r !in beforeR || (r == AlarmSound.T_HOUSEHOLD && newHousehold.isNotEmpty()))
        }
        val loudNew = fresh.filter { r -> AlarmSound.wanted(ctx, r, now) && synchronized(acked) { r !in acked } }
        val silentNew = fresh.filter { g.prefs.alarmLevel(it) >= 2 && it !in loudNew }
        val plainNew = fresh.filter { g.prefs.alarmLevel(it) == 1 }
        when {
            // „Mit Ton“: Vollbild mit Warnton
            loudNew.isNotEmpty() -> {
                val (title, text) = describe(ctx, now, loudNew.first())
                Notifications.showLoud(ctx, title, text)
            }
            // „Vollbild“ – oder „Mit Ton“ außerhalb der gewählten Modi und Zeiten: Vollbild ohne Ton
            silentNew.isNotEmpty() && !AlarmSound.playing.value -> {
                val (title, text) = describe(ctx, now, silentNew.first())
                Notifications.showSilent(ctx, title, text)
            }
            // „Nachricht“: normale Meldung. „Aus“ meldet nichts.
            plainNew.isNotEmpty() && !AlarmSound.playing.value -> {
                val (title, text) = describe(ctx, now, plainNew.first())
                Notifications.showPlain(ctx, title, text)
            }
        }
        // Alles vorbei -> Meldung und Ton weg. Endet nur die Eingangsverzögerung mit Alarm, ersetzt die Alarm-Meldung sie.
        if (nowR.isEmpty() && beforeR.isNotEmpty()) Notifications.cancelAlarm(ctx)
    }

    private fun describe(ctx: Context, a: Alarm, r: String): Pair<String, String> {
        val title = ctx.getString(R.string.alarm_title, a.name)
        return when (r) {
            AlarmSound.T_ZONE -> {
                val off = ctx.graph.prefs.loudZonesOff
                val z = a.zones.firstOrNull { it.state == "triggered" && it.id !in off } ?: a.zones.firstOrNull { it.state == "triggered" }
                title to (z?.let { "${it.name}: ${it.cause ?: ctx.getString(R.string.alarm_intrusion)}" } ?: ctx.getString(R.string.alarm_intrusion))
            }
            AlarmSound.T_PENDING -> {
                val z = a.zones.firstOrNull { it.state == "pending" }
                ctx.getString(R.string.st_pending) to (if (a.state == "pending") a.cause ?: ctx.getString(R.string.st_pending_sub) else "${z?.name}: ${z?.cause ?: ""}")
            }
            AlarmSound.T_HOUSEHOLD -> ctx.getString(R.string.loud_household_title) to a.household.joinToString(", ")
            else -> title to (a.cause ?: ctx.getString(R.string.alarm_intrusion))
        }
    }
}

/** Taste „Warnton aus“: nur den Ton abschalten – der Alarm selbst bleibt bestehen. */
class SoundStopReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmNotifier.acknowledge()
        AlarmSound.stop(context)
    }
}
