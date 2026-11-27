package de.digital7even.safehome.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Hält den Live-Zustand der Safe-Home-Alarmanlage(n) aus Home Assistant und schickt Befehle.
 * Die Daten kommen ausschließlich aus Home Assistant – die App ist nur die Schaltzentrale.
 */
class AlarmRepository(
    private val scope: CoroutineScope,
    private val prefs: Prefs,
    private val socket: HaSocket,
) {
    data class User(val name: String, val isAdmin: Boolean)

    data class State(
        val loaded: Boolean = false,
        val alarms: List<Alarm> = emptyList(),
        val selected: Alarm? = null,
        val user: User? = null,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    /** Alle Zustände, die Safe Home betrifft (Alarmanlagen, Personen, Schalter, Sensoren, Zonen). */
    private val states = ConcurrentHashMap<String, JSONObject>()
    private val alarmIds = mutableSetOf<String>()

    /** Wird bei jeder Änderung einer Alarmanlage aufgerufen (für den Hintergrunddienst). */
    var onAlarmChanged: ((Alarm, Alarm?) -> Unit)? = null

    init {
        socket.addOnConnected { reload() }
        socket.subscribe(
            { JSONObject().put("type", "subscribe_events").put("event_type", "state_changed") },
            { ev -> onStateChanged(ev.optJSONObject("data") ?: return@subscribe) },
        )
    }

    private suspend fun reload() {
        try {
            val user = socket.call(JSONObject().put("type", "auth/current_user")).optJSONObject("result")
            if (user != null) {
                prefs.userName = user.optString("name")
                prefs.isAdmin = user.optBoolean("is_admin")
            }
            val res = socket.call(JSONObject().put("type", "get_states"), 45_000).optJSONArray("result") ?: JSONArray()
            states.clear()
            synchronized(alarmIds) { alarmIds.clear() }
            for (i in 0 until res.length()) {
                val s = res.getJSONObject(i)
                val eid = s.optString("entity_id")
                // nur behalten, was für Safe Home gebraucht wird – spart Speicher bei großen Installationen
                if (eid.startsWith("alarm_control_panel.") || eid.startsWith("person.") || eid.startsWith("switch.") ||
                    eid.startsWith("binary_sensor.") || eid.startsWith("zone.") || eid.startsWith("sensor.") ||
                    eid.startsWith("device_tracker.") || eid.startsWith("input_boolean.")
                ) {
                    states[eid] = s
                    if (AlarmParser.isSafeHome(s)) synchronized(alarmIds) { alarmIds += eid }
                }
            }
            // Home-Zone für die Geofence merken
            states["zone.home"]?.optJSONObject("attributes")?.let { z ->
                if (z.has("latitude") && z.has("longitude")) {
                    prefs.homeZone = Triple(z.getDouble("latitude"), z.getDouble("longitude"), z.optDouble("radius", 100.0).toFloat())
                }
            }
            publish(user = User(prefs.userName ?: "", prefs.isAdmin), loaded = true, error = null)
        } catch (e: Exception) {
            Log.w("SafeHome", "reload", e)
            _state.update { it.copy(error = e.message) }
            // Liste der Zustände nicht vollständig erhalten (z. B. Home Assistant startet noch) – gleich nochmal versuchen,
            // sonst fehlen Namen und es stünden nur Entitäts-IDs da
            if (socket.status.value == HaSocket.Status.CONNECTED) {
                scope.launch {
                    kotlinx.coroutines.delay(5_000)
                    if (socket.status.value == HaSocket.Status.CONNECTED) reload()
                }
            }
        }
    }

    private fun onStateChanged(data: JSONObject) {
        val eid = data.optString("entity_id")
        val new = data.optJSONObject("new_state")
        val wasAlarm = synchronized(alarmIds) { eid in alarmIds }
        if (new == null) {
            states.remove(eid)
            if (wasAlarm) synchronized(alarmIds) { alarmIds.remove(eid) }
        } else {
            val relevant = states.containsKey(eid) || AlarmParser.isSafeHome(new)
            if (!relevant) return
            states[eid] = new
            if (AlarmParser.isSafeHome(new)) synchronized(alarmIds) { alarmIds += eid }
        }
        publish()
    }

    private fun publish(user: User? = null, loaded: Boolean? = null, error: String? = "keep") {
        val before = _state.value.selected
        val ids = synchronized(alarmIds) { alarmIds.toList() }.sorted()
        val alarms = ids.mapNotNull { id -> states[id]?.let { AlarmParser.parse(it, states) } }
        val wanted = prefs.entityId
        val selected = alarms.firstOrNull { it.entityId == wanted } ?: alarms.firstOrNull()
        _state.update {
            it.copy(
                loaded = loaded ?: it.loaded,
                alarms = alarms,
                selected = selected,
                user = user ?: it.user,
                error = if (error == "keep") it.error else error,
            )
        }
        if (selected != null && selected != before) onAlarmChanged?.invoke(selected, before)
    }

    fun select(entityId: String) {
        prefs.entityId = entityId
        publish()
    }

    fun stateOf(entityId: String): JSONObject? = states[entityId]

    fun allStates(): Map<String, JSONObject> = states

    // ------------------------------------------------------------------ Befehle
    suspend fun callService(domain: String, service: String, data: JSONObject = JSONObject(), entityId: String? = null) {
        val msg = JSONObject()
            .put("type", "call_service")
            .put("domain", domain)
            .put("service", service)
            .put("service_data", data)
        if (entityId != null) msg.put("target", JSONObject().put("entity_id", entityId))
        socket.call(msg)
    }

    suspend fun setMode(entityId: String, mode: String, code: String?) {
        val service = when (mode) {
            "away" -> "alarm_arm_away"
            "night" -> "alarm_arm_night"
            else -> "alarm_disarm"
        }
        val data = JSONObject()
        if (!code.isNullOrEmpty()) data.put("code", code)
        callService("alarm_control_panel", service, data, entityId)
    }

    suspend fun panic(entityId: String) = callService("safe_home", "panic", JSONObject().put("entity_id", entityId))

    suspend fun silence(entityId: String, code: String?) {
        val data = JSONObject().put("entity_id", entityId)
        if (!code.isNullOrEmpty()) data.put("code", code)
        callService("safe_home", "silence", data)
    }

    suspend fun skipExitDelay(entityId: String) = callService("safe_home", "skip_exit_delay", JSONObject().put("entity_id", entityId))

    suspend fun toggle(t: Toggle) = callService("switch", if (t.on) "turn_off" else "turn_on", JSONObject(), t.entityId)

    /** Für Admins: eigenen Device Tracker der eigenen Person zuordnen (damit „Anwesenheit“ ihn nutzt). */
    fun assignTrackerToPerson(deviceName: String) {
        if (!prefs.isAdmin || !prefs.trackerAssign || prefs.trackerAssigned) return
        scope.launch {
            try {
                val tracker = states.values.firstOrNull { s ->
                    s.optString("entity_id").startsWith("device_tracker.") &&
                        s.optJSONObject("attributes")?.optString("friendly_name") == deviceName
                }?.optString("entity_id") ?: return@launch
                val me = socket.call(JSONObject().put("type", "auth/current_user")).optJSONObject("result")?.optString("id") ?: return@launch
                val list = socket.call(JSONObject().put("type", "person/list")).optJSONObject("result") ?: return@launch
                val storage = list.optJSONArray("storage") ?: return@launch
                for (i in 0 until storage.length()) {
                    val p = storage.getJSONObject(i)
                    if (p.optString("user_id") != me) continue
                    val trackers = p.optJSONArray("device_trackers") ?: JSONArray()
                    for (k in 0 until trackers.length()) if (trackers.optString(k) == tracker) {
                        prefs.trackerAssigned = true
                        return@launch
                    }
                    trackers.put(tracker)
                    socket.call(
                        JSONObject()
                            .put("type", "person/update")
                            .put("person_id", p.optString("id"))
                            .put("name", p.optString("name"))
                            .put("user_id", me)
                            .put("device_trackers", trackers)
                            .put("picture", if (p.isNull("picture")) JSONObject.NULL else p.optString("picture")),
                    )
                    prefs.trackerAssigned = true
                    return@launch
                }
            } catch (e: Exception) {
                Log.w("SafeHome", "assign tracker", e)
            }
        }
    }
}
