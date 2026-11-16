package de.digital7even.safehome.data

import android.os.Build
import android.util.Log
import de.digital7even.safehome.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Die App meldet sich bei Home Assistant als Gerät an – wie die Companion App (Integration „Mobile App“).
 * Dadurch entstehen ein Device Tracker (device_tracker.<gerätename>) und ein Benachrichtigungsdienst
 * (notify.mobile_app_<gerätename>), den Safe Home für Alarm-Benachrichtigungen nutzen kann.
 * Push-Nachrichten kommen ohne Google-Dienste über die eigene Verbindung (lokaler Push-Kanal).
 */
class MobileApp(private val prefs: Prefs, private val auth: HaAuth) {
    private val lock = Mutex()

    /** Gerät anmelden (einmalig). Gibt die Webhook-ID zurück. */
    suspend fun ensureRegistered(): String = lock.withLock {
        prefs.webhookId?.let { return it }
        val base = prefs.baseUrl ?: throw HaException("not logged in", "auth")
        val token = auth.accessToken() ?: throw HaException("not logged in", "auth")
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("device_id", prefs.deviceId)
                .put("app_id", BuildConfig.APPLICATION_ID)
                .put("app_name", "Safe Home")
                .put("app_version", BuildConfig.VERSION_NAME)
                .put("device_name", prefs.deviceName)
                .put("manufacturer", Build.MANUFACTURER)
                .put("model", Build.MODEL)
                .put("os_name", "Android")
                .put("os_version", Build.VERSION.RELEASE)
                .put("supports_encryption", false)
                .put("app_data", JSONObject().put("push_websocket_channel", true))
            val req = Request.Builder()
                .url("$base/api/mobile_app/registrations")
                .header("Authorization", "Bearer $token")
                .post(body.toString().toRequestBody(Http.JSON))
                .build()
            Http.client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw HaException("Registrierung fehlgeschlagen (HTTP ${resp.code})", "register_${resp.code}")
                val j = JSONObject(text)
                prefs.webhookId = j.getString("webhook_id")
                prefs.cloudhookUrl = j.optString("cloudhook_url").takeIf { it.isNotEmpty() && it != "null" }
                prefs.remoteUiUrl = j.optString("remote_ui_url").takeIf { it.isNotEmpty() && it != "null" }
                prefs.webhookId!!
            }
        }
    }

    /** Webhook aufrufen (Standort, Ereignisse, Gerätedaten). Bei gelöschter Anmeldung wird neu angemeldet. */
    suspend fun webhook(type: String, data: Any): JSONObject? {
        val base = prefs.baseUrl ?: return null
        val id = try { ensureRegistered() } catch (e: Exception) { Log.w("SafeHome", "register", e); return null }
        val payload = JSONObject().put("type", type).put("data", data).toString()
        return withContext(Dispatchers.IO) {
            val urls = listOfNotNull("$base/api/webhook/$id", prefs.cloudhookUrl)
            for (u in urls) {
                try {
                    val req = Request.Builder().url(u).post(payload.toRequestBody(Http.JSON)).build()
                    Http.client.newCall(req).execute().use { resp ->
                        if (resp.code == 410) {
                            // In Home Assistant gelöscht -> beim nächsten Mal neu anmelden
                            prefs.webhookId = null
                            prefs.trackerAssigned = false
                            return@withContext null
                        }
                        if (resp.isSuccessful) {
                            val text = resp.body?.string().orEmpty()
                            return@withContext try { JSONObject(text) } catch (_: Exception) { JSONObject() }
                        }
                    }
                } catch (e: Exception) {
                    Log.w("SafeHome", "webhook $type via $u", e)
                }
            }
            null
        }
    }

    suspend fun updateLocation(lat: Double, lon: Double, accuracy: Float, battery: Int?, locationName: String? = null): Boolean {
        val data = JSONObject()
            .put("gps", JSONArray().put(lat).put(lon))
            .put("gps_accuracy", accuracy.toInt().coerceAtLeast(1))
        if (battery != null) data.put("battery", battery)
        if (locationName != null) data.put("location_name", locationName)
        val ok = webhook("update_location", data) != null
        if (ok) prefs.lastLocationSent = System.currentTimeMillis()
        return ok
    }

    /** Gerätename oder App-Version geändert. */
    suspend fun updateRegistration() {
        webhook(
            "update_registration",
            JSONObject()
                .put("app_version", BuildConfig.VERSION_NAME)
                .put("device_name", prefs.deviceName)
                .put("manufacturer", Build.MANUFACTURER)
                .put("model", Build.MODEL)
                .put("os_version", Build.VERSION.RELEASE)
                .put("app_data", JSONObject().put("push_websocket_channel", true)),
        )
    }

    /** Taste in einer Benachrichtigung – Safe Home reagiert auf mobile_app_notification_action. */
    suspend fun notificationAction(action: String, extra: Map<String, String>) {
        val ev = JSONObject().put("action", action)
        extra.forEach { (k, v) -> ev.put(k, v) }
        webhook("fire_event", JSONObject().put("event_type", "mobile_app_notification_action").put("event_data", ev))
    }
}
