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
    val pinArm: Boolean = false,
    val numeric: Boolean = true,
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
    val numeric: Boolean,
    val persons: List<WPerson>,
    val zones: List<WZone>,
    val updated: Long,
) {
    fun toJson(): String = JSONObject()
        .put("e", entityId).put("n", name).put("s", state).put("m", mode ?: "")
        .put("t", armingTarget ?: "").put("d", delayUntil ?: 0L).put("dt", delayTotal)
        .put("c", cause ?: "").put("sa", silentAlarm).put("si", sirenActive).put("aa", autoArmPending)
        .put("pd", pinDisarm).put("pa", pinArm).put("ps", pinSilence).put("nu", numeric)
        .put("p", JSONArray(persons.map { JSONObject().put("n", it.name).put("h", it.home).put("i", it.picture ?: "") }))
        .put(
            "z",
            JSONArray(
                zones.map {
                    JSONObject().put("n", it.name).put("s", it.state).put("e", it.entityId ?: "").put("pd", it.pinDisarm)
                        .put("c", it.cause ?: "").put("d", it.delayUntil ?: 0L).put("pa", it.pinArm).put("nu", it.numeric)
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
            numeric = a.codeNumeric,
            persons = a.persons.map { WPerson(it.name, it.home, it.picture) },
            zones = a.zones.map { WZone(it.name, it.state, it.entityId, it.codeRequired, it.cause, it.delayUntil, it.codeArmRequired, it.codeNumeric) },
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
                    numeric = j.optBoolean("nu", true),
                    persons = j.optJSONArray("p")?.let { arr ->
                        (0 until arr.length()).map { i ->
                            val p = arr.getJSONObject(i)
                            WPerson(p.optString("n"), p.optBoolean("h"), s(p, "i"))
                        }
                    } ?: emptyList(),
                    zones = j.optJSONArray("z")?.let { arr ->
                        (0 until arr.length()).map { i ->
                            val z = arr.getJSONObject(i)
                            WZone(z.optString("n"), z.optString("s"), s(z, "e"), z.optBoolean("pd"), s(z, "c"), z.optLong("d").takeIf { it > 0 }, z.optBoolean("pa"), z.optBoolean("nu", true))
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
    const val ACTION_UI = "de.digital7even.safehome.widget.UI"
    const val EXTRA_OP = "op"
    const val EXTRA_KEY = "key"
    const val EXTRA_TITLE = "title"
    const val EXTRA_NUMERIC = "numeric"

    private val providers = listOf(CompactWidget::class.java, SquareWidget::class.java, BarWidget::class.java)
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
        sp(ctx).edit().apply { ids.forEach { remove("cfg_$it"); remove("ui_$it") } }.apply()
    }

    fun hasWidgets(ctx: Context): Boolean {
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
                    val u = ui(ctx, id)
                    if (u.pad != null || u.zonesOpen) continue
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

    // ------------------------------------------------------------------ Bedienzustand je Widget (PIN-Feld, Teilbereiche, Bestätigung)

    data class Pad(val cmd: String, val target: String?, val title: String, val digits: String = "", val error: Boolean = false)

    data class Ui(val pad: Pad? = null, val zonesOpen: Boolean = false, val panicUntil: Long = 0, val quickUntil: Long = 0)

    fun ui(ctx: Context, id: Int): Ui {
        val j = try { JSONObject(sp(ctx).getString("ui_$id", null) ?: return Ui()) } catch (_: Exception) { return Ui() }
        val p = j.optJSONObject("pad")?.let {
            Pad(it.optString("cmd"), it.optString("target").takeIf { t -> t.isNotEmpty() }, it.optString("title"), it.optString("digits"), it.optBoolean("error"))
        }
        return Ui(p, j.optBoolean("zones"), j.optLong("panic"), j.optLong("quick"))
    }

    private fun saveUi(ctx: Context, id: Int, u: Ui) {
        val j = JSONObject().put("zones", u.zonesOpen).put("panic", u.panicUntil).put("quick", u.quickUntil)
        u.pad?.let {
            j.put("pad", JSONObject().put("cmd", it.cmd).put("target", it.target ?: "").put("title", it.title).put("digits", it.digits).put("error", it.error))
        }
        sp(ctx).edit().putString("ui_$id", j.toString()).apply()
    }

    fun providerOf(ctx: Context, id: Int): Class<*> {
        val cls = AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider?.className
        return providers.firstOrNull { it.name == cls } ?: CompactWidget::class.java
    }

    /** Tasten, die nur die Anzeige im Widget ändern (Ziffernblock, Teilbereiche, Bestätigungen). */
    suspend fun onUi(ctx: Context, id: Int, op: String, intent: Intent) {
        var u = ui(ctx, id)
        val now = System.currentTimeMillis()
        when (op) {
            "ask" -> u = u.copy(pad = Pad(intent.getStringExtra(EXTRA_CMD) ?: return, intent.getStringExtra(EXTRA_TARGET), intent.getStringExtra(EXTRA_TITLE) ?: ""), zonesOpen = false)
            "key" -> u.pad?.let { p -> if (p.digits.length < 12) u = u.copy(pad = p.copy(digits = p.digits + (intent.getStringExtra(EXTRA_KEY) ?: ""), error = false)) }
            "back" -> u.pad?.let { p -> u = u.copy(pad = p.copy(digits = p.digits.dropLast(1), error = false)) }
            "close" -> u = u.copy(pad = null)
            "ok" -> {
                val p = u.pad ?: return
                if (p.digits.isEmpty()) return
                val ok = call(ctx, p.cmd, p.target, p.digits)
                u = if (ok) u.copy(pad = null) else u.copy(pad = p.copy(digits = "", error = true))
                if (ok) toast(ctx, R.string.w_sent)
            }
            "zones" -> u = u.copy(zonesOpen = !u.zonesOpen)
            "panic" -> {
                if (u.panicUntil > now) {
                    u = u.copy(panicUntil = 0)
                    saveUi(ctx, id, u)
                    update(ctx, providerOf(ctx, id), id)
                    toast(ctx, if (call(ctx, "panic", null, null)) R.string.w_panic_sent else R.string.w_failed)
                    delay(1_500)
                    refresh(ctx)
                    return
                }
                u = u.copy(panicUntil = now + 4_000)
                expireLater(ctx, id)
            }
            "quick" -> {
                u = u.copy(quickUntil = now + 4_000)
                expireLater(ctx, id)
            }
        }
        saveUi(ctx, id, u)
        update(ctx, providerOf(ctx, id), id)
        if (op == "ok" && u.pad == null) {
            delay(1_500)
            refresh(ctx)
        }
    }

    /** Bestätigung („Nochmal tippen“) nach 4 Sekunden wieder zurücknehmen. */
    private fun expireLater(ctx: Context, id: Int) {
        ctx.graph.scope.launch {
            delay(4_200)
            val u = ui(ctx, id)
            val now = System.currentTimeMillis()
            if ((u.panicUntil in 1..now) || (u.quickUntil in 1..now)) {
                saveUi(ctx, id, u.copy(panicUntil = if (u.panicUntil <= now) 0 else u.panicUntil, quickUntil = if (u.quickUntil <= now) 0 else u.quickUntil))
                update(ctx, providerOf(ctx, id), id)
            }
        }
    }

    suspend fun toast(ctx: Context, res: Int) = withContext(Dispatchers.Main) {
        Toast.makeText(ctx, res, Toast.LENGTH_SHORT).show()
    }

    /** Dienst per REST aufrufen (mit PIN, falls angegeben). */
    suspend fun call(ctx: Context, cmd: String, target: String?, code: String?): Boolean {
        val g = ctx.graph
        val snap = load(ctx) ?: return false
        val (domain, service, eid) = when (cmd) {
            "away" -> Triple("alarm_control_panel", "alarm_arm_away", snap.entityId)
            "night" -> Triple("alarm_control_panel", "alarm_arm_night", snap.entityId)
            "disarm" -> Triple("alarm_control_panel", "alarm_disarm", snap.entityId)
            "zone" -> Triple("alarm_control_panel", "alarm_disarm", target ?: return false)
            "zone_arm" -> Triple("alarm_control_panel", "alarm_arm_away", target ?: return false)
            "silence" -> Triple("safe_home", "silence", snap.entityId)
            "skip" -> Triple("safe_home", "skip_exit_delay", snap.entityId)
            "panic" -> Triple("safe_home", "panic", snap.entityId)
            else -> return false
        }
        return try {
            withContext(Dispatchers.IO) {
                val base = g.prefs.baseUrl ?: return@withContext false
                val token = g.auth.accessToken() ?: return@withContext false
                val data = JSONObject().put("entity_id", eid)
                if (!code.isNullOrEmpty()) data.put("code", code)
                val req = Request.Builder().url("$base/api/services/$domain/$service")
                    .header("Authorization", "Bearer $token").post(data.toString().toRequestBody(Http.JSON)).build()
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
        am.set(AlarmManager.RTC, until + 3_000, refreshIntent(ctx, 0))
    }

    private fun refreshIntent(ctx: Context, code: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, 900_000 + code, Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun uiIntent(ctx: Context, id: Int, n: Int, op: String, extra: Intent.() -> Unit = {}): PendingIntent {
        val i = Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_UI)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(EXTRA_OP, op)
        i.extra()
        return PendingIntent.getBroadcast(ctx, id * 64 + n, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /**
     * Knopf: direkt ausführen – braucht es einen PIN, erscheint der Ziffernblock im Widget.
     * Text-Codes (keine Ziffern) und das 1×1-Widget fragen in einem kleinen Fenster über dem Startbildschirm.
     */
    private fun action(ctx: Context, id: Int, n: Int, cmd: String, pin: Boolean, numeric: Boolean, title: String, target: String? = null, padFits: Boolean = true): PendingIntent {
        if (pin && numeric && padFits) {
            return uiIntent(ctx, id, n, "ask") { putExtra(EXTRA_CMD, cmd).putExtra(EXTRA_TARGET, target).putExtra(EXTRA_TITLE, title) }
        }
        if (pin) {
            val i = Intent(ctx, WidgetPinActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY)
                .putExtra(EXTRA_CMD, cmd).putExtra(EXTRA_TARGET, target).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_NUMERIC, numeric)
            return PendingIntent.getActivity(ctx, id * 64 + n, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val i = Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_CALL)
            .putExtra(EXTRA_CMD, cmd).putExtra(EXTRA_TARGET, target)
        return PendingIntent.getBroadcast(ctx, id * 64 + n, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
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
        "alarm" -> R.drawable.wbg_alarm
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

    private fun zoneLabel(state: String) = when (state) {
        "disarmed" -> R.string.z_disarmed
        "armed_away", "armed_night", "armed_home" -> R.string.z_armed
        "arming" -> R.string.z_arming
        "pending" -> R.string.z_pending
        "triggered" -> R.string.z_triggered
        else -> R.string.z_off
    }

    private fun modeLabel(ctx: Context, mode: String?) = when (mode) {
        "away" -> ctx.getString(R.string.mode_away)
        "night" -> ctx.getString(R.string.mode_night)
        "disarm" -> ctx.getString(R.string.mode_home)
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

    private enum class Size { XS, SM, LG }

    private fun render(ctx: Context, provider: Class<*>, id: Int, s0: Snapshot?, loggedIn: Boolean): RemoteViews {
        val s = if (loggedIn) s0 else null
        val u = ui(ctx, id)
        if (provider == BarWidget::class.java) return renderBarSizes(ctx, id, s, loggedIn, u)
        if (provider != SquareWidget::class.java) {
            return if (u.pad != null && s != null) renderPad(ctx, id, R.layout.widget_pad_wide, u.pad, s)
            else renderCard(ctx, id, s, loggedIn, u, null)
        }
        val xs = renderCard(ctx, id, s, loggedIn, u, Size.XS)
        val sm = if (u.pad != null && s != null) renderPad(ctx, id, R.layout.widget_pad_square_sm, u.pad, s) else renderCard(ctx, id, s, loggedIn, u, Size.SM)
        val lg = if (u.pad != null && s != null) renderPad(ctx, id, R.layout.widget_pad_square, u.pad, s) else renderCard(ctx, id, s, loggedIn, u, Size.LG)
        // Ab Android 12 wählt der Startbildschirm die passende Größe selbst, sonst nach den gemeldeten Maßen
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            return RemoteViews(mapOf(android.util.SizeF(40f, 40f) to xs, android.util.SizeF(100f, 100f) to sm, android.util.SizeF(165f, 165f) to lg))
        }
        val o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
        val wdp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
        val hdp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
        val m = minOf(wdp, hdp)
        return if (m < 100) xs else if (m < 165) sm else lg
    }

    // ------------------------------------------------------------------ Leiste (einzeilig, 1×1 bis 1×5, nur Symbole)

    private enum class Bar { SM, MD, LG }

    /** Breitenstufen der Leiste: Breite in dp und welche Ansicht. */
    private val barSteps = listOf(110 to Bar.SM, 150 to Bar.SM, 200 to Bar.MD, 240 to Bar.MD, 280 to Bar.LG, 340 to Bar.LG, 400 to Bar.LG)

    private fun renderBarSizes(ctx: Context, id: Int, s: Snapshot?, loggedIn: Boolean, u: Ui): RemoteViews {
        val xs = renderCard(ctx, id, s, loggedIn, u, Size.XS)
        // 1×1 nur mit Symbol, ohne Text
        xs.setViewVisibility(R.id.label, View.GONE)
        if (s != null && u.quickUntil > System.currentTimeMillis()) {
            val next = if (s.state == "disarmed") "away" else "disarm"
            xs.setInt(R.id.c_ic, "setBackgroundResource", R.drawable.wbox_confirm)
            xs.setImageViewResource(R.id.icon, if (next == "away") R.drawable.ic_w_shield else R.drawable.ic_w_home)
            xs.setInt(R.id.icon, "setColorFilter", 0xFFFFFFFF.toInt())
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val map = LinkedHashMap<android.util.SizeF, RemoteViews>()
            map[android.util.SizeF(40f, 40f)] = xs
            for ((wdp, bar) in barSteps) map[android.util.SizeF(wdp.toFloat(), 40f)] = renderBar(ctx, id, s, loggedIn, u, bar, wdp)
            return RemoteViews(map)
        }
        val wdp = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280)
        val step = barSteps.lastOrNull { wdp >= it.first } ?: return xs
        return renderBar(ctx, id, s, loggedIn, u, step.second, wdp)
    }

    /**
     * Einzeilige Leiste – nur Symbole, kein Text: vorn das Safe-Home-Logo, dann die Personen mit Profilbild
     * (grüner Ring = zuhause, grau = unterwegs), dann die Knöpfe. Je breiter, desto mehr:
     * 1×2 Zustand als Schnellwahl (antippen, nochmal antippen), ab 1×3 die drei Modusknöpfe,
     * ab 1×4 zusätzlich Sirene stumm, Sofort scharf und die Teilbereiche.
     * Einen PIN fragt das kleine Fenster über dem Startbildschirm ab (für einen Ziffernblock ist die Leiste zu flach).
     */
    private fun renderBar(ctx: Context, id: Int, s: Snapshot?, loggedIn: Boolean, u: Ui, bar: Bar, wdp: Int): RemoteViews {
        val state = if (loggedIn) s?.state ?: "unavailable" else "unavailable"
        val lk = look(state)
        val isAlarm = state == "triggered"
        val isAway = state == "armed_away" || (state == "arming" && s?.armingTarget == "away") || (state in listOf("pending", "triggered") && s?.mode == "away")
        val isNight = state == "armed_night" || (state == "arming" && s?.armingTarget == "night") || (state in listOf("pending", "triggered") && s?.mode == "night")
        val active = when {
            state == "disarmed" -> "disarm"
            isAway -> "away"
            isNight -> "night"
            else -> null
        }
        // Der gewählte Modus wird mit Namen gezeigt und füllt die freie Breite – die anderen nur als Symbol
        val layout = when (bar) {
            Bar.SM -> R.layout.widget_bar_sm
            Bar.MD -> when (active) {
                "disarm" -> R.layout.widget_bar_md_home
                "away" -> R.layout.widget_bar_md_away
                "night" -> R.layout.widget_bar_md_night
                else -> R.layout.widget_bar_md_none
            }
            Bar.LG -> when (active) {
                "disarm" -> R.layout.widget_bar_lg_home
                "away" -> R.layout.widget_bar_lg_away
                "night" -> R.layout.widget_bar_lg_night
                else -> R.layout.widget_bar_lg_none
            }
        }
        val v = RemoteViews(ctx.packageName, layout)
        v.setInt(R.id.root, "setBackgroundResource", bg(if (isAlarm) "alarm" else lk.tone))
        v.setOnClickPendingIntent(R.id.logo, refreshIntent(ctx, id))
        if (bar != Bar.SM) v.setOnClickPendingIntent(R.id.persons, refreshIntent(ctx, id))

        // Countdown als Zahl (nur während einer Verzögerung)
        val until = countdownUntil(s)
        if (until != null) {
            v.setViewVisibility(R.id.timer, View.VISIBLE)
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime() + (until - System.currentTimeMillis()), "%s", true)
            v.setChronometerCountDown(R.id.timer, true)
        } else {
            v.setViewVisibility(R.id.timer, View.GONE)
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime(), null, false)
        }

        val zones = if (loggedIn) s?.zones.orEmpty() else emptyList()
        val open = bar == Bar.LG && u.zonesOpen && zones.isNotEmpty()
        // Platz für Profilbilder: Breite minus Logo, Knöpfe (gewählter Modus mit Namen braucht ~100 dp) und Ränder
        var fixed = 18 + 42 + if (active != null) 92 + 100 else 138
        if (bar == Bar.LG && zones.isNotEmpty()) fixed += if (open) 110 * minOf(3, zones.size) + 60 - (if (active != null) 192 else 138) else 60
        if (until != null) fixed += 50
        if (bar == Bar.LG && isAlarm && s?.sirenActive == true) fixed += 46
        if (bar == Bar.LG && state == "arming") fixed += 46
        val maxAv = ((wdp - fixed) / 38).coerceIn(0, 6)

        // Personen mit Profilbild und Status
        val persons = if (loggedIn) s?.persons.orEmpty() else emptyList()
        val slots = listOf(
            intArrayOf(R.id.p0, R.id.p0_img, R.id.p0_initial), intArrayOf(R.id.p1, R.id.p1_img, R.id.p1_initial),
            intArrayOf(R.id.p2, R.id.p2_img, R.id.p2_initial), intArrayOf(R.id.p3, R.id.p3_img, R.id.p3_initial),
            intArrayOf(R.id.p4, R.id.p4_img, R.id.p4_initial), intArrayOf(R.id.p5, R.id.p5_img, R.id.p5_initial),
        ).take(if (bar == Bar.SM) 0 else if (bar == Bar.MD) 2 else 6)
        slots.forEachIndexed { i, ids ->
            val p = persons.getOrNull(i)?.takeIf { i < maxAv }
            if (p == null) {
                v.setViewVisibility(ids[0], View.GONE)
                return@forEachIndexed
            }
            v.setViewVisibility(ids[0], View.VISIBLE)
            v.setInt(ids[0], "setBackgroundResource", if (p.home) R.drawable.wav_home else R.drawable.wav)
            v.setContentDescription(ids[0], p.name)
            val bmp = p.picture?.let { pic -> avatarFile(ctx, pic).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 2 }) } }
            if (bmp != null) {
                v.setImageViewBitmap(ids[1], if (p.home) bmp else gray(bmp))
                v.setViewVisibility(ids[1], View.VISIBLE)
                v.setViewVisibility(ids[2], View.GONE)
                v.setInt(ids[1], "setImageAlpha", if (p.home) 255 else 140)
            } else {
                v.setViewVisibility(ids[1], View.GONE)
                v.setViewVisibility(ids[2], View.VISIBLE)
                v.setTextViewText(ids[2], p.name.take(1).uppercase())
                v.setTextColor(ids[2], if (p.home) 0xFFFFFFFF.toInt() else 0x8C9FB1D9.toInt())
            }
        }

        // 1×2: Zustand als Symbol – antippen zeigt das Ziel, nochmal antippen schaltet
        if (bar == Bar.SM) {
            v.setInt(R.id.c_ic, "setBackgroundResource", box(if (isAlarm) "alarm" else lk.tone))
            v.setImageViewResource(R.id.icon, lk.icon)
            v.setInt(R.id.icon, "setColorFilter", if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
            v.setTextViewText(R.id.label, ctx.getString(lk.label))
            v.setTextColor(R.id.label, if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
            if (s == null || !loggedIn) {
                v.setOnClickPendingIntent(R.id.c_ic, refreshIntent(ctx, id))
                return v
            }
            val next = if (s.state == "disarmed") "away" else "disarm"
            if (u.quickUntil > System.currentTimeMillis()) {
                v.setInt(R.id.c_ic, "setBackgroundResource", R.drawable.wbox_confirm)
                v.setImageViewResource(R.id.icon, if (next == "away") R.drawable.ic_w_shield else R.drawable.ic_w_home)
                v.setInt(R.id.icon, "setColorFilter", 0xFFFFFFFF.toInt())
                v.setTextViewText(R.id.label, ctx.getString(R.string.w_confirm, modeLabel(ctx, next)))
                v.setTextColor(R.id.label, 0xFFFFFFFF.toInt())
                v.setViewVisibility(R.id.timer, View.GONE)
                val pin = if (next == "disarm") s.pinDisarm else s.pinArm
                v.setOnClickPendingIntent(R.id.c_ic, action(ctx, id, 40, next, pin, s.numeric, modeLabel(ctx, next), padFits = false))
            } else {
                v.setOnClickPendingIntent(R.id.c_ic, uiIntent(ctx, id, 41, "quick"))
            }
            return v
        }

        // Ab 1×4: Sirene stumm, Sofort scharf, Teilbereiche
        if (bar == Bar.LG) {
            val mute = s?.sirenActive == true
            v.setViewVisibility(R.id.btn_mute, if (mute) View.VISIBLE else View.GONE)
            if (mute && s != null) v.setOnClickPendingIntent(R.id.btn_mute, action(ctx, id, 8, "silence", s.pinSilence, s.numeric, ctx.getString(R.string.silence), padFits = false))
            val skip = state == "arming" && s != null
            v.setViewVisibility(R.id.btn_skip, if (skip) View.VISIBLE else View.GONE)
            if (skip && s != null) v.setOnClickPendingIntent(R.id.btn_skip, action(ctx, id, 9, "skip", false, s.numeric, ""))
            val dots = intArrayOf(R.id.zd0, R.id.zd1, R.id.zd2, R.id.zd3, R.id.zd4)
            v.setViewVisibility(R.id.zdots, if (zones.isNotEmpty()) View.VISIBLE else View.GONE)
            dots.forEachIndexed { i, d ->
                val z = zones.getOrNull(i)
                v.setViewVisibility(d, if (z != null) View.VISIBLE else View.GONE)
                if (z != null) v.setImageViewResource(d, dot(zoneTone(z.state)))
            }
            if (zones.isNotEmpty()) v.setOnClickPendingIntent(R.id.zdots, uiIntent(ctx, id, 10, "zones"))
            v.setInt(R.id.zdots, "setBackgroundResource", if (u.zonesOpen) R.drawable.wbtn_small else R.drawable.wpill)
            // Aufgeklappt: je Teilbereich ein Knopf (Punkt in seiner Farbe) – antippen schaltet scharf bzw. entschärft
            v.setViewVisibility(R.id.zchips, if (open) View.VISIBLE else View.GONE)
            if (open && s != null) {
                val chips = listOf(intArrayOf(R.id.zc0, R.id.zc0_dot), intArrayOf(R.id.zc1, R.id.zc1_dot), intArrayOf(R.id.zc2, R.id.zc2_dot))
                val names = intArrayOf(R.id.zc0_name, R.id.zc1_name, R.id.zc2_name)
                chips.forEachIndexed { i, c ->
                    val z = zones.getOrNull(i)
                    v.setViewVisibility(c[0], if (z != null) View.VISIBLE else View.GONE)
                    if (z == null) return@forEachIndexed
                    v.setImageViewResource(c[1], dot(zoneTone(z.state)))
                    v.setTextViewText(names[i], z.name)
                    v.setContentDescription(c[0], z.name)
                    v.setInt(c[0], "setBackgroundResource", if (z.state == "triggered" || z.state == "pending") R.drawable.wbanner else R.drawable.wmode)
                    val eid = z.entityId ?: return@forEachIndexed
                    val arm = z.state == "disarmed"
                    v.setOnClickPendingIntent(c[0], action(ctx, id, 11 + i, if (arm) "zone_arm" else "zone", if (arm) z.pinArm else z.pinDisarm, z.numeric, z.name, eid, padFits = false))
                }
            }
        }

        // Modusknöpfe: der gewählte mit Farbverlauf, Symbol und Namen – die anderen nur als Symbol
        v.setViewVisibility(R.id.modes, if (open) View.GONE else View.VISIBLE)
        val modes = listOf(
            Triple("disarm", active == "disarm", intArrayOf(R.id.btn_home, R.id.btn_home_icon, R.drawable.wmode_home)),
            Triple("away", active == "away", intArrayOf(R.id.btn_away, R.id.btn_away_icon, R.drawable.wmode_away)),
            Triple("night", active == "night", intArrayOf(R.id.btn_night, R.id.btn_night_icon, R.drawable.wmode_night)),
        )
        modes.forEachIndexed { i, (mode, on, ids) ->
            v.setInt(ids[0], "setBackgroundResource", if (on) ids[2] else R.drawable.wmode)
            v.setInt(ids[1], "setColorFilter", if (on) 0xFFFFFFFF.toInt() else 0xFF9FB1D9.toInt())
            val disabled = isAlarm && mode != "disarm"
            v.setFloat(ids[0], "setAlpha", if (disabled || s == null || !loggedIn) 0.35f else 1f)
            if (s != null && loggedIn && !disabled) {
                val pin = if (mode == "disarm") s.pinDisarm else s.pinArm
                v.setOnClickPendingIntent(ids[0], action(ctx, id, 1 + i, mode, pin, s.numeric, modeLabel(ctx, mode), padFits = false))
            } else {
                v.setOnClickPendingIntent(ids[0], refreshIntent(ctx, id))
            }
        }
        return v
    }

    /** Ziffernblock im Widget (wie das PIN-Feld der Karte). */
    private fun renderPad(ctx: Context, id: Int, layout: Int, p: Pad, s: Snapshot): RemoteViews {
        val v = RemoteViews(ctx.packageName, layout)
        v.setInt(R.id.root, "setBackgroundResource", if (s.state == "triggered") R.drawable.wbg_alarm else bg(look(s.state).tone))
        v.setTextViewText(R.id.pad_title, if (p.error) ctx.getString(R.string.w_pin_wrong) else ctx.getString(R.string.w_pin_for, p.title))
        v.setTextColor(R.id.pad_title, if (p.error) 0xFFFF8A9B.toInt() else 0xFFEEF3FF.toInt())
        v.setTextViewText(R.id.pad_dots, if (p.digits.isEmpty()) ctx.getString(R.string.w_pin_enter) else "●".repeat(p.digits.length))
        v.setTextColor(R.id.pad_dots, if (p.digits.isEmpty()) 0xFF9FB1D9.toInt() else 0xFFFFFFFF.toInt())
        val keys = intArrayOf(R.id.k0, R.id.k1, R.id.k2, R.id.k3, R.id.k4, R.id.k5, R.id.k6, R.id.k7, R.id.k8, R.id.k9)
        keys.forEachIndexed { d, kid -> v.setOnClickPendingIntent(kid, uiIntent(ctx, id, 20 + d, "key") { putExtra(EXTRA_KEY, d.toString()) }) }
        v.setOnClickPendingIntent(R.id.k_back, uiIntent(ctx, id, 30, "back"))
        v.setOnClickPendingIntent(R.id.k_ok, uiIntent(ctx, id, 31, "ok"))
        v.setOnClickPendingIntent(R.id.pad_close, uiIntent(ctx, id, 32, "close"))
        return v
    }

    private fun renderCard(ctx: Context, id: Int, s: Snapshot?, loggedIn: Boolean, u: Ui, size: Size?): RemoteViews {
        val layout = when (size) {
            null -> R.layout.widget_compact
            Size.XS -> R.layout.widget_square_xs
            Size.SM -> R.layout.widget_square_sm
            Size.LG -> R.layout.widget_square
        }
        val cfg = config(ctx, id)
        val v = RemoteViews(ctx.packageName, layout)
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
        v.setInt(R.id.root, "setBackgroundResource", bg(if (isAlarm) "alarm" else lk.tone))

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

        if (size == Size.XS) {
            renderXs(ctx, v, id, s, u, lk)
            return v
        }
        // Kopf antippen = Zustand neu laden
        v.setOnClickPendingIntent(R.id.head, refreshIntent(ctx, id))
        if (size == null) renderCompact(ctx, v, id, s, u, lk, title, sub)
        else renderSquare(ctx, v, id, s, cfg, u, lk, title, sub, until != null, size)

        // Modusknöpfe – wie modeBtn der Karte (aktiv mit Verlauf, bei Alarm nur „Zuhause“ bedienbar)
        val isAway = state == "armed_away" || (state == "arming" && s?.armingTarget == "away") || (state in listOf("pending", "triggered") && s?.mode == "away")
        val isNight = state == "armed_night" || (state == "arming" && s?.armingTarget == "night") || (state in listOf("pending", "triggered") && s?.mode == "night")
        val modes = listOf(
            Triple("disarm", state == "disarmed", intArrayOf(R.id.btn_home, R.id.btn_home_box, R.id.btn_home_icon, R.id.btn_home_label, R.drawable.wmode_home)),
            Triple("away", isAway, intArrayOf(R.id.btn_away, R.id.btn_away_box, R.id.btn_away_icon, R.id.btn_away_label, R.drawable.wmode_away)),
            Triple("night", isNight, intArrayOf(R.id.btn_night, R.id.btn_night_box, R.id.btn_night_icon, R.id.btn_night_label, R.drawable.wmode_night)),
        )
        val labels = size != Size.SM
        modes.forEachIndexed { i, (mode, active, ids) ->
            v.setInt(ids[0], "setBackgroundResource", if (active) ids[4] else R.drawable.wmode)
            v.setInt(ids[1], "setBackgroundResource", if (active) R.drawable.wmode_ic_on else R.drawable.wmode_ic)
            val fg = if (active) 0xFFFFFFFF.toInt() else 0xFF9FB1D9.toInt()
            v.setInt(ids[2], "setColorFilter", fg)
            if (labels) v.setTextColor(ids[3], fg)
            val disabled = isAlarm && mode != "disarm"
            v.setFloat(ids[0], "setAlpha", if (disabled || s == null) 0.35f else 1f)
            if (s != null && !disabled) {
                val pin = if (mode == "disarm") s.pinDisarm else s.pinArm
                v.setOnClickPendingIntent(ids[0], action(ctx, id, 1 + i, mode, pin, s.numeric, modeLabel(ctx, mode)))
            } else {
                v.setOnClickPendingIntent(ids[0], refreshIntent(ctx, id))
            }
        }
        return v
    }

    /**
     * 1×1: Zustand als Symbol. Antippen zeigt den nächsten Schritt („Unterwegs?“ bzw. „Zuhause?“),
     * erneutes Antippen innerhalb von 4 Sekunden führt ihn aus – so wird nichts aus Versehen geschaltet.
     */
    private fun renderXs(ctx: Context, v: RemoteViews, id: Int, s: Snapshot?, u: Ui, lk: Look) {
        val isAlarm = s?.state == "triggered"
        v.setInt(R.id.c_ic, "setBackgroundResource", box(if (isAlarm) "alarm" else lk.tone))
        v.setImageViewResource(R.id.icon, lk.icon)
        v.setInt(R.id.icon, "setColorFilter", if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
        v.setTextColor(R.id.label, if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
        if (s == null) {
            v.setOnClickPendingIntent(R.id.xs, refreshIntent(ctx, id))
            return
        }
        val next = if (s.state == "disarmed") "away" else "disarm"
        val armed = u.quickUntil > System.currentTimeMillis()
        if (armed) {
            v.setTextViewText(R.id.label, ctx.getString(R.string.w_confirm, modeLabel(ctx, next)))
            v.setTextColor(R.id.label, 0xFFFFFFFF.toInt())
            v.setViewVisibility(R.id.timer, View.GONE)
            val pin = if (next == "disarm") s.pinDisarm else s.pinArm
            v.setOnClickPendingIntent(R.id.xs, action(ctx, id, 40, next, pin, s.numeric, modeLabel(ctx, next), padFits = false))
        } else {
            v.setOnClickPendingIntent(R.id.xs, uiIntent(ctx, id, 41, "quick"))
        }
    }

    private fun renderCompact(ctx: Context, v: RemoteViews, id: Int, s: Snapshot?, u: Ui, lk: Look, title: String, sub: String) {
        val isAlarm = s?.state == "triggered"
        v.setTextViewText(R.id.title, title)
        v.setInt(R.id.c_ic, "setBackgroundResource", box(lk.tone))
        v.setImageViewResource(R.id.icon, lk.icon)
        v.setInt(R.id.icon, "setColorFilter", lk.color)
        v.setTextColor(R.id.label, if (isAlarm) 0xFFFFFFFF.toInt() else 0xFFEEF3FF.toInt())
        v.setTextViewText(R.id.sub, sub)
        v.setTextColor(R.id.sub, if (isAlarm) 0xFFFFE4E6.toInt() else 0xFF9FB1D9.toInt())

        // Sirene stumm (nur bei Alarm mit laufender Sirene) / Sofort scharf (während der Ausgangsverzögerung)
        val mute = s?.sirenActive == true
        v.setViewVisibility(R.id.btn_mute, if (mute) View.VISIBLE else View.GONE)
        if (mute && s != null) v.setOnClickPendingIntent(R.id.btn_mute, action(ctx, id, 8, "silence", s.pinSilence, s.numeric, ctx.getString(R.string.silence)))
        val skip = s?.state == "arming"
        v.setViewVisibility(R.id.btn_skip, if (skip) View.VISIBLE else View.GONE)
        if (skip && s != null) v.setOnClickPendingIntent(R.id.btn_skip, action(ctx, id, 9, "skip", false, s.numeric, ""))

        // Teilbereiche als Punkte oben rechts – Antippen klappt die Liste mit den Knöpfen auf
        val zones = s?.zones.orEmpty()
        val dots = intArrayOf(R.id.zd0, R.id.zd1, R.id.zd2, R.id.zd3, R.id.zd4)
        v.setViewVisibility(R.id.zdots, if (zones.isNotEmpty()) View.VISIBLE else View.GONE)
        dots.forEachIndexed { i, d ->
            val z = zones.getOrNull(i)
            v.setViewVisibility(d, if (z != null) View.VISIBLE else View.GONE)
            if (z != null) v.setImageViewResource(d, dot(zoneTone(z.state)))
        }
        if (zones.isNotEmpty()) v.setOnClickPendingIntent(R.id.zdots, uiIntent(ctx, id, 10, "zones"))
        v.setInt(R.id.zdots, "setBackgroundResource", if (u.zonesOpen) R.drawable.wbtn_small else R.drawable.wpill)

        // Fortschrittsbalken des Countdowns
        setBars(v, s)

        val open = u.zonesOpen && zones.isNotEmpty() && s != null
        v.setViewVisibility(R.id.zpop, if (open) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.modes, if (open) View.GONE else View.VISIBLE)
        if (open && s != null) {
            val rows = listOf(
                intArrayOf(R.id.zr0, R.id.zr0_dot, R.id.zr0_name, R.id.zr0_state, R.id.zr0_btn),
                intArrayOf(R.id.zr1, R.id.zr1_dot, R.id.zr1_name, R.id.zr1_state, R.id.zr1_btn),
                intArrayOf(R.id.zr2, R.id.zr2_dot, R.id.zr2_name, R.id.zr2_state, R.id.zr2_btn),
                intArrayOf(R.id.zr3, R.id.zr3_dot, R.id.zr3_name, R.id.zr3_state, R.id.zr3_btn),
            )
            rows.forEachIndexed { i, r ->
                val z = zones.getOrNull(i)
                v.setViewVisibility(r[0], if (z != null) View.VISIBLE else View.GONE)
                if (z == null) return@forEachIndexed
                v.setImageViewResource(r[1], dot(zoneTone(z.state)))
                v.setTextViewText(r[2], z.name)
                v.setTextViewText(r[3], ctx.getString(zoneLabel(z.state)))
                val eid = z.entityId
                val arm = z.state == "disarmed"
                v.setTextViewText(r[4], ctx.getString(if (arm) R.string.w_arm else R.string.w_disarm))
                v.setInt(r[4], "setBackgroundResource", if (arm) R.drawable.wbtn_small else R.drawable.wbtn_danger)
                v.setViewVisibility(r[4], if (eid != null && z.state != "unavailable") View.VISIBLE else View.GONE)
                if (eid != null) {
                    v.setOnClickPendingIntent(
                        r[4],
                        action(ctx, id, 11 + i, if (arm) "zone_arm" else "zone", if (arm) z.pinArm else z.pinDisarm, z.numeric, z.name, eid),
                    )
                }
            }
        }

        // Banner: Alarm oder Eingangsverzögerung in einem Teilbereich – mit „Entschärfen“
        val z = if (open) null else zones.firstOrNull { it.state == "triggered" } ?: zones.firstOrNull { it.state == "pending" }
        v.setViewVisibility(R.id.zbanner, if (z != null) View.VISIBLE else View.GONE)
        if (z != null) {
            val pend = z.state == "pending"
            v.setInt(R.id.zbanner, "setBackgroundResource", if (pend) R.drawable.wbanner_pend else R.drawable.wbanner)
            v.setImageViewResource(R.id.zb_icon, if (pend) R.drawable.ic_w_warning else R.drawable.ic_w_alarm)
            v.setInt(R.id.zb_icon, "setColorFilter", if (pend) 0xFFFBBF24.toInt() else 0xFFFFFFFF.toInt())
            v.setTextViewText(R.id.zb_title, ctx.getString(if (pend) R.string.w_zone_pending else R.string.w_zone_alarm, z.name))
            v.setTextViewText(R.id.zb_sub, z.cause ?: "")
            val eid = z.entityId
            if (eid != null) v.setOnClickPendingIntent(R.id.zb_btn, action(ctx, id, 15, "zone", z.pinDisarm, z.numeric, z.name, eid))
        }
    }

    private fun renderSquare(ctx: Context, v: RemoteViews, id: Int, s: Snapshot?, cfg: WidgetConfig, u: Ui, lk: Look, title: String, sub: String, ring: Boolean, size: Size) {
        val isAlarm = s?.state == "triggered"
        val small = size == Size.SM
        // Kopf: Zustand groß in der Farbe des Zustands, darunter Titel bzw. Countdown
        v.setTextColor(R.id.label, if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
        v.setTextViewText(R.id.sub, if (ring || s == null) sub else title)
        v.setTextColor(R.id.sub, if (isAlarm) 0xFFFFE4E6.toInt() else 0xFF9FB1D9.toInt())
        v.setImageViewResource(R.id.dot, dot(if (isAlarm) "alarm" else lk.tone))
        // Sirene läuft (auch Teilbereich): Taste „Sirene stumm“ statt Punkt – der Alarm bleibt bestehen
        val mute = s?.sirenActive == true
        v.setViewVisibility(R.id.btn_mute, if (mute) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.dot, if (mute) View.GONE else View.VISIBLE)
        if (mute && s != null) v.setOnClickPendingIntent(R.id.btn_mute, action(ctx, id, 7, "silence", s.pinSilence, s.numeric, ctx.getString(R.string.silence)))

        val count = listOf(cfg.status && s != null, cfg.persons && s?.persons?.isNotEmpty() == true, cfg.panic && s != null).count { it }
        // Status
        val showStatus = cfg.status && s != null
        v.setViewVisibility(R.id.pan_status, if (showStatus) View.VISIBLE else View.GONE)
        if (showStatus) {
            v.setInt(R.id.big, "setBackgroundResource", big(if (isAlarm) "alarm" else lk.tone))
            v.setImageViewResource(R.id.big_icon, lk.icon)
            v.setInt(R.id.big_icon, "setColorFilter", if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
            v.setTextViewText(R.id.st_label, ctx.getString(lk.label))
            v.setTextColor(R.id.st_label, if (isAlarm) 0xFFFFFFFF.toInt() else lk.color)
            v.setTextViewText(R.id.st_sub, if (s?.state == "triggered") s.cause ?: ctx.getString(lk.sub) else if (ring) sub else ctx.getString(lk.sub))
            v.setViewVisibility(R.id.st_sub, if (count >= 2 && small || count >= 3) View.GONE else View.VISIBLE)
            v.setViewVisibility(R.id.st_label, if (count >= 3 && small) View.GONE else View.VISIBLE)
            v.setOnClickPendingIntent(R.id.pan_status, refreshIntent(ctx, id))
        }
        // Personen (mit Profilbild)
        val persons = s?.persons.orEmpty()
        val showPersons = cfg.persons && persons.isNotEmpty()
        v.setViewVisibility(R.id.pan_persons, if (showPersons) View.VISIBLE else View.GONE)
        if (showPersons) {
            val max = if (small) (if (count >= 2) 2 else 3) else 6
            val slots = listOf(
                intArrayOf(R.id.p0, R.id.p0_ring, R.id.p0_img, R.id.p0_initial, R.id.p0_name),
                intArrayOf(R.id.p1, R.id.p1_ring, R.id.p1_img, R.id.p1_initial, R.id.p1_name),
                intArrayOf(R.id.p2, R.id.p2_ring, R.id.p2_img, R.id.p2_initial, R.id.p2_name),
                intArrayOf(R.id.p3, R.id.p3_ring, R.id.p3_img, R.id.p3_initial, R.id.p3_name),
                intArrayOf(R.id.p4, R.id.p4_ring, R.id.p4_img, R.id.p4_initial, R.id.p4_name),
                intArrayOf(R.id.p5, R.id.p5_ring, R.id.p5_img, R.id.p5_initial, R.id.p5_name),
            )
            v.setViewVisibility(R.id.prow2, if (persons.size > 3 && max > 3) View.VISIBLE else View.GONE)
            slots.forEachIndexed { i, ids ->
                val p = persons.getOrNull(i)?.takeIf { i < max }
                if (p == null) {
                    v.setViewVisibility(ids[0], View.GONE)
                    return@forEachIndexed
                }
                v.setViewVisibility(ids[0], View.VISIBLE)
                v.setInt(ids[1], "setBackgroundResource", if (p.home) R.drawable.wav_home else R.drawable.wav)
                v.setTextViewText(ids[4], p.name)
                // Bei mehreren Bereichen nebeneinander keine Namen (wie in der Karte)
                v.setViewVisibility(ids[4], if (count >= 3 || small) View.GONE else View.VISIBLE)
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
            v.setViewVisibility(R.id.p_count, if (small && count >= 2) View.GONE else View.VISIBLE)
            v.setOnClickPendingIntent(R.id.pan_persons, refreshIntent(ctx, id))
        }
        // Panik-Taste: einmal tippen = scharf machen („Nochmal tippen“), zweites Tippen in 4 s löst aus
        val showPanic = cfg.panic && s != null
        v.setViewVisibility(R.id.pan_panic, if (showPanic) View.VISIBLE else View.GONE)
        if (showPanic) {
            v.setViewVisibility(R.id.sos, if (isAlarm) View.GONE else View.VISIBLE)
            v.setViewVisibility(R.id.sq_alarm, if (isAlarm) View.VISIBLE else View.GONE)
            val armed = u.panicUntil > System.currentTimeMillis()
            v.setInt(R.id.sos, "setBackgroundResource", if (armed) R.drawable.wsos_armed else R.drawable.wsos)
            v.setTextViewText(R.id.sos_hint, ctx.getString(if (armed) R.string.w_tap_again else R.string.w_tap_twice))
            v.setViewVisibility(R.id.sos_hint, if (count >= 3 && !armed) View.GONE else View.VISIBLE)
            if (isAlarm) v.setTextViewText(R.id.sq_alarm_text, s?.cause ?: ctx.getString(R.string.st_alarm_sub))
            else v.setOnClickPendingIntent(R.id.sos, uiIntent(ctx, id, 42, "panic"))
        }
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

    /** Größe geändert (z. B. Quadrat 1×1 ↔ 2×2 ↔ 3×3) – vor Android 12 selbst die passende Ansicht wählen. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle) {
        SafeHomeWidgets.update(context, this::class.java, appWidgetId)
    }

    override fun onEnabled(context: Context) {
        de.digital7even.safehome.service.ConnectionService.sync(context)
    }

    override fun onDisabled(context: Context) {
        de.digital7even.safehome.service.ConnectionService.sync(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        SafeHomeWidgets.deleteConfig(context, appWidgetIds)
    }
}

/** Wie die Dashboard-Karte „Kompakt“: Status, Countdown, Sirene stumm, Sofort scharf, Teilbereiche, Moduswahl. */
class CompactWidget : BaseWidget()

/** Wie die Dashboard-Karte „Quadrat“: Status, Personen, Panik-Taste (wählbar) und Moduswahl. */
class SquareWidget : BaseWidget()

/** Einzeilige Leiste von 1×1 bis 1×5 – zeigt je nach Breite mehr. */
class BarWidget : BaseWidget()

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
                        val ok = SafeHomeWidgets.call(context, cmd, intent.getStringExtra(SafeHomeWidgets.EXTRA_TARGET), null)
                        SafeHomeWidgets.toast(context, if (ok) R.string.w_sent else R.string.w_failed)
                        delay(1_500)
                        SafeHomeWidgets.refresh(context)
                    }
                    SafeHomeWidgets.ACTION_UI -> {
                        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                        val op = intent.getStringExtra(SafeHomeWidgets.EXTRA_OP) ?: return@launch
                        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) SafeHomeWidgets.onUi(context, id, op, intent)
                    }
                    else -> SafeHomeWidgets.refresh(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
