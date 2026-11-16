package de.digital7even.safehome.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
}

/** Darstellung je Zustand: Farbe, Text, Symbol. */
data class Tone(val color: Color, val label: Int, val sub: Int, val icon: ImageVector)

fun toneOf(state: String): Tone = when (state) {
    "disarmed" -> Tone(SH.home, R.string.st_home, R.string.st_home_sub, Icons.Rounded.Home)
    "armed_away" -> Tone(SH.away, R.string.st_away, R.string.st_away_sub, Icons.Rounded.Security)
    "armed_night" -> Tone(SH.night, R.string.st_night, R.string.st_night_sub, Icons.Rounded.NightsStay)
    "arming" -> Tone(SH.arming, R.string.st_arming, R.string.st_arming_sub, Icons.Rounded.Timer)
    "pending" -> Tone(SH.pending, R.string.st_pending, R.string.st_pending_sub, Icons.Rounded.Timer)
    "triggered" -> Tone(SH.alarm, R.string.st_alarm, R.string.st_alarm_sub, Icons.Rounded.NotificationsActive)
    else -> Tone(SH.off, R.string.st_unavailable, R.string.st_unavailable_sub, Icons.Rounded.CloudOff)
}

@Composable
fun SafeTheme(content: @Composable () -> Unit) {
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
        content = content,
    )
}

/** Hintergrund der App: Verlauf wie die Karten – bei Alarm rot. */
@Composable
fun ShBackground(alarm: Boolean = false, content: @Composable BoxScope.() -> Unit) {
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
                    .background(Brush.radialGradient(listOf(SH.glow.copy(alpha = 0.55f), Color.Transparent), radius = 900f, center = androidx.compose.ui.geometry.Offset(1100f, 0f))),
            )
        }
        content()
    }
}

/** Kachel im Kartenstil. */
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
