package de.digital7even.safehome.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import java.util.UUID

/**
 * Alle Einstellungen der App. Zugangsschlüssel liegen verschlüsselt (Android Keystore).
 * Das Passwort wird nie gespeichert – nur der Schlüssel, den Home Assistant nach dem Login ausgibt.
 */
class Prefs(context: Context) {
    private val sp: SharedPreferences = try {
        val alias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            "safehome_secure",
            alias,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (e: Exception) {
        // Sehr seltene Keystore-Fehler einzelner Geräte: lieber ohne Verschlüsselung als gar nicht
        context.getSharedPreferences("safehome_plain", Context.MODE_PRIVATE)
    }

    private fun str(key: String) = sp.getString(key, null)?.takeIf { it.isNotEmpty() }
    private fun put(key: String, value: String?) = sp.edit().putString(key, value).apply()

    var baseUrl: String?
        get() = str("base_url")
        set(v) = put("base_url", v)

    var accessToken: String?
        get() = str("access_token")
        set(v) = put("access_token", v)

    var accessExpires: Long
        get() = sp.getLong("access_expires", 0L)
        set(v) = sp.edit().putLong("access_expires", v).apply()

    var refreshToken: String?
        get() = str("refresh_token")
        set(v) = put("refresh_token", v)

    var userName: String?
        get() = str("user_name")
        set(v) = put("user_name", v)

    var isAdmin: Boolean
        get() = sp.getBoolean("is_admin", false)
        set(v) = sp.edit().putBoolean("is_admin", v).apply()

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    /** Gewählte Alarmanlage (bei mehreren Safe-Home-Instanzen). */
    var entityId: String?
        get() = str("entity_id")
        set(v) = put("entity_id", v)

    // ---------------------------------------------------------------- Gerät (mobile_app)
    val deviceId: String
        get() = str("device_id") ?: UUID.randomUUID().toString().also { put("device_id", it) }

    var deviceName: String
        get() = str("device_name") ?: "Safe Home ${Build.MODEL}".take(40)
        set(v) = put("device_name", v.trim().take(40))

    var webhookId: String?
        get() = str("webhook_id")
        set(v) = put("webhook_id", v)

    var cloudhookUrl: String?
        get() = str("cloudhook_url")
        set(v) = put("cloudhook_url", v)

    var remoteUiUrl: String?
        get() = str("remote_ui_url")
        set(v) = put("remote_ui_url", v)

    /** Standort an Home Assistant senden (Device Tracker). */
    var trackerEnabled: Boolean
        get() = sp.getBoolean("tracker_enabled", false)
        set(v) = sp.edit().putBoolean("tracker_enabled", v).apply()

    /** Dauerverbindung für Alarm-Benachrichtigungen (Variante A) – komplett abschaltbar. */
    var pushEnabled: Boolean
        get() = sp.getBoolean("push_enabled", false)
        set(v) = sp.edit().putBoolean("push_enabled", v).apply()

    /**
     * Wie sich eine Art von Alarm auf diesem Handy meldet: 0 = aus, 1 = Nachricht, 2 = Vollbild ohne Ton,
     * 3 = Vollbild mit Warnton. Arten siehe AlarmSound.T_*.
     * Ohne eigenen Wert: aus den Einstellungen bis 0.17.0 übernommen („Push-Benachrichtigungen“ und „Akustische Warnungen“).
     */
    fun alarmLevel(type: String): Int {
        val key = "alarm_level_$type"
        if (sp.contains(key)) return sp.getInt(key, 1)
        val sound = de.digital7even.safehome.service.AlarmSound
        val loud = sp.getStringSet("loud_types", null) ?: sound.DEFAULT_TYPES
        val full = sp.getStringSet("push_types", null) ?: sound.ALL_TYPES.toSet()
        return when {
            sp.getBoolean("loud_enabled", true) && type in loud -> 3
            type in full -> 2
            else -> 1
        }
    }

    fun setAlarmLevel(type: String, level: Int) = sp.edit().putInt("alarm_level_$type", level).apply()

    /** Lautstärke auf Maximum und „Nicht stören“ für die Dauer des Alarms aufheben. */
    var loudOverrideSilent: Boolean
        get() = sp.getBoolean("loud_override", true)
        set(v) = sp.edit().putBoolean("loud_override", v).apply()

    /** Nur in diesen Modi (disarmed = Zuhause, away, night). */
    var loudModes: Set<String>
        get() = sp.getStringSet("loud_modes", null) ?: setOf("disarmed", "away", "night")
        set(v) = sp.edit().putStringSet("loud_modes", v).apply()

    /** Teilbereiche: always = immer (egal welcher Modus im Haus), modes = nur in den gewählten Modi der Hauptanlage. */
    var loudZoneMode: String
        get() = sp.getString("loud_zone_mode", "always") ?: "always"
        set(v) = sp.edit().putString("loud_zone_mode", v).apply()

    /** Abgewählte Teilbereiche (ID) – dort kein Warnton. */
    var loudZonesOff: Set<String>
        get() = sp.getStringSet("loud_zones_off", null) ?: emptySet()
        set(v) = sp.edit().putStringSet("loud_zones_off", v).apply()

    /** Zeitraum: always = immer, custom = eigene Zeit, siren = wie das Sirenen-Zeitfenster von Safe Home. */
    var loudTime: String
        get() = sp.getString("loud_time", "always") ?: "always"
        set(v) = sp.edit().putString("loud_time", v).apply()

    var loudFrom: String
        get() = sp.getString("loud_from", "22:00") ?: "22:00"
        set(v) = sp.edit().putString("loud_from", v).apply()

    var loudTo: String
        get() = sp.getString("loud_to", "07:00") ?: "07:00"
        set(v) = sp.edit().putString("loud_to", v).apply()

    /** Eigener Warnton (URI eines Wecktons vom Telefon) – null = Standard-Weckton. */
    var loudSound: String?
        get() = sp.getString("loud_sound", null)
        set(v) = sp.edit().apply { if (v == null) remove("loud_sound") else putString("loud_sound", v) }.apply()

    var loudVibrate: Boolean
        get() = sp.getBoolean("loud_vibrate", true)
        set(v) = sp.edit().putBoolean("loud_vibrate", v).apply()

    /** Widgets live halten: Verbindung, solange der Bildschirm an ist (nur wenn Widgets auf dem Startbildschirm liegen). */
    var widgetLive: Boolean
        get() = sp.getBoolean("widget_live", true)
        set(v) = sp.edit().putBoolean("widget_live", v).apply()

    /** Home-Zone für die Geofence (aus zone.home). */
    var homeZone: Triple<Double, Double, Float>?
        get() {
            val s = str("home_zone") ?: return null
            val p = s.split(";")
            return if (p.size == 3) Triple(p[0].toDouble(), p[1].toDouble(), p[2].toFloat()) else null
        }
        set(v) = put("home_zone", v?.let { "${it.first};${it.second};${it.third}" })

    var lastLocationSent: Long
        get() = sp.getLong("last_location_sent", 0L)
        set(v) = sp.edit().putLong("last_location_sent", v).apply()

    /** Device Tracker der eigenen Person in Home Assistant zuordnen – nur, wenn ausdrücklich gewählt. */
    var trackerAssign: Boolean
        get() = sp.getBoolean("tracker_assign", false)
        set(v) = sp.edit().putBoolean("tracker_assign", v).apply()

    var trackerAssigned: Boolean
        get() = sp.getBoolean("tracker_assigned", false)
        set(v) = sp.edit().putBoolean("tracker_assigned", v).apply()

    val isLoggedIn: Boolean get() = baseUrl != null && refreshToken != null

    /** Abmelden: alles außer Server-Adresse und Gerätekennung vergessen. */
    fun clearSession() {
        val url = baseUrl
        val dev = deviceId
        val name = str("device_name")
        sp.edit().clear().apply()
        put("device_id", dev)
        if (name != null) put("device_name", name)
        baseUrl = url
    }
}
