package app.secondshow.ui

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * The house style. Everything is a quiet green hall, and the only bright things in it are
 * the tickets: thin coloured paper, one colour to a folder, printed in black.
 */
@Immutable
data class House(
    val hall: Color,
    val seat: Color,
    val rail: Color,
    val ink: Color,
    val dim: Color,
    val lamp: Color,
    val onLamp: Color,
    val alarm: Color,
    val dark: Boolean,
)

val SecondShowHouse = House(
    hall = Color(0xFF0E1512), seat = Color(0xFF17211C), rail = Color(0xFF2A3831), ink = Color(0xFFEDF2EA),
    dim = Color(0xFF9BAA9F), lamp = Color(0xFFA6D9B5), onLamp = Color(0xFF0F2419), alarm = Color(0xFFF2A49E), dark = true,
)

val MatineeHouse = House(
    hall = Color(0xFFF3F5F0), seat = Color(0xFFFFFFFF), rail = Color(0xFFD5DCD3), ink = Color(0xFF16211B),
    dim = Color(0xFF5B6A60), lamp = Color(0xFF1E5C40), onLamp = Color(0xFFF3F8F2), alarm = Color(0xFFA83732), dark = false,
)

/** The same house painted in another colour, by its place on the colour wheel. Light and dark stay as far apart as they were. */
fun painted(house: House, hue: Int): House {
    fun c(s: Float, l: Float) = Color.hsl(((hue % 360) + 360) % 360f, s, l)
    return if (house.dark) house.copy(hall = c(.18f, .07f), seat = c(.17f, .115f), rail = c(.14f, .19f), ink = c(.18f, .94f), dim = c(.10f, .67f), lamp = c(.48f, .77f), onLamp = c(.45f, .10f))
    else house.copy(hall = c(.22f, .955f), seat = Color.White, rail = c(.12f, .855f), ink = c(.22f, .11f), dim = c(.10f, .38f), lamp = c(.50f, .26f), onLamp = c(.35f, .96f))
}

/** What is printed on paper is always black, whatever the theme. */
val PaperInk = Color(0xFF16201B)
private val papers = listOf(
    Color(0xFFF1B9B8), Color(0xFFEFDB8E), Color(0xFFA9CBE2), Color(0xFFA9DBB8), Color(0xFFE4CDA9), Color(0xFFCBBEE6),
)

/** Folders that sit next to each other never share a colour. The library hands out the order. */
object PaperOrder {
    @Volatile var ranks: Map<String, Int> = emptyMap()
}

fun paperFor(id: String): Color {
    val rank = PaperOrder.ranks[id] ?: id.fold(7) { h, c -> h * 31 + c.code }.let { it xor (it ushr 11) }
    return papers[Math.floorMod(rank, papers.size)]
}

@Immutable
data class Print(val poster: FontFamily, val text: FontFamily) {
    val marquee = TextStyle(fontFamily = poster, fontSize = 42.sp, lineHeight = 44.sp, letterSpacing = 0.005.em)
    val heading = TextStyle(fontFamily = poster, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = 0.01.em)
    val title = TextStyle(fontFamily = text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp)
    val body = TextStyle(fontFamily = text, fontSize = 15.sp, lineHeight = 21.sp)
    val small = TextStyle(fontFamily = text, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 17.sp)
    val clock = TextStyle(fontFamily = text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, fontFeatureSettings = "tnum")
}

val LocalHouse = staticCompositionLocalOf { SecondShowHouse }
val LocalPrint = staticCompositionLocalOf { Print(FontFamily.Default, FontFamily.Default) }

@Composable
fun SecondShowTheme(house: House, print: Print, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalHouse provides house,
        LocalPrint provides print,
        LocalTextSelectionColors provides TextSelectionColors(house.lamp, house.lamp.copy(alpha = 0.3f)),
        content = content,
    )
}
