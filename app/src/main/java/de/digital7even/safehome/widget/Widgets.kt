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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Modus, den ein Widget-Knopf in der App anfordert (weil ein PIN nötig ist). */
object WidgetLaunch {
    const val EXTRA_MODE = "widget_mode"
    val mode = MutableStateFlow<String?>(null)
}

/** Was die Widgets anzeigen – klein genug, um es dauerhaft zu speichern. */
data class WPerson(val name: String, val home: Boolean, val picture: String?)

data class Snapshot(
    val entityId: String,
    val name: String,
    val state: String,
    val isAlarm: Boolean,
    val armingTarget: String?,
    val delayUntil: Long?,
    val pinDisarm: Boolean,
    val pinArm: Boolean,
    val persons: List<WPerson>,
    val open: List<String>,
    val armedZones: List<String>,
    val updated: Long,
) {
    fun toJson(): String = JSONObject()
        .put("e", entityId).put("n", name).put("s", state).put("a", isAlarm)
        .put("t", armingTarget ?: "").put("d", delayUntil ?: 0L)
        .put("pd", pinDisarm).put("pa", pinArm)
        .put("p", JSONArray(persons.map { JSONObject().put("n", it.name).put("h", it.home).put("i", it.picture ?: "") }))
        .put("o", JSONArray(open)).put("z", JSONArray(armedZones)).put("u", updated)
        .toString()

    /** Gleicher Inhalt (ohne Zeitstempel)? */
    fun sameAs(o: Snapshot?) = o != null && copy(updated = 0) == o.copy(updated = 0)

    companion object {
        fun from(a: Alarm) = Snapshot(
            entityId = a.entityId,
            name = a.name,
            state = a.state,
            isAlarm = a.isAlarm,
            armingTarget = a.armingTarget,
            delayUntil = a.delayUntil,
            pinDisarm = a.codeRequired,
            pinArm = a.codeRequired && a.codeArmRequired,
            persons = a.persons.map { WPerson(it.name, it.home, it.picture) },
            open = a.openSensors,
            armedZones = a.zones.filter { it.state != "disarmed" && it.state != "unavailable" }.map { it.name },
            updated = System.currentTimeMillis(),
        )

        fun parse(s: String?): Snapshot? = try {
            if (s.isNullOrEmpty()) null else JSONObject(s).let { j ->
                fun list(k: String) = j.optJSONArray(k)?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList()
                Snapshot(
                    entityId = j.getString("e"),
                    name = j.optString("n", "Safe Home"),
                    state = j.optString("s", "unavailable"),
                    isAlarm = j.optBoolean("a"),
                    armingTarget = j.optString("t").takeIf { it.isNotEmpty() },
                    delayUntil = j.optLong("d").takeIf { it > 0 },
                    pinDisarm = j.optBoolean("pd"),
                    pinArm = j.optBoolean("pa"),
                    persons = j.optJSONArray("p")?.let { arr ->
                        (0 until arr.length()).map { i ->
                            val p = arr.getJSONObject(i)
                            WPerson(p.optString("n"), p.optBoolean("h"), p.optString("i").takeIf { it.isNotEmpty() })
                        }
                    } ?: emptyList(),
                    open = list("o"),
                    armedZones = list("z"),
                    updated = j.optLong("u"),
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Startbildschirm-Widgets im Safe-Home-Design.
 * Daten kommen aus der Live-Verbindung der App (wenn sie läuft) oder werden per REST nachgeladen
 * (beim Hinzufügen, alle 30 Minuten, nach einem Knopfdruck und wenn ein Countdown abläuft).
 */
object SafeHomeWidgets {
    private const val PREFS = "widgets"
    private const val KEY = "snapshot"
    const val ACTION_MODE = "de.digital7even.safehome.widget.MODE"
    const val ACTION_REFRESH = "de.digital7even.safehome.widget.REFRESH"
    const val EXTRA_MODE = "mode"

    private val providers = listOf(StatusWidget::class.java, ControlWidget::class.java, OverviewWidget::class.java)

    fun load(ctx: Context): Snapshot? = Snapshot.parse(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    private fun save(ctx: Context, s: Snapshot?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (s == null) remove(KEY) else putString(KEY, s.toJson())
        }.apply()
    }

    private fun hasWidgets(ctx: Context): Boolean {
        val m = AppWidgetManager.getInstance(ctx)
        return providers.any { m.getAppWidgetIds(ComponentName(ctx, it)).isNotEmpty() }
    }

    /** Neuer Zustand aus der Live-Verbindung oder aus REST. */
    fun onAlarm(ctx: Context, alarm: Alarm) {
        val snap = Snapshot.from(alarm)
        val before = load(ctx)
        if (snap.sameAs(before) && System.currentTimeMillis() - (before?.updated ?: 0) < 60_000) return
        save(ctx, snap)
        if (!hasWidgets(ctx)) return
        updateAll(ctx)
        scheduleDelayEnd(ctx, snap)
        // Profilbilder für die Widgets vorbereiten (einmalig je Bild)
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
            val ids = m.getAppWidgetIds(ComponentName(ctx, p))
            if (ids.isEmpty()) continue
            val views = render(ctx, p, snap, loggedIn)
            try {
                m.updateAppWidget(ids, views)
            } catch (e: Exception) {
                Log.w("SafeHome", "widget update", e)
            }
        }
    }

    /** Aktuellen Zustand holen: aus der laufenden Verbindung, sonst per REST. */
    suspend fun refresh(ctx: Context) {
        val g = ctx.graph
        if (!g.prefs.isLoggedIn) {
            updateAll(ctx)
            return
        }
        if (g.socket.status.value == HaSocket.Status.CONNECTED) {
            g.repo.state.value.selected?.let { onAlarm(ctx, it); updateAll(ctx); return }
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
            if (alarm != null) onAlarm(ctx, alarm) else updateAll(ctx)
        } catch (e: Exception) {
            Log.w("SafeHome", "widget refresh", e)
            updateAll(ctx)
        }
    }

    /** Knopf im Widget: Modus direkt per REST setzen (ohne PIN). */
    suspend fun setMode(ctx: Context, mode: String): Boolean {
        val g = ctx.graph
        val snap = load(ctx) ?: return false
        val service = when (mode) {
            "away" -> "alarm_arm_away"
            "night" -> "alarm_arm_night"
            else -> "alarm_disarm"
        }
        return try {
            withContext(Dispatchers.IO) {
                val base = g.prefs.baseUrl ?: return@withContext false
                val token = g.auth.accessToken() ?: return@withContext false
                val body = JSONObject().put("entity_id", snap.entityId).toString().toRequestBody(Http.JSON)
                val req = Request.Builder().url("$base/api/services/alarm_control_panel/$service")
                    .header("Authorization", "Bearer $token").post(body).build()
                Http.client.newCall(req).execute().use { it.isSuccessful }
            }
        } catch (e: Exception) {
            Log.w("SafeHome", "widget mode", e)
            false
        }
    }

    /** Nach Ablauf eines Countdowns den neuen Zustand holen (falls keine Live-Verbindung läuft). */
    private fun scheduleDelayEnd(ctx: Context, s: Snapshot) {
        val until = s.delayUntil ?: return
        if (s.state != "arming" && s.state != "pending") return
        if (until < System.currentTimeMillis()) return
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.set(AlarmManager.RTC, until + 3_000, refreshIntent(ctx))
    }

    fun refreshIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 900, Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp(ctx: Context, code: Int, mode: String? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (mode != null) i.putExtra(WidgetLaunch.EXTRA_MODE, mode)
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun modeIntent(ctx: Context, mode: String, s: Snapshot?): PendingIntent {
        val pin = s == null || if (mode == "disarm") s.pinDisarm else s.pinArm
        val code = 910 + listOf("disarm", "away", "night").indexOf(mode)
        // Mit PIN: App öffnen und dort nach dem PIN fragen
        if (pin) return openApp(ctx, code, mode)
        val i = Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_MODE).putExtra(EXTRA_MODE, mode)
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    // ------------------------------------------------------------------ Darstellung

    private data class Look(val color: Int, val ring: Int, val icon: Int, val label: Int, val sub: Int)

    private fun look(state: String) = when (state) {
        "disarmed" -> Look(0xFF34D399.toInt(), R.drawable.widget_ring_home, R.drawable.ic_w_home, R.string.st_home, R.string.st_home_sub)
        "armed_away" -> Look(0xFFFFBA5E.toInt(), R.drawable.widget_ring_away, R.drawable.ic_w_shield, R.string.st_away, R.string.st_away_sub)
        "armed_night" -> Look(0xFFA78BFA.toInt(), R.drawable.widget_ring_night, R.drawable.ic_w_moon, R.string.st_night, R.string.st_night_sub)
        "arming" -> Look(0xFF3B7BFF.toInt(), R.drawable.widget_ring_arming, R.drawable.ic_w_timer, R.string.st_arming, R.string.st_arming_sub)
        "pending" -> Look(0xFFFBBF24.toInt(), R.drawable.widget_ring_pending, R.drawable.ic_w_timer, R.string.st_pending, R.string.st_pending_sub)
        "triggered" -> Look(0xFFFFFFFF.toInt(), R.drawable.widget_ring_white, R.drawable.ic_w_alarm, R.string.st_alarm, R.string.st_alarm_sub)
        else -> Look(0xFF64748B.toInt(), R.drawable.widget_ring_off, R.drawable.ic_w_offline, R.string.st_unavailable, R.string.st_unavailable_sub)
    }

    private fun activeMode(s: Snapshot) = when (s.state) {
        "disarmed" -> "disarm"
        "armed_away" -> "away"
        "armed_night" -> "night"
        "arming" -> if (s.armingTarget == "night") "night" else "away"
        else -> null
    }

    private fun render(ctx: Context, provider: Class<*>, s: Snapshot?, loggedIn: Boolean): RemoteViews {
        val layout = when (provider) {
            ControlWidget::class.java -> R.layout.widget_control
            OverviewWidget::class.java -> R.layout.widget_overview
            else -> R.layout.widget_status
        }
        val v = RemoteViews(ctx.packageName, layout)
        val alarm = s?.isAlarm == true
        v.setInt(R.id.root, "setBackgroundResource", if (alarm) R.drawable.widget_bg_alarm else R.drawable.widget_bg)
        v.setOnClickPendingIntent(R.id.root, openApp(ctx, 901))
        if (layout != R.layout.widget_status) v.setOnClickPendingIntent(R.id.open, openApp(ctx, 902))

        // Status
        val shownState = if (s == null || !loggedIn) "unavailable" else if (alarm) "triggered" else s.state
        val lk = look(shownState)
        v.setInt(R.id.ring, "setBackgroundResource", lk.ring)
        v.setImageViewResource(R.id.icon, lk.icon)
        v.setInt(R.id.icon, "setColorFilter", lk.color)
        v.setTextViewText(R.id.label, ctx.getString(lk.label))
        v.setTextColor(R.id.label, if (alarm) 0xFFFFFFFF.toInt() else lk.color)
        val sub = when {
            !loggedIn -> ctx.getString(R.string.w_login)
            s == null -> ctx.getString(R.string.w_wait)
            else -> ctx.getString(lk.sub)
        }
        val now = System.currentTimeMillis()
        val until = s?.delayUntil?.takeIf { it > now && (s.state == "arming" || s.state == "pending") }
        if (until != null) {
            v.setTextViewText(R.id.sub, ctx.getString(R.string.w_in))
            v.setViewVisibility(R.id.timer, View.VISIBLE)
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime() + (until - now), null, true)
            v.setChronometerCountDown(R.id.timer, true)
        } else {
            v.setViewVisibility(R.id.timer, View.GONE)
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime(), null, false)
            v.setTextViewText(
                R.id.sub,
                if (layout == R.layout.widget_status && s != null && loggedIn && s.persons.isNotEmpty() && !alarm)
                    ctx.getString(R.string.w_persons_home, s.persons.count { it.home }, s.persons.size)
                else sub,
            )
        }
        v.setTextColor(R.id.sub, if (alarm) 0xFFFFE4E6.toInt() else 0xFF9FB1D9.toInt())
        if (s != null && layout != R.layout.widget_control) v.setTextViewText(R.id.name, s.name)

        // Modusknöpfe
        if (layout != R.layout.widget_status) {
            val active = s?.let { activeMode(it) }
            for ((mode, ids) in listOf(
                "disarm" to Triple(R.id.btn_home, R.id.btn_home_icon, R.drawable.widget_btn_home),
                "away" to Triple(R.id.btn_away, R.id.btn_away_icon, R.drawable.widget_btn_away),
                "night" to Triple(R.id.btn_night, R.id.btn_night_icon, R.drawable.widget_btn_night),
            )) {
                val color = when (mode) {
                    "disarm" -> 0xFF34D399.toInt()
                    "away" -> 0xFFFFBA5E.toInt()
                    else -> 0xFFA78BFA.toInt()
                }
                val on = active == mode
                v.setInt(ids.first, "setBackgroundResource", if (on) ids.third else R.drawable.widget_btn)
                v.setInt(ids.second, "setColorFilter", if (on || alarm) 0xFFFFFFFF.toInt() else color)
                if (loggedIn && s != null) v.setOnClickPendingIntent(ids.first, modeIntent(ctx, mode, s))
                else v.setOnClickPendingIntent(ids.first, openApp(ctx, 903))
            }
        }

        // Übersicht: Personen, Sensoren, Stand
        if (layout == R.layout.widget_overview) {
            v.setOnClickPendingIntent(R.id.refresh, refreshIntent(ctx))
            v.setTextViewText(R.id.updated, s?.updated?.takeIf { it > 0 }?.let {
                ctx.getString(R.string.w_updated, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)))
            } ?: "")
            val slots = listOf(
                arrayOf(R.id.p0, R.id.p0_ring, R.id.p0_img, R.id.p0_initial, R.id.p0_name),
                arrayOf(R.id.p1, R.id.p1_ring, R.id.p1_img, R.id.p1_initial, R.id.p1_name),
                arrayOf(R.id.p2, R.id.p2_ring, R.id.p2_img, R.id.p2_initial, R.id.p2_name),
                arrayOf(R.id.p3, R.id.p3_ring, R.id.p3_img, R.id.p3_initial, R.id.p3_name),
            )
            val persons = if (loggedIn) s?.persons.orEmpty() else emptyList()
            slots.forEachIndexed { i, ids ->
                val p = persons.getOrNull(i)
                if (p == null) {
                    v.setViewVisibility(ids[0], View.GONE)
                    return@forEachIndexed
                }
                v.setViewVisibility(ids[0], View.VISIBLE)
                v.setInt(ids[1], "setBackgroundResource", if (p.home) R.drawable.widget_ring_home else R.drawable.widget_ring_off)
                v.setTextViewText(ids[4], p.name)
                val bmp = p.picture?.let { pic -> avatarFile(ctx, pic).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }
                if (bmp != null) {
                    v.setImageViewBitmap(ids[2], bmp)
                    v.setViewVisibility(ids[2], View.VISIBLE)
                    v.setViewVisibility(ids[3], View.GONE)
                    v.setInt(ids[2], "setImageAlpha", if (p.home) 255 else 150)
                } else {
                    v.setViewVisibility(ids[2], View.GONE)
                    v.setViewVisibility(ids[3], View.VISIBLE)
                    v.setTextViewText(ids[3], p.name.take(1).uppercase())
                }
            }
            val open = if (loggedIn) s?.open.orEmpty() else emptyList()
            if (s == null || !loggedIn) {
                v.setViewVisibility(R.id.info, View.GONE)
            } else {
                v.setViewVisibility(R.id.info, View.VISIBLE)
                if (open.isEmpty()) {
                    v.setImageViewResource(R.id.info_icon, R.drawable.ic_w_shield)
                    v.setInt(R.id.info_icon, "setColorFilter", 0xFF34D399.toInt())
                    v.setTextViewText(R.id.info_text, ctx.getString(R.string.w_all_closed))
                } else {
                    v.setImageViewResource(R.id.info_icon, R.drawable.ic_w_warning)
                    v.setInt(R.id.info_icon, "setColorFilter", 0xFFFBBF24.toInt())
                    v.setTextViewText(
                        R.id.info_text,
                        if (open.size == 1) open.first() else ctx.getString(R.string.w_open_sensors, open.size),
                    )
                }
            }
        }
        return v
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
}

/** Gemeinsame Basis der drei Widget-Größen. */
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
}

/** Klein (2×2): Status auf einen Blick. */
class StatusWidget : BaseWidget()

/** Leiste (4×1): Status + Moduswahl. */
class ControlWidget : BaseWidget()

/** Groß (4×3): Status, Moduswahl, Personen mit Profilbild, offene Sensoren. */
class OverviewWidget : BaseWidget()

/** Knöpfe in den Widgets. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val g = context.graph
        g.scope.launch {
            try {
                when (intent.action) {
                    SafeHomeWidgets.ACTION_MODE -> {
                        val mode = intent.getStringExtra(SafeHomeWidgets.EXTRA_MODE) ?: return@launch
                        val ok = SafeHomeWidgets.setMode(context, mode)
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
