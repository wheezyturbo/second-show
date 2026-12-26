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

@Composable
fun House(dark: Boolean, content: @Composable () -> Unit) = SecondShowTheme(if (dark) SecondShowHouse else MatineeHouse, HousePrint, content)
