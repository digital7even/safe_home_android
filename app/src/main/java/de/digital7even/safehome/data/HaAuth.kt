package de.digital7even.safehome.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class HaException(message: String, val code: String? = null) : Exception(message)

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    val JSON = "application/json; charset=utf-8".toMediaType()
}

/**
 * Anmeldung über die offizielle Login-Schnittstelle von Home Assistant (/auth/login_flow) –
 * eigene Login-Maske in der App, auch mit Zwei-Faktor-Code. Danach gibt es einen Zugangsschlüssel
 * (30 Minuten gültig) und einen Erneuerungsschlüssel.
 */
class HaAuth(private val prefs: Prefs) {
    companion object {
        // Kennung der App gegenüber Home Assistant. Gleicher Host wie die redirect_uri -> keine Abfrage einer Webseite.
        const val CLIENT_ID = "https://github.com/digital7even/safe_home"
        const val REDIRECT_URI = "https://github.com/digital7even/safe_home/app"
    }

    /** Ein Schritt im Login: Formular (Felder), fertig (Code) oder Abbruch. */
    data class Step(
        val flowId: String,
        val type: String,
        val stepId: String?,
        val fields: List<Field>,
        val errors: Map<String, String>,
        val code: String?,
        val abortReason: String?,
        val mfaName: String?,
    )

    data class Field(val name: String, val required: Boolean, val options: List<Pair<String, String>>)

    private val refreshLock = Mutex()

    /** Adresse prüfen: Antwortet dort Home Assistant? Gibt die bereinigte Adresse zurück. */
    suspend fun discover(input: String): String = withContext(Dispatchers.IO) {
        val raw = input.trim().trimEnd('/')
        if (raw.isEmpty()) throw HaException("empty", "empty")
        val candidates = if (raw.startsWith("http://") || raw.startsWith("https://")) listOf(raw)
        else listOf("https://$raw", "http://$raw")
        var last: Exception? = null
        for (c in candidates) {
            val url = c.toHttpUrlOrNull() ?: continue
            val base = "${url.scheme}://${url.host}" + (if (url.port != defaultPort(url.scheme)) ":${url.port}" else "")
            try {
                val req = Request.Builder().url("$base/auth/providers").get().build()
                Http.client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw HaException("HTTP ${resp.code}", "not_ha")
                    // Antwort: [...] (alt) oder {"providers":[...]} (neu)
                    val providers = if (body.trim().startsWith("[")) JSONArray(body) else JSONObject(body).getJSONArray("providers")
                    var hasHa = false
                    for (i in 0 until providers.length()) if (providers.getJSONObject(i).optString("type") == "homeassistant") hasHa = true
                    if (!hasHa) throw HaException("no_password_login", "no_password_login")
                    return@withContext base
                }
            } catch (e: HaException) {
                if (e.code == "no_password_login") throw e
                last = e
            } catch (e: Exception) {
                last = e
            }
        }
        throw HaException(last?.message ?: "unreachable", "unreachable")
    }

    private fun defaultPort(scheme: String) = if (scheme == "https") 443 else 80

    /** Ergebnis von [changeServer]. */
    sealed class Move {
        /** Gleiche Adresse wie bisher – nichts zu tun. */
        data object Unchanged : Move()
        /** Mit der bisherigen Anmeldung an der neuen Adresse angemeldet. */
        data class Moved(val base: String) : Move()
        /** Dort erreichbar, aber die Anmeldung gilt nicht (anderes Home Assistant oder Schlüssel gelöscht). */
        data class NeedsLogin(val base: String) : Move()
    }

    /**
     * Server-Adresse ändern: prüft die neue Adresse und meldet sich dort mit der bisherigen Anmeldung
     * (Erneuerungsschlüssel) an. Er gilt für dasselbe Home Assistant – auch unter neuer Adresse.
     * Klappt das nicht, bleibt alles wie vorher und es braucht eine neue Anmeldung ([Move.NeedsLogin]).
     * Wirft [HaException] (empty / unreachable / no_password_login), wenn die Adresse nicht passt.
     */
    suspend fun changeServer(input: String): Move {
        val base = discover(input)
        if (base == prefs.baseUrl) return Move.Unchanged
        val refresh = prefs.refreshToken ?: return Move.NeedsLogin(base)
        return refreshLock.withLock {
            withContext(Dispatchers.IO) {
                val form = FormBody.Builder()
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", refresh)
                    .add("client_id", CLIENT_ID)
                    .build()
                try {
                    val json = postForm("$base/auth/token", form)
                    prefs.baseUrl = base
                    prefs.accessToken = json.getString("access_token")
                    prefs.accessExpires = System.currentTimeMillis() + json.optLong("expires_in", 1800) * 1000
                    Move.Moved(base)
                } catch (e: HaException) {
                    // invalid_grant oder 400/401/403: Anmeldung gilt dort nicht
                    if (e.code == "invalid_grant" || e.code == "invalid_request" || e.code?.startsWith("http_4") == true) Move.NeedsLogin(base)
                    else throw HaException(e.message ?: "unreachable", "unreachable")
                } catch (e: Exception) {
                    throw HaException(e.message ?: "unreachable", "unreachable")
                }
            }
        }
    }

    suspend fun startLogin(base: String): Step = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("client_id", CLIENT_ID)
            .put("handler", JSONArray().put("homeassistant").put(JSONObject.NULL))
            .put("redirect_uri", REDIRECT_URI)
            .put("type", "authorize")
        parseStep(postJson("$base/auth/login_flow", body))
    }

    suspend fun submit(base: String, flowId: String, data: Map<String, String>): Step = withContext(Dispatchers.IO) {
        val body = JSONObject().put("client_id", CLIENT_ID)
        data.forEach { (k, v) -> body.put(k, v) }
        parseStep(postJson("$base/auth/login_flow/$flowId", body))
    }

    /** Auth-Code gegen Schlüssel tauschen und speichern. */
    suspend fun finishLogin(base: String, code: String) = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("client_id", CLIENT_ID)
            .build()
        val json = postForm("$base/auth/token", form)
        prefs.baseUrl = base
        prefs.accessToken = json.getString("access_token")
        prefs.accessExpires = System.currentTimeMillis() + json.optLong("expires_in", 1800) * 1000
        prefs.refreshToken = json.getString("refresh_token")
    }

    /** Gültiger Zugangsschlüssel – erneuert ihn rechtzeitig vor Ablauf. null = abgemeldet. */
    suspend fun accessToken(force: Boolean = false): String? = refreshLock.withLock {
        val base = prefs.baseUrl ?: return null
        val refresh = prefs.refreshToken ?: return null
        val current = prefs.accessToken
        if (!force && current != null && prefs.accessExpires - System.currentTimeMillis() > 60_000) return current
        withContext(Dispatchers.IO) {
            val form = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .add("client_id", CLIENT_ID)
                .build()
            try {
                val json = postForm("$base/auth/token", form)
                prefs.accessToken = json.getString("access_token")
                prefs.accessExpires = System.currentTimeMillis() + json.optLong("expires_in", 1800) * 1000
                prefs.accessToken
            } catch (e: HaException) {
                if (e.code == "invalid_grant") {
                    // Schlüssel in Home Assistant gelöscht -> neu anmelden
                    prefs.refreshToken = null
                    prefs.accessToken = null
                    null
                } else {
                    throw e
                }
            }
        }
    }

    suspend fun revoke() = withContext(Dispatchers.IO) {
        val base = prefs.baseUrl ?: return@withContext
        val refresh = prefs.refreshToken ?: return@withContext
        try {
            val form = FormBody.Builder().add("token", refresh).add("action", "revoke").build()
            Http.client.newCall(Request.Builder().url("$base/auth/revoke").post(form).build()).execute().close()
        } catch (_: Exception) {
            // Abmelden klappt lokal auch ohne Verbindung
        }
    }

    // ------------------------------------------------------------------ intern
    private fun postJson(url: String, body: JSONObject): JSONObject {
        val req = Request.Builder().url(url).post(body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val json = try { JSONObject(text) } catch (_: Exception) { null }
            if (!resp.isSuccessful) throw HaException(json?.optString("message")?.takeIf { it.isNotEmpty() } ?: "HTTP ${resp.code}", "http_${resp.code}")
            return json ?: throw HaException("invalid response", "invalid")
        }
    }

    private fun postForm(url: String, form: FormBody): JSONObject {
        val req = Request.Builder().url(url).post(form).build()
        Http.client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val json = try { JSONObject(text) } catch (_: Exception) { null }
            if (!resp.isSuccessful) throw HaException(json?.optString("error_description") ?: "HTTP ${resp.code}", json?.optString("error") ?: "http_${resp.code}")
            return json ?: throw HaException("invalid response", "invalid")
        }
    }

    private fun parseStep(j: JSONObject): Step {
        val fields = mutableListOf<Field>()
        j.optJSONArray("data_schema")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.getJSONObject(i)
                val opts = mutableListOf<Pair<String, String>>()
                // Auswahl (z. B. mehrere Zwei-Faktor-Verfahren): {"options": {"totp": "Authenticator-App"}} oder Liste
                f.optJSONObject("options")?.let { o -> o.keys().forEach { k -> opts += k to o.optString(k, k) } }
                f.optJSONArray("options")?.let { o ->
                    for (k in 0 until o.length()) {
                        val e = o.get(k)
                        if (e is JSONArray) opts += e.optString(0) to e.optString(1) else opts += e.toString() to e.toString()
                    }
                }
                fields += Field(f.getString("name"), f.optBoolean("required", true), opts)
            }
        }
        val errors = mutableMapOf<String, String>()
        j.optJSONObject("errors")?.let { e -> e.keys().forEach { k -> errors[k] = e.optString(k) } }
        return Step(
            flowId = j.optString("flow_id"),
            type = j.optString("type"),
            stepId = j.optString("step_id").takeIf { it.isNotEmpty() },
            fields = fields,
            errors = errors,
            code = if (j.optString("type") == "create_entry") j.optString("result").takeIf { it.isNotEmpty() } else null,
            abortReason = j.optString("reason").takeIf { it.isNotEmpty() },
            mfaName = j.optJSONObject("description_placeholders")?.optString("mfa_module_name")?.takeIf { it.isNotEmpty() },
        )
    }
}
