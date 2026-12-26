package app.secondshow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.secondshow.data.Leaving
import app.secondshow.data.Look
import app.secondshow.data.Setting
import app.secondshow.ui.Choices
import app.secondshow.ui.IconKey
import app.secondshow.ui.Icons
import app.secondshow.ui.Line
import app.secondshow.ui.LocalHouse
import app.secondshow.ui.LocalPrint
import app.secondshow.ui.Section
import app.secondshow.ui.Slide
import app.secondshow.ui.Switch
import app.secondshow.ui.Words
import app.secondshow.ui.speedName

@Composable
private fun Toggle(title: String, setting: Setting<Boolean>, detail: String? = null) {
    val on by setting.live.collectAsState()
    Switch(title, on, detail = detail) { setting.value = it }
}

@Composable
fun SettingsPage(app: App, pad: PaddingValues, onBack: () -> Unit, onAskNotify: () -> Unit) {
    val prefs = app.prefs
    val print = LocalPrint.current
    val house = LocalHouse.current
    var licences by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(house.hall).verticalScroll(rememberScrollState()).padding(top = pad.calculateTopPadding() + 10.dp, bottom = pad.calculateBottomPadding() + 32.dp).widthIn(max = 640.dp)) {
        IconKey(Icons.Back, "Back", Modifier.padding(start = 4.dp), onClick = { if (licences) licences = false else onBack() })
        if (licences) {
            val text = LocalContext.current.let { c -> remember { runCatching { c.assets.open("licences.txt").bufferedReader().readText() }.getOrDefault("") } }
            Words("Made with", print.marquee, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            text.split("\n\n\n").forEach { Words(it, print.small, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = house.dim) }
            return@Column
        }
        Words("Settings", print.marquee, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))

        Section("House lights")
        val look by prefs.look.live.collectAsState()
        Choices(listOf(Look.Phone to "Like the phone", Look.Matinee to "Matinee (light)", Look.SecondShow to "Second show (dark)"), look, Modifier.padding(horizontal = 20.dp)) { prefs.look.value = it }

        Section("When you leave a film")
        val leaving by prefs.leaving.live.collectAsState()
        Choices(listOf(Leaving.SmallWindow to "Small window", Leaving.KeepSound to "Keep the sound", Leaving.Pause to "Pause"), leaving, Modifier.padding(horizontal = 20.dp)) {
            prefs.leaving.value = it
            if (it == Leaving.KeepSound) onAskNotify()
        }
        val auto by prefs.autoNext.live.collectAsState()
        Switch("Play the next one by itself", auto, Modifier.padding(top = 6.dp)) { app.playback.autoNext(it) }

        Section("Fingers on the film")
        Toggle("Swipe across to move through it", prefs.swipeSeek)
        Toggle("Swipe up the left side for brightness", prefs.swipeLight, "Goes darker than the phone's own lowest")
        Toggle("Swipe up the right side for volume", prefs.swipeLoud, "Swipe again at the top to go to double")
        Toggle("Pinch to zoom", prefs.pinch)
        Toggle("Small buzz", prefs.buzz)
        Toggle("Remember brightness", prefs.keepLight)
        val skip by prefs.skipSeconds.live.collectAsState()
        Slide("Double tap skips", skip.toFloat(), 5f..60f, 5f, "$skip s") { prefs.skipSeconds.value = Math.round(it) }
        val hold by prefs.holdSpeed.live.collectAsState()
        Slide("Hold to play at", hold, 1.25f..4f, 0.25f, speedName(hold)) { prefs.holdSpeed.value = it }

        Section("Library")
        val hidden by prefs.hiddenFolders.live.collectAsState()
        if (hidden.isNotEmpty()) Line("Bring back hidden folders", detail = if (hidden.size == 1) "1 hidden" else "${hidden.size} hidden", icon = Icons.Folder) { prefs.hiddenFolders.value = emptySet(); app.library.refresh() }
        var sure by remember { mutableStateOf(false) }
        Line(if (sure) "Tap again to forget every place" else "Forget what I've watched", detail = "Clears places and watched marks. Your films aren't touched.", icon = Icons.Bin, alarm = sure) {
            if (sure) app.history.forgetAll()
            sure = !sure
        }

        Section("About")
        Line("Made with", detail = "Second Show is free software under the GNU GPL 3", icon = Icons.Info) { licences = true }
        Words("Version ${BuildConfig.VERSION_NAME}. No ads, no accounts, no tracking. It uses the internet only when you open a link.", print.small, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = house.dim)
    }
}
