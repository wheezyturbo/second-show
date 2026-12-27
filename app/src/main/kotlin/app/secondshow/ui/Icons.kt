package app.secondshow.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's own icons, drawn on a 24 grid with one line weight. */
object Icons {
    private fun line(name: String, vararg d: String, fill: String? = null) = lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            d.forEach {
                addPath(
                    addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
            if (fill != null) addPath(addPathNodes(fill), fill = SolidColor(Color.Black))
        }.build()
    }

    val Back by line("back", "M14.5 5 L7.5 12 L14.5 19")
    val Close by line("close", "M6 6 L18 18", "M18 6 L6 18")
    val Search by line("search", "M10.5 4 A6.5 6.5 0 1 1 10.5 17 A6.5 6.5 0 1 1 10.5 4 Z", "M15.3 15.3 L20 20")
    val Link by line("link", "M10 14 L14 10", "M11.5 7 L13.6 4.9 A3.9 3.9 0 0 1 19.1 10.4 L17 12.5", "M12.5 17 L10.4 19.1 A3.9 3.9 0 0 1 4.9 13.6 L7 11.5")
    val Tune by line("tune", "M4 7 H13", "M18.5 7 H20", "M4 17 H5.5", "M11 17 H20", "M15.7 4.5 A2.5 2.5 0 1 1 15.7 9.5 A2.5 2.5 0 1 1 15.7 4.5 Z", "M8.3 14.5 A2.5 2.5 0 1 1 8.3 19.5 A2.5 2.5 0 1 1 8.3 14.5 Z")
    val Sort by line("sort", "M4 7 H15", "M4 12 H11", "M4 17 H8", "M18 7 V18", "M15 15.2 L18 18.2 L21 15.2")
    val More by line("more", fill = "M12 4.2 A1.7 1.7 0 1 1 12 7.6 A1.7 1.7 0 1 1 12 4.2 Z M12 10.3 A1.7 1.7 0 1 1 12 13.7 A1.7 1.7 0 1 1 12 10.3 Z M12 16.4 A1.7 1.7 0 1 1 12 19.8 A1.7 1.7 0 1 1 12 16.4 Z")
    val Play by line("play", fill = "M8 4.9 C8 4 9 3.5 9.7 4 L19.4 11 C20.1 11.5 20.1 12.5 19.4 13 L9.7 20 C9 20.5 8 20 8 19.1 Z")
    val Pause by line("pause", fill = "M7 4 H9.4 A1 1 0 0 1 10.4 5 V19 A1 1 0 0 1 9.4 20 H7 A1 1 0 0 1 6 19 V5 A1 1 0 0 1 7 4 Z M14.6 4 H17 A1 1 0 0 1 18 5 V19 A1 1 0 0 1 17 20 H14.6 A1 1 0 0 1 13.6 19 V5 A1 1 0 0 1 14.6 4 Z")
    val Next by line("next", "M18.5 5.5 V18.5", fill = "M5 6.2 C5 5.4 5.9 4.9 6.6 5.4 L14.6 11.1 C15.2 11.6 15.2 12.4 14.6 12.9 L6.6 18.6 C5.9 19.1 5 18.6 5 17.8 Z")
    val Previous by line("previous", "M5.5 5.5 V18.5", fill = "M19 6.2 C19 5.4 18.1 4.9 17.4 5.4 L9.4 11.1 C8.8 11.6 8.8 12.4 9.4 12.9 L17.4 18.6 C18.1 19.1 19 18.6 19 17.8 Z")
    val Subtitles by line("subtitles", "M5.5 5 H18.5 A2 2 0 0 1 20.5 7 V17 A2 2 0 0 1 18.5 19 H5.5 A2 2 0 0 1 3.5 17 V7 A2 2 0 0 1 5.5 5 Z", "M7 12 H9.5", "M12.5 12 H17", "M7 15.3 H13", "M16 15.3 H17")
    val Sound by line("sound", "M4 10 V14 H7.2 L12 18 V6 L7.2 10 Z", "M15.3 9.3 A4 4 0 0 1 15.3 14.7", "M17.9 6.7 A7.6 7.6 0 0 1 17.9 17.3")
    val Speed by line("speed", "M5.6 18 A8.5 8.5 0 1 1 18.4 18", "M12 13 L15.8 8.6", fill = "M12 11.6 A1.4 1.4 0 1 1 12 14.4 A1.4 1.4 0 1 1 12 11.6 Z")
    val Lock by line("lock", "M7 11 H17 A1.5 1.5 0 0 1 18.5 12.5 V18.5 A1.5 1.5 0 0 1 17 20 H7 A1.5 1.5 0 0 1 5.5 18.5 V12.5 A1.5 1.5 0 0 1 7 11 Z", "M8.3 11 V7.7 A3.7 3.7 0 0 1 15.7 7.7 V11")
    val Fit by line("fit", "M4 9 V6.5 A1.5 1.5 0 0 1 5.5 5 H8.5", "M15.5 5 H18.5 A1.5 1.5 0 0 1 20 6.5 V9", "M20 15 V17.5 A1.5 1.5 0 0 1 18.5 19 H15.5", "M8.5 19 H5.5 A1.5 1.5 0 0 1 4 17.5 V15")
    val Rotate by line("rotate", "M19.5 12 A7.5 7.5 0 1 1 16.6 6.1", "M17.3 2.8 L17 6.6 L13.2 6.3")
    val Pip by line("pip", "M5.5 5 H18.5 A2 2 0 0 1 20.5 7 V17 A2 2 0 0 1 18.5 19 H5.5 A2 2 0 0 1 3.5 17 V7 A2 2 0 0 1 5.5 5 Z", fill = "M12.6 11.5 H17 A1 1 0 0 1 18 12.5 V15.5 A1 1 0 0 1 17 16.5 H12.6 A1 1 0 0 1 11.6 15.5 V12.5 A1 1 0 0 1 12.6 11.5 Z")
    val Sun by line("sun", "M12 8 A4 4 0 1 1 12 16 A4 4 0 1 1 12 8 Z", "M12 3 V4.5", "M12 19.5 V21", "M3 12 H4.5", "M19.5 12 H21", "M5.6 5.6 L6.7 6.7", "M17.3 17.3 L18.4 18.4", "M18.4 5.6 L17.3 6.7", "M6.7 17.3 L5.6 18.4")
    val Moon by line("moon", "M19.5 14.2 A8 8 0 1 1 9.8 4.5 A6.4 6.4 0 0 0 19.5 14.2 Z")
    val Camera by line("camera", "M4.5 8 H7.6 L9.2 5.5 H14.8 L16.4 8 H19.5 A1.3 1.3 0 0 1 20.8 9.3 V17.7 A1.3 1.3 0 0 1 19.5 19 H4.5 A1.3 1.3 0 0 1 3.2 17.7 V9.3 A1.3 1.3 0 0 1 4.5 8 Z", "M12 10 A3.2 3.2 0 1 1 12 16.4 A3.2 3.2 0 1 1 12 10 Z")
    val Loop by line("loop", "M6.5 8 H15.5 A3.5 3.5 0 0 1 19 11.5 V12", "M17.5 16 H8.5 A3.5 3.5 0 0 1 5 12.5 V12", "M9 5.3 L6.2 8 L9 10.7", "M15 13.3 L17.8 16 L15 18.7")
    val Chip by line("chip", "M8 6.5 H16 A1.5 1.5 0 0 1 17.5 8 V16 A1.5 1.5 0 0 1 16 17.5 H8 A1.5 1.5 0 0 1 6.5 16 V8 A1.5 1.5 0 0 1 8 6.5 Z", "M9.5 3.5 V6", "M14.5 3.5 V6", "M9.5 18 V20.5", "M14.5 18 V20.5", "M3.5 9.5 H6", "M3.5 14.5 H6", "M18 9.5 H20.5", "M18 14.5 H20.5")
    val Folder by line("folder", "M3.5 7.5 A1.5 1.5 0 0 1 5 6 H9 L11 8.2 H19 A1.5 1.5 0 0 1 20.5 9.7 V17 A1.5 1.5 0 0 1 19 18.5 H5 A1.5 1.5 0 0 1 3.5 17 Z", "M12 11 V15.6", "M9.7 13.3 H14.3")
    val Dir by line("dir", "M3.5 7.5 A1.5 1.5 0 0 1 5 6 H9 L11 8.2 H19 A1.5 1.5 0 0 1 20.5 9.7 V17 A1.5 1.5 0 0 1 19 18.5 H5 A1.5 1.5 0 0 1 3.5 17 Z")
    val List by line("list", "M9 6.5 H20", "M9 12 H20", "M9 17.5 H20", "M4.2 6.5 H5", "M4.2 12 H5", "M4.2 17.5 H5")
    val Check by line("check", "M5 12.5 L10 17.3 L19 7")
    val Plus by line("plus", "M12 5.5 V18.5", "M5.5 12 H18.5")
    val Minus by line("minus", "M5.5 12 H18.5")
    val Share by line("share", "M12 4 V14.5", "M8 7.8 L12 4 L16 7.8", "M6 11.5 V18.5 A1.5 1.5 0 0 0 7.5 20 H16.5 A1.5 1.5 0 0 0 18 18.5 V11.5")
    val Bin by line("bin", "M4.5 7 H19.5", "M9 7 V4.8 H15 V7", "M6.5 7 L7.4 18.6 A1.5 1.5 0 0 0 8.9 20 H15.1 A1.5 1.5 0 0 0 16.6 18.6 L17.5 7")
    val Info by line("info", "M12 3.8 A8.2 8.2 0 1 1 12 20.2 A8.2 8.2 0 1 1 12 3.8 Z", "M12 11.2 V16", fill = "M12 7.1 A1.1 1.1 0 1 1 12 9.3 A1.1 1.1 0 1 1 12 7.1 Z")
    val Restart by line("restart", "M4.5 12 A7.5 7.5 0 1 0 7.4 6.1", "M6.7 2.8 L7 6.6 L10.8 6.3")
    val Wand by line("wand", "M4.5 19.5 L14.5 9.5", "M17.5 3.5 V7.5", "M15.5 5.5 H19.5", "M19 12 V15", "M17.5 13.5 H20.5", "M8.5 4 V7", "M7 5.5 H10")
    val Shuffle by line("shuffle", "M4 7 H7.5 L15.5 17 H20", "M4 17 H7.5 L9.8 14.1", "M13.2 9.9 L15.5 7 H20", "M17.5 4.5 L20 7 L17.5 9.5", "M17.5 14.5 L20 17 L17.5 19.5")
    val Repeat by line("repeat", "M4.5 11.5 V9.5 A3 3 0 0 1 7.5 6.5 H19", "M16.5 4 L19 6.5 L16.5 9", "M19.5 12.5 V14.5 A3 3 0 0 1 16.5 17.5 H5", "M7.5 15 L5 17.5 L7.5 20")
    val RepeatOne by line("repeat-one", "M4.5 11.5 V9.5 A3 3 0 0 1 7.5 6.5 H19", "M16.5 4 L19 6.5 L16.5 9", "M19.5 12.5 V14.5 A3 3 0 0 1 16.5 17.5 H5", "M7.5 15 L5 17.5 L7.5 20", "M11.2 10.8 L12.4 10 V14")
    val StepOn by line("step-on", "M5 5.5 V18.5", "M9 5.5 V18.5", fill = "M12.5 7 C12.5 6.2 13.4 5.7 14 6.2 L20 11.2 C20.5 11.6 20.5 12.4 20 12.8 L14 17.8 C13.4 18.3 12.5 17.8 12.5 17 Z")
    val StepBack by line("step-back", "M19 5.5 V18.5", "M15 5.5 V18.5", fill = "M11.5 7 C11.5 6.2 10.6 5.7 10 6.2 L4 11.2 C3.5 11.6 3.5 12.4 4 12.8 L10 17.8 C10.6 18.3 11.5 17.8 11.5 17 Z")
    val Mirror by line("mirror", "M12 4 V20", "M8.5 7.5 V16.5 L3.5 16.5 Z", "M15.5 7.5 V16.5 L20.5 16.5 Z")
    val Upside by line("upside", "M4 12 H20", "M7.5 8.5 H16.5 L16.5 3.5 Z", "M7.5 15.5 H16.5 L16.5 20.5 Z")
    val Zoom by line("zoom", "M10.5 4 A6.5 6.5 0 1 1 10.5 17 A6.5 6.5 0 1 1 10.5 4 Z", "M15.3 15.3 L20 20", "M10.5 8 V13", "M8 10.5 H13")
    val Ears by line("ears", "M4.5 15 V12 A7.5 7.5 0 0 1 19.5 12 V15", "M4.5 14 H7 V19 H6 A1.5 1.5 0 0 1 4.5 17.5 Z", "M19.5 14 H17 V19 H18 A1.5 1.5 0 0 0 19.5 17.5 Z")
    val Bars by line("bars", "M5 19 V12", "M10 19 V6", "M15 19 V9.5", "M20 19 V4")
    val Leap by line("leap", "M4 12 A8 8 0 1 1 7 18.2", "M4.8 7.2 L4 12 L8.6 11", "M10 10 L14 12 L10 14.5")
    val Grid by line("grid", "M5 5 H10 V10 H5 Z", "M14 5 H19 V10 H14 Z", "M5 14 H10 V19 H5 Z", "M14 14 H19 V19 H14 Z")
    val Branch by line("branch", "M6 4 V17.5 H11", "M6 9 H11", "M14 7 H19.5 V11 H14 Z", "M14 15.5 H19.5 V19.5 H14 Z")
    val Reels by line("reels", "M4 7 H14", "M4 12 H14", "M4 17 H10", fill = "M15.5 13.2 C15.5 12.5 16.2 12.1 16.8 12.5 L20.6 15.3 C21.1 15.6 21.1 16.4 20.6 16.7 L16.8 19.5 C16.2 19.9 15.5 19.5 15.5 18.8 Z")
    val Clock by line("clock", "M12 4 A8 8 0 1 1 12 20 A8 8 0 1 1 12 4 Z", "M12 7.8 V12 L15 14")
    val Server by line("server", "M5.5 4.5 H18.5 A1.2 1.2 0 0 1 19.7 5.7 V10 A1.2 1.2 0 0 1 18.5 11.2 H5.5 A1.2 1.2 0 0 1 4.3 10 V5.7 A1.2 1.2 0 0 1 5.5 4.5 Z", "M5.5 12.8 H18.5 A1.2 1.2 0 0 1 19.7 14 V18.3 A1.2 1.2 0 0 1 18.5 19.5 H5.5 A1.2 1.2 0 0 1 4.3 18.3 V14 A1.2 1.2 0 0 1 5.5 12.8 Z", "M8 7.8 H8.1", "M8 16.2 H8.1")
    val Pencil by line("pencil", "M5 19 L5.8 15.4 L15.6 5.6 A1.8 1.8 0 0 1 18.4 8.4 L8.6 18.2 Z", "M13.8 7.4 L16.6 10.2")
    val Copy by line("copy", "M9 8.5 H18 A1.3 1.3 0 0 1 19.3 9.8 V18.7 A1.3 1.3 0 0 1 18 20 H9 A1.3 1.3 0 0 1 7.7 18.7 V9.8 A1.3 1.3 0 0 1 9 8.5 Z", "M16 5.3 V5.3 A1.3 1.3 0 0 0 14.7 4 H6 A1.3 1.3 0 0 0 4.7 5.3 V14 A1.3 1.3 0 0 0 6 15.3")
    val Move by line("move", "M4 12 H19", "M13.5 6.5 L19 12 L13.5 17.5")
    val Letters by line("letters", "M3.5 18 L8.5 6 L13.5 18", "M5.3 14 H11.7", "M20.5 12 V18", "M17.8 12 A3 3 0 1 1 17.8 18 A3 3 0 1 1 17.8 12 Z")
    val Up by line("up", "M6 14.5 L12 8.5 L18 14.5")
    val Down by line("down", "M6 9.5 L12 15.5 L18 9.5")
    val On by line("on", "M9.5 5 L16.5 12 L9.5 19")
    val Shape by line("shape", "M4.5 6.5 H19.5 V17.5 H4.5 Z", "M8 14 V10", "M16 10 V14")
}
