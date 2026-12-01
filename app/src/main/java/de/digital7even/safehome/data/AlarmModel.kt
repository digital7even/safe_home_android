package de.digital7even.safehome.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime

/** Ein Teilbereich (Garage, Gartenhaus …). */
data class Zone(
    val id: String,
    val name: String,
    val entityId: String?,
    val state: String,
    val cause: String?,
    val schedule: String?,
    val delayUntil: Long?,
    val delayTotal: Int,
    val codeRequired: Boolean,
    val codeArmRequired: Boolean,
    val codeNumeric: Boolean,
)

data class Person(val entityId: String, val name: String, val home: Boolean, val where: String, val picture: String?)

data class LogEvent(val time: Long, val type: String, val message: String)

data class Toggle(val entityId: String, val on: Boolean, val available: Boolean)

/** Alles, was die App von einer Safe-Home-Alarmanlage anzeigt. */
data class Alarm(
    val entityId: String,
    val name: String,
    val state: String,
    val cause: String?,
    val changedBy: String?,
    val armingTarget: String?,
    val delayUntil: Long?,
    val delayTotal: Int,
    val zones: List<Zone>,
    val sirenActive: Boolean,
    val silentAlarm: Boolean,
    val silenceCodeRequired: Boolean,
    val codeFormat: String?,
    val codeArmRequired: Boolean,
    val codeLockedUntil: Long?,
    val openSensors: List<String>,
    val bypassed: List<String>,
    val batteryLow: List<Pair<String, Int?>>,
    val household: List<String>,
    val persons: List<Person>,
    val presence: Toggle?,
    val nightTime: Toggle?,
    val weekActive: Boolean,
    val events: List<LogEvent>,
    /** Modus, in dem die Anlage zuletzt scharf war (auch während Eingangsverzögerung/Alarm). */
    val mode: String? = null,
    val autoArmPending: Boolean = false,
    /** Zeitfenster für den akustischen Alarm aus Safe Home (aktiv, von, bis – „HH:MM“), ab Safe Home 1.24.0. */
    val sirenWindow: Triple<Boolean, String, String>? = null,
    /** Anzahl überwachter Sensoren (Unterwegs ∪ Nacht) – wie „x überwacht“ auf der Karte. */
    val monitored: Int = 0,
) {
    /** PIN fürs Entschärfen nötig? */
    val codeRequired: Boolean get() = codeFormat != null
    val codeNumeric: Boolean get() = codeFormat != "text"
    val anyZoneAlarm: Boolean get() = zones.any { it.state == "triggered" }
    val isAlarm: Boolean get() = state == "triggered" || anyZoneAlarm
}

object AlarmParser {
    fun iso(s: String?): Long? = try {
        if (s.isNullOrEmpty() || s == "null") null else OffsetDateTime.parse(s).toInstant().toEpochMilli()
    } catch (_: Exception) { null }

    private fun strList(a: JSONArray?): List<String> = buildList { if (a != null) for (i in 0 until a.length()) add(a.optString(i)) }

    /**
     * @param states alle bekannten Zustände (für Namen von Sensoren, Personen und Schaltern)
     */
    fun parse(state: JSONObject, states: Map<String, JSONObject>): Alarm {
        val a = state.optJSONObject("attributes") ?: JSONObject()
        val aliases = a.optJSONObject("sensor_names")
        // Fertige Anzeigenamen von Safe Home (ab 1.25.0) – unabhängig davon, welche Zustände die App kennt
        val names = a.optJSONObject("entity_names")
        fun name(eid: String): String {
            aliases?.optString(eid)?.takeIf { it.isNotEmpty() }?.let { return it }
            names?.optString(eid)?.takeIf { it.isNotEmpty() && it != eid }?.let { return it }
            states[eid]?.optJSONObject("attributes")?.optString("friendly_name")?.takeIf { it.isNotEmpty() }?.let { return it }
            return names?.optString(eid)?.takeIf { it.isNotEmpty() } ?: eid
        }
        fun toggle(eid: String?): Toggle? {
            if (eid.isNullOrEmpty() || eid == "null") return null
            val s = states[eid]
            return Toggle(eid, s?.optString("state") == "on", s != null && s.optString("state") != "unavailable")
        }

        val zones = buildList {
            a.optJSONArray("zones")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val z = arr.getJSONObject(i)
                    add(
                        Zone(
                            id = z.optString("id"),
                            name = z.optString("name"),
                            entityId = z.optString("entity_id").takeIf { it.isNotEmpty() && it != "null" },
                            state = z.optString("state", "disarmed"),
                            cause = z.optString("trigger_cause").takeIf { it.isNotEmpty() && it != "null" },
                            schedule = z.optString("schedule").takeIf { it.isNotEmpty() && it != "null" },
                            delayUntil = iso(z.optString("delay_until")),
                            delayTotal = z.optInt("delay_total", 0),
                            codeRequired = z.optBoolean("code_required", false),
                            codeArmRequired = z.optBoolean("code_arm_required", false),
                            codeNumeric = z.optBoolean("code_numeric", true),
                        )
                    )
                }
            }
        }
        val persons = strList(a.optJSONArray("persons")).map { eid ->
            val s = states[eid]
            val st = s?.optString("state") ?: "unknown"
            val zoneName = states["zone.$st"]?.optJSONObject("attributes")?.optString("friendly_name")
            val pic = s?.optJSONObject("attributes")?.optString("entity_picture")?.takeIf { it.isNotEmpty() && it != "null" }
            Person(eid, name(eid).substringBefore(" "), st == "home", zoneName ?: st, pic)
        }
        val battery = buildList {
            a.optJSONArray("battery_low")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val b = arr.getJSONObject(i)
                    add(name(b.optString("entity")) to (if (b.isNull("level")) null else b.optInt("level")))
                }
            }
        }
        val events = buildList {
            a.optJSONArray("events")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    add(LogEvent(iso(e.optString("time")) ?: 0L, e.optString("type"), e.optString("message")))
                }
            }
        }.sortedByDescending { it.time }

        val codeFormat = a.optString("code_format").takeIf { it.isNotEmpty() && it != "null" }
        return Alarm(
            entityId = state.optString("entity_id"),
            name = a.optString("friendly_name", "Safe Home"),
            state = state.optString("state", "unavailable"),
            cause = a.optString("trigger_cause").takeIf { it.isNotEmpty() && it != "null" },
            changedBy = a.optString("changed_by").takeIf { it.isNotEmpty() && it != "null" },
            armingTarget = a.optString("arming_target").takeIf { it.isNotEmpty() && it != "null" },
            delayUntil = iso(a.optString("delay_until")),
            delayTotal = a.optInt("delay_total", 0),
            zones = zones,
            sirenActive = a.optBoolean("siren_active", false),
            silentAlarm = a.optBoolean("silent_alarm", false),
            silenceCodeRequired = a.optBoolean("silence_code_required", false),
            codeFormat = codeFormat,
            codeArmRequired = a.optBoolean("code_arm_required", false),
            codeLockedUntil = iso(a.optString("code_locked_until")),
            openSensors = strList(a.optJSONArray("open_sensors")).map(::name),
            bypassed = strList(a.optJSONArray("bypassed_sensors")).map(::name),
            batteryLow = battery,
            household = strList(a.optJSONArray("household_alerts")).map(::name),
            persons = persons,
            presence = toggle(a.optString("auto_mode_entity")),
            nightTime = toggle(a.optString("night_auto_entity")),
            weekActive = a.optBoolean("week_active", false),
            events = events,
            mode = a.optString("mode").takeIf { it.isNotEmpty() && it != "null" },
            autoArmPending = a.optBoolean("auto_arm_pending", false),
            monitored = (strList(a.optJSONArray("away_sensors")) + strList(a.optJSONArray("night_sensors"))).toSet().size,
            sirenWindow = a.optJSONObject("siren_window")?.let { Triple(it.optBoolean("enabled"), it.optString("start", "00:00"), it.optString("end", "00:00")) },
        )
    }

    /** Ist das eine Safe-Home-Alarmanlage (Hauptbereich)? */
    fun isSafeHome(state: JSONObject): Boolean {
        val eid = state.optString("entity_id")
        val a = state.optJSONObject("attributes") ?: return false
        return eid.startsWith("alarm_control_panel.") && a.optString("integration") == "safe_home" && a.has("zones")
    }
}
