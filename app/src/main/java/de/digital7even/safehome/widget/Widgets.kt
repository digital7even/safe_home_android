package de.digital7even.safehome.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import de.digital7even.safehome.R
import de.digital7even.safehome.data.Alarm
import de.digital7even.safehome.data.AlarmParser
import de.digital7even.safehome.data.HaSocket
import de.digital7even.safehome.data.Http
import de.digital7even.safehome.graph
import de.digital7even.safehome.ui.ImageCache
import de.digital7even.safehome.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Aktion, die ein Widget in der App anfordert, weil sie dort bestätigt werden muss:
 * "disarm" / "away" / "night" (PIN), "silence" (PIN), "zone:<entity_id>" (PIN), "panic" (2 s halten).
 */
object WidgetLaunch {
    const val EXTRA_MODE = "widget_mode"
    val mode = MutableStateFlow<String?>(null)
}

data class WPerson(val name: String, val home: Boolean, val picture: String?)

data class WZone(
    val name: String,
    val state: String,
    val entityId: String?,
    val pinDisarm: Boolean,
    val cause: String?,
    val delayUntil: Long?,
)

/** Was die Widgets anzeigen – klein genug, um es dauerhaft zu speichern. */
data class Snapshot(
    val entityId: String,
    val name: String,
    val state: String,
    val mode: String?,
    val armingTarget: String?,
    val delayUntil: Long?,
    val delayTotal: Int,
    val cause: String?,
    val silentAlarm: Boolean,
    val sirenActive: Boolean,
    val autoArmPending: Boolean,
    val pinDisarm: Boolean,
    val pinArm: Boolean,
    val pinSilence: Boolean,
    val persons: List<WPerson>,
    val zones: List<WZone>,
    val updated: Long,
) {
    fun toJson(): String = JSONObject()
        .put("e", entityId).put("n", name).put("s", state).put("m", mode ?: "")
        .put("t", armingTarget ?: "").put("d", delayUntil ?: 0L).put("dt", delayTotal)
        .put("c", cause ?: "").put("sa", silentAlarm).put("si", sirenActive).put("aa", autoArmPending)
        .put("pd", pinDisarm).put("pa", pinArm).put("ps", pinSilence)
        .put("p", JSONArray(persons.map { JSONObject().put("n", it.name).put("h", it.home).put("i", it.picture ?: "") }))
        .put(
            "z",
            JSONArray(
                zones.map {
                    JSONObject().put("n", it.name).put("s", it.state).put("e", it.entityId ?: "").put("pd", it.pinDisarm)
                        .put("c", it.cause ?: "").put("d", it.delayUntil ?: 0L)
                },
            ),
        )
        .put("u", updated)
        .toString()

    fun sameAs(o: Snapshot?) = o != null && copy(updated = 0) == o.copy(updated = 0)

    companion object {
        fun from(a: Alarm) = Snapshot(
            entityId = a.entityId,
            name = a.name,
            state = a.state,
            mode = a.mode,
            armingTarget = a.armingTarget,
            delayUntil = a.delayUntil,
            delayTotal = a.delayTotal,
            cause = a.cause,
            silentAlarm = a.silentAlarm,
            sirenActive = a.sirenActive,
            autoArmPending = a.autoArmPending,
            pinDisarm = a.codeRequired,
            pinArm = a.codeRequired && a.codeArmRequired,
            pinSilence = a.codeRequired && a.silenceCodeRequired,
            persons = a.persons.map { WPerson(it.name, it.home, it.picture) },
            zones = a.zones.map { WZone(it.name, it.state, it.entityId, it.codeRequired, it.cause, it.delayUntil) },
            updated = System.currentTimeMillis(),
        )

        private fun s(j: JSONObject, k: String) = j.optString(k).takeIf { it.isNotEmpty() }

        fun parse(str: String?): Snapshot? = try {
            if (str.isNullOrEmpty()) null else JSONObject(str).let { j ->
                Snapshot(
                    entityId = j.getString("e"),
                    name = j.optString("n", "Safe Home"),
                    state = j.optString("s", "unavailable"),
                    mode = s(j, "m"),
                    armingTarget = s(j, "t"),
                    delayUntil = j.optLong("d").takeIf { it > 0 },
                    delayTotal = j.optInt("dt"),
                    cause = s(j, "c"),
                    silentAlarm = j.optBoolean("sa"),
                    sirenActive = j.optBoolean("si"),
                    autoArmPending = j.optBoolean("aa"),
                    pinDisarm = j.optBoolean("pd"),
                    pinArm = j.optBoolean("pa"),
                    pinSilence = j.optBoolean("ps"),
                    persons = j.optJSONArray("p")?.let { arr ->
                        (0 until arr.length()).map { i ->
                            val p = arr.getJSONObject(i)
                            WPerson(p.optString("n"), p.optBoolean("h"), s(p, "i"))
                        }
                    } ?: emptyList(),
                    zones = j.optJSONArray("z")?.let { arr ->
                        (0 until arr.length()).map { i ->
                            val z = arr.getJSONObject(i)
                            WZone(z.optString("n"), z.optString("s"), s(z, "e"), z.optBoolean("pd"), s(z, "c"), z.optLong("d").takeIf { it > 0 })
                        }
                    } ?: emptyList(),
                    updated = j.optLong("u"),
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}

/** Einstellungen eines einzelnen Widgets (wie die Optionen der Dashboard-Karte). */
data class WidgetConfig(
    val title: String = "",
    val status: Boolean = false,
    val persons: Boolean = false,
    val panic: Boolean = true,
)

/**
 * Startbildschirm-Widgets – aufgebaut wie die Dashboard-Karten „Kompakt“ und „Quadrat“.
 * Daten kommen aus der Live-Verbindung der App (wenn sie läuft) oder werden per REST nachgeladen
 * (beim Hinzufügen, alle 30 Minuten, nach einem Knopfdruck und wenn ein Countdown abläuft).
 */
object SafeHomeWidgets {
    private const val PREFS = "widgets"
    private const val KEY = "snapshot"
    const val ACTION_CALL = "de.digital7even.safehome.widget.CALL"
    const val ACTION_REFRESH = "de.digital7even.safehome.widget.REFRESH"
    const val EXTRA_CMD = "cmd"
    const val EXTRA_TARGET = "target"

    private val providers = listOf(CompactWidget::class.java, SquareWidget::class.java)
    private var ticker: Job? = null

    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context): Snapshot? = Snapshot.parse(sp(ctx).getString(KEY, null))

    private fun save(ctx: Context, s: Snapshot?) {
        sp(ctx).edit().apply { if (s == null) remove(KEY) else putString(KEY, s.toJson()) }.apply()
    }

    fun config(ctx: Context, id: Int): WidgetConfig {
        val j = try { JSONObject(sp(ctx).getString("cfg_$id", null) ?: return WidgetConfig()) } catch (_: Exception) { return WidgetConfig() }
        return WidgetConfig(j.optString("title"), j.optBoolean("status"), j.optBoolean("persons"), j.optBoolean("panic", true))
    }

    fun saveConfig(ctx: Context, id: Int, c: WidgetConfig) {
        sp(ctx).edit().putString(
            "cfg_$id",
            JSONObject().put("title", c.title).put("status", c.status).put("persons", c.persons).put("panic", c.panic).toString(),
        ).apply()
    }

    fun deleteConfig(ctx: Context, ids: IntArray) {
        sp(ctx).edit().apply { ids.forEach { remove("cfg_$it") } }.apply()
    }

    private fun hasWidgets(ctx: Context): Boolean {
        val m = AppWidgetManager.getInstance(ctx)
        return providers.any { m.getAppWidgetIds(ComponentName(ctx, it)).isNotEmpty() }
    }

    /** Neuer Zustand aus der Live-Verbindung oder aus REST. */
    fun onAlarm(ctx: Context, alarm: Alarm) {
        val snap = Snapshot.from(alarm)
        val before = load(ctx)
        if (snap.sameAs(before)) return
        save(ctx, snap)
        if (!hasWidgets(ctx)) return
        updateAll(ctx)
        scheduleDelayEnd(ctx, snap)
        // Profilbilder für die Widgets vorbereiten (einmalig je Bild, rund zugeschnitten)
        if (snap.persons.any { it.picture != null && !avatarFile(ctx, it.picture).exists() }) {
            ctx.graph.scope.launch {
                var changed = false
                for (p in snap.persons) {
                    val pic = p.picture ?: continue
                    val f = avatarFile(ctx, pic)
                    if (f.exists()) continue
                    val bmp = ImageCache.load(ctx, pic, 128) ?: continue
                    withContext(Dispatchers.IO) {
                        f.parentFile?.mkdirs()
                        f.outputStream().use { circle(bmp, 128).compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }
                    changed = true
                }
                if (changed) updateAll(ctx)
            }
        }
    }

    fun clear(ctx: Context) {
        save(ctx, null)
        File(ctx.filesDir, "widget_avatars").deleteRecursively()
        updateAll(ctx)
    }

    fun updateAll(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx)
        val snap = load(ctx)
        val loggedIn = ctx.graph.prefs.isLoggedIn
        for (p in providers) {
            for (id in m.getAppWidgetIds(ComponentName(ctx, p))) {
                try {
                    m.updateAppWidget(id, render(ctx, p, id, snap, loggedIn))
                } catch (e: Exception) {
                    Log.w("SafeHome", "widget update", e)
                }
            }
        }
        startTicker(ctx, snap)
    }

    fun update(ctx: Context, provider: Class<*>, id: Int) {
        try {
            AppWidgetManager.getInstance(ctx).updateAppWidget(id, render(ctx, provider, id, load(ctx), ctx.graph.prefs.isLoggedIn))
        } catch (e: Exception) {
            Log.w("SafeHome", "widget update", e)
        }
    }

    /** Fortschrittsbalken des Countdowns nachführen, solange die App im Speicher ist (die Zahl läuft ohnehin live). */
    private fun startTicker(ctx: Context, s: Snapshot?) {
        val until = countdownUntil(s) ?: return
        if (ticker?.isActive == true) return
        ticker = ctx.graph.scope.launch {
            while (isActive && System.currentTimeMillis() < until) {
                delay(2_000)
                val cur = load(ctx)
                if (countdownUntil(cur) == null) break
                val m = AppWidgetManager.getInstance(ctx)
                val ids = m.getAppWidgetIds(ComponentName(ctx, CompactWidget::class.java))
                for (id in ids) {
                    val v = RemoteViews(ctx.packageName, R.layout.widget_compact)
                    setBars(v, cur)
                    try { m.partiallyUpdateAppWidget(id, v) } catch (_: Exception) {}
                }
            }
        }
    }

    private fun countdownUntil(s: Snapshot?): Long? =
        s?.delayUntil?.takeIf { it > System.currentTimeMillis() && (s.state == "arming" || s.state == "pending") }

    /** Aktuellen Zustand holen: aus der laufenden Verbindung, sonst per REST. */
    suspend fun refresh(ctx: Context) {
        val g = ctx.graph
        if (!g.prefs.isLoggedIn) {
            updateAll(ctx)
            return
        }
        if (g.socket.status.value == HaSocket.Status.CONNECTED) {
            g.repo.state.value.selected?.let {
                onAlarm(ctx, it)
                updateAll(ctx)
                return
            }
        }
        try {
            val alarm = withContext(Dispatchers.IO) {
                val base = g.prefs.baseUrl ?: return@withContext null
                val token = g.auth.accessToken() ?: return@withContext null
                val req = Request.Builder().url("$base/api/states").header("Authorization", "Bearer $token").build()
                Http.client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@withContext null
                    val arr = JSONArray(r.body?.string() ?: "[]")
                    val map = HashMap<String, JSONObject>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        map[o.optString("entity_id")] = o
                    }
                    val alarms = map.values.filter { AlarmParser.isSafeHome(it) }.sortedBy { it.optString("entity_id") }
                    val st = alarms.firstOrNull { it.optString("entity_id") == g.prefs.entityId } ?: alarms.firstOrNull()
                    st?.let { AlarmParser.parse(it, map) }
                }
            }
            if (alarm != null) onAlarm(ctx, alarm)
            updateAll(ctx)
        } catch (e: Exception) {
            Log.w("SafeHome", "widget refresh", e)
            updateAll(ctx)
        }
    }

    /** Knopf im Widget ohne PIN: Dienst direkt per REST aufrufen. */
    suspend fun call(ctx: Context, cmd: String, target: String?): Boolean {
        val g = ctx.graph
        val snap = load(ctx) ?: return false
        val (domain, service, eid) = when (cmd) {
            "away" -> Triple("alarm_control_panel", "alarm_arm_away", snap.entityId)
            "night" -> Triple("alarm_control_panel", "alarm_arm_night", snap.entityId)
            "disarm" -> Triple("alarm_control_panel", "alarm_disarm", snap.entityId)
            "zone" -> Triple("alarm_control_panel", "alarm_disarm", target ?: return false)
            "silence" -> Triple("safe_home", "silence", snap.entityId)
            "skip" -> Triple("safe_home", "skip_exit_delay", snap.entityId)
            else -> return false
        }
        return try {
            withContext(Dispatchers.IO) {
                val base = g.prefs.baseUrl ?: return@withContext false
                val token = g.auth.accessToken() ?: return@withContext false
                val body = JSONObject().put("entity_id", eid).toString().toRequestBody(Http.JSON)
                val req = Request.Builder().url("$base/api/services/$domain/$service")
                    .header("Authorization", "Bearer $token").post(body).build()
                Http.client.newCall(req).execute().use { it.isSuccessful }
            }
        } catch (e: Exception) {
            Log.w("SafeHome", "widget call", e)
            false
        }
    }

    private fun scheduleDelayEnd(ctx: Context, s: Snapshot) {
        val until = countdownUntil(s) ?: return
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.set(AlarmManager.RTC, until + 3_000, refreshIntent(ctx))
    }

    private fun refreshIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 900, Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp(ctx: Context, code: Int, request: String? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (request != null) i.putExtra(WidgetLaunch.EXTRA_MODE, request)
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Direkt ausführen – oder, wenn ein PIN nötig ist, die App mit der PIN-Abfrage öffnen. */
    private fun action(ctx: Context, code: Int, cmd: String, pin: Boolean, target: String? = null, appRequest: String = cmd): PendingIntent {
        if (pin) return openApp(ctx, code, appRequest)
        val i = Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_CALL)
            .putExtra(EXTRA_CMD, cmd).putExtra(EXTRA_TARGET, target)
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    // ------------------------------------------------------------------ Darstellung (wie STATE_INFO der Karte)

    private data class Look(val tone: String, val color: Int, val icon: Int, val label: Int, val sub: Int)

    private fun look(state: String) = when (state) {
        "disarmed" -> Look("home", 0xFF34D399.toInt(), R.drawable.ic_w_home, R.string.st_home, R.string.st_home_sub)
        "armed_away" -> Look("away", 0xFFFFBA5E.toInt(), R.drawable.ic_w_shield, R.string.st_away, R.string.st_away_sub)
        "armed_night" -> Look("night", 0xFFA78BFA.toInt(), R.drawable.ic_w_moon, R.string.st_night, R.string.st_night_sub)
        "arming" -> Look("arming", 0xFF3B7BFF.toInt(), R.drawable.ic_w_timer, R.string.st_arming, R.string.st_arming_sub)
        "pending" -> Look("pending", 0xFFFBBF24.toInt(), R.drawable.ic_w_warning, R.string.st_pending, R.string.st_pending_sub)
        "triggered" -> Look("alarm", 0xFFEF2945.toInt(), R.drawable.ic_w_alarm, R.string.st_alarm, R.string.st_alarm_sub)
        else -> Look("off", 0xFF64748B.toInt(), R.drawable.ic_w_warning, R.string.st_unavailable, R.string.st_unavailable_sub)
    }

    private fun bg(tone: String) = when (tone) {
        "away" -> R.drawable.wbg_away
        "night" -> R.drawable.wbg_night
        "arming" -> R.drawable.wbg_arming
        "pending" -> R.drawable.wbg_pending
        "off" -> R.drawable.wbg_off
        else -> R.drawable.wbg_home
    }

    private fun box(tone: String) = when (tone) {
        "away" -> R.drawable.wbox_away
        "night" -> R.drawable.wbox_night
        "arming" -> R.drawable.wbox_arming
        "pending" -> R.drawable.wbox_pending
        "alarm" -> R.drawable.wbox_alarm
        "off" -> R.drawable.wbox_off
        else -> R.drawable.wbox_home
    }

    private fun dot(tone: String) = when (tone) {
        "away" -> R.drawable.wdot_away
        "night" -> R.drawable.wdot_night
        "arming" -> R.drawable.wdot_arming
        "pending" -> R.drawable.wdot_pending
        "alarm" -> R.drawable.wdot_alarm
        "off" -> R.drawable.wdot_off
        else -> R.drawable.wdot_home
    }

    private fun big(tone: String) = when (tone) {
        "away" -> R.drawable.wbig_away
        "night" -> R.drawable.wbig_night
        "arming" -> R.drawable.wbig_arming
        "pending" -> R.drawable.wbig_pending
        "alarm" -> R.drawable.wbig_alarm
        "off" -> R.drawable.wbig_off
        else -> R.drawable.wbig_home
    }

    /** Wie _zoneTone der Karte. */
    private fun zoneTone(state: String) = when (state) {
        "disarmed" -> "home"
        "armed_away", "armed_night", "armed_home" -> "away"
        "arming" -> "arming"
        "pending" -> "pending"
        "triggered" -> "alarm"
        else -> "off"
    }

    private fun modeLabel(ctx: Context, mode: String?) = when (mode) {
        "away" -> ctx.getString(R.string.mode_away)
        "night" -> ctx.getString(R.string.mode_night)
        else -> ""
    }

    /** Unterzeile wie in der Karte (sub). */
    private fun subText(ctx: Context, s: Snapshot, lk: Look): String = when {
        s.state == "arming" -> ctx.getString(R.string.w_mode_in, modeLabel(ctx, s.armingTarget))
        s.state == "pending" -> s.cause ?: ctx.getString(lk.sub)
        s.state == "triggered" -> (s.cause ?: ctx.getString(lk.sub)) + if (s.silentAlarm) " · " + ctx.getString(R.string.w_silent) else ""
        s.state == "disarmed" && s.autoArmPending -> ctx.getString(R.string.w_auto_arm)
        else -> ctx.getString(lk.sub)
    }

    private fun setBars(v: RemoteViews, s: Snapshot?) {
        val until = countdownUntil(s)
        val total = (s?.delayTotal ?: 0).coerceAtLeast(1) * 1000L
        val pct = if (until != null) (((until - System.currentTimeMillis()).coerceAtLeast(0) * 1000) / total).toInt().coerceIn(0, 1000) else 0
        v.setViewVisibility(R.id.bar_arming, if (until != null && s?.state == "arming") View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.bar_pending, if (until != null && s?.state == "pending") View.VISIBLE else View.GONE)
        v.setProgressBar(R.id.bar_arming, 1000, pct, false)
        v.setProgressBar(R.id.bar_pending, 1000, pct, false)
    }

    private fun render(ctx: Context, provider: Class<*>, id: Int, s0: Snapshot?, loggedIn: Boolean): RemoteViews {
        val square = provider == SquareWidget::class.java
        val cfg = config(ctx, id)
        val v = RemoteViews(ctx.packageName, if (square) R.layout.widget_square else R.layout.widget_compact)
        val s = if (loggedIn) s0 else null
        val state = s?.state ?: "unavailable"
        val lk = look(state)
        val isAlarm = state == "triggered"
        val title = cfg.title.ifBlank { s?.name ?: "Safe Home" }
        val sub = when {
            !loggedIn -> ctx.getString(R.string.w_login)
            s == null -> ctx.getString(R.string.w_wait)
            else -> subText(ctx, s, lk)
        }
        val until = countdownUntil(s)

        // Karte: bei Alarm komplett rot, sonst Verlauf mit farbigem Schein des Zustands
        v.setInt(R.id.root, "setBackgroundResource", if (isAlarm) R.drawable.wbg_alarm else bg(lk.tone))
        v.setOnClickPendingIntent(R.id.head, openApp(ctx, 901 + id * 16))
        v.setOnClickPendingIntent(R.id.root, openApp(ctx, 902 + id * 16))

        // Countdown (läuft im Widget live)
        if (until != null) {
            v.setViewVisibility(R.id.timer, View.VISIBLE)
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime() + (until - System.currentTimeMillis()), "%s", true)
            v.setChronometerCountDown(R.id.timer, true)
        } else {
            v.setViewVisibility(R.id.timer, View.GONE)
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime(), null, false)
        }

        v.setTextViewText(R.id.label, ctx.getString(lk.label))
        if (square) renderSquare(ctx, v, id, s, cfg, lk, title, sub, until != null)
        else renderCompact(ctx, v, id, s, lk, title, sub)

        // Modusknöpfe – wie modeBtn der Karte (aktiv mit Verlauf, bei Alarm nur „Zuhause“ bedienbar)
        val isAway = state == "armed_away" || (state == "arming" && s?.armingTarget == "away") || (state in listOf("pending", "triggered") && s?.mode == "away")
        val isNight = state == "armed_night" || (state == "arming" && s?.armingTarget == "night") || (state in listOf("pending", "triggered") && s?.mode == "night")
        val modes = listOf(
            Triple("disarm", state == "disarmed", intArrayOf(R.id.btn_home, R.id.btn_home_box, R.id.btn_home_icon, R.id.btn_home_label, R.drawable.wmode_home)),
            Triple("away", isAway, intArrayOf(R.id.btn_away, R.id.btn_away_box, R.id.btn_away_icon, R.id.btn_away_label, R.drawable.wmode_away)),
            Triple("night", isNight, intArrayOf(R.id.btn_night, R.id.btn_night_box, R.id.btn_night_icon, R.id.btn_night_label, R.drawable.wmode_night)),
        )
        modes.forEachIndexed { i, (mode, active, ids) ->
            v.setInt(ids[0], "setBackgroundResource", if (active) ids[4] else R.drawable.wmode)
            v.setInt(ids[1], "setBackgroundResource", if (active) R.drawable.wmode_ic_on else R.drawable.wmode_ic)
            val fg = if (active) 0xFFFFFFFF.toInt() else 0xFF9FB1D9.toInt()
            v.setInt(ids[2], "setColorFilter", fg)
            v.setTextColor(ids[3], fg)
            val disabled = isAlarm && mode != "disarm"
            v.setFloat(ids[0], "setAlpha", if (disabled) 0.35f else 1f)
            when {
                s == null -> v.setOnClickPendingIntent(ids[0], openApp(ctx, 903 + id * 16))
                disabled -> v.setOnClickPendingIntent(ids[0], openApp(ctx, 904 + id * 16))
                else -> v.setOnClickPendingIntent(ids[0], action(ctx, 905 + i + id * 16, mode, if (mode == "disarm") s.pinDisarm else s.pinArm))
            }
        }
        return v
    }

    private fun renderCompact(ctx: Context, v: RemoteViews, id: Int, s: Snapshot?, lk: Look, title: String, sub: String) {
        val isAlarm = s?.state == "triggered"
        v.setTextViewText(R.id.title, title)
        v.setInt(R.id.c_ic, "setBackgroundResource", box(lk.tone))
        v.setImageViewResource(R.id.icon, lk.icon)
        v.setInt(R.id.icon, "setColorFilter", lk.color)
        v.setTextColor(R.id.label, if (isAlarm) 0xFFFFFFFF.toInt() else 0xFFEEF3FF.toInt())
        v.setTextViewText(R.id.sub, sub)
        v.setTextColor(R.id.sub, if (isAlarm) 0xFFFFE4E6.toInt() else 0xFF9FB1D9.toInt())

        // Sirene stumm (nur bei Alarm mit laufender Sirene) / Sofort scharf (während der Ausgangsverzögerung)
        val mute = isAlarm && s?.sirenActive == true
        v.setViewVisibility(R.id.btn_mute, if (mute) View.VISIBLE else View.GONE)
        if (mute && s != null) v.setOnClickPendingIntent(R.id.btn_mute, action(ctx, 908 + id * 16, "silence", s.pinSilence))
        val skip = s?.state == "arming"
        v.setViewVisibility(R.id.btn_skip, if (skip) View.VISIBLE else View.GONE)
        if (skip) v.setOnClickPendingIntent(R.id.btn_skip, action(ctx, 909 + id * 16, "skip", false))

        // Teilbereiche als Punkte oben rechts – Tippen öffnet die App
        val zones = s?.zones.orEmpty()
        val dots = intArrayOf(R.id.zd0, R.id.zd1, R.id.zd2, R.id.zd3, R.id.zd4)
        v.setViewVisibility(R.id.zdots, if (zones.isNotEmpty()) View.VISIBLE else View.GONE)
        dots.forEachIndexed { i, d ->
            val z = zones.getOrNull(i)
            v.setViewVisibility(d, if (z != null) View.VISIBLE else View.GONE)
            if (z != null) v.setImageViewResource(d, dot(zoneTone(z.state)))
        }
        if (zones.isNotEmpty()) v.setOnClickPendingIntent(R.id.zdots, openApp(ctx, 910 + id * 16))

        // Fortschrittsbalken des Countdowns
        setBars(v, s)

        // Banner: Alarm oder Eingangsverzögerung in einem Teilbereich – mit „Entschärfen“
        val z = zones.firstOrNull { it.state == "triggered" } ?: zones.firstOrNull { it.state == "pending" }
        v.setViewVisibility(R.id.zbanner, if (z != null) View.VISIBLE else View.GONE)
        if (z != null) {
            val pend = z.state == "pending"
            v.setInt(R.id.zbanner, "setBackgroundResource", if (pend) R.drawable.wbanner_pend else R.drawable.wbanner)
            v.setImageViewResource(R.id.zb_icon, if (pend) R.drawable.ic_w_warning else R.drawable.ic_w_alarm)
            v.setInt(R.id.zb_icon, "setColorFilter", if (pend) 0xFFFBBF24.toInt() else 0xFFFFFFFF.toInt())
            v.setTextViewText(R.id.zb_title, ctx.getString(if (pend) R.string.w_zone_pending else R.string.w_zone_alarm, z.name))
            v.setTextViewText(R.id.zb_sub, z.cause ?: "")
            val eid = z.entityId
            if (eid != null) v.setOnClickPendingIntent(R.id.zb_btn, action(ctx, 911 + id * 16, "zone", z.pinDisarm, eid, "zone:$eid"))
        }
    }

    private fun renderSquare(ctx: Context, v: RemoteViews, id: Int, s: Snapshot?, cfg: WidgetConfig, lk: Look, title: String, sub: String, ring: Boolean) {
        val isAlarm = s?.state == "triggered"
        // Kopf: Zustand groß in der Farbe des Zustands, darunter Titel bzw. Countdown
        v.setTextColor(R.id.label, if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
        v.setTextViewText(R.id.sub, if (ring || s == null) sub else title)
        v.setTextColor(R.id.sub, if (isAlarm) 0xFFFFE4E6.toInt() else 0xFF9FB1D9.toInt())
        v.setImageViewResource(R.id.dot, dot(if (isAlarm) "alarm" else lk.tone))

        var panels = 0
        // Status
        val showStatus = cfg.status && s != null
        v.setViewVisibility(R.id.pan_status, if (showStatus) View.VISIBLE else View.GONE)
        if (showStatus) {
            panels++
            v.setInt(R.id.big, "setBackgroundResource", big(if (isAlarm) "alarm" else lk.tone))
            v.setImageViewResource(R.id.big_icon, lk.icon)
            v.setInt(R.id.big_icon, "setColorFilter", if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
            v.setTextViewText(R.id.st_label, ctx.getString(lk.label))
            v.setTextColor(R.id.st_label, if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
            v.setTextViewText(R.id.st_sub, if (s?.state == "triggered") s.cause ?: ctx.getString(lk.sub) else if (ring) sub else ctx.getString(lk.sub))
        }
        // Personen (bis zu 6, mit Profilbild)
        val persons = s?.persons.orEmpty()
        val showPersons = cfg.persons && persons.isNotEmpty()
        v.setViewVisibility(R.id.pan_persons, if (showPersons) View.VISIBLE else View.GONE)
        if (showPersons) {
            panels++
            val slots = listOf(
                intArrayOf(R.id.p0, R.id.p0_ring, R.id.p0_img, R.id.p0_initial, R.id.p0_name),
                intArrayOf(R.id.p1, R.id.p1_ring, R.id.p1_img, R.id.p1_initial, R.id.p1_name),
                intArrayOf(R.id.p2, R.id.p2_ring, R.id.p2_img, R.id.p2_initial, R.id.p2_name),
                intArrayOf(R.id.p3, R.id.p3_ring, R.id.p3_img, R.id.p3_initial, R.id.p3_name),
                intArrayOf(R.id.p4, R.id.p4_ring, R.id.p4_img, R.id.p4_initial, R.id.p4_name),
                intArrayOf(R.id.p5, R.id.p5_ring, R.id.p5_img, R.id.p5_initial, R.id.p5_name),
            )
            v.setViewVisibility(R.id.prow2, if (persons.size > 3) View.VISIBLE else View.GONE)
            slots.forEachIndexed { i, ids ->
                val p = persons.getOrNull(i)
                if (p == null) {
                    v.setViewVisibility(ids[0], View.GONE)
                    return@forEachIndexed
                }
                v.setViewVisibility(ids[0], View.VISIBLE)
                v.setInt(ids[1], "setBackgroundResource", if (p.home) R.drawable.wav_home else R.drawable.wav)
                v.setTextViewText(ids[4], p.name)
                // Bei drei Bereichen nebeneinander keine Namen (wie in der Karte)
                v.setViewVisibility(ids[4], if (cfg.status && cfg.panic) View.GONE else View.VISIBLE)
                val bmp = p.picture?.let { pic -> avatarFile(ctx, pic).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }
                if (bmp != null) {
                    v.setImageViewBitmap(ids[2], if (p.home) bmp else gray(bmp))
                    v.setViewVisibility(ids[2], View.VISIBLE)
                    v.setViewVisibility(ids[3], View.GONE)
                    v.setInt(ids[2], "setImageAlpha", if (p.home) 255 else 140)
                } else {
                    v.setViewVisibility(ids[2], View.GONE)
                    v.setViewVisibility(ids[3], View.VISIBLE)
                    v.setTextViewText(ids[3], p.name.take(1).uppercase())
                    v.setTextColor(ids[3], if (p.home) 0xFFFFFFFF.toInt() else 0x8C9FB1D9.toInt())
                }
            }
            v.setTextViewText(R.id.p_count, ctx.getString(R.string.w_persons_home, persons.count { it.home }, persons.size))
        }
        // Panik-Taste (öffnet die App: dort 2 s halten) – bei Alarm stattdessen die Ursache
        val showPanic = cfg.panic && s != null
        v.setViewVisibility(R.id.pan_panic, if (showPanic) View.VISIBLE else View.GONE)
        if (showPanic) {
            panels++
            v.setViewVisibility(R.id.sos, if (isAlarm) View.GONE else View.VISIBLE)
            v.setViewVisibility(R.id.sq_alarm, if (isAlarm) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.sos_hint, if (panels >= 3) View.GONE else View.VISIBLE)
            if (isAlarm) v.setTextViewText(R.id.sq_alarm_text, s?.cause ?: ctx.getString(R.string.st_alarm_sub))
            else v.setOnClickPendingIntent(R.id.sos, openApp(ctx, 912 + id * 16, "panic"))
        }
        // Mehrere Bereiche: Unterzeilen im Status ausblenden, damit alles passt
        v.setViewVisibility(R.id.st_sub, if (panels >= 3) View.GONE else View.VISIBLE)
    }

    private fun avatarFile(ctx: Context, picture: String) =
        File(File(ctx.filesDir, "widget_avatars"), Integer.toHexString(picture.hashCode()) + ".png")

    /** Rundes Profilbild (Widgets können keine Bilder selbst zuschneiden). */
    private fun circle(src: Bitmap, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawOval(RectF(0f, 0f, size.toFloat(), size.toFloat()), paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val side = minOf(src.width, src.height)
        val sx = (src.width - side) / 2
        val sy = (src.height - side) / 2
        c.drawBitmap(src, android.graphics.Rect(sx, sy, sx + side, sy + side), RectF(0f, 0f, size.toFloat(), size.toFloat()), paint)
        return out
    }

    /** Graustufen für Personen, die nicht zuhause sind (wie in der Karte). */
    private fun gray(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
        Canvas(out).drawBitmap(src, 0f, 0f, p)
        return out
    }
}

/** Gemeinsame Basis der Widgets. */
abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        SafeHomeWidgets.updateAll(context)
        val pending = goAsync()
        context.graph.scope.launch {
            try {
                SafeHomeWidgets.refresh(context)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        SafeHomeWidgets.deleteConfig(context, appWidgetIds)
    }
}

/** Wie die Dashboard-Karte „Kompakt“: Status, Countdown, Sirene stumm, Sofort scharf, Teilbereiche, Moduswahl. */
class CompactWidget : BaseWidget()

/** Wie die Dashboard-Karte „Quadrat“: Status, Personen, Panik-Taste (wählbar) und Moduswahl. */
class SquareWidget : BaseWidget()

/** Knöpfe in den Widgets. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val g = context.graph
        g.scope.launch {
            try {
                when (intent.action) {
                    SafeHomeWidgets.ACTION_CALL -> {
                        val cmd = intent.getStringExtra(SafeHomeWidgets.EXTRA_CMD) ?: return@launch
                        val ok = SafeHomeWidgets.call(context, cmd, intent.getStringExtra(SafeHomeWidgets.EXTRA_TARGET))
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, if (ok) R.string.w_sent else R.string.w_failed, Toast.LENGTH_SHORT).show()
                        }
                        delay(1_500)
                        SafeHomeWidgets.refresh(context)
                    }
                    else -> SafeHomeWidgets.refresh(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
