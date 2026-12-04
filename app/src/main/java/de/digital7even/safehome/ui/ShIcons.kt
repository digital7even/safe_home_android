package de.digital7even.safehome.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Symbole der Safe-Home-Dashboard-Karten (Linien, 1,8 px auf 24 px) – identisch zur Karte. Automatisch aus safe-home-card.js erzeugt. */
object ShIcons {
    private fun icon(name: String, vararg paths: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        for (d in paths) {
            addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    val home: ImageVector by lazy { icon("home", "M3 11.5 12 4l9 7.5", "M5.5 10v10h13V10", "M10 20v-5.5h4V20") }
    val away: ImageVector by lazy { icon("away", "M12 3 20 6v6c0 5-3.5 8.2-8 9.3C7.5 20.2 4 17 4 12V6z", "M10,11H14A1,1 0 0 1 15,12V15A1,1 0 0 1 14,16H10A1,1 0 0 1 9,15V12A1,1 0 0 1 10,11z", "M10.2 11V9.4a1.8 1.8 0 0 1 3.6 0V11") }
    val night: ImageVector by lazy { icon("night", "M20 14.5A8 8 0 0 1 9.5 4 8 8 0 1 0 20 14.5z") }
    val alarm: ImageVector by lazy { icon("alarm", "M6.5 18v-5.5a5.5 5.5 0 0 1 11 0V18", "M4 18h16v3H4z", "M12 2v2.2M4.4 5.4l1.5 1.5M19.6 5.4l-1.5 1.5") }
    val mute: ImageVector by lazy { icon("mute", "M4 9h4l5-4v14l-5-4H4z", "m17 9.5 4 5M21 9.5l-4 5") }
    val pin: ImageVector by lazy { icon("pin", "M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11z", "M9.5,10a2.5,2.5 0 1,0 5,0a2.5,2.5 0 1,0 -5,0z") }
    val door: ImageVector by lazy { icon("door", "M6 21V3h12v18", "M3 21h18", "M13.9,12a0.6,0.6 0 1,0 1.2,0a0.6,0.6 0 1,0 -1.2,0z") }
    val check: ImageVector by lazy { icon("check", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0z", "m8 12.2 2.8 2.8L16 9.5") }
    val clock: ImageVector by lazy { icon("clock", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0z", "M12 7v5l3.2 2") }
    val person: ImageVector by lazy { icon("person", "M8,8a4,4 0 1,0 8,0a4,4 0 1,0 -8,0z", "M4.5 21a7.5 7.5 0 0 1 15 0") }
    val warn: ImageVector by lazy { icon("warn", "M12 3.5 21.5 20h-19z", "M12 10v4.2M12 17.2v.3") }
    val bypass: ImageVector by lazy { icon("bypass", "M4 12h5M15 12h5", "M9 12a3 3 0 0 1 6 0", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0z") }
    val back: ImageVector by lazy { icon("back", "M9 5h11v14H9l-6-7z", "m12 9.5 5 5M17 9.5l-5 5") }
    val close: ImageVector by lazy { icon("close", "m6 6 12 12M18 6 6 18") }
    val sos: ImageVector by lazy { icon("sos", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0z", "M12 7.5v5.5M12 16.3v.3") }
    val drop: ImageVector by lazy { icon("drop", "M12 3.5s6 6.4 6 10.5a6 6 0 0 1-12 0c0-4.1 6-10.5 6-10.5z") }
    val palm: ImageVector by lazy { icon("palm", "M12 21v-9", "M12 12c-1-3-4-5-8-4 2 1 4 2 4 4", "M12 12c1-3 4-5 8-4-2 1-4 2-4 4", "M12 12c0-3-1-6-4-8 3 0 5 2 5 4", "M8 21h8") }
    val report: ImageVector by lazy { icon("report", "M7,3H17A2,2 0 0 1 19,5V19A2,2 0 0 1 17,21H7A2,2 0 0 1 5,19V5A2,2 0 0 1 7,3z", "M9 8h6M9 12h6M9 16h3") }
    val battery: ImageVector by lazy { icon("battery", "M5,7H17A2,2 0 0 1 19,9V15A2,2 0 0 1 17,17H5A2,2 0 0 1 3,15V9A2,2 0 0 1 5,7z", "M21 10.5v3", "M6.5 10v4") }
}
