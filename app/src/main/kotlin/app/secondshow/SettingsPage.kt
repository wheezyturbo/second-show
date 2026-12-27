package app.secondshow

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.secondshow.data.Channels
import app.secondshow.data.Engine
import app.secondshow.data.Leaving
import app.secondshow.data.Look
import app.secondshow.data.Setting
import app.secondshow.library.Subtitles
import app.secondshow.play.MpvChoices
import app.secondshow.play.TurningChoice
import app.secondshow.play.WordsChoices
import app.secondshow.ui.Choices
import app.secondshow.ui.Entry
import app.secondshow.ui.GlassKey
import app.secondshow.ui.Glyph
import app.secondshow.ui.Hint
import app.secondshow.ui.IconKey
import app.secondshow.ui.Icons
import app.secondshow.ui.Key
import app.secondshow.ui.Line
import app.secondshow.ui.LocalHouse
import app.secondshow.ui.LocalPrint
import app.secondshow.ui.PaintChoice
import app.secondshow.ui.Section
import app.secondshow.ui.Slide
import app.secondshow.ui.Switch
import app.secondshow.ui.Words
import app.secondshow.ui.press
import app.secondshow.ui.speedName
import java.io.File

/** One choice in the settings. [words] are other things people might call it when they search. */
private class Option(val page: String, val title: String, val words: String = "", val show: @Composable () -> Unit)

private val wide = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)

private val pages = listOf(
    Triple("look", "Looks", Icons::Sun), Triple("play", "Playing", Icons::Play), Triple("hands", "Fingers and buttons", Icons::Tune), Triple("words", "Subtitles", Icons::Subtitles),
    Triple("sound", "Sound", Icons::Sound), Triple("library", "Library", Icons::Folder), Triple("mpv", "mpv", Icons::Chip), Triple("app", "This app", Icons::Info),
)

@Composable
fun SettingsPages(app: App, activity: MainActivity, page: String, pad: PaddingValues, onBack: () -> Unit, go: (String) -> Unit, onAskNotify: () -> Unit) {
    val print = LocalPrint.current
    val house = LocalHouse.current
    var query by remember { mutableStateOf("") }
    val options = remember { options(app, activity, go, onAskNotify) }
    val which = if (page == "mpv") "mpv" else page.removePrefix("settings").removePrefix(":")
    Column(
        Modifier.fillMaxSize().background(house.hall).verticalScroll(rememberScrollState()).imePadding()
            .padding(top = pad.calculateTopPadding() + 10.dp, bottom = pad.calculateBottomPadding() + 32.dp).widthIn(max = 640.dp),
    ) {
        IconKey(Icons.Back, "Back", Modifier.padding(start = 4.dp), onClick = onBack)
        val title = when { page == "keys" -> "Buttons on the film"; which == "made" -> "Made with"; which.startsWith("file=") -> which.removePrefix("file="); else -> pages.firstOrNull { it.first == which }?.second ?: "Settings" }
        Words(title, print.marquee, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        when {
            page == "keys" -> KeysPage(app)
            which == "made" -> {
                val text = remember { runCatching { app.assets.open("licences.txt").bufferedReader().readText() }.getOrDefault("") }
                text.split("\n\n\n").forEach { Words(it, print.small, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = house.dim) }
            }
            which.startsWith("file=") -> FileEditor(app, which.removePrefix("file="))
            which.isEmpty() -> {
                Entry(query, "Search the settings", wide) { query = it }
                val words = query.lowercase().split(' ').filter { it.isNotBlank() }
                if (words.isNotEmpty()) {
                    val hits = options.filter { o -> val t = (o.title + " " + o.words).lowercase(); words.all { it in t } }
                    if (hits.isEmpty()) Hint("No setting called that")
                    hits.groupBy { it.page }.forEach { (p, list) -> Section(pages.first { it.first == p }.second); list.forEach { it.show() } }
                } else pages.forEach { (id, name, icon) ->
                    Row(Modifier.fillMaxWidth().press(label = "Open") { go("settings:$id") }.heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(icon.get(), house.dim, size = 24.dp)
                        Column(Modifier.padding(start = 16.dp).weight(1f)) {
                            Words(name, print.title)
                            Words(options.filter { it.page == id }.take(3).joinToString(", ") { it.title.lowercase().replaceFirstChar(Char::uppercase) }, print.small, color = house.dim, lines = 1)
                        }
                        Glyph(Icons.On, house.dim, size = 18.dp)
                    }
                }
            }
            else -> options.filter { it.page == which }.forEach { it.show() }
        }
    }
}

private fun options(app: App, activity: MainActivity, go: (String) -> Unit, onAskNotify: () -> Unit): List<Option> = buildList {
    val prefs = app.prefs
    val play = app.playback
    var page = ""
    fun option(title: String, words: String = "", show: @Composable () -> Unit) = add(Option(page, title, words, show))
    fun toggle(title: String, setting: Setting<Boolean>, detail: String? = null, words: String = "", after: (Boolean) -> Unit = {}) = option(title, words + " " + detail.orEmpty()) {
        val on by setting.live.collectAsState()
        Switch(title, on, detail = detail) { setting.value = it; after(it) }
    }
    fun slide(title: String, setting: Setting<Float>, range: ClosedFloatingPointRange<Float>, step: Float, rest: Float? = null, words: String = "", after: () -> Unit = {}, say: (Float) -> String) = option(title, words) {
        val v by setting.live.collectAsState()
        Slide(title, v, range, step, say(v), rest = rest) { setting.value = it; after() }
    }
    fun whole(title: String, setting: Setting<Int>, range: ClosedFloatingPointRange<Float>, step: Float, rest: Float? = null, words: String = "", say: (Int) -> String) = option(title, words) {
        val v by setting.live.collectAsState()
        Slide(title, v.toFloat(), range, step, say(v), rest = rest) { setting.value = Math.round(it) }
    }

    page = "look"
    option("House lights", "theme dark light mode night") {
        val look by prefs.look.live.collectAsState()
        Choices(listOf(Look.Phone to "Like the phone", Look.Matinee to "Matinee (light)", Look.SecondShow to "Second show (dark)"), look, wide) { prefs.look.value = it }
    }
    toggle("Real black", prefs.black, "Dark parts switch the pixels off on OLED screens", "amoled oled theme")
    if (android.os.Build.VERSION.SDK_INT >= 31) toggle("The phone's own colours", prefs.phoneColours, "Taken from your wallpaper", "material you dynamic color theme")
    option("Colour", "color theme accent paint palette") {
        val hue by prefs.paint.live.collectAsState()
        val phone by prefs.phoneColours.live.collectAsState()
        PaintChoice(hue, phone) { prefs.phoneColours.value = false; prefs.paint.value = it }
    }
    option("How films are listed", "grid list columns thumbnails chips resolution fps size date path new label") { ShowChoices(app) }

    page = "play"
    option("When you leave a film", "background pip picture in picture small window") {
        val leaving by prefs.leaving.live.collectAsState()
        Section("When you leave a film")
        Choices(listOf(Leaving.SmallWindow to "Small window", Leaving.KeepSound to "Keep the sound", Leaving.Pause to "Pause"), leaving, wide) { prefs.leaving.value = it; if (it == Leaving.KeepSound) onAskNotify() }
    }
    option("Play the next one by itself", "autoplay next") { val on by prefs.autoNext.live.collectAsState(); Switch("Play the next one by itself", on) { play.autoNext(it) } }
    toggle("Go back to the list at the end", prefs.closeAtEnd, words = "close after end of file")
    option("Which way up", "orientation rotate landscape portrait") { Section("Which way up"); TurningChoice(prefs) }
    toggle("Jump to the exact spot", prefs.exactSeek, "Slower in files with few key pictures. Counts for mpv; the video chip always lands exactly.", "precise seeking")
    toggle("Keep the same speed for every film", prefs.keepSpeed, words = "default speed")
    whole("Counts as watched after", prefs.watchedAt, 50f..100f, 1f, 96f, "threshold finished") { "$it%" }
    toggle("Keep the screen on while paused", prefs.stayAwake)
    toggle("Remember brightness", prefs.keepLight)
    option("Zoom films start at", "default zoom") { val v by prefs.zoom.live.collectAsState(); Slide("Zoom films start at", v, 0.5f..3f, 0.05f, "${Math.round(v * 100)}%", rest = 1f) { prefs.zoom.value = it } }

    page = "hands"
    option("Move the buttons", "layout editor player controls customize") { Line("Move the buttons", detail = "Choose which stand on the film, and where", icon = Icons.Grid) { go("keys") } }
    toggle("Swipe across to move through it", prefs.swipeSeek, words = "gesture seek horizontal")
    slide("A full swipe across moves", prefs.swipeReach, 30f..600f, 10f, 120f, "sensitivity seek") { val s = Math.round(it); if (s % 60 == 0) "${s / 60} min" else "$s s" }
    toggle("Swipe up the side for brightness", prefs.swipeLight, "Goes darker than the phone's own lowest", "gesture")
    toggle("Swipe up the side for volume", prefs.swipeLoud, "Swipe again at the top to go louder than the phone", "gesture boost")
    toggle("Brightness on the right, volume on the left", prefs.swapSides, words = "swap")
    slide("How far a swipe up goes", prefs.sideReach, 0.4f..2f, 0.1f, 1f, "sensitivity") { "${Math.round(it * 100)}%" }
    toggle("Double tap the sides to skip", prefs.doubleSides)
    toggle("Double tap the middle to pause", prefs.doubleMiddle)
    whole("Double tap skips", prefs.skipSeconds, 5f..60f, 5f, 10f, "seek seconds") { "$it s" }
    whole("The long skip button skips", prefs.longSkip, 10f..180f, 5f, 85f, "custom skip intro opening") { "$it s" }
    slide("Hold to play at", prefs.holdSpeed, 1.25f..4f, 0.25f, 2f, "speed long press") { speedName(it) }
    toggle("Pinch to zoom", prefs.pinch)
    toggle("Small buzz", prefs.buzz, words = "vibration haptic")
    slide("Buttons go away after", prefs.hideAfter, 1f..10f, 0.2f, 3.2f, "hide controls delay") { "%.1f s".format(it) }
    toggle("Show the whole length, not what's left", prefs.totalTime, words = "remaining time total")
    toggle("Thin line at the foot while the buttons are away", prefs.thinLine, words = "progress bar")
    toggle("Keep the clock and battery bar", prefs.systemBars, words = "status bar system")
    toggle("Headset buttons skip inside the film", prefs.keysSkip, "Next and previous jump ahead and back instead of changing films", "media keys")

    page = "words"
    option("How subtitles look", "font size colour color outline border shadow box background bold italic position scale justification ass override") { WordsChoices(app) }
    option("Subtitle language", "preferred language") {
        Section("Languages")
        Tongue("First choice for subtitles", prefs.subLanguage)
    }
    option("Second subtitle", "dual two") {
        val under by prefs.secondUnder.live.collectAsState()
        Section("The second subtitle")
        Choices(listOf(false to "At the top", true to "Above the first"), under, wide) { prefs.secondUnder.value = it }
        Tongue("Its language, when a film has it", prefs.secondLanguage)
    }
    option("Subtitles start late by", "default delay sync") { val v by prefs.firstDelay.live.collectAsState(); Slide("Every film starts with them", v / 1000f, -5f..5f, 0.05f, if (v == 0) "in step" else "%+.2f s".format(v / 1000f), rest = 0f) { prefs.firstDelay.value = Math.round(it * 20) * 50 } }

    page = "sound"
    option("Sound language", "preferred audio language") { Tongue("First choice for sound", prefs.audioLanguage) }
    slide("Loudest a swipe can go", prefs.roof, 1f..3f, 0.25f, 2f, "volume boost cap") { "${Math.round(it * 100)}%" }
    option("Keep voices at their own pitch", "pitch correction speed") { val on by prefs.keepPitch.live.collectAsState(); Switch("Keep voices at their own pitch", on, detail = "When a film plays faster or slower") { play.keepPitch(it) } }
    option("Which ear", "channels mono stereo reversed swap") {
        val c by prefs.channels.live.collectAsState()
        Section("Which ear")
        Choices(listOf(Channels.Film to "As made", Channels.Mono to "One for both", Channels.Stereo to "Two", Channels.Swapped to "Swapped"), c, wide) { prefs.channels.value = it; play.mpvLive { play.setup.sound() } }
    }
    option("Sound starts late by", "audio delay default bluetooth sync") { val v by prefs.soundDelay.live.collectAsState(); Slide("Every film's sound", v / 1000f, -2f..2f, 0.05f, if (v == 0) "in step" else "%+.2f s".format(v / 1000f), rest = 0f) { prefs.soundDelay.value = Math.round(it * 20) * 50 } }
    option("Skip silence", "quiet gaps") { val on by prefs.skipSilence.live.collectAsState(); Switch("Skip silence", on, detail = "Jumps over quiet gaps in talks and lessons") { play.skipSilence(it) } }

    page = "library"
    toggle("Folders inside folders", prefs.tree, "Shows the phone the way its folders lie", "tree view")
    option("Hidden folders", "bring back unhide") {
        val hidden by prefs.hiddenFolders.live.collectAsState()
        if (hidden.isNotEmpty()) Line("Bring back hidden folders", detail = if (hidden.size == 1) "1 hidden" else "${hidden.size} hidden", icon = Icons.Folder) { prefs.hiddenFolders.value = emptySet(); app.library.refresh() }
    }
    option("Look through the phone again", "scan refresh rescan") { Line("Look through the phone again", detail = "For films Android hasn't noticed yet", icon = Icons.Restart) { app.library.rescan() } }
    option("Forget what I've watched", "history clear") {
        var sure by remember { mutableStateOf(false) }
        Line(if (sure) "Tap again to forget every place" else "Forget what I've watched", detail = "Clears places and watched marks. Your films aren't touched.", icon = Icons.Bin, alarm = sure) { if (sure) app.history.forgetAll(); sure = !sure }
    }
    option("Throw away saved pictures", "thumbnail cache clear") {
        var done by remember { mutableStateOf(false) }
        Line("Throw away saved pictures", detail = if (done) "Done. They are made again as you look." else "The stills in lists, and mpv's prepared shaders", icon = Icons.Bin) { app.stills.clear(); done = true }
    }

    page = "mpv"
    option("Which engine plays", "engine exoplayer decoder hardware") {
        val engine by prefs.engine.live.collectAsState()
        Section("Which engine plays")
        Line("Automatic", detail = "The video chip, and mpv only when a film needs it. Best for battery and HDR.", chosen = engine == Engine.Auto) { prefs.engine.value = Engine.Auto }
        Line("Always mpv", detail = "Your mpv.conf, scripts and shaders work on every film.", chosen = engine == Engine.Mpv) { prefs.engine.value = Engine.Mpv }
    }
    option("How mpv decodes and draws", "gpu-next vulkan profile high quality yuv420p hardware software") { MpvChoices(app) }
    option("mpv.conf, keys and scripts", "config input.conf lua") {
        Section("mpv's own files")
        Line("mpv.conf", detail = "Its settings. They win over the ones in this app.", icon = Icons.Pencil) { go("settings:file=mpv.conf") }
        Line("input.conf", detail = "What a keyboard does", icon = Icons.Pencil) { go("settings:file=input.conf") }
        var scripts by remember { mutableStateOf(play.setup.scripts.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()) }
        val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            uris.forEach { u -> runCatching { val name = Subtitles.nameOf(app, u).replace(Regex("[^A-Za-z0-9._-]"), "_"); if (name.endsWith(".lua")) { play.setup.scripts.mkdirs(); app.contentResolver.openInputStream(u)!!.use { a -> File(play.setup.scripts, name).outputStream().use { a.copyTo(it) } } } } }
            scripts = play.setup.scripts.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
            play.mpvAgain()
        }
        scripts.forEach { f -> Row(verticalAlignment = Alignment.CenterVertically) { Line(f.name, Modifier.weight(1f), detail = "Script", icon = Icons.List) { go("settings:file=scripts/${f.name}") }; IconKey(Icons.Bin, "Delete ${f.name}", tint = LocalHouse.current.dim) { f.delete(); scripts = scripts - f; play.mpvAgain() } } }
        Line("Add a script", detail = "Lua files", icon = Icons.Plus) { runCatching { add.launch(arrayOf("*/*")) } }
    }
    toggle("Write down more", prefs.chatty, "Fills the log with everything mpv says", "verbose logging debug") { play.mpvAgain() }

    page = "app"
    option("Save these settings", "export backup") {
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u -> if (u != null) runCatching { app.contentResolver.openOutputStream(u)!!.use { it.write(prefs.export().toByteArray()) } } }
        Line("Save these settings to a file", icon = Icons.Share) { runCatching { save.launch("second-show-settings.json") } }
    }
    option("Load settings", "import restore") {
        var bad by remember { mutableStateOf(false) }
        val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { val t = runCatching { app.contentResolver.openInputStream(u)!!.use { String(it.readBytes()) } }.getOrDefault(""); if (prefs.import(t)) again(activity) else bad = true } }
        Line("Load settings from a file", detail = if (bad) "That isn't a file this app saved" else null, icon = Icons.Folder) { runCatching { load.launch(arrayOf("application/json", "*/*")) } }
    }
    option("Put every setting back", "reset default") {
        var sure by remember { mutableStateOf(false) }
        Line(if (sure) "Tap again to put them all back" else "Put every setting back", detail = "Your films, places and playlists stay", icon = Icons.Restart, alarm = sure) { if (sure) { prefs.reset(); again(activity) }; sure = !sure }
    }
    option("Send me a log", "crash report debug dump logs share") {
        Line("Share the log", detail = "What the app and mpv wrote down lately. Nothing is sent by itself.", icon = Icons.List) {
            val text = Trouble.report(app)
            runCatching { activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
        }
    }
    option("New versions", "update release download github") { Line("New versions", detail = "Opens this app's page on GitHub, in your browser", icon = Icons.Restart) { page(activity, "/releases") } }
    option("Ask or tell something", "issue bug feedback help source code github") { Line("Ask for something, or report a fault", detail = "On GitHub, where the source code is too", icon = Icons.Info) { page(activity, "/issues") } }
    option("Made with", "licence license open source") { Line("Made with", detail = "Second Show is free software under the GNU GPL 3", icon = Icons.Info) { go("settings:made") } }
    option("Version") { Hint("Version ${BuildConfig.VERSION_NAME}. No ads, no accounts, no tracking. It uses the internet only for links and network folders you open.") }
}

private fun page(activity: MainActivity, what: String) {
    runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/wheezyturbo/second-show$what"))) }
}

private fun again(activity: MainActivity) {
    val i = activity.packageManager.getLaunchIntentForPackage(activity.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
    activity.startActivity(i)
    Runtime.getRuntime().exit(0)
}

/** A language someone can type any way they like: "Hindi", "hi" or "hin". */
@Composable
private fun Tongue(title: String, setting: Setting<String>) {
    val now by setting.live.collectAsState()
    var text by remember(now) { mutableStateOf(now.takeIf { it.isNotEmpty() }?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH) }.orEmpty()) }
    Words(title, LocalPrint.current.title, Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp))
    val known = remember(text) { if (text.isBlank()) "" else Subtitles.languageOf(text.trim()) }
    Row(wide) {
        Entry(text, "The phone's language", Modifier.weight(1f), androidx.compose.ui.text.input.ImeAction.Done, { if (known != null) setting.value = known }) { text = it }
        if (known != now) { Spacer(Modifier.width(8.dp)); Key("Set", main = known != null) { if (known != null) setting.value = known } }
    }
    if (known == null) Hint("I don't know that language. Try its English name.")
}

@Composable
private fun FileEditor(app: App, name: String) {
    val setup = app.playback.setup
    var text by remember(name) { mutableStateOf(setup.read(name)) }
    var saved by remember(name) { mutableStateOf(text) }
    val house = LocalHouse.current
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) runCatching { text = app.contentResolver.openInputStream(u)!!.use { String(it.readBytes()) } } }
    Hint(when { name == "mpv.conf" -> "One option to a line, like interpolation=yes. It counts whenever mpv plays, and for every film if the engine is set to Always mpv."; name == "input.conf" -> "One key to a line, like r add sub-pos -1. It counts while mpv plays."; else -> "It counts from the next film mpv plays." })
    BasicTextField(
        text, { text = it }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().background(house.seat, RoundedCornerShape(10.dp)).heightIn(min = 240.dp).padding(14.dp),
        textStyle = LocalPrint.current.body.copy(color = house.ink, fontFamily = FontFamily.Monospace, fontSize = 13.sp), cursorBrush = SolidColor(house.lamp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false, capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None),
    )
    Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Key(if (text == saved) "Saved" else "Save", Modifier.weight(1f), main = text != saved) { setup.write(name, text); saved = text; app.playback.mpvAgain() }
        Spacer(Modifier.width(10.dp))
        Key("Open a file", Modifier.weight(1f), main = false) { runCatching { load.launch(arrayOf("*/*")) } }
    }
}

/** Which buttons stand on the film, and where. Tap one to take it off or move it, tap a spare one to add it. */
@Composable
private fun KeysPage(app: App) {
    val prefs = app.prefs
    val house = LocalHouse.current
    val print = LocalPrint.current
    val rows = listOf("Top right" to prefs.topKeys, "Bottom left" to prefs.leftKeys, "Bottom right" to prefs.rightKeys)
    var held by remember { mutableStateOf<GlassKey?>(null) }
    val now = rows.map { (_, s) -> val t by s.live.collectAsState(); GlassKey.of(t) }
    fun put(row: Int, keys: List<GlassKey>) { rows[row].second.value = GlassKey.text(keys) }
    Hint(if (held == null) "Tap a button to pick it up. Then tap the place it should go." else "${held!!.label}: tap a row to put it at its end, or an arrow to move it along.")
    rows.forEachIndexed { r, (name, _) ->
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().press(label = "Put it here", enabled = true) {
                held?.let { k -> now.forEachIndexed { i, l -> if (k in l) put(i, l - k) }; put(r, (if (r < now.size) now[r] - k else emptyList()) + k); held = null }
            }.background(house.seat, RoundedCornerShape(12.dp)).padding(12.dp),
        ) {
            Words(name, print.small, color = house.dim)
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                now[r].forEach { k -> IconKey(k.icon(), k.label, tint = if (held == k) house.lamp else house.ink) { held = if (held == k) null else k } }
            }
        }
    }
    held?.let { k ->
        val r = now.indexOfFirst { k in it }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (r >= 0) {
                fun shift(by: Int) { val l = now[r].toMutableList(); val i = l.indexOf(k); if (i + by in l.indices) { l.removeAt(i); l.add(i + by, k); put(r, l) } }
                IconKey(Icons.Back, "Move left") { shift(-1) }
                IconKey(Icons.On, "Move right") { shift(1) }
                Spacer(Modifier.width(10.dp))
                if (k != GlassKey.More) Key("Take it off", main = false) { put(r, now[r] - k); held = null }
            }
        }
    }
    val spare = GlassKey.entries.filter { k -> now.none { k in it } }
    if (spare.isNotEmpty()) {
        Section("Not on the film")
        spare.forEach { k -> Line(k.label, icon = k.icon(), chosen = if (held == k) true else null) { held = if (held == k) null else k } }
    }
    Line("Put them back as they were", icon = Icons.Restart) { prefs.topKeys.value = "subtitles,sound,more"; prefs.leftKeys.value = "lock,speed"; prefs.rightKeys.value = "pip,rotate,fit"; held = null }
}
