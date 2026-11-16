package de.digital7even.safehome.data

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Eine WebSocket-Verbindung zu Home Assistant für die ganze App.
 * Hält sich selbst am Leben (Wiederverbindung mit Wartezeit), solange jemand sie braucht
 * (sichtbare App oder Hintergrunddienst). Abos werden nach jeder Wiederverbindung neu angemeldet.
 */
class HaSocket(
    private val scope: CoroutineScope,
    private val prefs: Prefs,
    private val auth: HaAuth,
) {
    enum class Status { DISCONNECTED, CONNECTING, CONNECTED, AUTH_FAILED }

    private class Sub(val build: () -> JSONObject, val onEvent: (JSONObject) -> Unit, var id: Int = 0)

    private val client = OkHttpClient.Builder()
        .pingInterval(30, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _status = MutableStateFlow(Status.DISCONNECTED)
    val status: StateFlow<Status> = _status

    private val users = AtomicInteger(0)
    private var ws: WebSocket? = null
    private var connectJob: Job? = null
    private val nextId = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
    private val subs = mutableListOf<Sub>()
    private val subById = ConcurrentHashMap<Int, Sub>()
    private val onConnected = mutableListOf<suspend () -> Unit>()
    private var backoff = 2_000L

    /** Wird nach jeder (Wieder-)Verbindung aufgerufen – z. B. um alle Zustände neu zu laden. */
    fun addOnConnected(block: suspend () -> Unit) {
        synchronized(onConnected) { onConnected += block }
    }

    fun acquire() {
        if (users.incrementAndGet() == 1) ensureConnected()
    }

    fun release() {
        if (users.decrementAndGet() <= 0) {
            users.set(0)
            close()
        }
    }

    val inUse: Boolean get() = users.get() > 0

    fun reconnectNow() {
        backoff = 2_000L
        close()
        if (inUse) ensureConnected()
    }

    private fun ensureConnected() {
        if (connectJob?.isActive == true || _status.value == Status.CONNECTED) return
        connectJob = scope.launch { connectLoop() }
    }

    private suspend fun connectLoop() {
        while (inUse && _status.value != Status.CONNECTED) {
            val base = prefs.baseUrl ?: return
            _status.value = Status.CONNECTING
            val token = try { auth.accessToken() } catch (e: Exception) { null }
            if (token == null && prefs.refreshToken == null) {
                _status.value = Status.AUTH_FAILED
                return
            }
            if (token != null && open(base, token)) {
                backoff = 2_000L
                return
            }
            _status.value = Status.DISCONNECTED
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(60_000L)
        }
    }

    /** Verbindung öffnen und anmelden. true = angemeldet. */
    private suspend fun open(base: String, token: String): Boolean {
        val wsUrl = base.replaceFirst("http", "ws") + "/api/websocket"
        val authed = CompletableDeferred<Boolean>()
        val req = Request.Builder().url(wsUrl).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val msg = try { JSONObject(text) } catch (_: Exception) { return }
                when (msg.optString("type")) {
                    "auth_required" -> webSocket.send(JSONObject().put("type", "auth").put("access_token", token).toString())
                    "auth_ok" -> authed.complete(true)
                    "auth_invalid" -> authed.complete(false)
                    "result" -> pending.remove(msg.optInt("id"))?.complete(msg)
                    "event" -> subById[msg.optInt("id")]?.let { s ->
                        try { s.onEvent(msg.getJSONObject("event")) } catch (e: Exception) { Log.w("SafeHome", "event", e) }
                    }
                    "pong" -> pending.remove(msg.optInt("id"))?.complete(msg)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                authed.complete(false)
                dropped(webSocket)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                dropped(webSocket)
            }
        })
        val ok = try { withTimeout(20_000) { authed.await() } } catch (_: Exception) { false }
        if (!ok) {
            ws?.cancel()
            ws = null
            // Schlüssel evtl. abgelaufen -> beim nächsten Versuch erneuern
            try { auth.accessToken(force = true) } catch (_: Exception) {}
            return false
        }
        _status.value = Status.CONNECTED
        // Abos neu anmelden
        val list = synchronized(subs) { subs.toList() }
        subById.clear()
        for (s in list) sendSubscribe(s)
        val hooks = synchronized(onConnected) { onConnected.toList() }
        for (h in hooks) scope.launch { try { h() } catch (e: Exception) { Log.w("SafeHome", "onConnected", e) } }
        return true
    }

    private fun dropped(socket: WebSocket) {
        if (socket !== ws) return
        ws = null
        _status.value = Status.DISCONNECTED
        pending.values.forEach { it.completeExceptionally(HaException("disconnected", "disconnected")) }
        pending.clear()
        if (inUse) ensureConnected()
    }

    private fun close() {
        connectJob?.cancel()
        connectJob = null
        ws?.close(1000, null)
        ws = null
        if (_status.value != Status.AUTH_FAILED) _status.value = Status.DISCONNECTED
    }

    /** Befehl senden und auf das Ergebnis warten. Wirft HaException mit der Meldung von Home Assistant. */
    suspend fun call(msg: JSONObject, timeoutMs: Long = 20_000): JSONObject {
        val socket = ws ?: throw HaException("not connected", "disconnected")
        val id = nextId.getAndIncrement()
        val d = CompletableDeferred<JSONObject>()
        pending[id] = d
        socket.send(msg.put("id", id).toString())
        val res = try { withTimeout(timeoutMs) { d.await() } } finally { pending.remove(id) }
        if (!res.optBoolean("success", true)) {
            val err = res.optJSONObject("error")
            throw HaException(err?.optString("message") ?: "error", err?.optString("code"))
        }
        return res
    }

    /** Dauerhaftes Abo (wird nach Wiederverbindung automatisch erneuert). Gibt eine Abmelde-Funktion zurück. */
    fun subscribe(build: () -> JSONObject, onEvent: (JSONObject) -> Unit): () -> Unit {
        val s = Sub(build, onEvent)
        synchronized(subs) { subs += s }
        if (_status.value == Status.CONNECTED) sendSubscribe(s)
        return {
            synchronized(subs) { subs.remove(s) }
            subById.remove(s.id)
            if (_status.value == Status.CONNECTED && s.id != 0) {
                scope.launch {
                    try { call(JSONObject().put("type", "unsubscribe_events").put("subscription", s.id)) } catch (_: Exception) {}
                }
            }
        }
    }

    private fun sendSubscribe(s: Sub) {
        val socket = ws ?: return
        val id = nextId.getAndIncrement()
        s.id = id
        subById[id] = s
        socket.send(s.build().put("id", id).toString())
    }

    /** Für schnelle Antworten auf Ereignisse (z. B. Bestätigung von Push-Nachrichten). */
    fun sendRaw(msg: JSONObject) {
        val socket = ws ?: return
        socket.send(msg.put("id", nextId.getAndIncrement()).toString())
    }
}
