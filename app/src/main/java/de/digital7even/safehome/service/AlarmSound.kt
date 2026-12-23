package de.digital7even.safehome.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import de.digital7even.safehome.graph
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Lauter Warnton für ausgewählte Alarme – über den Audiokanal „Wecker“ (USAGE_ALARM).
 * Dieser Kanal bleibt im Stumm- und Vibrationsmodus des Telefons hörbar. Auf Wunsch:
 * - Lautstärke für die Dauer des Alarms auf Maximum (danach wie vorher)
 * - „Nicht stören“ für die Dauer des Alarms aufheben (braucht einmalig die Freigabe „Zugriff auf Nicht stören“)
 * Der Ton läuft in Schleife, bis er ausgeschaltet wird, der Alarm endet oder nach 10 Minuten.
 */
object AlarmSound {
    /** Kategorien, die als Alarm mit Warnton gelten können. */
    const val T_ALARM = "alarm"
    const val T_ZONE = "zone"
    const val T_PENDING = "pending"
    const val T_HOUSEHOLD = "household"
    const val T_CRITICAL = "critical"
    val ALL_TYPES = listOf(T_ALARM, T_ZONE, T_PENDING, T_HOUSEHOLD, T_CRITICAL)
    val DEFAULT_TYPES = setOf(T_ALARM, T_ZONE, T_HOUSEHOLD, T_CRITICAL)

    private const val MAX_MS = 10 * 60_000L

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing

    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var wake: PowerManager.WakeLock? = null
    private var savedVolume: Int? = null
    private var savedFilter: Int? = null
    private var timeout: Job? = null

    /**
     * Darf der Warnton für diese Art spielen? Prüft Art, Modus der Alarmanlage und Zeitraum.
     * @param alarm aktueller Zustand (für Modus und Sirenen-Zeitfenster); null = nur Art und eigene Zeit prüfen
     */
    fun wanted(ctx: Context, type: String, alarm: de.digital7even.safehome.data.Alarm? = ctx.graph.repo.state.value.selected): Boolean {
        val p = ctx.graph.prefs
        if (!p.loudEnabled || type !in p.loudTypes) return false
        // Teilbereich betroffen? (Alarm oder Eingangsverzögerung nur in einem Teilbereich)
        val zoneCase = type == T_ZONE || (type == T_PENDING && alarm != null && alarm.state != "pending")
        if (zoneCase && alarm != null) {
            val st = if (type == T_ZONE) "triggered" else "pending"
            val hit = alarm.zones.filter { it.state == st }
            // Nur abgewählte Teilbereiche betroffen -> kein Warnton
            if (hit.isNotEmpty() && hit.all { it.id in p.loudZonesOff }) return false
        }
        // „Nur in diesen Modi“ gilt für Alarm und Eingangsverzögerung der Hauptanlage –
        // für Teilbereiche nur, wenn so eingestellt; für Haushalt und Push-Nachrichten nie
        val modeCheck = if (zoneCase) p.loudZoneMode == "modes" else type == T_ALARM || type == T_PENDING
        if (modeCheck) {
            // Maßgeblich: der Modus, der beim Alarm scharf war – sonst der aktuelle
            val mode = alarm?.let { a -> a.mode ?: if (a.state == "armed_away") "away" else if (a.state == "armed_night") "night" else "disarmed" }
            val m = when (mode) {
                "away", "armed_away" -> "away"
                "night", "armed_night" -> "night"
                null -> null
                else -> "disarmed"
            }
            if (m != null && m !in p.loudModes) return false
        }
        return when (p.loudTime) {
            "custom" -> inWindow(p.loudFrom, p.loudTo)
            "siren" -> alarm?.sirenWindow?.let { (on, from, to) -> !on || inWindow(from, to) } ?: true
            else -> true
        }
    }

    /** Liegt die aktuelle Uhrzeit im Fenster „von–bis“ (auch über Mitternacht)? Gleiche Zeiten = immer. */
    fun inWindow(from: String, to: String, now: java.time.LocalTime = java.time.LocalTime.now()): Boolean {
        val f = parse(from) ?: return true
        val t = parse(to) ?: return true
        if (f == t) return true
        return if (f < t) !now.isBefore(f) && now.isBefore(t) else !now.isBefore(f) || now.isBefore(t)
    }

    private fun parse(s: String): java.time.LocalTime? = try {
        val (h, m) = s.trim().split(":").map { it.toInt() }
        java.time.LocalTime.of(h, m)
    } catch (_: Exception) {
        null
    }

    /**
     * Einmalig ab Android 15: den von älteren App-Versionen versehentlich eingeschalteten eigenen
     * „Nicht stören“-Modus der App ausschalten. Betrifft nur diesen Modus, nicht das „Nicht stören“ des Nutzers.
     */
    fun releaseStuckDnd(ctx: Context) {
        if (Build.VERSION.SDK_INT < 35) return
        val sp = ctx.getSharedPreferences("safe_home_fix", Context.MODE_PRIVATE)
        if (sp.getBoolean("dnd_released", false)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        try {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            sp.edit().putBoolean("dnd_released", true).apply()
        } catch (e: Exception) {
            Log.w("SafeHome", "release dnd", e)
        }
    }

    fun hasDndAccess(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    @Synchronized
    fun start(ctx: Context, test: Boolean = false) {
        if (_playing.value) return
        val app = ctx.applicationContext
        val p = app.graph.prefs
        val am = app.getSystemService(AudioManager::class.java)
        val nm = app.getSystemService(NotificationManager::class.java)
        try {
            wake = app.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SafeHome:alarm")
                .apply { acquire(MAX_MS + 5_000) }
        } catch (_: Exception) {
        }
        // „Nicht stören“ für die Dauer des Alarms aufheben – nur mit Freigabe und nur bis Android 14.
        // Ab Android 15 schaltet setInterruptionFilter nicht mehr das globale „Nicht stören“, sondern einen
        // eigenen Modus der App – das Zurückstellen hätte „Nicht stören“ dauerhaft eingeschaltet.
        // Nötig ist es dort nicht: Der Ton läuft über „Wecker“, der Kanal darf „Nicht stören“ übergehen.
        if (p.loudOverrideSilent && Build.VERSION.SDK_INT < 35 && nm != null && nm.isNotificationPolicyAccessGranted) {
            try {
                val f = nm.currentInterruptionFilter
                if (f != NotificationManager.INTERRUPTION_FILTER_ALL) {
                    savedFilter = f
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                }
            } catch (e: Exception) {
                Log.w("SafeHome", "dnd", e)
            }
        }
        // Lautstärke „Wecker“ auf Maximum
        if (p.loudOverrideSilent && am != null) {
            try {
                savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
                am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            } catch (e: Exception) {
                Log.w("SafeHome", "volume", e)
            }
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        // Gewählter Weckton – sonst (oder wenn er nicht mehr da ist) der Standard-Weckton des Telefons
        val default = RingtoneManager.getActualDefaultRingtoneUri(app, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val chosen = p.loudSound?.let { try { android.net.Uri.parse(it) } catch (_: Exception) { null } }
        for (uri in listOfNotNull(chosen, default).distinct()) {
            try {
                player = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(app, uri)
                    isLooping = true
                    prepare()
                    start()
                }
                break
            } catch (e: Exception) {
                Log.w("SafeHome", "alarm sound $uri", e)
                player?.release()
                player = null
            }
        }
        if (player == null) {
            // Kein Weckton verfügbar: Sirenenton des Systems
            try {
                tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME).apply {
                    startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK)
                }
            } catch (_: Exception) {
            }
        }
        if (p.loudVibrate) vibrate(app)
        _playing.value = true
        timeout = app.graph.scope.launch {
            delay(if (test) 5_000 else MAX_MS)
            stop(app)
        }
    }

    private fun vibrate(ctx: Context) {
        val v = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        } ?: return
        vibrator = v
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 900, 500), 0)
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
        } catch (_: Exception) {
        }
    }

    /** Warnton aus – Lautstärke und „Nicht stören“ wieder wie vorher. */
    @Synchronized
    fun stop(ctx: Context) {
        val app = ctx.applicationContext
        timeout?.cancel()
        timeout = null
        try { player?.stop() } catch (_: Exception) {}
        player?.release()
        player = null
        try { tone?.stopTone(); tone?.release() } catch (_: Exception) {}
        tone = null
        try { vibrator?.cancel() } catch (_: Exception) {}
        vibrator = null
        savedVolume?.let { vol ->
            try { app.getSystemService(AudioManager::class.java)?.setStreamVolume(AudioManager.STREAM_ALARM, vol, 0) } catch (_: Exception) {}
        }
        savedVolume = null
        savedFilter?.let { f ->
            try { app.getSystemService(NotificationManager::class.java)?.setInterruptionFilter(f) } catch (_: Exception) {}
        }
        savedFilter = null
        try { if (wake?.isHeld == true) wake?.release() } catch (_: Exception) {}
        wake = null
        _playing.value = false
    }
}
