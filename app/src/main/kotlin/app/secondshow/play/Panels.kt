package app.secondshow.play

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.secondshow.App
import app.secondshow.BuildConfig
import app.secondshow.data.Channels
import app.secondshow.data.Desk
import app.secondshow.data.Edge
import app.secondshow.data.Lean
import app.secondshow.data.Watching
import app.secondshow.model.clock
import app.secondshow.ui.Chips
import app.secondshow.ui.Choices
import app.secondshow.ui.Colours
import app.secondshow.ui.Hint
import app.secondshow.ui.Icons
import app.secondshow.ui.Key
import app.secondshow.ui.Line
import app.secondshow.ui.LocalHouse
import app.secondshow.ui.LocalPrint
import app.secondshow.ui.Section
import app.secondshow.ui.Slide
import app.secondshow.ui.Switch
import app.secondshow.ui.Words
import app.secondshow.ui.speedName
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun Panels(panel: Panel, app: App, activity: PlayerActivity, now: Now, position: () -> Long, go: (Panel?) -> Unit) = when (panel) {
    Panel.Subtitles -> SubtitlePanel(app, now, go)
    Panel.Words -> WordsPanel(app)
    Panel.Picture -> PicturePanel(app, now)
    Panel.Shape -> ShapePanel(app, activity.screen)
    Panel.Engine -> EnginePanel(app, activity, now)
    Panel.Sound -> SoundPanel(app, now)
    Panel.Speed -> SpeedPanel(app, now)
    Panel.More -> MorePanel(app, activity, now, position, go)
    Panel.Chapters -> ChapterPanel(app, now, position) { go(null) }
    Panel.Queue -> QueuePanel(app, now) { go(null) }
    Panel.Facts -> FactsPanel(app, activity, now)
    Panel.Sleep -> SleepPanel(app) { go(null) }
}

@Composable
fun Page(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) { content() }

private fun offset(ms: Int): String = if (ms == 0) "in step" else (if (ms > 0) "+" else "−") + "${kotlin.math.abs(ms) / 1000}.${(kotlin.math.abs(ms) % 1000 / 10).toString().padStart(2, '0')} s"

@Composable
private fun SubtitlePanel(app: App, now: Now, go: (Panel?) -> Unit) = Page {
    val scope = rememberCoroutineScope()
    val play = app.playback
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> scope.launch { uris.forEach { play.addSubtitle(it) } } }
    Section("Subtitles")
    val main = now.subtitles.firstOrNull { it.selected && !it.second }
    Line("Off", chosen = main == null) { play.pickSubtitle(null) }
    now.subtitles.forEach { t -> Line(t.label, detail = t.detail.ifEmpty { null }, chosen = t.id == main?.id) { play.pickSubtitle(t.id) } }
    Line("Add a file", detail = "SRT, ASS or VTT", icon = Icons.Plus) { runCatching { pick.launch(arrayOf("*/*")) } }
    if (main != null && now.subtitles.size > 1) {
        Section("A second one, at the same time")
        val second = now.subtitles.firstOrNull { it.second }
        Line("None", chosen = second == null) { play.pickSecond(null) }
        now.subtitles.filter { it.id != main.id }.forEach { t -> Line(t.label, detail = t.detail.ifEmpty { null }, chosen = t.id == second?.id) { play.pickSecond(t.id) } }
        if (second != null) {
            val under by app.prefs.secondUnder.live.collectAsState()
            Choices(listOf(false to "At the top", true to "Above the first"), under, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { app.prefs.secondUnder.value = it }
        }
    }
    Section("Timing")
    var delay by remember(now.film?.key) { mutableIntStateOf(play.subDelay()) }
    Slide("Earlier or later", delay / 1000f, -10f..10f, 0.05f, offset(delay), rest = 0f) { delay = Math.round(it * 20) * 50; play.subDelay(delay) }
    var speed by remember(now.film?.key) { androidx.compose.runtime.mutableFloatStateOf(play.subSpeed()) }
    Slide("Slower or faster", speed, 0.9f..1.1f, 0.001f, "%.1f%%".format(speed * 100), rest = 1f) { speed = Math.round(it * 1000) / 1000f; play.subSpeed(speed) }
    Chips(listOf(1f to "100%", 25f / 23.976f to "24 to 25 fps", 23.976f / 25f to "25 to 24 fps"), { kotlin.math.abs(it - speed) < 0.0006f }, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { speed = it; play.subSpeed(it) }
    Hint("Use the second slide when words start in step and drift away by the end.")
    Line("How they look", detail = "Font, colour, size and place", icon = Icons.Letters) { go(Panel.Words) }
}

/** The look of plain subtitles, for every film. */
@Composable
fun WordsPanel(app: App) = Page { WordsChoices(app) }

@Composable
fun WordsChoices(app: App) {
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val wide = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
    Section("How subtitles look")
    val size by prefs.subSize.live.collectAsState()
    Slide("Size", size, 0.5f..2.5f, 0.05f, "${Math.round(size * 100)}%", rest = 1f) { prefs.subSize.value = it }
    val lift by prefs.subLift.live.collectAsState()
    Slide("Height", lift, 0f..0.85f, 0.01f, "${Math.round(lift * 100)}%") { prefs.subLift.value = it }
    var fonts by remember { mutableStateOf(app.playback.setup.fonts.listFiles()?.sortedBy { it.name }.orEmpty()) }
    val font by prefs.subFont.live.collectAsState()
    val addFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            uris.forEach { u ->
                runCatching {
                    val raw = context.contentResolver.openInputStream(u)!!.use { it.readBytes() }
                    val name = FontFiles.family(raw) ?: return@runCatching
                    val file = java.io.File(app.playback.setup.fonts, name.replace(Regex("[^A-Za-z0-9 _-]"), "_") + "-" + Integer.toHexString(raw.contentHashCode()).take(4) + ".ttf")
                    file.writeBytes(raw)
                    android.graphics.Typeface.createFromFile(file)
                    prefs.subFont.value = file.path
                }
            }
            fonts = app.playback.setup.fonts.listFiles()?.sortedBy { it.name }.orEmpty()
        }
    }
    Words("Font", LocalPrint.current.title, Modifier.padding(start = 20.dp, top = 8.dp))
    Chips(listOf("" to "The phone's") + fonts.map { it.path to it.name.substringBeforeLast('-').substringBeforeLast(".ttf") } + ("+" to "Add a font"), { it == font }, wide, onHold = { p ->
        fonts.firstOrNull { it.path == p }?.let { it.delete(); if (font == p) prefs.subFont.value = ""; fonts = fonts - it }
    }) { if (it == "+") runCatching { addFont.launch(arrayOf("*/*")) } else prefs.subFont.value = it }
    if (fonts.isNotEmpty()) Hint("Hold a font to take it away.")
    val bold by prefs.subBold.live.collectAsState()
    Switch("Bold", bold) { prefs.subBold.value = it }
    val italic by prefs.subItalic.live.collectAsState()
    Switch("Slanted", italic) { prefs.subItalic.value = it }
    val lean by prefs.subLean.live.collectAsState()
    Choices(listOf(Lean.Left to "Left", Lean.Middle to "Middle", Lean.Right to "Right"), lean, wide) { prefs.subLean.value = it }
    val colour by prefs.subColour.live.collectAsState()
    Colours("Words", colour) { prefs.subColour.value = it }
    val edge by prefs.subEdge.live.collectAsState()
    Spacer(Modifier.height(8.dp))
    Choices(listOf(Edge.Outline to "Outline", Edge.Shadow to "Shadow", Edge.Box to "Box", Edge.None to "Bare"), edge, wide) { prefs.subEdge.value = it }
    if (edge == Edge.Outline || edge == Edge.Shadow) {
        val width by prefs.subEdgeWidth.live.collectAsState()
        Slide(if (edge == Edge.Outline) "Outline" else "Shadow", width, 0.2f..3f, 0.1f, "${Math.round(width * 100)}%", rest = 1f) { prefs.subEdgeWidth.value = it }
        val c by prefs.subEdgeColour.live.collectAsState()
        Colours(if (edge == Edge.Outline) "Outline colour" else "Shadow colour", c) { prefs.subEdgeColour.value = it }
    }
    if (edge == Edge.Box) {
        val c by prefs.subBoxColour.live.collectAsState()
        Colours("Box colour", c) { prefs.subBoxColour.value = it }
        Slide("How solid", (c ushr 24) / 255f, 0.1f..1f, 0.05f, "${Math.round((c ushr 24) / 2.55f)}%") { prefs.subBoxColour.value = c and 0xFFFFFF or (Math.round(it * 255) shl 24) }
    }
    val plain by prefs.subPlain.live.collectAsState()
    Switch("Give styled subtitles this look too", plain, detail = "ASS subtitles lose their own fonts, colours and places") { prefs.subPlain.value = it; app.playback.plainWords() }
    Hint("Styled and picture subtitles otherwise keep the look their film gave them.")
}

@Composable
private fun SoundPanel(app: App, now: Now) = Page {
    val prefs = app.prefs
    val play = app.playback
    Section("Sound")
    if (now.audio.isEmpty()) Words("This film has no sound.", LocalPrint.current.body, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = LocalHouse.current.dim)
    now.audio.forEach { t -> Line(t.label, detail = t.detail.ifEmpty { null }, chosen = t.selected) { play.pickAudio(t.id) } }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { play.addSound(uri) } }
    Line("Add a sound file", detail = "Another language or a commentary, in a file of its own", icon = Icons.Plus) { runCatching { pick.launch(arrayOf("audio/*", "video/*", "application/octet-stream")) } }
    if (play.desk.available) {
        val desk by prefs.desk.live.collectAsState()
        Spacer(Modifier.height(10.dp))
        Choices(listOf(Desk.Plain to "As made", Desk.Voices to "Clear voices", Desk.Night to "Night"), desk, Modifier.padding(horizontal = 20.dp)) { prefs.desk.value = it; play.applyDesk() }
        Words(
            when (desk) {
                Desk.Plain -> "The sound as the film made it."
                Desk.Voices -> "Speech comes forward, rumble steps back."
                Desk.Night -> "Loud parts go quiet and whispers come up. Evens out films that swing between the two."
            },
            LocalPrint.current.small, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = LocalHouse.current.dim,
        )
        val bass by prefs.bass.live.collectAsState()
        Slide("Bass", bass, -10f..10f, 1f, db(bass), rest = 0f) { prefs.bass.value = it; play.applyDesk() }
        val treble by prefs.treble.live.collectAsState()
        Slide("Treble", treble, -10f..10f, 1f, db(treble), rest = 0f) { prefs.treble.value = it; play.applyDesk() }
    }
    val channels by prefs.channels.live.collectAsState()
    Section("Which ear")
    Choices(listOf(Channels.Film to "As made", Channels.Mono to "One for both", Channels.Stereo to "Two", Channels.Swapped to "Swapped"), channels, Modifier.padding(horizontal = 20.dp)) { prefs.channels.value = it; play.mpvLive { play.setup.sound() } }
    Section("Timing")
    var late by remember(now.film?.key) { mutableIntStateOf(play.audioDelay()) }
    Slide("Earlier or later", late / 1000f, -2f..2f, 0.05f, offset(late), rest = 0f) { late = Math.round(it * 20) * 50; play.audioDelay(late) }
    val silence by prefs.skipSilence.live.collectAsState()
    Switch("Skip silence", silence, detail = "Jumps over quiet gaps in talks and lessons") { play.skipSilence(it) }
}

private fun db(v: Float) = if (v == 0f) "0 dB" else (if (v > 0) "+" else "−") + "${kotlin.math.abs(v).toInt()} dB"

@Composable
private fun SpeedPanel(app: App, now: Now) = Page {
    val prefs = app.prefs
    Section("Speed")
    Slide("Playing at", now.speed, 0.25f..4f, 0.05f, speedName(now.speed), rest = 1f) { app.playback.speed(it) }
    val text by prefs.speeds.live.collectAsState()
    val speeds = text.split(',').mapNotNull { it.toFloatOrNull() }.distinct().sorted()
    Chips(speeds.map { it to speedName(it) }, { it == now.speed }, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), onHold = { v -> if (speeds.size > 1) prefs.speeds.value = (speeds - v).joinToString(",") }) { app.playback.speed(it) }
    if (now.speed !in speeds) Line("Keep ${speedName(now.speed)} in this row", icon = Icons.Plus) { prefs.speeds.value = (speeds + now.speed).sorted().joinToString(",") } else Hint("Hold a speed to take it out of the row.")
    val pitch by prefs.keepPitch.live.collectAsState()
    Switch("Keep voices at their own pitch", pitch) { app.playback.keepPitch(it) }
    val keep by prefs.keepSpeed.live.collectAsState()
    Switch("Keep this speed for every film", keep) { prefs.keepSpeed.value = it }
    val hold by prefs.holdSpeed.live.collectAsState()
    Slide("While holding a finger down", hold, 1.25f..4f, 0.25f, speedName(hold)) { prefs.holdSpeed.value = it }
}

@Composable
private fun MorePanel(app: App, activity: PlayerActivity, now: Now, position: () -> Long, go: (Panel?) -> Unit) = Page {
    val play = app.playback
    Section(now.film?.name?.title ?: "More")
    Line("Start again", icon = Icons.Restart) { play.startOver(); go(null) }
    if (now.chapters.isNotEmpty()) Line("Chapters", detail = "${now.chapters.size} in this film", icon = Icons.List) { go(Panel.Chapters) }
    if (now.hasNext || play.queued.size > 1) Line("Up next", detail = "${play.queued.size} in this folder", icon = Icons.Next) { go(Panel.Queue) }
    Line(
        when { now.loop == null -> "Loop a part"; now.loop.second == null -> "End the loop here"; else -> "Stop looping" },
        detail = now.loop?.let { (a, b) -> clock(a) + (b?.let { " to " + clock(it) } ?: " to …") }, icon = Icons.Loop,
    ) { play.loop(); go(null) }
    Line("Picture and Anime4K", detail = "Colours, sharper anime, mirror", icon = Icons.Wand) { go(Panel.Picture) }
    Line("Shape and zoom", icon = Icons.Shape) { go(Panel.Shape) }
    if (Build.VERSION.SDK_INT >= 29) {
        Line("Save this frame", detail = "To Pictures", icon = Icons.Camera) { go(null); activity.saveFrame(false) }
        if (now.subtitles.any { it.selected }) Line("Save it with its subtitles", icon = Icons.Subtitles) { go(null); activity.saveFrame(true) }
    }
    Line("One frame on", detail = "Stops the film and moves it by a single frame", icon = Icons.StepOn) { play.step(true) }
    Line("One frame back", icon = Icons.StepBack) { play.step(false) }
    Line("Sound only", detail = "Puts the film away and keeps playing", icon = Icons.Ears) { go(null); activity.ears() }
    val asleep by play.sleepAt.collectAsState()
    Line("Sleep timer", detail = asleep?.let { if (it == 0L) "At the end of this film" else "Stops at " + android.text.format.DateFormat.getTimeFormat(activity).format(it) }, icon = Icons.Moon) { go(Panel.Sleep) }
    Line("Engine", detail = when (now.facts.way) { Way.Mpv -> "mpv plays this film"; Way.Chip -> "The video chip plays this film"; else -> "This film plays in software" }, icon = Icons.Chip) { go(Panel.Engine) }
    Line("Playback check", detail = "What your phone is doing with this film", icon = Icons.Bars) { go(Panel.Facts) }
}

@Composable
private fun ChapterPanel(app: App, now: Now, position: () -> Long, done: () -> Unit) {
    val at = now.chapters.indexOfLast { it.startMs <= position() }
    LazyColumn(state = rememberLazyListState((at - 2).coerceAtLeast(0)), modifier = Modifier.navigationBarsPadding()) {
        item { Section("Chapters") }
        itemsIndexed(now.chapters) { i, c -> Line(c.title, detail = clock(c.startMs), chosen = i == at) { app.playback.player.seekTo(c.startMs); done() } }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun QueuePanel(app: App, now: Now, done: () -> Unit) {
    val list = app.playback.queued
    val at = list.indexOfFirst { it.key == now.film?.key }
    LazyColumn(state = rememberLazyListState((at - 2).coerceAtLeast(0)), modifier = Modifier.navigationBarsPadding()) {
        item { Section("Up next") }
        itemsIndexed(list) { i, f ->
            Line(listOfNotNull(f.name.episodeLabel, f.name.title).joinToString("  "), detail = f.durationMs.takeIf { it > 0 }?.let(::clock), chosen = i == at) { app.playback.jump(i); done() }
        }
        item {
            val watching by app.prefs.watching.live.collectAsState()
            Choices(listOf(Watching.Next to "Straight on", Watching.One to "Repeat this", Watching.All to "Repeat all"), watching, Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { app.playback.watching(it) }
            val mixed by app.prefs.shuffle.live.collectAsState()
            Switch("Any order", mixed) { app.playback.shuffle(it) }
            val auto by app.prefs.autoNext.live.collectAsState()
            Switch("Play the next one by itself", auto) { app.playback.autoNext(it) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SleepPanel(app: App, done: () -> Unit) = Page {
    Section("Sleep timer")
    val on by app.playback.sleepAt.collectAsState()
    Line("Off", chosen = on == null) { app.playback.sleep(null); done() }
    listOf(15, 30, 45, 60, 90).forEach { Line("$it minutes") { app.playback.sleep(it); done() } }
    Line("At the end of this film", chosen = on == 0L) { app.playback.sleep(0); done() }
}

/** The proof. Everything here is read from the phone while the film plays, and one press copies it. */
@Composable
private fun FactsPanel(app: App, activity: PlayerActivity, now: Now) = Page {
    val f = now.facts
    var watts by remember { mutableStateOf<String?>(null) }
    var dropped by remember { mutableIntStateOf(0) }
    var drawn by remember { mutableIntStateOf(0) }
    var heat by remember { mutableStateOf("") }
    LaunchedEffect(now.film?.key) {
        val manager = activity.getSystemService(BatteryManager::class.java)
        val seen = ArrayList<Float>()
        while (isActive) {
            app.playback.frames()?.let { (a, b) -> drawn = a; dropped = b }
            val b = activity.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val volts = (b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f
            val plugged = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            heat = b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it > 0 }?.let { "${it / 10}.${it % 10} °C" } ?: ""
            val raw = kotlin.math.abs(manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toFloat())
            val amps = if (raw > 20_000) raw / 1_000_000f else raw / 1000f // Some phones report thousandths, not millionths.
            if (plugged) { seen.clear(); watts = "unplug the phone to measure" } else if (raw > 0 && volts > 0) {
                seen += amps * volts
                if (seen.size > 60) seen.removeAt(0)
                watts = if (seen.size < 5) "measuring…" else "${Math.round(seen.average() * 100) / 100.0} W over ${seen.size} s"
            }
            delay(1000)
        }
    }
    @Suppress("DEPRECATION") val display = if (Build.VERSION.SDK_INT >= 30) activity.display else activity.windowManager.defaultDisplay
    val hdr = if (Build.VERSION.SDK_INT >= 34) display?.mode?.supportedHdrTypes?.toList() else @Suppress("DEPRECATION") display?.hdrCapabilities?.supportedHdrTypes?.toList()
    val rows = listOfNotNull(
        "Picture" to listOfNotNull(f.codec.ifEmpty { null }, if (f.width > 0) "${f.width}×${f.height}" else null, if (f.rate > 0) "${Math.round(f.rate * 100) / 100.0} fps" else null, f.hdr ?: "SDR").joinToString(", "),
        "Shown by" to when (f.way) { Way.Chip -> "the video chip, straight to the screen"; Way.PhoneSoftware -> "Android, in software"; Way.OwnSoftware -> "Second Show, in software"; Way.Mpv -> "mpv, redrawing every frame"; null -> "nothing yet" },
        "Decoder" to f.decoder.ifEmpty { "none" },
        "Read by" to if (f.ffmpegReader) "FFmpeg" else "Android",
        "Sound" to f.audio.ifEmpty { "none" },
        "Sound decoder" to f.audioDecoder.ifEmpty { "none" },
        "First picture" to if (f.firstFrameMs >= 0) "after ${f.firstFrameMs} ms" else "not yet",
        "Frames" to "$drawn shown, $dropped dropped",
        "Screen" to "${Math.round(display?.refreshRate ?: 0f)} Hz, " + if (hdr.isNullOrEmpty()) "no HDR" else "HDR: " + hdr.joinToString { when (it) { 1 -> "Dolby Vision"; 2 -> "HDR10"; 3 -> "HLG"; 4 -> "HDR10+"; else -> "$it" } },
        "Power now" to (watts ?: "not reported by this phone"),
        heat.takeIf { it.isNotEmpty() }?.let { "Battery" to it },
        "Phone" to "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
        "App" to BuildConfig.VERSION_NAME,
    )
    Section("Playback check")
    rows.forEach { (k, v) ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp), verticalAlignment = Alignment.Top) {
            Words(k, LocalPrint.current.small, Modifier.weight(0.38f), color = LocalHouse.current.dim)
            Words(v, LocalPrint.current.small, Modifier.weight(0.62f))
        }
    }
    Key("Copy it", Modifier.padding(horizontal = 20.dp, vertical = 14.dp).fillMaxWidth()) {
        val text = "Second Show playback check\n" + rows.joinToString("\n") { "${it.first}: ${it.second}" }
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Playback check", text))
        app.playback.note("Copied")
    }
}
