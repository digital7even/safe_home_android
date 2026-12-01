package de.digital7even.safehome.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.digital7even.safehome.R

/** Farben wie auf den Safe-Home-Karten. */
object SH {
    val bg1 = Color(0xFF071538)
    val bg2 = Color(0xFF0B2463)
    val glow = Color(0xFF123A9A)
    val surface = Color(0x0FFFFFFF)
    val surface2 = Color(0x1AFFFFFF)
    val line = Color(0x29A0BEFF)
    val text = Color(0xFFEEF3FF)
    val muted = Color(0xFF9FB1D9)
    val accent = Color(0xFF3B7BFF)
    val home = Color(0xFF34D399)
    val away = Color(0xFFFFBA5E)
    val night = Color(0xFFA78BFA)
    val arming = Color(0xFF3B7BFF)
    val pending = Color(0xFFFBBF24)
    val alarm = Color(0xFFEF2945)
    val off = Color(0xFF64748B)
    val alarmBg1 = Color(0xFF9F1239)
    val alarmBg2 = Color(0xFF450A0A)

    // Alarm-Karte (wie .is-alarm der Karte): eigene Flächen und Texte auf Rot
    val alarmSurface = Color(0x14FFFFFF)
    val alarmLine = Color(0x47FECACA)
    val alarmMuted = Color(0xFFFECACA)
    val alarmText = Color(0xFFFFE4E6)
}

/** Darstellung je Zustand: Farbe, Text, Symbol – wie STATE_INFO der Karte. */
data class Tone(val color: Color, val label: Int, val sub: Int, val icon: ImageVector)

fun toneOf(state: String): Tone = when (state) {
    "disarmed" -> Tone(SH.home, R.string.st_home, R.string.st_home_sub, ShIcons.home)
    "armed_away" -> Tone(SH.away, R.string.st_away, R.string.st_away_sub, ShIcons.away)
    "armed_night" -> Tone(SH.night, R.string.st_night, R.string.st_night_sub, ShIcons.night)
    "arming" -> Tone(SH.arming, R.string.st_arming, R.string.st_arming_sub, ShIcons.clock)
    "pending" -> Tone(SH.pending, R.string.st_pending, R.string.st_pending_sub, ShIcons.warn)
    "triggered" -> Tone(SH.alarm, R.string.st_alarm, R.string.st_alarm_sub, ShIcons.alarm)
    else -> Tone(SH.off, R.string.st_unavailable, R.string.st_unavailable_sub, ShIcons.warn)
}

/**
 * Schrift „Inter“ wie auf den Karten. Die Datei kommt beim Bauen aus dem offiziellen Inter-Release in die App
 * (assets/fonts/InterVariable.ttf). Fehlt sie, bleibt die Standardschrift.
 */
@OptIn(ExperimentalTextApi::class)
private fun loadInter(ctx: Context): FontFamily? = try {
    val am = ctx.assets
    if (am.list("fonts")?.contains("InterVariable.ttf") != true) {
        null
    } else {
        FontFamily(
            listOf(400, 500, 600, 700, 800, 900).map { w ->
                Font(
                    path = "fonts/InterVariable.ttf",
                    assetManager = am,
                    weight = FontWeight(w),
                    style = FontStyle.Normal,
                    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
                )
            },
        )
    }
} catch (_: Exception) {
    null
}

private var interCache: FontFamily? = null
private var interLoaded = false

private fun inter(ctx: Context): FontFamily? {
    if (!interLoaded) {
        interCache = loadInter(ctx.applicationContext)
        interLoaded = true
    }
    return interCache
}

private fun typography(f: FontFamily?): Typography {
    val t = Typography()
    if (f == null) return t
    return Typography(
        displayLarge = t.displayLarge.copy(fontFamily = f),
        displayMedium = t.displayMedium.copy(fontFamily = f),
        displaySmall = t.displaySmall.copy(fontFamily = f),
        headlineLarge = t.headlineLarge.copy(fontFamily = f),
        headlineMedium = t.headlineMedium.copy(fontFamily = f),
        headlineSmall = t.headlineSmall.copy(fontFamily = f),
        titleLarge = t.titleLarge.copy(fontFamily = f),
        titleMedium = t.titleMedium.copy(fontFamily = f),
        titleSmall = t.titleSmall.copy(fontFamily = f),
        bodyLarge = t.bodyLarge.copy(fontFamily = f),
        bodyMedium = t.bodyMedium.copy(fontFamily = f),
        bodySmall = t.bodySmall.copy(fontFamily = f),
        labelLarge = t.labelLarge.copy(fontFamily = f),
        labelMedium = t.labelMedium.copy(fontFamily = f),
        labelSmall = t.labelSmall.copy(fontFamily = f),
    )
}

@Composable
fun SafeTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val type = remember { typography(inter(ctx)) }
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = SH.accent,
            onPrimary = Color.White,
            secondary = SH.home,
            background = SH.bg1,
            surface = SH.bg2,
            onSurface = SH.text,
            onBackground = SH.text,
            surfaceVariant = Color(0xFF13285E),
            onSurfaceVariant = SH.muted,
            outline = SH.line,
            error = SH.alarm,
            surfaceContainerHigh = Color(0xFF0F2560),
            surfaceContainer = Color(0xFF0F2560),
        ),
        typography = type,
        content = content,
    )
}

/**
 * Hintergrund der App: Verlauf wie die Karten, oben rechts ein Schein in der Farbe des Zustands
 * (gleitet weich über, pulsiert bei Alarm) – bei Alarm wird alles rot.
 */
@Composable
fun ShBackground(alarm: Boolean = false, tone: Color? = null, content: @Composable BoxScope.() -> Unit) {
    val glow by animateColorAsState(tone ?: SH.glow, tween(400), label = "glow")
    val pulse = rememberInfiniteTransition(label = "bgPulse")
    val pulseA by pulse.animateFloat(0.4f, 1f, infiniteRepeatable(tween(1000), RepeatMode.Reverse), label = "bgA")
    val brush = if (alarm) Brush.linearGradient(listOf(SH.alarmBg1, Color(0xFF7F1D1D), SH.alarmBg2))
    else Brush.linearGradient(listOf(SH.bg2, SH.bg1, SH.bg1))
    Box(
        Modifier
            .fillMaxSize()
            .background(brush),
    ) {
        if (!alarm) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(
                            Brush.radialGradient(
                                listOf(glow.copy(alpha = if (tone != null) 0.28f else 0.55f), Color.Transparent),
                                center = Offset(size.width * 0.95f, 0f),
                                radius = size.width * 0.95f,
                            ),
                        )
                    },
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(
                            Brush.radialGradient(
                                listOf(Color(0xFFFF4D6A).copy(alpha = 0.35f * pulseA), Color.Transparent),
                                center = Offset(size.width * 0.95f, 0f),
                                radius = size.width,
                            ),
                        )
                    },
            )
        }
        content()
    }
}

/** Kachel im Kartenstil (für Einstellungen und Dialoge). */
@Composable
fun ShCard(modifier: Modifier = Modifier, title: String? = null, tint: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tint?.copy(alpha = 0.12f) ?: SH.surface)
            .border(1.dp, tint?.copy(alpha = 0.5f) ?: SH.line, shape)
            .padding(16.dp),
    ) {
        if (title != null) {
            Text(
                title.uppercase(),
                color = SH.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        content()
    }
}
