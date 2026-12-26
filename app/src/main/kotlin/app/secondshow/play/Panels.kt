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
import app.secondshow.data.Desk
import app.secondshow.model.clock
import app.secondshow.ui.Choices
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
    Panel.Subtitles -> SubtitlePanel(app, now)
    Panel.Sound -> SoundPanel(app, now)
    Panel.Speed -> SpeedPanel(app, now)
    Panel.More -> MorePanel(app, activity, now, position, go)
    Panel.Chapters -> ChapterPanel(app, now, position) { go(null) }
    Panel.Queue -> QueuePanel(app, now) { go(null) }
    Panel.Facts -> FactsPanel(app, activity, now)
    Panel.Sleep -> SleepPanel(app) { go(null) }
}

@Composable
private fun Page(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) { content() }

private fun offset(ms: Int): String = if (ms == 0) "in step" else (if (ms > 0) "+" else "−") + "${kotlin.math.abs(ms) / 1000}.${(kotlin.math.abs(ms) % 1000 / 10).toString().padStart(2, '0')} s"

@Composable
private fun SubtitlePanel(app: App, now: Now) = Page {
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { app.playback.addSubtitle(uri) } }
    Section("Subtitles")
    Line("Off", chosen = now.subtitles.none { it.selected }) { app.playback.pickSubtitle(null) }
    now.subtitles.forEach { t -> Line(t.label, detail = t.detail.ifEmpty { null }, chosen = t.selected) { app.playback.pickSubtitle(t.id) } }
    Line("Add a file", detail = "SRT, ASS or VTT", icon = Icons.Plus) { runCatching { pick.launch(arrayOf("*/*")) } }
    var delay by remember(now.film?.key) { mutableIntStateOf(app.playback.subDelay()) }
    Slide("Timing", delay / 1000f, -10f..10f, 0.05f, offset(delay), rest = 0f) { delay = Math.round(it * 20) * 50; app.playback.subDelay(delay) }
    val size by prefs.subSize.live.collectAsState()
    Slide("Size", size, 0.5f..2.2f, 0.05f, "${Math.round(size * 100)}%", rest = 1f) { prefs.subSize.value = it }
    val lift by prefs.subLift.live.collectAsState()
    Slide("Height", lift, 0f..0.4f, 0.01f, "${Math.round(lift * 100)}%") { prefs.subLift.value = it }
    val box by prefs.subBox.live.collectAsState()
    Switch("Dark box behind words", box) { prefs.subBox.value = it }
    val bold by prefs.subBold.live.collectAsState()
    Switch("Bold", bold) { prefs.subBold.value = it }
    Words("Styled and picture subtitles keep the look their film gave them.", LocalPrint.current.small, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = LocalHouse.current.dim)
}

@Composable
private fun SoundPanel(app: App, now: Now) = Page {
    val prefs = app.prefs
    val play = app.playback
    Section("Sound")
    if (now.audio.isEmpty()) Words("This film has no sound.", LocalPrint.current.body, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = LocalHouse.current.dim)
    now.audio.forEach { t -> Line(t.label, detail = t.detail.ifEmpty { null }, chosen = t.selected) { play.pickAudio(t.id) } }
    if (play.desk.available) {
        val desk by prefs.desk.live.collectAsState()
        Spacer(Modifier.height(10.dp))
        Choices(listOf(Desk.Plain to "As made", Desk.Voices to "Clear voices", Desk.Night to "Night"), desk, Modifier.padding(horizontal = 20.dp)) { prefs.desk.value = it; play.applyDesk() }
        Words(
            when (desk) {
                Desk.Plain -> "The sound as the film made it."
                Desk.Voices -> "Speech comes forward, rumble steps back."
                Desk.Night -> "Loud parts go quiet and whispers come up."
            },
            LocalPrint.current.small, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = LocalHouse.current.dim,
        )
        val bass by prefs.bass.live.collectAsState()
        Slide("Bass", bass, -10f..10f, 1f, db(bass), rest = 0f) { prefs.bass.value = it; play.applyDesk() }
        val treble by prefs.treble.live.collectAsState()
        Slide("Treble", treble, -10f..10f, 1f, db(treble), rest = 0f) { prefs.treble.value = it; play.applyDesk() }
    }
    var late by remember(now.film?.key) { mutableIntStateOf(play.audioDelay()) }
    Slide("Timing", late / 1000f, -2f..2f, 0.05f, offset(late), rest = 0f) { late = Math.round(it * 20) * 50; play.audioDelay(late) }
    val silence by prefs.skipSilence.live.collectAsState()
    Switch("Skip silence", silence, detail = "Jumps over quiet gaps in talks and lessons") { play.skipSilence(it) }
}

private fun db(v: Float) = if (v == 0f) "0 dB" else (if (v > 0) "+" else "−") + "${kotlin.math.abs(v).toInt()} dB"

@Composable
private fun SpeedPanel(app: App, now: Now) = Page {
    val prefs = app.prefs
    Section("Speed")
    Slide("Playing at", now.speed, 0.25f..4f, 0.05f, speedName(now.speed), rest = 1f) { app.playback.speed(it) }
    Choices(listOf(0.75f, 1f, 1.25f, 1.5f, 2f).map { it to speedName(it) }, now.speed, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { app.playback.speed(it) }
    val keep by prefs.keepSpeed.live.collectAsState()
    Switch("Keep this speed for every film", keep) { prefs.keepSpeed.value = it }
    val hold by prefs.holdSpeed.live.collectAsState()
    Slide("While holding a finger down", hold, 1.25f..4f, 0.25f, speedName(hold)) { prefs.holdSpeed.value = it }
}

@Composable
private fun MorePanel(app: App, activity: PlayerActivity, now: Now, position: () -> Long, go: (Panel?) -> Unit) = Page {
    val play = app.playback
    val scope = rememberCoroutineScope()
    Section(now.film?.name?.title ?: "More")
    Line("Start again", icon = Icons.Restart) { play.startOver(); go(null) }
    if (now.chapters.isNotEmpty()) Line("Chapters", detail = "${now.chapters.size} in this film", icon = Icons.List) { go(Panel.Chapters) }
    if (now.hasNext || play.queued.size > 1) Line("Up next", detail = "${play.queued.size} in this folder", icon = Icons.Next) { go(Panel.Queue) }
    Line(
        when { now.loop == null -> "Loop a part"; now.loop.second == null -> "End the loop here"; else -> "Stop looping" },
        detail = now.loop?.let { (a, b) -> clock(a) + (b?.let { " to " + clock(it) } ?: " to …") }, icon = Icons.Loop,
    ) { play.loop(); go(null) }
    if (Build.VERSION.SDK_INT >= 29) {
        Line("Save this frame", detail = "To Pictures", icon = Icons.Camera) {
            go(null)
            scope.launch {
                val ok = snap(activity, activity.screen.surface, now.videoWidth, now.videoHeight, now.film?.name?.title ?: "Frame", position())
                play.note(if (ok) "Frame saved to Pictures" else "This frame couldn't be saved")
            }
        }
    }
    val asleep by play.sleepAt.collectAsState()
    Line("Sleep timer", detail = asleep?.let { if (it == 0L) "At the end of this film" else "Stops at " + android.text.format.DateFormat.getTimeFormat(activity).format(it) }, icon = Icons.Moon) { go(Panel.Sleep) }
    var own by remember(now.film?.key, now.facts.way) { mutableStateOf(play.ownDecoder) }
    Switch("Play in software", own, detail = "Only if the picture looks broken. Uses more battery.") { own = it; play.decoder(it) }
    Line("Playback check", detail = "What your phone is doing with this film", icon = Icons.Chip) { go(Panel.Facts) }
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
            app.playback.player.videoDecoderCounters?.let { it.ensureUpdated(); dropped = it.droppedBufferCount; drawn = it.renderedOutputBufferCount }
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
        "Shown by" to when (f.way) { Way.Chip -> "the video chip, straight to the screen"; Way.PhoneSoftware -> "Android, in software"; Way.OwnSoftware -> "Second Show, in software"; null -> "nothing yet" },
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
