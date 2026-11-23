package de.digital7even.safehome.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.digital7even.safehome.R
import de.digital7even.safehome.data.Alarm
import de.digital7even.safehome.data.HaSocket
import de.digital7even.safehome.data.Zone
import de.digital7even.safehome.graph
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Eine Aktion, die evtl. einen PIN braucht. */
private data class PinRequest(val title: String, val numeric: Boolean, val action: suspend (String?) -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val state by g.repo.state.collectAsState()
    val status by g.socket.status.collectAsState()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var pin by remember { mutableStateOf<PinRequest?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val alarm = state.selected

    /** Befehl ausführen; Fehler von Home Assistant (z. B. falscher PIN) anzeigen. */
    fun exec(block: suspend () -> Unit, onError: ((String) -> Unit)? = null) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                val msg = e.message ?: ctx.getString(R.string.err_generic)
                if (onError != null) onError(msg) else snack.showSnackbar(msg)
            }
        }
    }

    /** Mit PIN, falls nötig – sonst direkt. */
    fun withPin(needed: Boolean, numeric: Boolean, title: String, action: suspend (String?) -> Unit) {
        if (needed) {
            pinError = null
            pin = PinRequest(title, numeric, action)
        } else {
            exec({ action(null) })
        }
    }

    /** Modus wechseln – mit PIN, falls die Alarmanlage einen verlangt. */
    fun requestMode(a: Alarm, mode: String) {
        val needed = if (mode == "disarm") a.codeRequired else a.codeRequired && a.codeArmRequired
        withPin(needed, a.codeNumeric, ctx.getString(R.string.pin_for, ctx.getString(modeLabel(mode)))) { code ->
            g.repo.setMode(a.entityId, mode, code)
        }
    }

    var panicAsk by remember { mutableStateOf(false) }

    // Vom Widget angeforderter Modus (z. B. „Zuhause“ mit PIN)
    val widgetMode by de.digital7even.safehome.widget.WidgetLaunch.mode.collectAsState()
    LaunchedEffect(widgetMode, alarm?.entityId) {
        val m = widgetMode
        if (m != null && alarm != null) {
            de.digital7even.safehome.widget.WidgetLaunch.mode.value = null
            when {
                m == "panic" -> panicAsk = true
                m == "silence" -> withPin(alarm.silenceCodeRequired && alarm.codeRequired, alarm.codeNumeric, ctx.getString(R.string.silence)) { code ->
                    g.repo.silence(alarm.entityId, code)
                }
                m.startsWith("zone:") -> {
                    val eid = m.removePrefix("zone:")
                    val z = alarm.zones.firstOrNull { it.entityId == eid }
                    if (z != null) withPin(z.codeRequired, z.codeNumeric, ctx.getString(R.string.pin_for, z.name)) { code -> g.repo.setMode(eid, "disarm", code) }
                }
                else -> requestMode(alarm, m)
            }
        }
    }

    ShBackground(alarm = alarm?.isAlarm == true) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Kopfzeile
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Image(painterResource(R.drawable.logo_white), null, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(alarm?.name ?: "Safe Home", color = SH.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val (dot, label) = when (status) {
                        HaSocket.Status.CONNECTED -> SH.home to stringResource(R.string.conn_ok)
                        HaSocket.Status.CONNECTING -> SH.pending to stringResource(R.string.conn_connecting)
                        else -> SH.alarm to stringResource(R.string.conn_offline)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                        Spacer(Modifier.width(6.dp))
                        Text(label, color = SH.muted, fontSize = 12.sp)
                    }
                }
                if (status != HaSocket.Status.CONNECTED) {
                    IconButton(onClick = { g.socket.reconnectNow() }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.retry), tint = SH.muted) }
                }
                IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, stringResource(R.string.settings), tint = SH.text) }
            }

            // Warnton läuft: große Taste zum Abschalten (Alarm selbst bleibt bestehen)
            val soundOn by de.digital7even.safehome.service.AlarmSound.playing.collectAsState()
            if (soundOn) {
                Button(
                    onClick = {
                        de.digital7even.safehome.service.AlarmNotifier.acknowledge()
                        de.digital7even.safehome.service.AlarmSound.stop(ctx)
                    },
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SH.alarm),
                ) {
                    Text(stringResource(R.string.loud_stop), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                }
            }

            when {
                alarm == null && !state.loaded -> Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SH.accent)
                }
                alarm == null -> ShCard {
                    Text(stringResource(R.string.no_alarm_title), color = SH.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.no_alarm_text), color = SH.muted, fontSize = 14.sp)
                }
                else -> AlarmContent(
                    alarm = alarm,
                    now = now,
                    onMode = { mode -> requestMode(alarm, mode) },
                    onZone = { z ->
                        val target = if (z.state == "disarmed") "away" else "disarm"
                        val needed = if (target == "disarm") z.codeRequired else z.codeArmRequired
                        val eid = z.entityId ?: return@AlarmContent
                        withPin(needed, z.codeNumeric, ctx.getString(R.string.pin_for, z.name)) { code -> g.repo.setMode(eid, target, code) }
                    },
                    onSilence = {
                        withPin(alarm.silenceCodeRequired && alarm.codeRequired, alarm.codeNumeric, ctx.getString(R.string.silence)) { code ->
                            g.repo.silence(alarm.entityId, code)
                        }
                    },
                    onSkip = { exec({ g.repo.skipExitDelay(alarm.entityId) }) },
                    onToggle = { t -> exec({ g.repo.toggle(t) }) },
                    onPanic = { exec({ g.repo.panic(alarm.entityId) }) },
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }

    // Panik-Taste aus dem Widget: hier 2 Sekunden halten (wie auf der Karte)
    if (panicAsk && alarm != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { panicAsk = false },
            title = { Text(stringResource(R.string.panic_title)) },
            text = {
                PanicButton {
                    panicAsk = false
                    exec({ g.repo.panic(alarm.entityId) })
                }
            },
            confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton(onClick = { panicAsk = false }) { Text(stringResource(android.R.string.cancel)) } },
            containerColor = SH.bg2,
        )
    }

    pin?.let { req ->
        PinDialog(
            title = req.title,
            numeric = req.numeric,
            error = pinError,
            lockedUntil = alarm?.codeLockedUntil?.takeIf { it > now },
            onDismiss = { pin = null },
            onSubmit = { code ->
                exec(
                    {
                        req.action(code)
                        pin = null
                    },
                    onError = { pinError = it },
                )
            },
        )
    }
}

fun modeLabel(mode: String) = when (mode) {
    "away" -> R.string.mode_away
    "night" -> R.string.mode_night
    else -> R.string.mode_home
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmContent(
    alarm: Alarm,
    now: Long,
    onMode: (String) -> Unit,
    onZone: (Zone) -> Unit,
    onSilence: () -> Unit,
    onSkip: () -> Unit,
    onToggle: (de.digital7even.safehome.data.Toggle) -> Unit,
    onPanic: () -> Unit,
) {
    val tone = toneOf(alarm.state)
    val ctx = LocalContext.current

    // ---------------------------------------------------------------- Status
    ShCard(tint = if (alarm.isAlarm) Color.White else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusRing(tone.color, tone.icon, alarm.state == "triggered" || alarm.state == "pending")
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(tone.label), color = if (alarm.isAlarm) Color.White else tone.color, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                val sub = when {
                    alarm.state == "triggered" -> alarm.cause ?: stringResource(tone.sub)
                    alarm.state == "pending" -> alarm.cause ?: stringResource(tone.sub)
                    alarm.state == "arming" && alarm.armingTarget != null -> stringResource(R.string.arming_to, stringResource(modeLabel(alarm.armingTarget)))
                    else -> stringResource(tone.sub)
                }
                Text(sub, color = SH.text.copy(alpha = 0.85f), fontSize = 15.sp)
                if (alarm.silentAlarm) Text(stringResource(R.string.silent_alarm), color = SH.muted, fontSize = 13.sp)
                if (!alarm.changedBy.isNullOrEmpty() && alarm.state !in setOf("arming", "pending", "triggered")) {
                    Text(alarm.changedBy, color = SH.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Countdown während der Verzögerung
        val until = alarm.delayUntil
        if ((alarm.state == "arming" || alarm.state == "pending") && until != null && alarm.delayTotal > 0) {
            val left = ((until - now) / 1000).coerceAtLeast(0)
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { (left.toFloat() / alarm.delayTotal).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = tone.color,
                trackColor = SH.surface2,
            )
            Text(stringResource(R.string.seconds_left, left), color = SH.text, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            if (alarm.state == "arming") {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.arm_now)) }
            }
        }
        // Alarm: stumm schalten und entschärfen
        if (alarm.isAlarm || alarm.state == "pending") {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (alarm.sirenActive) {
                    Button(
                        onClick = onSilence,
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF), contentColor = Color.White),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeOff, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.silence), fontWeight = FontWeight.Bold)
                    }
                }
                if (alarm.state == "triggered" || alarm.state == "pending") {
                    Button(
                        onClick = { onMode("disarm") },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SH.bg2),
                    ) {
                        Icon(Icons.Rounded.Home, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.disarm), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- Modi
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        val active = when (alarm.state) {
            "disarmed" -> "disarm"
            "armed_away" -> "away"
            "armed_night" -> "night"
            "arming" -> if (alarm.armingTarget == "night") "night" else "away"
            else -> null
        }
        ModeButton(Icons.Rounded.Home, stringResource(R.string.mode_home), SH.home, active == "disarm", Modifier.weight(1f)) { onMode("disarm") }
        ModeButton(Icons.Rounded.Security, stringResource(R.string.mode_away), SH.away, active == "away", Modifier.weight(1f), enabled = alarm.state != "triggered") { onMode("away") }
        ModeButton(Icons.Rounded.NightsStay, stringResource(R.string.mode_night), SH.night, active == "night", Modifier.weight(1f), enabled = alarm.state != "triggered") { onMode("night") }
    }

    // ---------------------------------------------------------------- Teilbereiche
    if (alarm.zones.isNotEmpty()) {
        ShCard(title = stringResource(R.string.zones)) {
            alarm.zones.forEachIndexed { i, z ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                ZoneRow(z, now) { onZone(z) }
            }
        }
    }

    // ---------------------------------------------------------------- Automatik & Personen
    if (alarm.presence != null || alarm.nightTime != null || alarm.persons.isNotEmpty()) {
        ShCard(title = stringResource(R.string.automation)) {
            alarm.presence?.let { t ->
                ToggleRow(Icons.Rounded.LocationOn, stringResource(R.string.presence), stringResource(if (t.on) R.string.auto_on else R.string.auto_off), t.on, t.available) { onToggle(t) }
            }
            alarm.nightTime?.let { t ->
                Spacer(Modifier.height(10.dp))
                val sub = when {
                    alarm.weekActive -> stringResource(R.string.night_paused)
                    t.on -> stringResource(R.string.schedule_on)
                    else -> stringResource(R.string.schedule_off)
                }
                ToggleRow(Icons.Rounded.NightsStay, stringResource(R.string.night_time), sub, t.on, t.available && !alarm.weekActive) { onToggle(t) }
            }
            if (alarm.persons.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    alarm.persons.forEach { p ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(p, 48.dp)
                            Text(p.name, color = SH.text, fontSize = 12.sp)
                            Text(if (p.home) stringResource(R.string.at_home) else if (p.where == "not_home") stringResource(R.string.away_short) else p.where, color = SH.muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- Sensoren
    if (alarm.openSensors.isNotEmpty() || alarm.batteryLow.isNotEmpty() || alarm.household.isNotEmpty() || alarm.bypassed.isNotEmpty()) {
        ShCard(title = stringResource(R.string.sensors)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                alarm.openSensors.forEach { Chip(Icons.Rounded.Warning, it, stringResource(R.string.open), SH.pending) }
                alarm.bypassed.forEach { Chip(Icons.Rounded.Warning, it, stringResource(R.string.bypassed), SH.muted) }
                alarm.household.forEach { Chip(Icons.Rounded.Opacity, it, null, Color(0xFF38BDF8)) }
                alarm.batteryLow.forEach { (n, lvl) -> Chip(Icons.Rounded.BatteryAlert, n, lvl?.let { "$it %" }, SH.pending) }
            }
        }
    }

    // ---------------------------------------------------------------- Protokoll
    if (alarm.events.isNotEmpty()) {
        ShCard(title = stringResource(R.string.log)) {
            val today = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(now))
            val fmtTime = SimpleDateFormat("HH:mm", Locale.getDefault())
            val fmtDay = SimpleDateFormat("dd.MM. HH:mm", Locale.getDefault())
            alarm.events.take(10).forEachIndexed { i, e ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(SH.line))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                    val c = when (e.type) {
                        "armed" -> SH.away
                        "disarmed" -> SH.home
                        "triggered" -> SH.alarm
                        "pending", "warning", "bypass", "household" -> SH.pending
                        "arming" -> SH.accent
                        else -> SH.muted
                    }
                    Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(10.dp))
                    Text(e.message, color = SH.text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    val d = Date(e.time)
                    Text(
                        if (SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(d) == today) fmtTime.format(d) else fmtDay.format(d),
                        color = SH.muted,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- Panik
    PanicButton(onPanic)
    if (alarm.codeLockedUntil != null && alarm.codeLockedUntil > now) {
        Text(
            stringResource(R.string.pin_locked, SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(alarm.codeLockedUntil))),
            color = SH.pending,
            fontSize = 13.sp,
        )
    }
    if (ctx.graph.prefs.trackerEnabled) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, null, tint = SH.muted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.footer_tracker, ctx.graph.prefs.deviceName), color = SH.muted, fontSize = 12.sp)
        }
    }
}

/** Profilbild der Person (aus Home Assistant) – farbiger Rand, wenn zuhause; grau, wenn unterwegs. */
@Composable
fun Avatar(p: de.digital7even.safehome.data.Person, size: androidx.compose.ui.unit.Dp) {
    val ctx = LocalContext.current
    val bmp by androidx.compose.runtime.produceState(ImageCache.cached(p.picture), p.picture) {
        value = ImageCache.load(ctx, p.picture)
    }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (p.home) SH.home.copy(alpha = 0.18f) else SH.surface2)
            .border(2.dp, if (p.home) SH.home else SH.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) {
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = p.name,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                colorFilter = if (p.home) null else androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                    androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) },
                ),
                alpha = if (p.home) 1f else 0.65f,
                modifier = Modifier.fillMaxSize().padding(2.dp).clip(CircleShape),
            )
        } else {
            Text(p.name.take(1).uppercase(), color = SH.text, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun StatusRing(color: Color, icon: ImageVector, pulse: Boolean) {
    val t = rememberInfiniteTransition(label = "pulse")
    val a by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(color = color.copy(alpha = if (pulse) a else 1f), style = Stroke(width = 7.dp.toPx()))
                },
        )
        Icon(icon, null, tint = color.copy(alpha = if (pulse) a else 1f), modifier = Modifier.size(42.dp))
    }
}

@Composable
private fun ModeButton(icon: ImageVector, label: String, color: Color, active: Boolean, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (active) Brush.linearGradient(listOf(color, color.copy(alpha = 0.7f))) else Brush.linearGradient(listOf(SH.surface, SH.surface)))
            .border(1.dp, if (active) color else SH.line, shape)
            .clickable(enabled = enabled && !active, onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (active) Color(0xFF071538) else if (enabled) SH.text else SH.muted, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, color = if (active) Color(0xFF071538) else if (enabled) SH.text else SH.muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun ZoneRow(z: Zone, now: Long, onClick: () -> Unit) {
    val tone = toneOf(z.state)
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tone.color.copy(alpha = 0.08f))
            .border(1.dp, tone.color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(Icons.Rounded.Lock, null, tint = tone.color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(z.name, color = SH.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            val stateLabel = LocalLabel(z.state)
            val sub = buildString {
                append(stateLabel)
                if (z.delayUntil != null && z.delayUntil > now) append(" · ${(z.delayUntil - now) / 1000} s")
                if (z.state == "triggered" && z.cause != null) append(" · ${z.cause}")
                if (z.schedule != null) append(" · ${z.schedule}")
            }
            Text(sub, color = SH.muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val armed = z.state != "disarmed"
        Button(
            onClick = onClick,
            enabled = z.entityId != null,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (armed) SH.surface2 else SH.away, contentColor = if (armed) SH.text else Color(0xFF071538)),
        ) {
            Icon(if (armed) Icons.Rounded.Home else Icons.Rounded.Security, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (armed) R.string.zone_disarm else R.string.zone_arm), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LocalLabel(state: String): String = stringResource(
    when (state) {
        "disarmed" -> R.string.zone_disarmed
        "armed_away" -> R.string.zone_armed
        "arming" -> R.string.st_arming
        "pending" -> R.string.st_pending
        "triggered" -> R.string.st_alarm
        else -> R.string.st_unavailable
    },
)

@Composable
private fun ToggleRow(icon: ImageVector, title: String, sub: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, null, tint = if (on) SH.accent else SH.muted, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = SH.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(sub, color = SH.muted, fontSize = 12.sp)
        }
        Switch(checked = on, onCheckedChange = { onClick() }, enabled = enabled)
    }
}

@Composable
private fun Chip(icon: ImageVector, label: String, extra: String?, color: Color) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = SH.text, fontSize = 13.sp)
        if (extra != null) {
            Spacer(Modifier.width(6.dp))
            Text(extra, color = color, fontSize = 11.sp)
        }
    }
}

/** Panik-Taste: 2 Sekunden gedrückt halten (ein Balken füllt sich). */
@Composable
private fun PanicButton(onPanic: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(SH.alarm.copy(alpha = 0.1f))
            .border(1.dp, SH.alarm.copy(alpha = 0.55f), shape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        progress.snapTo(0f)
                        progress.animateTo(1f, tween(2000, easing = LinearEasing))
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onPanic()
                        progress.snapTo(0f)
                    }
                    tryAwaitRelease()
                    if (job.isActive) {
                        job.cancel()
                        scope.launch { progress.animateTo(0f, tween(250)) }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.value)
                .align(Alignment.CenterStart)
                .background(SH.alarm.copy(alpha = 0.45f)),
        )
        Text(stringResource(R.string.panic_hold), color = Color(0xFFFFB4BF), fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}
