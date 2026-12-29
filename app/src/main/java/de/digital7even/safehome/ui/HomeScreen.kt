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
import androidx.compose.material3.TextButton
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
fun HomeScreen(onSettings: () -> Unit, onRelogin: (String) -> Unit = {}) {
    var serverDialog by remember { mutableStateOf(false) }
    var offlineLong by remember { mutableStateOf(false) }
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

    /** Verbindung (Punkt) und Einstellungen – klein im Kopf neben der Zustands-Plakette. */
    val headerExtra: @Composable () -> Unit = {
        val dot = when (status) {
            HaSocket.Status.CONNECTED -> SH.home
            HaSocket.Status.CONNECTING -> SH.pending
            else -> SH.alarm
        }
        Spacer(Modifier.width(4.dp))
        if (status != HaSocket.Status.CONNECTED) {
            IconButton(onClick = { g.socket.reconnectNow() }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Refresh, stringResource(R.string.retry), tint = dot)
            }
        }
        IconButton(onClick = onSettings, modifier = Modifier.size(40.dp)) {
            Box {
                Icon(Icons.Rounded.Settings, stringResource(R.string.settings), tint = SH.text)
                Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(dot))
            }
        }
    }

    // Vollbild wie die Custom-Karte: der Hintergrund der Karte füllt den ganzen Bildschirm, kein Rahmen
    CardBackground(alarm = alarm?.isAlarm == true, tone = alarm?.let { toneOf(it.state).color }) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Ohne Alarmanlage (Laden / keine gefunden): einfache Kopfzeile mit Verbindung und Einstellungen
            if (alarm == null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                val (dot, label) = when (status) {
                    HaSocket.Status.CONNECTED -> SH.home to stringResource(R.string.conn_ok)
                    HaSocket.Status.CONNECTING -> SH.pending to stringResource(R.string.conn_connecting)
                    else -> SH.alarm to stringResource(R.string.conn_offline)
                }
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(8.dp))
                Text(label, color = SH.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (status != HaSocket.Status.CONNECTED) {
                    IconButton(onClick = { g.socket.reconnectNow() }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.retry), tint = SH.muted) }
                }
                IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, stringResource(R.string.settings), tint = SH.text) }
            }

            // Länger nicht erreichbar: vielleicht hat sich die Adresse geändert
            LaunchedEffect(status) {
                offlineLong = false
                if (status == HaSocket.Status.DISCONNECTED) {
                    kotlinx.coroutines.delay(20_000)
                    offlineLong = true
                }
            }
            if (offlineLong && status == HaSocket.Status.DISCONNECTED) {
                ShCard(tint = SH.pending) {
                    Text(stringResource(R.string.server_unreachable), color = SH.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.server_unreachable_text, ctx.graph.prefs.baseUrl ?: ""), color = SH.muted, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { serverDialog = true }) { Text(stringResource(R.string.server_change)) }
                        TextButton(onClick = { ctx.graph.socket.reconnectNow() }) { Text(stringResource(R.string.retry)) }
                    }
                }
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
                    Icon(ShIcons.mute, null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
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
                else -> {
                    AlarmCard(
                        alarm = alarm,
                        now = now,
                        onMode = { mode -> requestMode(alarm, mode) },
                        onZone = { z, act ->
                            val eid = z.entityId
                            if (eid != null) {
                                when (act) {
                                    "skip" -> exec({ g.repo.skipExitDelay(eid) })
                                    "arm" -> withPin(z.codeArmRequired, z.codeNumeric, ctx.getString(R.string.pin_for, z.name)) { code -> g.repo.setMode(eid, "away", code) }
                                    else -> withPin(z.codeRequired, z.codeNumeric, ctx.getString(R.string.pin_for, z.name)) { code -> g.repo.setMode(eid, "disarm", code) }
                                }
                            }
                        },
                        onSilence = {
                            withPin(alarm.silenceCodeRequired && alarm.codeRequired, alarm.codeNumeric, ctx.getString(R.string.silence)) { code ->
                                g.repo.silence(alarm.entityId, code)
                            }
                        },
                        onSkip = { exec({ g.repo.skipExitDelay(alarm.entityId) }) },
                        onToggle = { t -> exec({ g.repo.toggle(t) }) },
                        onPanic = { exec({ g.repo.panic(alarm.entityId) }) },
                        fullscreen = true,
                        headerExtra = headerExtra,
                        onConfigureZone = if (state.user?.isAdmin ?: g.prefs.isAdmin) { z -> SettingsWebActivity.open(ctx, page = "zones", zone = z.id) } else null,
                    )
                    if (alarm.codeLockedUntil != null && alarm.codeLockedUntil > now) {
                        Text(
                            stringResource(R.string.pin_locked, SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(alarm.codeLockedUntil))),
                            color = SH.pending,
                            fontSize = 13.sp,
                        )
                    }
                    if (g.prefs.trackerEnabled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(ShIcons.pin, null, tint = SH.muted, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.footer_tracker, g.prefs.deviceName), color = SH.muted, fontSize = 12.sp)
                        }
                    }
                }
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
    if (serverDialog) {
        ServerDialog(onDismiss = { serverDialog = false }, onNeedsLogin = { base ->
            serverDialog = false
            onRelogin(base)
        })
    }
}

fun modeLabel(mode: String) = when (mode) {
    "away" -> R.string.mode_away
    "night" -> R.string.mode_night
    else -> R.string.mode_home
}
