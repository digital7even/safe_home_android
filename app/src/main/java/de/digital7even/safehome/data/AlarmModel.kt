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
    /** Geht mit dem Haus mit (Modi „away“/„night“). null = Safe Home vor 1.30.0 */
    val follow: List<String>? = null,
    val ownPersons: Boolean = false,
    val openSensors: List<String> = emptyList(),
    val sensorIds: List<String> = emptyList(),
)

data class Person(val entityId: String, val name: String, val home: Boolean, val where: String, val picture: String?)

data class LogEvent(val time: Long, val type: String, val message: String)

data class Toggle(val entityId: String, val on: Boolean, val available: Boolean)

/** Ein Schritt eines Alarmberichts (Safe Home 1.27.0). ok = null: ohne Ergebnis. */
data class ReportStep(val time: Long, val kind: String, val text: String, val ok: Boolean?)

/** Alarmbericht: was bei einem Alarm in welcher Reihenfolge passiert ist. */
data class Report(
    val id: String,
    val start: Long,
    val end: Long?,
    val areas: List<String>,
    val cause: String?,
    val test: Boolean,
    val endedBy: String?,
    val image: String?,
    val steps: List<ReportStep>,
)

/** Urlaubsmodus: Schalter an und gerade aktiv (Anlage scharf). */
data class Vacation(val toggle: Toggle?, val active: Boolean, val configured: Boolean)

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
    /** Name des Hauptbereichs: „house“, „apartment“ oder ein eigener Name (ab Safe Home 1.32.0), siehe MainArea. */
    val mainArea: String? = null,
    /** Anzahl überwachter Sensoren (Unterwegs ∪ Nacht) – wie „x überwacht“ auf der Karte. */
    val monitored: Int = 0,
    /** „Was passiert als Nächstes?“ (ab Safe Home 1.27.0) */
    val nextEvent: String? = null,
    /** Letzte Alarmberichte, neuester zuerst (ab Safe Home 1.27.0) */
    val reports: List<Report> = emptyList(),
    val vacation: Vacation? = null,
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
                            follow = z.optJSONArray("follow")?.let { strList(it) },
                            ownPersons = !z.isNull("people_home"),
                            openSensors = strList(z.optJSONArray("open_sensors")).map(::name),
                            sensorIds = strList(z.optJSONArray("sensors")),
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

        val reports = buildList {
            a.optJSONArray("reports")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    val steps = buildList {
                        r.optJSONArray("steps")?.let { sa ->
                            for (k in 0 until sa.length()) {
                                val st = sa.optJSONObject(k) ?: continue
                                add(ReportStep(iso(st.optString("t")) ?: 0L, st.optString("k"), st.optString("x"), if (st.has("ok")) st.optBoolean("ok") else null))
                            }
                        }
                    }
                    add(
                        Report(
                            id = r.optString("id"),
                            start = iso(r.optString("start")) ?: 0L,
                            end = iso(r.optString("end")),
                            areas = strList(r.optJSONArray("areas")),
                            cause = r.optString("cause").takeIf { it.isNotEmpty() && it != "null" },
                            test = r.optBoolean("test", false),
                            endedBy = r.optString("ended_by").takeIf { it.isNotEmpty() && it != "null" },
                            image = r.optString("image").takeIf { it.isNotEmpty() && it != "null" },
                            steps = steps,
                        )
                    )
                }
            }
        }
        val vac = a.optJSONObject("vacation")
        val vacation = toggle(a.optString("vacation_entity"))?.let { t ->
            Vacation(t, vac?.optBoolean("active", false) ?: false, (vac?.optJSONArray("lights")?.length() ?: 0) + (vac?.optJSONArray("covers")?.length() ?: 0) > 0)
        }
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
            monitored = (strList(a.optJSONArray("away_sensors")) + strList(a.optJSONArray("night_sensors")) + zones.flatMap { it.sensorIds }).toSet().size,
            mainArea = a.optString("main_area").takeIf { it.isNotEmpty() && it != "null" },
            sirenWindow = a.optJSONObject("siren_window")?.let { Triple(it.optBoolean("enabled"), it.optString("start", "00:00"), it.optString("end", "00:00")) },
            nextEvent = a.optJSONObject("next_event")?.optString("text")?.takeIf { it.isNotEmpty() && it != "null" },
            reports = reports,
            vacation = vacation,
        )
    }

    /** Ist das eine Safe-Home-Alarmanlage (Hauptbereich)? */
    fun isSafeHome(state: JSONObject): Boolean {
        val eid = state.optString("entity_id")
        val a = state.optJSONObject("attributes") ?: return false
        return eid.startsWith("alarm_control_panel.") && a.optString("integration") == "safe_home" && a.has("zones")
    }
}
