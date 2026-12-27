package app.secondshow

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.secondshow.data.Look
import app.secondshow.data.Prefs
import app.secondshow.ui.MatineeHouse
import app.secondshow.ui.Print
import app.secondshow.ui.SecondShowHouse
import app.secondshow.ui.SecondShowTheme
import app.secondshow.ui.painted

val HousePrint = Print(
    poster = FontFamily(Font(R.font.league_gothic)),
    text = FontFamily(
        Font(R.font.hanken_regular, FontWeight.Normal),
        Font(R.font.hanken_medium, FontWeight.Medium),
        Font(R.font.hanken_semibold, FontWeight.SemiBold),
    ),
)

@Composable
fun Prefs.dark(): Boolean {
    val look by look.live.collectAsState()
    return when (look) {
        Look.Phone -> isSystemInDarkTheme()
        Look.Matinee -> false
        Look.SecondShow -> true
    }
}

/** The house in the colours its owner chose: real black, or the phone's own. */
@Composable
fun House(dark: Boolean, content: @Composable () -> Unit) {
    val prefs = (androidx.compose.ui.platform.LocalContext.current.applicationContext as App).prefs
    val black by prefs.black.live.collectAsState()
    val hue by prefs.paint.live.collectAsState()
    val phone by prefs.phoneColours.live.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var house = if (dark) SecondShowHouse else MatineeHouse
    if (hue >= 0) house = painted(house, hue)
    if (phone && android.os.Build.VERSION.SDK_INT >= 31) {
        fun c(id: Int) = androidx.compose.ui.graphics.Color(context.getColor(id))
        house = if (dark) house.copy(
            hall = c(android.R.color.system_neutral1_900), seat = c(android.R.color.system_neutral1_800), rail = c(android.R.color.system_neutral2_700), ink = c(android.R.color.system_neutral1_50),
            dim = c(android.R.color.system_neutral2_200), lamp = c(android.R.color.system_accent1_200), onLamp = c(android.R.color.system_accent1_900),
        ) else house.copy(
            hall = c(android.R.color.system_neutral1_50), seat = c(android.R.color.system_neutral1_10), rail = c(android.R.color.system_neutral2_200), ink = c(android.R.color.system_neutral1_900),
            dim = c(android.R.color.system_neutral2_700), lamp = c(android.R.color.system_accent1_600), onLamp = c(android.R.color.system_neutral1_10),
        )
    }
    if (dark && black) house = house.copy(hall = androidx.compose.ui.graphics.Color.Black)
    SecondShowTheme(house, HousePrint, content)
}
