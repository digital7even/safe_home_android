package de.digital7even.safehome.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.digital7even.safehome.R
import de.digital7even.safehome.data.Alarm
import de.digital7even.safehome.data.Person
import de.digital7even.safehome.data.Toggle
import de.digital7even.safehome.data.Zone
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * Die Hauptansicht der App – aufgebaut wie die Dashboard-Karte „Standard“ von Safe Home:
 * Kopf mit Logo und Zustands-Plakette, Ring mit Countdown, Alarm-Tasten, Moduswahl, Teilbereiche,
 * Automatik mit Personen, Sensoren, Protokoll und Panik-Taste – mit denselben Farben, Symbolen und Effekten.
 */

/** Farben innerhalb der Karte – bei Alarm wie .is-alarm (helle Schrift auf Rot). */
private class CardColors(alarm: Boolean) {
    val surface = if (alarm) SH.alarmSurface else SH.surface
    val line = if (alarm) SH.alarmLine else SH.line
    val muted = if (alarm) SH.alarmMuted else SH.muted
    val alarmText = if (alarm) SH.alarmText else SH.alarm
}

/** Farbverläufe der Modusknöpfe (wie .mode.active der Karte). */
private fun modeGradient(mode: String): List<Color> = when (mode) {
    "away" -> listOf(Color(0xFFFFBA5E), Color(0xFFD97A1E))
    "night" -> listOf(Color(0xFF8B5CF6), Color(0xFF4C1D95))
    else -> listOf(Color(0xFF10B981), Color(0xFF047857))
}

private fun modeColor(mode: String): Color = when (mode) {
    "away" -> SH.away
    "night" -> SH.night
    else -> SH.home
}

/** Farbe eines Teilbereichs (wie _zoneTone der Karte). */
private fun zoneTone(state: String): Color = when (state) {
    "disarmed" -> SH.home
    "armed_away", "armed_night", "armed_home" -> SH.away
    "arming" -> SH.arming
    "pending" -> SH.pending
    "triggered" -> SH.alarm
    else -> SH.off
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmCard(
    alarm: Alarm,
    now: Long,
    onMode: (String) -> Unit,
    onZone: (Zone, String) -> Unit,
    onSilence: () -> Unit,
    onSkip: () -> Unit,
    onToggle: (Toggle) -> Unit,
    onPanic: () -> Unit,
    fullscreen: Boolean = true,
    headerExtra: (@Composable () -> Unit)? = null,
    /** Teilbereich einstellen (nur Admins) – null = nicht antippbar. */
    onConfigureZone: ((Zone) -> Unit)? = null,
) {
    val isAlarm = alarm.state == "triggered"
    val red = alarm.isAlarm
    val tone = toneOf(alarm.state)
    val toneColor by animateColorAsState(tone.color, tween(400), label = "tone")
    val c = CardColors(red)
    val shape = RoundedCornerShape(20.dp)

    // Alarm: Rand pulsiert und leuchtet (wie shAlarmCard der Karte)
    val pulse = rememberInfiniteTransition(label = "card")
    val glowA by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "glowA")
    val bgPulse by pulse.animateFloat(0.4f, 1f, infiniteRepeatable(tween(1000), RepeatMode.Reverse), label = "bgPulse")

    val cardMod = if (fullscreen) {
        // Vollbild wie die Custom-Karte: kein Rahmen – der Hintergrund kommt von CardBackground (ganzer Bildschirm)
        Modifier
    } else if (red) {
        Modifier
            .shadow((10 + 22 * glowA).dp, shape, ambientColor = SH.alarm, spotColor = SH.alarm)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF9F1239), Color(0xFF7F1D1D), Color(0xFF450A0A)), start = Offset(0f, 0f), end = Offset(900f, 1400f)))
            .border((1 + 2 * glowA).dp, Color(0xFFF87171).copy(alpha = 0.5f + 0.4f * glowA), shape)
    } else {
        Modifier
            .shadow(12.dp, shape, ambientColor = Color(0xFF030A23), spotColor = Color(0xFF030A23))
            .clip(shape)
            .background(Brush.linearGradient(listOf(SH.bg2, SH.bg1, SH.bg1), start = Offset(0f, 0f), end = Offset(700f, 1300f)))
            .drawBehind {
                // dunkelblauer Schein oben rechts und darüber der farbige Schein des Zustands
                drawRect(Brush.radialGradient(listOf(SH.glow, Color.Transparent), center = Offset(size.width, 0f), radius = size.width * 0.9f))
                drawRect(
                    Brush.radialGradient(
                        listOf(toneColor.copy(alpha = 0.30f * (if (alarm.state == "pending") bgPulse else 1f)), Color.Transparent),
                        center = Offset(size.width * 0.92f, -size.width * 0.05f),
                        radius = size.width * 0.55f,
                    ),
                )
            }
            .border(1.dp, SH.line, shape)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .then(cardMod)
            .then(if (fullscreen) Modifier else Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp)),
    ) {
        // ---------------------------------------------------------------- Kopf
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo_white), null, modifier = Modifier.size(42.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(alarm.name, color = SH.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.alarm_system).uppercase(), color = c.muted, fontSize = 12.sp, letterSpacing = 1.4.sp)
            }
            // In Ruhe steht der Zustand groß darunter
            if (alarm.state !in listOf("disarmed", "armed_away", "armed_night")) {
                val pillColor = if (red) SH.alarmText else toneColor
                Text(
                    stringResource(tone.label),
                    color = pillColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(pillColor.copy(alpha = 0.16f))
                        .border(1.dp, pillColor.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            if (headerExtra != null) headerExtra()
        }

        // ---------------------------------------------------------------- Banner: Alarm / Eingangsverzögerung in einem Teilbereich
        alarm.zones.filter { it.state == "triggered" || it.state == "pending" }.forEach { z ->
            ZoneBanner(z, now) { onZone(z, "disarm") }
        }

        // ---------------------------------------------------------------- Ring und Zustand
        val until = alarm.delayUntil
        val counting = (alarm.state == "arming" || alarm.state == "pending") && until != null && alarm.delayTotal > 0
        val left = if (counting && until != null) ((until - now + 999) / 1000).coerceAtLeast(0) else 0
        // In Ruhe ein Satz („Haus: Zuhause“), der Ring erscheint nur, wenn etwas läuft (Countdown, Alarm)
        val calm = alarm.state in listOf("disarmed", "armed_away", "armed_night")
        // Mindestens so hoch wie der Ring: Die Modusknöpfe darunter bleiben beim Umschalten an ihrem Platz.
        // Der Text bekommt sofort seine endgültige Breite und wird nur verschoben – so bricht er unterwegs nicht um.
        val ringSpace = 122.dp
        val ringIn by animateFloatAsState(if (calm) 0f else 1f, tween(250), label = "ringIn")
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 12.dp)
                .animateContentSize(tween(200))
                .heightIn(min = 104.dp),
        ) {
            if (!calm || ringIn > 0.01f) {
                Box(Modifier.alpha(ringIn).scale(0.85f + 0.15f * ringIn)) {
                    StatusRing(
                        color = if (red) SH.alarmText else toneColor,
                        icon = tone.icon,
                        progress = if (counting) (left.toFloat() / alarm.delayTotal).coerceIn(0f, 1f) else null,
                        shake = isAlarm,
                        trackColor = if (red) Color(0x1FFFFFFF) else Color(0x14FFFFFF),
                    )
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (calm) 0.dp else ringSpace)
                    .graphicsLayer { translationX = (ringIn - (if (calm) 0f else 1f)) * ringSpace.toPx() },
            ) {
                Text(
                    if (calm) stringResource(R.string.house_state, MainArea.name(LocalContext.current, alarm.mainArea), stringResource(tone.label)) else stringResource(tone.label),
                    color = if (isAlarm) c.alarmText else SH.text,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                    lineHeight = 31.sp,
                )
                val sub = when {
                    alarm.state == "arming" -> stringResource(R.string.w_mode_in, stringResource(modeLabel(alarm.armingTarget ?: "away")))
                    alarm.state == "pending" -> alarm.cause ?: stringResource(tone.sub)
                    isAlarm -> (alarm.cause ?: stringResource(tone.sub)) + if (alarm.silentAlarm) " · " + stringResource(R.string.w_silent) else ""
                    alarm.state == "disarmed" && alarm.autoArmPending && alarm.nextEvent == null -> stringResource(R.string.w_auto_arm)
                    calm && alarm.nextEvent != null -> alarm.nextEvent
                    else -> stringResource(tone.sub)
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                    Text(sub, color = c.muted, fontSize = 15.sp, modifier = Modifier.weight(1f, fill = false))
                    if (counting) {
                        Text(
                            " ${left}s",
                            color = if (red) SH.alarmText else toneColor,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
                if (!alarm.changedBy.isNullOrEmpty() && alarm.state !in setOf("arming", "pending", "triggered")) {
                    Text(alarm.changedBy, color = c.muted.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        // ---------------------------------------------------------------- Alarm-Tasten (wie .alarm-actions)
        when {
            isAlarm -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                if (alarm.sirenActive) BigButton(ShIcons.mute, stringResource(R.string.silence), BigStyle.Ghost, Modifier.weight(1f), onSilence)
                BigButton(ShIcons.home, stringResource(R.string.disarm), BigStyle.Solid, Modifier.weight(1f)) { onMode("disarm") }
            }
            alarm.sirenActive -> Row(modifier = Modifier.padding(bottom = 12.dp)) {
                BigButton(ShIcons.mute, stringResource(R.string.silence), BigStyle.Ghost, Modifier.weight(1f), onSilence)
            }
            alarm.state == "pending" -> Row(modifier = Modifier.padding(bottom = 12.dp)) {
                BigButton(ShIcons.home, stringResource(R.string.disarm_now), BigStyle.Solid, Modifier.weight(1f)) { onMode("disarm") }
            }
        }

        // ---------------------------------------------------------------- Moduswahl (wie .modes)
        val isAway = alarm.state == "armed_away" || (alarm.state == "arming" && alarm.armingTarget == "away") ||
            (alarm.state in listOf("pending", "triggered") && alarm.mode == "away")
        val isNight = alarm.state == "armed_night" || (alarm.state == "arming" && alarm.armingTarget == "night") ||
            (alarm.state in listOf("pending", "triggered") && alarm.mode == "night")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ModeButton("disarm", ShIcons.home, stringResource(R.string.mode_home), alarm.state == "disarmed", true, c, Modifier.weight(1f)) { onMode("disarm") }
            ModeButton("away", ShIcons.away, stringResource(R.string.mode_away), isAway, !isAlarm, c, Modifier.weight(1f)) { onMode("away") }
            ModeButton("night", ShIcons.night, stringResource(R.string.mode_night), isNight, !isAlarm, c, Modifier.weight(1f)) { onMode("night") }
        }

        // ---------------------------------------------------------------- Während des Scharfschaltens: „Jetzt scharf“ – unter den Modi, damit diese nicht verrutschen
        var lastTarget by remember { mutableStateOf(alarm.armingTarget) }
        if (alarm.armingTarget != null && alarm.armingTarget != lastTarget) lastTarget = alarm.armingTarget
        AnimatedVisibility(
            visible = alarm.state == "arming",
            enter = fadeIn(tween(250)) + expandVertically(tween(250), expandFrom = Alignment.Top),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(250), shrinkTowards = Alignment.Top),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                BigButton(if (lastTarget == "night") ShIcons.night else ShIcons.away, stringResource(R.string.arm_now), BigStyle.Arm, Modifier.weight(1f), onSkip)
            }
        }

        // ---------------------------------------------------------------- Was passiert als Nächstes? In Ruhe steht es schon unter dem Zustand
        var lastNext by remember { mutableStateOf(alarm.nextEvent) }
        if (alarm.nextEvent != null && alarm.nextEvent != lastNext) lastNext = alarm.nextEvent
        AnimatedVisibility(
            visible = !calm && alarm.nextEvent != null,
            enter = fadeIn(tween(250)) + expandVertically(tween(250), expandFrom = Alignment.Top),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(250), shrinkTowards = Alignment.Top),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surface)
                    .border(1.dp, c.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Icon(ShIcons.clock, null, tint = c.muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.next_up).uppercase(), color = c.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Spacer(Modifier.width(8.dp))
                Text(lastNext.orEmpty(), color = SH.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // ---------------------------------------------------------------- Panik (wie .panic – gestrichelter Rand, 2 s halten)
        if (!isAlarm) {
            Spacer(Modifier.height(16.dp))
            PanicButton(onPanic)
        }

        // ---------------------------------------------------------------- Teilbereiche
        if (alarm.zones.isNotEmpty()) {
            Section(stringResource(R.string.zones), null, c) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    alarm.zones.forEach { z -> ZoneRow(z, alarm.mainArea, now, c, onConfigureZone?.let { f -> { f(z) } }) { act -> onZone(z, act) } }
                }
            }
        }

        // ---------------------------------------------------------------- Verlauf – Haus und Teilbereiche (wie .events)
        Section(stringResource(R.string.log), null, c) {
            if (alarm.events.isEmpty()) {
                Text(stringResource(R.string.events_empty), color = c.muted, fontSize = 13.sp)
            } else {
                val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
                val today = dayFmt.format(Date(now))
                val fmtTime = SimpleDateFormat("HH:mm", Locale.getDefault())
                val fmtDay = SimpleDateFormat("dd.MM. HH:mm", Locale.getDefault())
                alarm.events.take(6).forEachIndexed { i, e ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 7.dp)) {
                        val dc = when (e.type) {
                            "armed" -> SH.away
                            "disarmed" -> SH.home
                            "triggered" -> SH.alarm
                            "pending", "warning", "bypass", "household" -> SH.pending
                            "arming" -> SH.accent
                            else -> Color(0xFF7C8DB5)
                        }
                        GlowDot(dc, 8.dp, glow = e.type == "triggered")
                        Spacer(Modifier.width(10.dp))
                        Text(e.message, color = SH.text, fontSize = 13.5.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        val d = Date(e.time)
                        Text(if (dayFmt.format(d) == today) fmtTime.format(d) else fmtDay.format(d), color = c.muted, fontSize = 12.sp)
                    }
                }
            }
        }

        // ---------------------------------------------------------------- Automatik und Personen (wie .autorow / .people)
        Section(stringResource(R.string.auto_sensors), if (alarm.monitored > 0) stringResource(R.string.monitored, alarm.monitored) else null, c) {}
        if (alarm.presence != null || alarm.nightTime != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                alarm.presence?.let { t ->
                    Tog(ShIcons.pin, stringResource(R.string.presence), stringResource(if (t.on) R.string.auto_on else R.string.auto_off), t.on, t.available, c, Modifier.weight(1f)) { onToggle(t) }
                }
                alarm.nightTime?.let { t ->
                    val sub = when {
                        alarm.weekActive && t.on -> stringResource(R.string.night_paused)
                        t.on -> stringResource(R.string.schedule_on)
                        else -> stringResource(R.string.schedule_off)
                    }
                    Tog(ShIcons.night, stringResource(R.string.night_time), sub, t.on, t.available, c, Modifier.weight(1f)) { onToggle(t) }
                }
            }
        }
        // Urlaubsmodus (ab Safe Home 1.27.0) – nur, wenn eingerichtet oder eingeschaltet
        alarm.vacation?.takeIf { it.configured || it.toggle?.on == true }?.let { v ->
            v.toggle?.let { t ->
                val sub = when {
                    t.on && v.active -> stringResource(R.string.vacation_active)
                    t.on -> stringResource(R.string.vacation_on)
                    else -> stringResource(R.string.vacation_off)
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Tog(ShIcons.palm, stringResource(R.string.vacation), sub, t.on, t.available, c, Modifier.weight(1f)) { onToggle(t) }
                }
            }
        }
        if (alarm.persons.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 10.dp)) {
                alarm.persons.forEach { p -> PersonDot(p, 30.dp) }
                Text(
                    stringResource(R.string.w_persons_home, alarm.persons.count { it.home }, alarm.persons.size),
                    color = c.muted,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }

        // ---------------------------------------------------------------- Sensoren (wie .section / .chips / .allok)
        Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
            // Offene Sensoren, die nur zu einem Teilbereich gehören – mit dessen Namen
            val zoneOpen = alarm.zones.flatMap { z -> z.openSensors.filter { it !in alarm.openSensors }.map { it to z.name } }.distinctBy { it.first }
            val any = zoneOpen.isNotEmpty() || alarm.openSensors.isNotEmpty() || alarm.bypassed.isNotEmpty() || alarm.household.isNotEmpty() || alarm.batteryLow.isNotEmpty()
            if (any) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    alarm.batteryLow.forEach { (n, lvl) -> Chip(ShIcons.battery, n, lvl?.let { "$it %" } ?: stringResource(R.string.battery_low), ChipKind.Battery) }
                    alarm.household.forEach { Chip(ShIcons.drop, it, stringResource(R.string.household), ChipKind.Household) }
                    alarm.openSensors.filter { it !in alarm.bypassed }.forEach { Chip(ShIcons.door, it, stringResource(R.string.open), ChipKind.Open) }
                    zoneOpen.forEach { (n, zone) -> Chip(ShIcons.door, n, zone, ChipKind.Open) }
                    alarm.bypassed.forEach { Chip(ShIcons.bypass, it, stringResource(R.string.bypassed), ChipKind.Bypass) }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(ShIcons.check, null, tint = SH.home, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.all_quiet), color = if (red) SH.alarmText else Color(0xFFA7F3D0), fontSize = 14.sp)
                }
            }
        }

        // ---------------------------------------------------------------- Letzte Alarme (Berichte, ab Safe Home 1.27.0)
        if (alarm.reports.isNotEmpty()) {
            Section(stringResource(R.string.reports), null, c) {
                var open by remember { mutableStateOf<String?>(null) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    alarm.reports.take(5).forEach { r -> ReportRow(r, open == r.id, c) { open = if (open == r.id) null else r.id } }
                }
            }
        }
    }
}

// =================================================================== Vollbild-Hintergrund

/**
 * Hintergrund der Karte über den ganzen Bildschirm (wie die Custom-Karte mit „Vollbild“):
 * Verlauf, dunkelblauer Schein und darüber der Schein in der Farbe des Zustands (gleitet weich über).
 * Bei Alarm: ganzer Bildschirm rot, an den Rändern pulsiert ein rotes Leuchten (statt des Kartenrands).
 */
@Composable
fun CardBackground(alarm: Boolean, tone: Color?, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val toneColor by animateColorAsState(tone ?: SH.glow, tween(400), label = "bgTone")
    val t = rememberInfiniteTransition(label = "edge")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "edgeA")
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                if (alarm) {
                    drawRect(Brush.linearGradient(listOf(Color(0xFF9F1239), Color(0xFF7F1D1D), Color(0xFF450A0A)), start = Offset(0f, 0f), end = Offset(size.width * 0.6f, size.height)))
                    // Leuchten an den Rändern (wie shAlarmCard)
                    val w = (18 + 22 * a).dp.toPx()
                    val glow = Color(0xFFF87171).copy(alpha = 0.35f + 0.45f * a)
                    drawRect(Brush.verticalGradient(listOf(glow, Color.Transparent), startY = 0f, endY = w), size = androidx.compose.ui.geometry.Size(size.width, w))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, glow), startY = size.height - w, endY = size.height), topLeft = Offset(0f, size.height - w), size = androidx.compose.ui.geometry.Size(size.width, w))
                    drawRect(Brush.horizontalGradient(listOf(glow, Color.Transparent), startX = 0f, endX = w), size = androidx.compose.ui.geometry.Size(w, size.height))
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, glow), startX = size.width - w, endX = size.width), topLeft = Offset(size.width - w, 0f), size = androidx.compose.ui.geometry.Size(w, size.height))
                } else {
                    drawRect(Brush.linearGradient(listOf(SH.bg2, SH.bg1, SH.bg1), start = Offset(0f, 0f), end = Offset(size.width * 0.6f, size.height)))
                    drawRect(Brush.radialGradient(listOf(SH.glow, Color.Transparent), center = Offset(size.width, 0f), radius = size.width * 1.05f))
                    drawRect(
                        Brush.radialGradient(
                            listOf(toneColor.copy(alpha = if (tone != null) 0.30f else 0f), Color.Transparent),
                            center = Offset(size.width * 0.92f, -size.width * 0.05f),
                            radius = size.width * 0.62f,
                        ),
                    )
                }
            },
    ) {
        content()
    }
}

// =================================================================== Bausteine

/** Ein Alarmbericht: Kopf (Bereiche, Ursache, Zeit) – aufgeklappt jeder Schritt mit Uhrzeit und ✓/✗. */
@Composable
private fun ReportRow(r: de.digital7even.safehome.data.Report, open: Boolean, c: CardColors, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val live = r.end == null
    val fmt = SimpleDateFormat("dd.MM. HH:mm", Locale.getDefault())
    val fmtS = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (live) SH.alarm.copy(alpha = 0.10f) else c.surface)
            .border(1.dp, if (live) SH.alarm.copy(alpha = 0.6f) else c.line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (r.test) ShIcons.check else ShIcons.alarm, null, tint = if (r.test) SH.accent else SH.alarm, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    (if (r.test) "TEST · " else "") + r.areas.joinToString(" + "),
                    color = SH.text,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                r.cause?.let { Text(it, color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(fmt.format(Date(r.start)), color = SH.text, fontSize = 12.sp)
                Text(if (live) stringResource(R.string.report_running) else (r.endedBy ?: ""), color = c.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
            }
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            r.steps.forEach { st ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(fmtS.format(Date(st.time)), color = c.muted, fontSize = 11.5.sp, modifier = Modifier.width(62.dp))
                    Text(st.text, color = SH.text, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                    when (st.ok) {
                        true -> Icon(ShIcons.check, null, tint = SH.home, modifier = Modifier.size(15.dp))
                        false -> Icon(ShIcons.warn, null, tint = SH.alarm, modifier = Modifier.size(15.dp))
                        null -> {}
                    }
                }
            }
        }
    }
}

/** Abschnitt mit Überschrift in Großbuchstaben (wie .section / .sec-head). */
@Composable
private fun Section(title: String, right: String?, c: CardColors, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Text(title, color = SH.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (right != null) Text(right, color = c.muted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        }
        content()
    }
}

/** Ring mit Grundspur, Fortschritt beim Countdown (läuft flüssig ab) und Symbol – wackelt bei Alarm. */
@Composable
private fun StatusRing(color: Color, icon: ImageVector, progress: Float?, shake: Boolean, trackColor: Color) {
    val p by animateFloatAsState(progress ?: 1f, tween(1000, easing = LinearEasing), label = "ring")
    val t = rememberInfiniteTransition(label = "shake")
    val angle by t.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 500
                0f at 0
                -8f at 125
                8f at 375
                0f at 500
            },
        ),
        label = "angle",
    )
    Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 7.dp.toPx()
            val inset = sw / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
            drawArc(trackColor, 0f, 360f, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(sw))
            if (progress == null) {
                drawArc(color.copy(alpha = 0.9f), 0f, 360f, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(sw))
            } else {
                drawArc(color, -90f, 360f * p, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
        Icon(icon, null, tint = color, modifier = Modifier.size(42.dp).rotate(if (shake) angle else 0f))
    }
}

private enum class BigStyle { Solid, Ghost, Arm }

/** Große Taste (wie .big.solid / .big.ghost / .big.ghost.arm). */
@Composable
private fun BigButton(icon: ImageVector, label: String, style: BigStyle, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val (bg, fg, border) = when (style) {
        BigStyle.Solid -> Triple(Color.White, SH.bg2, null)
        BigStyle.Ghost -> Triple(Color(0x2EEF2945), Color(0xFFFFD2D8), Color(0x80EF2945))
        BigStyle.Arm -> Triple(Color(0x2E3B7BFF), Color(0xFFDBE7FF), Color(0x8C3B7BFF))
    }
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, tween(120), label = "bigScale")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .scale(s)
            .clip(shape)
            .background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 10.dp),
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = fg, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Farbiges Leuchten rund um eine Fläche – nur außerhalb gezeichnet. Der Android-Schatten (Modifier.shadow) taugt hier nicht:
 * Er liegt auch unter der Fläche und scheint als dunkles Rechteck durch, solange sie halb durchsichtig überblendet.
 */
private fun Modifier.glowAround(color: Color, strength: Float, corner: androidx.compose.ui.unit.Dp): Modifier = drawBehind {
    if (strength <= 0.01f) return@drawBehind
    val r = corner.toPx()
    val inner = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(r)))
    }
    clipPath(inner, androidx.compose.ui.graphics.ClipOp.Difference) {
        val steps = 14
        val down = 3.dp.toPx()
        for (i in 1..steps) {
            // Viele zarte Lagen übereinander ergeben einen weichen Verlauf nach außen
            val e = i.dp.toPx()
            drawRoundRect(
                color = color.copy(alpha = 0.05f * (1f - (i - 1f) / steps) * strength),
                topLeft = Offset(-e, -e + down),
                size = androidx.compose.ui.geometry.Size(size.width + 2 * e, size.height + 2 * e),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r + e),
            )
        }
    }
}

/** Modusknopf (wie .mode): aktiv mit Farbverlauf, weißer Schrift und farbigem Leuchten – gleitet weich über. */
@Composable
private fun ModeButton(mode: String, icon: ImageVector, label: String, active: Boolean, enabled: Boolean, c: CardColors, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val a by animateFloatAsState(if (active) 1f else 0f, tween(200), label = "modeA")
    val fg by animateColorAsState(if (active) Color.White else c.muted, tween(200), label = "modeFg")
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "modeScale")
    val grad = modeGradient(mode)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .scale(s)
            .alpha(if (enabled) 1f else 0.35f)
            .glowAround(modeColor(mode), a, 16.dp)
            .clip(shape)
            .background(c.surface)
            .drawBehind {
                if (a > 0f) {
                    drawRect(
                        Brush.linearGradient(grad, start = Offset(size.width * 0.25f, 0f), end = Offset(size.width * 0.75f, size.height)),
                        alpha = a,
                    )
                }
            }
            .border(1.dp, c.line.copy(alpha = c.line.alpha * (1f - a)), shape)
            .clickable(interactionSource = src, indication = null, enabled = enabled && !active, onClick = onClick)
            .padding(top = 14.dp, bottom = 12.dp, start = 6.dp, end = 6.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Color.White.copy(alpha = 0.06f + 0.12f * a)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(7.dp))
        Text(label, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Punkt mit optionalem Leuchten und Blinken (wie .zdot / .dot). */
@Composable
private fun GlowDot(color: Color, size: Dp, glow: Boolean = false, blinkMs: Int = 0) {
    val alphaV = if (blinkMs > 0) {
        val t = rememberInfiniteTransition(label = "blink")
        val v by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(blinkMs / 2), RepeatMode.Reverse), label = "blinkA")
        v
    } else {
        1f
    }
    Box(
        Modifier
            .size(size)
            .alpha(alphaV)
            .drawBehind {
                if (glow) drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.7f), Color.Transparent)), radius = this.size.minDimension * 1.1f)
                drawCircle(color)
            },
    )
}

/** Banner bei Alarm oder Eingangsverzögerung in einem Teilbereich (wie .zbanner, pulsiert bei Alarm). */
@Composable
private fun ZoneBanner(z: Zone, now: Long, onDisarm: () -> Unit) {
    val pend = z.state == "pending"
    val shape = RoundedCornerShape(16.dp)
    val t = rememberInfiniteTransition(label = "zpulse")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "zp")
    val ring = if (pend) 0f else p
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .drawBehind {
                if (ring > 0f) {
                    val grow = 4.dp.toPx() * ring
                    drawRoundRect(
                        Color(0xFFEF2945).copy(alpha = 0.15f),
                        topLeft = Offset(-grow, -grow),
                        size = androidx.compose.ui.geometry.Size(size.width + 2 * grow, size.height + 2 * grow),
                        cornerRadius = CornerRadius(16.dp.toPx() + grow),
                    )
                }
            }
            .clip(shape)
            .background(if (pend) Color(0x24FBBF24) else Color(0x2EEF2945))
            .border(1.dp, if (pend) Color(0x8CFBBF24) else Color(0x99EF2945), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(if (pend) ShIcons.warn else ShIcons.alarm, null, tint = if (pend) SH.pending else Color(0xFFFF8A9A), modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (pend) stringResource(R.string.w_zone_pending, z.name) else stringResource(R.string.w_zone_alarm, z.name),
                color = SH.text,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
            val left = z.delayUntil?.let { ((it - now + 999) / 1000).coerceAtLeast(0) }
            val small = listOfNotNull(z.cause, if (pend && left != null) "${left}s" else null).joinToString(" · ")
            if (small.isNotEmpty()) Text(small, color = Color(0xFFFFD2D8), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        ZoneButton(ShIcons.home, stringResource(R.string.disarm), ZoneBtn.Danger, onDisarm)
    }
}

private enum class ZoneBtn { Ghost, Danger, Primary }

/** Kleine Taste im Teilbereich (wie .zbtn / .zbtn.arm / .ghost / .danger). */
@Composable
private fun ZoneButton(icon: ImageVector, label: String, kind: ZoneBtn, onClick: () -> Unit) {
    val shape = RoundedCornerShape(11.dp)
    val bgMod = when (kind) {
        ZoneBtn.Ghost -> Modifier.background(Color(0x14FFFFFF)).border(1.dp, SH.line, shape)
        ZoneBtn.Danger -> Modifier.background(Color(0xFFEF2945)).border(1.dp, Color(0xFFFF6B7F), shape)
        ZoneBtn.Primary -> Modifier.background(Color(0xD93B7BFF)).border(1.dp, Color(0x9978A0FF), shape)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .then(bgMod)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}

/** Ein Knopf je Teilbereich: zeigt den Zustand („Scharf“ / „Unscharf“), ein Tipp wechselt ihn. */
@Composable
private fun ZoneSwitch(armed: Boolean, label: String, actionLabel: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .widthIn(min = 100.dp)
            .height(44.dp)
            .clip(shape)
            .background(if (armed) Color(0xFFFFBA5E) else Color(0xFF1B3674))
            .clickable(onClickLabel = actionLabel, onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        Text(label, color = if (armed) Color(0xFF3A2205) else Color(0xFFDBE6FF), fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}

/** Zeile eines Teilbereichs (wie .zrow): blinkender Punkt, Name, Zustand mit Countdown, passende Tasten. */
@Composable
private fun ZoneRow(z: Zone, mainArea: String?, now: Long, c: CardColors, onConfigure: (() -> Unit)?, onAction: (String) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val tc = zoneTone(z.state)
    val (bg, border) = when (z.state) {
        "armed_away", "armed_night", "armed_home" -> Color(0x12FFBA5E) to Color(0x8CFFBA5E)
        "triggered" -> Color(0x1FEF2945) to Color(0x99EF2945)
        "pending" -> c.surface to Color(0x8CFBBF24)
        else -> c.surface to c.line
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    ) {
        GlowDot(
            tc,
            10.dp,
            glow = z.state == "triggered" || z.state.startsWith("armed"),
            blinkMs = when (z.state) {
                "arming" -> 1000
                "pending" -> 600
                "triggered" -> 500
                else -> 0
            },
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).then(if (onConfigure != null) Modifier.clickable(onClick = onConfigure) else Modifier)) {
            Text(z.name, color = SH.text, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val label = stringResource(
                when (z.state) {
                    "disarmed" -> R.string.zone_disarmed
                    "armed_away", "armed_night", "armed_home" -> R.string.zone_armed
                    "arming" -> R.string.st_arming
                    "pending" -> R.string.st_pending
                    "triggered" -> R.string.st_alarm
                    else -> R.string.st_unavailable
                },
            )
            val left = if ((z.state == "arming" || z.state == "pending") && z.delayUntil != null) ((z.delayUntil - now + 999) / 1000).coerceAtLeast(0) else null
            // In Ruhe: wer den Teilbereich schaltet. Den Zustand zeigt der Knopf rechts.
            val calm = z.state == "disarmed" || z.state.startsWith("armed")
            val how = listOfNotNull(
                if (!z.follow.isNullOrEmpty()) MainArea.follows(LocalContext.current, mainArea) else null,
                z.schedule?.let { stringResource(R.string.schedule) + " " + it },
                if (z.ownPersons) stringResource(R.string.zone_persons) else null,
            )
            if (calm && z.follow != null) {
                Text(if (how.isEmpty()) stringResource(R.string.zone_by_hand) else how.joinToString(" · "), color = c.muted, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else {
                Row {
                    Text(label, color = c.muted, fontSize = 12.sp, maxLines = 1)
                    if (left != null) Text(" ${left}s", color = SH.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    val extra = if (calm) how.joinToString(" · ") else z.cause
                    if (!extra.isNullOrEmpty()) Text(" · $extra", color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (z.entityId != null) {
            Spacer(Modifier.width(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                when (z.state) {
                    "disarmed" -> ZoneSwitch(false, stringResource(R.string.zone_disarmed), stringResource(R.string.zone_arm)) { onAction("arm") }
                    "arming" -> {
                        ZoneButton(ShIcons.check, stringResource(R.string.zone_now), ZoneBtn.Primary) { onAction("skip") }
                        ZoneButton(ShIcons.close, stringResource(R.string.zone_cancel), ZoneBtn.Ghost) { onAction("disarm") }
                    }
                    "armed_away", "armed_night", "armed_home" -> ZoneSwitch(true, stringResource(R.string.zone_armed), stringResource(R.string.zone_disarm)) { onAction("disarm") }
                    "unavailable" -> Unit
                    else -> ZoneButton(ShIcons.home, stringResource(R.string.disarm), ZoneBtn.Danger) { onAction("disarm") }
                }
            }
        }
    }
}

/** Schalter der Automatik (wie .tog mit .sw – Knopf gleitet weich). */
@Composable
private fun Tog(icon: ImageVector, title: String, sub: String, on: Boolean, enabled: Boolean, c: CardColors, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val k by animateFloatAsState(if (on) 1f else 0f, tween(200), label = "sw")
    val onColor = Color(0xFF9DBDFF)
    val fg by animateColorAsState(if (on) onColor else c.muted, tween(200), label = "togFg")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(if (on) SH.accent.copy(alpha = 0.14f) else c.surface)
            .border(1.dp, if (on) SH.accent.copy(alpha = 0.55f) else c.line, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = SH.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
            Text(sub, color = fg, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(width = 32.dp, height = 18.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(if (on) SH.accent else Color(0x26FFFFFF)),
        ) {
            Box(
                Modifier
                    .padding(2.dp)
                    .offset(x = (14 * k).dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(if (on) Color.White else Color(0xFFCBD5E1)),
            )
        }
    }
}

private enum class ChipKind { Open, Bypass, Household, Battery }

/** Sensor-Chip (wie .chip / .chip.by / .chip.hh / .chip.bat). */
@Composable
private fun Chip(icon: ImageVector, label: String, extra: String?, kind: ChipKind) {
    val shape = RoundedCornerShape(10.dp)
    val (bg, border, fg) = when (kind) {
        ChipKind.Open -> Triple(Color(0x1FFBBF24), Color(0x59FBBF24), Color(0xFFFDE68A))
        ChipKind.Bypass -> Triple(Color(0x1F94A3B8), Color(0x5994A3B8), Color(0xFFCBD5E1))
        ChipKind.Household -> Triple(Color(0x2438BDF8), Color(0x8038BDF8), Color(0xFFBAE6FD))
        ChipKind.Battery -> Triple(Color(0x24FBBF24), Color(0x80FBBF24), Color(0xFFFDE68A))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontSize = 13.sp)
        if (extra != null) {
            Spacer(Modifier.width(6.dp))
            Text(extra, color = fg.copy(alpha = 0.75f), fontSize = 11.sp)
        }
    }
}

/** Person als kleiner Kreis mit Profilbild (wie .pp): grün umrandet, wenn zuhause – sonst grau und blass. */
@Composable
fun PersonDot(p: Person, size: Dp) {
    val ctx = LocalContext.current
    val bmp by androidx.compose.runtime.produceState(ImageCache.cached(p.picture), p.picture) {
        value = ImageCache.load(ctx, p.picture)
    }
    Box(
        Modifier
            .size(size)
            .alpha(if (p.home) 1f else 0.6f)
            .clip(CircleShape)
            .background(Color(0x14FFFFFF))
            .border(2.dp, if (p.home) SH.home else Color(0x1FFFFFFF), CircleShape),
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
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Text(p.name.take(1).uppercase(), color = if (p.home) Color.White else SH.muted, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.4f).sp)
        }
    }
}

/** Panik-Taste (wie .panic): gestrichelter roter Rand, 2 Sekunden halten – eine Füllung läuft mit. */
@Composable
fun PanicButton(onPanic: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(Color(0x14EF2945))
            .drawBehind {
                drawRoundRect(
                    color = Color(0x73EF2945),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
            }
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
                .background(Color(0x8CEF2945)),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(ShIcons.sos, null, tint = Color(0xFFFFB4BF), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.panic_hold), color = Color(0xFFFFB4BF), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
        }
    }
}

