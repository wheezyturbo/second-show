package app.secondshow.play

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.secondshow.App
import app.secondshow.MainActivity
import app.secondshow.data.Anime
import app.secondshow.data.Deband
import app.secondshow.data.Decoding
import app.secondshow.data.Effort
import app.secondshow.data.Engine
import app.secondshow.data.Frame
import app.secondshow.data.Prefs
import app.secondshow.data.Setting
import app.secondshow.data.Turning
import app.secondshow.ui.Chips
import app.secondshow.ui.Choices
import app.secondshow.ui.Entry
import app.secondshow.ui.Hint
import app.secondshow.ui.Icons
import app.secondshow.ui.Key
import app.secondshow.ui.Line
import app.secondshow.ui.Section
import app.secondshow.ui.Slide
import app.secondshow.ui.Switch

private val row = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)

/** One press for the six slides below. Brightness, contrast, saturation, gamma, hue, sharpness. */
enum class Tint(val label: String, val b: Int, val c: Int, val s: Int, val g: Int, val h: Int, val x: Int) {
    Plain("As made", 0, 0, 0, 0, 0, 0),
    Vivid("Vivid", 0, 8, 22, 0, 0, 12),
    Warm("Warm", 0, 3, 8, 0, -4, 0),
    Cool("Cool", 0, 3, 4, 0, 5, 0),
    Soft("Soft", 3, -10, -6, 4, 0, 0),
    Deep("Deep", -4, 16, 8, -6, 0, 0),
    Bright("Bright room", 10, 6, 6, 16, 0, 0),
    Night("Late night", -14, -4, -8, 0, 0, 0),
    Crisp("Crisp", 0, 5, 0, 0, 0, 35),
    Faded("Old print", 4, -12, -28, 6, -3, 0),
    Cartoon("Cartoon", 0, 10, 26, 0, 0, 20),
    Silver("Black and white", 0, 8, -100, 0, 0, 8);

    fun matches(p: Prefs) = p.brightness.value.toInt() == b && p.contrast.value.toInt() == c && p.saturation.value.toInt() == s && p.gamma.value.toInt() == g && p.hue.value.toInt() == h && p.sharpen.value.toInt() == x
    fun put(p: Prefs) {
        p.brightness.value = b.toFloat(); p.contrast.value = c.toFloat(); p.saturation.value = s.toFloat()
        p.gamma.value = g.toFloat(); p.hue.value = h.toFloat(); p.sharpen.value = x.toFloat()
    }
}

/** Anime4K, colours and debanding. Any of them hands the film to mpv, because the chip can't repaint frames. */
@Composable
fun PicturePanel(app: App, now: Now) = Page {
    val prefs = app.prefs
    val play = app.playback
    Section("Picture")
    val anime by prefs.anime.live.collectAsState()
    val effort by prefs.effort.live.collectAsState()
    Section("Anime4K")
    Chips(Anime.entries.map { it to it.label }, { it == anime }, row) { prefs.anime.value = it; play.look() }
    Hint(
        when (anime) {
            Anime.Off -> "Sharpens drawn films while they play. Made for anime at 1080p and below."
            Anime.A -> "For most 1080p anime: brings back blurred lines."
            Anime.B -> "For 720p anime, and lines that already ring."
            Anime.C -> "For old and small films, and noisy ones."
            Anime.AA -> "A twice over. Sharpest, and the most work for the phone."
            Anime.BB -> "B twice over, softer than A+A."
            Anime.CA -> "Cleans first, then sharpens."
        } + if (anime != Anime.Off && minOf(now.videoWidth, now.videoHeight) > 1100) " This film is already bigger than your screen, so there is little for it to do." else "",
    )
    if (anime != Anime.Off) Choices(listOf(Effort.Light to "Light", Effort.Medium to "Medium", Effort.Strong to "Strong"), effort, row) { prefs.effort.value = it; play.look() }

    Section("Colours")
    val all = listOf(prefs.brightness, prefs.contrast, prefs.saturation, prefs.gamma, prefs.hue, prefs.sharpen).map { it.live.collectAsState().value }
    val tint = remember(all) { Tint.entries.firstOrNull { it.matches(prefs) } }
    Chips(Tint.entries.map { it to it.label }, { it == tint }, row) { it.put(prefs); play.picture() }
    @Composable fun part(name: String, s: Setting<Float>, from: Float = -100f) {
        val v by s.live.collectAsState()
        Slide(name, v, from..100f, 1f, "${v.toInt()}", rest = 0f) { s.value = it; play.picture() }
    }
    part("Brightness", prefs.brightness); part("Contrast", prefs.contrast); part("Colour", prefs.saturation)
    part("Gamma", prefs.gamma); part("Hue", prefs.hue); part("Sharpness", prefs.sharpen, 0f)

    Section("Smooth out bands")
    val deband by prefs.deband.live.collectAsState()
    Choices(listOf(Deband.Off to "Off", Deband.Quick to "Quick", Deband.Fine to "Fine"), deband, row) { prefs.deband.value = it; play.picture() }
    Hint("Hides the stripes in skies and shadows of squeezed films.")
    if (deband == Deband.Fine) {
        @Composable fun part(name: String, s: Setting<Int>, to: Int) {
            val v by s.live.collectAsState()
            Slide(name, v.toFloat(), 1f..to.toFloat(), 1f, "$v") { s.value = Math.round(it); play.picture() }
        }
        part("Rounds", prefs.debandRounds, 8); part("Strength", prefs.debandThreshold, 200); part("Reach", prefs.debandRange, 64); part("Grain", prefs.debandGrain, 200)
    }

    Section("Turn it round")
    val turned by play.turned.collectAsState()
    Switch("Mirror", turned.first) { play.mirror(it, turned.second) }
    Switch("Upside down", turned.second) { play.mirror(turned.first, it) }
    if (now.facts.hdr != null) Hint("While any of this is on, HDR is toned down to what a plain screen shows. Turn it all off and the video chip shows it as HDR again.")
    else Hint("Turn everything here off and the film goes back to the video chip, which uses less battery.")
}

/** What shape the picture has, and how big. */
@Composable
fun ShapePanel(app: App, screen: FilmScreen) = Page {
    val prefs = app.prefs
    Section("Shape and zoom")
    val frame by prefs.frame.live.collectAsState()
    Choices(listOf(Frame.Fit to "Whole picture", Frame.Fill to "Fill, cut edges", Frame.Stretch to "Stretch"), frame, row) { prefs.frame.value = it; screen.unzoom(prefs.zoom.value) }
    var zoom by remember { mutableFloatStateOf(screen.zoom) }
    Slide("Zoom", zoom, 0.5f..4f, 0.05f, "${Math.round(zoom * 100)}%", rest = 1f) { zoom = it; screen.zoomTo(it) }
    val first by prefs.zoom.live.collectAsState()
    Switch("Start every film at this zoom", first != 1f && first == zoom) { prefs.zoom.value = if (it) zoom else 1f }

    Section("Film shape")
    val aspect by prefs.aspect.live.collectAsState()
    val own by prefs.aspects.live.collectAsState()
    val mine = own.split(',').filter { it.isNotBlank() }
    val usual = listOf(0f to "As made", 16f / 9 to "16:9", 4f / 3 to "4:3", 2.35f to "2.35:1", 2f to "2:1", 16f / 10 to "16:10", 1f to "1:1", 9f / 16 to "9:16")
    fun ratio(t: String): Float? = t.split(':', '/').mapNotNull { it.trim().toFloatOrNull() }.let { if (it.size == 2 && it[1] > 0) it[0] / it[1] else it.singleOrNull() }?.takeIf { it in 0.2f..5f }
    val list = usual + mine.mapNotNull { m -> ratio(m)?.let { it to m } }
    Chips(list, { kotlin.math.abs(it - aspect) < 0.001f }, row, onHold = { v -> mine.firstOrNull { ratio(it) == v }?.let { m -> prefs.aspects.value = (mine - m).joinToString(",") } }) { prefs.aspect.value = it }
    var text by remember { mutableStateOf("") }
    Row(row) {
        Entry(text, "Your own, like 21:9", Modifier.weight(1f), ImeAction.Done) { text = it }
        Spacer(Modifier.width(8.dp))
        Key("Add", main = false) { val r = ratio(text); if (r != null) { prefs.aspects.value = (mine + text.trim()).distinct().joinToString(","); prefs.aspect.value = r; text = "" } }
    }
    if (mine.isNotEmpty()) Hint("Hold one of your own to take it away.")
}

/** Which engine plays, and how. */
@Composable
fun EnginePanel(app: App, activity: PlayerActivity, now: Now) = Page {
    val prefs = app.prefs
    val play = app.playback
    Section("Engine")
    val engine by prefs.engine.live.collectAsState()
    Line("Automatic", detail = "The video chip, and mpv only when a film needs it. Best for battery and HDR.", chosen = engine == Engine.Auto) { prefs.engine.value = Engine.Auto; play.rethink() }
    Line("Always mpv", detail = "Your mpv.conf, scripts and shaders work on every film.", chosen = engine == Engine.Mpv) { prefs.engine.value = Engine.Mpv; play.rethink() }
    Hint(
        when (now.facts.way) {
            Way.Chip -> "Right now the video chip plays this film."
            Way.PhoneSoftware, Way.OwnSoftware -> "Right now this film plays in software, because the video chip can't take it."
            Way.Mpv -> if (engine == Engine.Mpv) "Right now mpv plays this film." else if (play.setup.busy) "Right now mpv plays this film, because of what you chose under Picture." else "Right now mpv plays this film, because nothing else here can."
            null -> "Nothing is playing yet."
        },
    )
    if (!play.onMpv) {
        var own by remember(now.film?.key, now.facts.way) { mutableStateOf(play.ownDecoder) }
        Switch("Play this one in software", own, detail = "Only if the picture looks broken. Uses more battery.") { own = it; play.decoder(it) }
    } else {
        Section("mpv's page")
        Row(row) {
            Key("Stats", Modifier.weight(1f), main = false) { play.mpvLive { `is`.xyz.mpv.MPVLib.command("script-binding", "stats/display-stats-toggle") } }
            for (page in 1..4) { Spacer(Modifier.width(6.dp)); Key("$page", main = false) { play.mpvLive { `is`.xyz.mpv.MPVLib.command("script-binding", "stats/display-page-$page") } } }
        }
    }
    MpvChoices(app)
    Spacer(Modifier.height(4.dp))
    Line("Edit mpv.conf, keys and scripts", icon = Icons.Pencil) { activity.startActivity(android.content.Intent(activity, MainActivity::class.java).putExtra("page", "mpv")) }
}

/** mpv's own choices. Shown while a film plays and in the settings. */
@Composable
fun MpvChoices(app: App) {
    val prefs = app.prefs
    val play = app.playback
    Section("How mpv decodes")
    val decoding by prefs.decoding.live.collectAsState()
    Choices(listOf(Decoding.Direct to "Chip, direct", Decoding.Copied to "Chip, copied", Decoding.Software to "Software"), decoding, row) { prefs.decoding.value = it; play.mpvAgain() }
    Section("How mpv draws")
    val profile by prefs.profile.live.collectAsState()
    Choices(listOf("fast" to "Fast", "default" to "Usual", "high-quality" to "High quality"), profile, row) { prefs.profile.value = it; play.mpvAgain() }
    val next by prefs.gpuNext.live.collectAsState()
    Switch("gpu-next", next, detail = "mpv's newer way of drawing. Better tone mapping, heavier, and Anime4K needs Vulkan with it.") { prefs.gpuNext.value = it; play.mpvAgain() }
    val vulkan by prefs.vulkan.live.collectAsState()
    if (android.os.Build.VERSION.SDK_INT >= 28) Switch("Vulkan", vulkan, detail = "If the picture stays black, turn it off again.") { prefs.vulkan.value = it; play.mpvAgain() }
    val plain by prefs.plainColour.live.collectAsState()
    Switch("Plain colour format", plain, detail = "yuv420p. For films that come out green or purple.") { prefs.plainColour.value = it; play.picture() }
}

@Composable
fun TurningChoice(prefs: Prefs) {
    val turning by prefs.turning.live.collectAsState()
    Chips(listOf(Turning.Film to "Like the film", Turning.Wide to "Lying", Turning.Tall to "Standing", Turning.Phone to "Like the phone", Turning.Free to "Any way up"), { it == turning }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) { prefs.turning.value = it }
}
