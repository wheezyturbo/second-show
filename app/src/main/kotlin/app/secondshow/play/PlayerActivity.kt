package app.secondshow.play

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color as Paint
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import app.secondshow.App
import app.secondshow.House
import app.secondshow.data.Anime
import app.secondshow.data.Frame
import app.secondshow.data.Leaving
import app.secondshow.data.Prefs
import app.secondshow.data.Turning
import app.secondshow.data.Watching
import app.secondshow.library.Subtitles
import app.secondshow.model.Film
import app.secondshow.model.quality
import app.secondshow.ui.Feel
import app.secondshow.ui.Glass
import app.secondshow.ui.GlassDoor
import app.secondshow.ui.GlassKey
import app.secondshow.ui.GlassState
import app.secondshow.ui.Icons
import app.secondshow.ui.Key
import app.secondshow.ui.LocalPrint
import app.secondshow.ui.Sheet
import app.secondshow.ui.Words
import app.secondshow.ui.speedName
import `is`.xyz.mpv.MPVLib
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Panel { Subtitles, Words, Sound, Speed, More, Chapters, Queue, Facts, Sleep, Picture, Shape, Engine }

class PlayerActivity : ComponentActivity() {
    private val app get() = application as App
    private val play get() = app.playback
    private var small by mutableStateOf(false)
    private var visible = false
    lateinit var screen: FilmScreen
        private set
    /** Which opening this screen belongs to. It may only close that one. */
    private var mine = 0

    /** What other apps get back when they opened a film here and asked how it went. */
    private var asked = false

    override fun finish() {
        if (asked) {
            val at = play.player.currentPosition
            val all = play.length()
            val over = play.now.value.ended
            setResult(RESULT_OK, Intent("app.secondshow.result").setData(intent.data).putExtra("position", if (over) 0 else at.toInt()).putExtra("duration", all.toInt()).putExtra("end_by", if (over) "playback_completion" else "user"))
        }
        leave()
        super.finish()
    }

    private fun leave() {
        if (mine == play.opened) play.close()
        mine = -1
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        enableEdgeToEdge(SystemBarStyle.dark(Paint.TRANSPARENT), SystemBarStyle.dark(Paint.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(if (app.prefs.systemBars.value) WindowInsetsCompat.Type.navigationBars() else WindowInsetsCompat.Type.systemBars())
        }
        screen = FilmScreen(this)
        if (saved == null) take(intent)
        play.now.value.film?.let { face(it.width, it.height) }
        play.show(screen)
        play.listen(ear)
        setContent { House(dark = true) { Watch(app, screen, small, this) } }
    }

    private val ear = object : Player.Listener {
        override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
            if (size.width <= 0) return
            val w = (size.width * size.pixelWidthHeightRatio).toInt()
            screen.size(w, size.height)
            if (!turned) face(w, size.height)
            pictureParams()
        }

        override fun onMediaItemTransition(item: androidx.media3.common.MediaItem?, reason: Int) {
            screen.unzoom(app.prefs.zoom.value)
        }

        override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) {
            awake(on || app.prefs.stayAwake.value)
            pictureParams()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED && !play.player.hasNextMediaItem() && (small || app.prefs.closeAtEnd.value)) finish()
        }
    }

    fun saveFrame(withWords: Boolean) {
        val n = play.now.value
        app.scope.launch {
            val ok = snap(this@PlayerActivity, screen, n.videoWidth, n.videoHeight, n.film?.name?.title ?: "Frame", play.player.currentPosition, withWords)
            play.note(if (ok) "Frame saved to Pictures" else "This frame couldn't be saved")
        }
    }

    private fun awake(on: Boolean) = if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    /** A film handed over by another app, or by the share sheet. Our own library has already started playing its film. */
    private fun take(intent: Intent) {
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri) ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.let { Regex("https?://\\S+").find(it)?.value }?.let(Uri::parse)
            else -> null
        }
        if (uri == null) {
            mine = play.opened
            if (play.now.value.film == null) finish()
            return
        }
        turned = false
        val text = uri.toString()
        val known = app.library.shelf.value.films.firstOrNull { it.uri == text }
        val film = known ?: run {
            val name = intent.getStringExtra("title") ?: Subtitles.nameOf(this, uri)
            val size = runCatching { contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L
            Film(if (size > 0) "$name|$size" else text, text, name, size = size.coerceAtLeast(0))
        }
        // The names other players use for these, so apps that know them need nothing new.
        val from = intent.getIntExtra("position", -1).toLong().takeIf { it >= 0 } ?: intent.getLongExtra("position", -1L)
        val headers = intent.getStringArrayExtra("headers")?.toList()?.chunked(2)?.filter { it.size == 2 }?.associate { it[0] to it[1] }.orEmpty()
        @Suppress("DEPRECATION") val list = (intent.getParcelableArrayExtra("video_list") ?: intent.getParcelableArrayExtra("playlist"))?.mapNotNull { it as? Uri }.orEmpty()
        val names = intent.getStringArrayExtra("video_list.name")
        val all = if (list.any { it == uri }) list.mapIndexed { i, u -> if (u == uri) film else Film(u.toString(), u.toString(), names?.getOrNull(i) ?: Subtitles.nameOf(this, u)) } else listOf(film)
        asked = callingActivity != null || intent.getBooleanExtra("return_result", false)
        play.open(film, all, at = if (from == 0L) -1 else from, headers = headers)
        @Suppress("DEPRECATION") val subs = intent.getParcelableArrayExtra("subs")?.mapNotNull { it as? Uri }.orEmpty()
        @Suppress("DEPRECATION") val on = intent.getParcelableArrayExtra("subs.enable")?.mapNotNull { it as? Uri }.orEmpty()
        if (subs.isNotEmpty()) app.scope.launch { delay(400); (subs.filter { it !in on } + on).forEach { play.addSubtitle(it, quiet = true) } }
        mine = play.opened
        awake(true)
    }

    var turned = false

    /** Turns the phone to suit the film: wide films lie down, tall ones stand up. */
    private fun face(w: Int, h: Int) {
        if (w <= 0 || h <= 0 || turned) return
        val want = when (app.prefs.turning.value) {
            Turning.Film -> if (w >= h) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            Turning.Wide -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            Turning.Tall -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            Turning.Phone -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            Turning.Free -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
        if (requestedOrientation != want) requestedOrientation = want
    }

    fun turn() {
        turned = true
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    // ---- Small window

    val canShrink: Boolean by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }

    private fun params(): PictureInPictureParams {
        val n = play.now.value
        val b = PictureInPictureParams.Builder()
        if (n.videoWidth > 0 && n.videoHeight > 0) {
            val r = (n.videoWidth.toFloat() / n.videoHeight).coerceIn(0.42f, 2.38f)
            b.setAspectRatio(Rational((r * 1000).toInt(), 1000))
        }
        if (Build.VERSION.SDK_INT >= 31) {
            b.setAutoEnterEnabled(app.prefs.leaving.value == Leaving.SmallWindow && play.player.playWhenReady && play.now.value.trouble == null)
            b.setSeamlessResizeEnabled(true)
        }
        return b.build()
    }

    fun pictureParams() {
        if (canShrink) runCatching { setPictureInPictureParams(params()) }
    }

    fun shrink() {
        if (canShrink) runCatching { enterPictureInPictureMode(params()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && app.prefs.leaving.value == Leaving.SmallWindow && play.player.playWhenReady) shrink()
    }

    override fun onPictureInPictureModeChanged(on: Boolean, config: Configuration) {
        super.onPictureInPictureModeChanged(on, config)
        small = on
        if (on) screen.unzoom()
        // Closing the small window ends the film. Opening it again brings the activity back to the front first.
        if (!on && !visible) finish()
    }

    // ---- Coming and going

    override fun onStart() {
        super.onStart()
        visible = true
        mine = play.opened
        earsOnly = false
        play.soundOnly(false)
        awake(play.player.playWhenReady || app.prefs.stayAwake.value)
    }

    override fun onStop() {
        super.onStop()
        visible = false
        play.remember()
        if (isFinishing) return
        // Locking the phone or going home. A picture nobody can see isn't decoded.
        if ((app.prefs.leaving.value == Leaving.KeepSound || earsOnly) && !small) play.soundOnly(true) else play.player.pause()
    }

    private var earsOnly = false

    /** Puts the film away and keeps its sound. */
    fun ears() {
        earsOnly = true
        moveTaskToBack(true)
    }

    override fun onDestroy() {
        play.unlisten(ear)
        play.hide(screen)
        if (isFinishing) leave()
        super.onDestroy()
    }

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
        val step = app.prefs.skipSeconds.value
        when (code) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> { window.decorView.post { play.loudness.keysUsed() }; return super.onKeyDown(code, event) }
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K -> { play.toggle(); return true }
            KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_MEDIA_REWIND -> { play.skip(-step); return true }
            KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { play.skip(step); return true }
            KeyEvent.KEYCODE_F -> { turn(); return true }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { if (app.prefs.keysSkip.value) play.skip(step) else play.next(); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { if (app.prefs.keysSkip.value) play.skip(-step) else play.previous(); return true }
        }
        if (toMpv(code, event, "keydown")) return true
        if (!play.onMpv) when (code) {
            KeyEvent.KEYCODE_PERIOD -> { play.step(true); return true }
            KeyEvent.KEYCODE_COMMA -> { play.step(false); return true }
        }
        return super.onKeyDown(code, event)
    }

    override fun onKeyUp(code: Int, event: KeyEvent): Boolean = toMpv(code, event, "keyup") || super.onKeyUp(code, event)

    /** With mpv running, a keyboard does what input.conf says. */
    private fun toMpv(code: Int, event: KeyEvent, what: String): Boolean {
        if (!play.onMpv || event.repeatCount > 0) return false
        val name = when (code) {
            KeyEvent.KEYCODE_ENTER -> "ENTER"; KeyEvent.KEYCODE_DEL -> "BS"; KeyEvent.KEYCODE_FORWARD_DEL -> "DEL"; KeyEvent.KEYCODE_TAB -> "TAB"
            KeyEvent.KEYCODE_PAGE_UP -> "PGUP"; KeyEvent.KEYCODE_PAGE_DOWN -> "PGDWN"; KeyEvent.KEYCODE_MOVE_HOME -> "HOME"; KeyEvent.KEYCODE_MOVE_END -> "END"
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> "F${code - KeyEvent.KEYCODE_F1 + 1}"
            else -> if (event.isPrintingKey) event.unicodeChar.takeIf { it > 32 }?.toChar()?.toString()?.let { if (it == "#") "SHARP" else it } else null
        } ?: return false
        val with = listOfNotNull("ctrl".takeIf { event.isCtrlPressed }, "alt".takeIf { event.isAltPressed }, "meta".takeIf { event.isMetaPressed })
        play.mpvLive { MPVLib.command(what, (with + name).joinToString("+")) }
        return true
    }

    /** Brightness from the phone's own top down to its lowest, then darker still with a shade over the film. */
    fun light(level: Float) {
        window.attributes = window.attributes.apply {
            screenBrightness = if (level == Prefs.LEAVE_LIGHT) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else (level * level).coerceIn(0.004f, 1f).takeIf { level > 0 } ?: 0.004f
        }
    }

    fun lightNow(): Float {
        val own = window.attributes.screenBrightness
        if (own >= 0) return kotlin.math.sqrt(own)
        val phone = runCatching { android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128)
        return kotlin.math.sqrt((phone / 255f).coerceIn(0f, 1f))
    }

    companion object {
        fun start(context: Context) = context.startActivity(Intent(context, PlayerActivity::class.java))
    }
}

@Composable
private fun Watch(app: App, screen: FilmScreen, small: Boolean, activity: PlayerActivity) {
    val play = app.playback
    val prefs = app.prefs
    val now by play.now.collectAsState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var shown by remember { mutableStateOf(true) }
    var touched by remember { mutableLongStateOf(0L) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var feel by remember { mutableStateOf<Feel?>(null) }
    var shade by remember { mutableFloatStateOf(0f) }
    var position by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var wall by remember { mutableStateOf("") }
    var charge by remember { mutableStateOf(-1) }
    val note by play.notes.collectAsState()
    val frame by prefs.frame.live.collectAsState()
    val aspect by prefs.aspect.live.collectAsState()
    val topKeys by prefs.topKeys.live.collectAsState()
    val leftKeys by prefs.leftKeys.live.collectAsState()
    val rightKeys by prefs.rightKeys.live.collectAsState()
    val totalTime by prefs.totalTime.live.collectAsState()
    val thinLine by prefs.thinLine.live.collectAsState()
    val watching by prefs.watching.live.collectAsState()
    val shuffled by prefs.shuffle.live.collectAsState()
    val anime by prefs.anime.live.collectAsState()
    val turned by play.turned.collectAsState()

    fun buzz() { if (prefs.buzz.value) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    fun poke() { touched++ }

    val look = subLook(prefs)
    LaunchedEffect(look) { screen.look = look; play.mpvLive { play.setup.words() } }
    LaunchedEffect(frame) { screen.frame = frame }
    LaunchedEffect(aspect) { screen.aspect = aspect }
    LaunchedEffect(shown, locked, panel, small) { screen.raise(shown && !locked && panel == null && !small) }

    // The clock on the glass ticks only while someone can see it.
    LaunchedEffect(shown, small, now.playing, now.film?.key) {
        while (true) {
            if (!scrubbing) position = play.player.currentPosition
            buffered = play.player.bufferedPosition
            if (!shown || small) break
            wall = android.text.format.DateFormat.getTimeFormat(activity).format(System.currentTimeMillis())
            charge = activity.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            delay(if (now.playing) 250 else 1000)
        }
    }
    LaunchedEffect(shown, touched, now.playing, panel, scrubbing, now.waiting) {
        if (shown && now.playing && panel == null && !scrubbing && !now.waiting) {
            delay((prefs.hideAfter.value * 1000).toLong())
            shown = false
        }
    }
    LaunchedEffect(note) {
        note?.let {
            feel = Feel.Note(it.second)
            delay(2600)
            if (feel == Feel.Note(it.second)) feel = null
        }
    }
    LaunchedEffect(now.ended) { if (now.ended) { shown = true; poke() } }
    LaunchedEffect(Unit) {
        if (prefs.keepLight.value && prefs.light.value != Prefs.LEAVE_LIGHT) {
            activity.light(prefs.light.value)
            shade = (-prefs.light.value).coerceAtLeast(0f)
        }
    }

    val hands = remember {
        object : Hands {
            var lastTap = 0L
            var lastZone = 0
            var streak = 0
            var base = 0L
            var level = 0f
            var speedBefore = 1f
            var pending: kotlinx.coroutines.Job? = null
            var fade: kotlinx.coroutines.Job? = null

            fun fadeOut(after: Long = 650) {
                fade?.cancel()
                fade = scope.launch { delay(after); feel = null }
            }

            override fun tap(x: Float, upTime: Long) {
                if (locked) { shown = !shown; poke(); return }
                val zone = if (x < 0.34f) -1 else if (x > 0.66f) 1 else 0
                val quick = upTime - lastTap < 320 && zone == lastZone && (if (zone == 0) prefs.doubleMiddle.value else prefs.doubleSides.value)
                val going = streak != 0 && upTime - lastTap < 800 && zone == lastZone && zone != 0
                lastTap = upTime
                lastZone = zone
                if (going || quick && zone != 0) {
                    pending?.cancel()
                    val step = prefs.skipSeconds.value * zone
                    streak = if (going) streak + step else step
                    position = play.skip(step)
                    feel = Feel.Skip(streak)
                    buzz()
                    fade?.cancel()
                    fade = scope.launch { delay(750); feel = null; streak = 0 }
                    return
                }
                streak = 0
                if (quick) {
                    pending?.cancel()
                    play.toggle()
                    lastTap = 0
                    return
                }
                pending?.cancel()
                // Showing the controls is instant. Only the hiding waits, to see if a second tap is on its way.
                if (!shown) { shown = true; poke() } else pending = scope.launch { delay(260); shown = false }
            }

            override fun holdStart(): Boolean {
                if (locked || !play.player.playWhenReady || now.live) return false
                pending?.cancel()
                speedBefore = play.player.playbackParameters.speed
                level = prefs.holdSpeed.value
                play.speed(level, keep = false)
                feel = Feel.Fast(level)
                shown = false
                buzz()
                return true
            }

            override fun holdMove(across: Float) {
                val v = (Math.round((prefs.holdSpeed.value + across * 6f) * 4) / 4f).coerceIn(0.25f, 4f)
                if (v != level) { level = v; play.speed(v, keep = false); feel = Feel.Fast(v); buzz() }
            }

            override fun holdEnd() { play.speed(speedBefore, keep = false); feel = null }

            override fun sideStart(): Boolean {
                if (locked || !prefs.swipeSeek.value || play.length() <= 0 || now.live) return false
                base = play.player.currentPosition
                scrubbing = true
                play.scrubStart()
                return true
            }

            override fun side(fraction: Float) {
                // A full swipe is two minutes, or the whole clip if it is shorter than that.
                val reach = minOf(play.length(), (prefs.swipeReach.value * 1000).toLong())
                position = (base + (fraction * reach).toLong()).coerceIn(0, play.length())
                feel = Feel.Scrub(position, base)
                play.scrubTo(position)
            }

            override fun sideEnd() { play.scrubEnd(); scrubbing = false; fadeOut(300) }

            override fun upStart(leftHalf: Boolean): Boolean {
                if (locked) return false
                if (leftHalf != prefs.swapSides.value) {
                    if (!prefs.swipeLight.value) return false
                    level = if (shade > 0f) -shade else activity.lightNow()
                } else {
                    if (!prefs.swipeLoud.value) return false
                    level = play.loudness.now()
                }
                return true
            }

            private var atStart = 0f
            private var held = false
            override fun up(leftHalf: Boolean, fraction: Float) {
                if (!held) { atStart = level; held = true }
                if (leftHalf != prefs.swapSides.value) {
                    val v = (atStart + fraction * 1.4f * prefs.sideReach.value).coerceIn(-0.5f, 1f)
                    if (v < 0f && level >= 0f) buzz()
                    level = v
                    activity.light(v)
                    shade = (-v).coerceAtLeast(0f)
                    feel = Feel.Light(v)
                } else {
                    // Going past the phone's own top takes a second, deliberate swipe.
                    val roof = if (atStart >= 0.995f) prefs.roof.value else 1f
                    val v = (atStart + fraction * 1.4f * prefs.sideReach.value).coerceIn(0f, roof)
                    if (Math.round(v * 20) != Math.round(level * 20) && (v == 0f || v == 1f || v == roof)) buzz()
                    level = v
                    play.loudness.set(v)
                    feel = Feel.Loud(v)
                }
            }

            override fun upEnd(leftHalf: Boolean) {
                held = false
                if (leftHalf != prefs.swapSides.value) prefs.light.value = level
                fadeOut()
            }

            private var pinching = false
            override fun pinch(zoom: Float, pan: Offset) {
                if (locked || !prefs.pinch.value) return
                pending?.cancel()
                val before = screen.zoom
                screen.pinch(zoom, pan.x, pan.y)
                if (screen.zoom != before) feel = Feel.Zoom(Math.round(screen.zoom * 100))
                pinching = true
            }

            override fun pinchEnd() { if (pinching) fadeOut(); pinching = false }
        }
    }

    val door = remember {
        object : GlassDoor {
            override fun back() = activity.finish()
            override fun playPause() { play.toggle(); poke() }
            override fun next() { play.next(); poke() }
            override fun previous() { play.previous(); poke() }
            override fun scrubStart() { scrubbing = true; play.scrubStart() }
            override fun scrubTo(ms: Long) { position = ms; play.scrubTo(ms) }
            override fun scrubEnd() { play.scrubEnd(); scrubbing = false; poke() }
            override fun lock(on: Boolean) { locked = on; shown = !on; poke() }
            override fun flipTime() { prefs.totalTime.value = !prefs.totalTime.value; poke() }

            private fun say(text: String) {
                feel = Feel.Note(text)
                scope.launch { delay(1100); if (feel == Feel.Note(text)) feel = null }
            }

            private fun fit() {
                screen.unzoom()
                val next = Frame.entries[(prefs.frame.value.ordinal + 1) % Frame.entries.size]
                prefs.frame.value = next
                say(when (next) { Frame.Fit -> "Whole picture"; Frame.Fill -> "Fills the screen, edges cut"; Frame.Stretch -> "Stretched to the screen" })
            }

            override fun key(key: GlassKey) {
                poke()
                when (key) {
                    GlassKey.Subtitles -> panel = Panel.Subtitles
                    GlassKey.Sound -> panel = Panel.Sound
                    GlassKey.More -> panel = Panel.More
                    GlassKey.Speed -> panel = Panel.Speed
                    GlassKey.Picture -> panel = Panel.Picture
                    GlassKey.Shape -> panel = Panel.Shape
                    GlassKey.Queue -> panel = Panel.Queue
                    GlassKey.Chapters -> if (play.now.value.chapters.isEmpty()) say("This film has no chapters") else panel = Panel.Chapters
                    GlassKey.Engine -> panel = Panel.Engine
                    GlassKey.Sleep -> panel = Panel.Sleep
                    GlassKey.Stats -> panel = Panel.Facts
                    GlassKey.Lock -> lock(true)
                    GlassKey.Fit -> fit()
                    GlassKey.Rotate -> activity.turn()
                    GlassKey.Pip -> activity.shrink()
                    GlassKey.Ears -> activity.ears()
                    GlassKey.Leap -> { position = play.skip(prefs.longSkip.value); say("+${prefs.longSkip.value} s") }
                    GlassKey.StepBack -> { play.step(false); scope.launch { delay(250); position = play.player.currentPosition } }
                    GlassKey.StepOn -> { play.step(true); scope.launch { delay(250); position = play.player.currentPosition } }
                    GlassKey.Loop -> play.loop()
                    GlassKey.Repeat -> {
                        val next = Watching.entries[(prefs.watching.value.ordinal + 1) % Watching.entries.size]
                        play.watching(next)
                        say(when (next) { Watching.Next -> "Repeat is off"; Watching.One -> "Repeats this film"; Watching.All -> "Repeats the whole list" })
                    }
                    GlassKey.Shuffle -> { play.shuffle(!prefs.shuffle.value); say(if (prefs.shuffle.value) "Films in any order" else "Films in their own order") }
                    GlassKey.Mirror -> play.mirror(!play.setup.mirrored, play.setup.upsideDown)
                    GlassKey.Upside -> play.mirror(play.setup.mirrored, !play.setup.upsideDown)
                    GlassKey.Snap -> activity.saveFrame(false)
                }
            }

            override fun hold(key: GlassKey) {
                poke()
                when (key) {
                    GlassKey.Speed -> { play.speed(if (play.now.value.speed == 1f) prefs.holdSpeed.value else 1f) }
                    GlassKey.Fit -> panel = Panel.Shape
                    GlassKey.Leap -> { position = play.skip(-prefs.longSkip.value); say("−${prefs.longSkip.value} s") }
                    GlassKey.Subtitles -> panel = Panel.Words
                    GlassKey.Snap -> activity.saveFrame(true)
                    GlassKey.Repeat, GlassKey.Shuffle -> panel = Panel.Queue
                    GlassKey.Mirror, GlassKey.Upside -> panel = Panel.Picture
                    else -> key(key)
                }
            }
        }
    }

    BackHandler(panel != null || locked) {
        if (panel != null) panel = null else { shown = true; poke(); play.note("Tap Unlock first") }
    }

    val pad = WindowInsets.displayCutout.asPaddingValues()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ screen.also { (it.parent as? android.view.ViewGroup)?.removeView(it) } }, Modifier.fillMaxSize())
        if (shade > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (shade * 1.5f).coerceAtMost(0.78f))))
        if (!small) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { watchHands { hands } })
            val f = now.facts
            Glass(
                GlassState(
                    title = now.film?.name?.title.orEmpty(),
                    under = listOfNotNull(
                        now.film?.name?.episodeLabel, quality(f.width, f.height), f.hdr,
                        when (f.way) { Way.OwnSoftware -> "software"; Way.PhoneSoftware -> "phone's software"; Way.Mpv -> "mpv"; else -> null },
                    ).joinToString("  ·  "),
                    playing = now.playing, waiting = now.waiting && now.trouble == null && !scrubbing, shown = (shown || scrubbing && feel == null) && now.trouble == null && panel == null, locked = locked,
                    durationMs = now.durationMs, chapters = now.chapters, loop = now.loop, hasNext = now.hasNext, hasPrevious = true, speed = now.speed,
                    paperId = now.film?.folderId.orEmpty(), wallClock = wall, battery = charge, live = now.live, canPip = activity.canShrink,
                    top = remember(topKeys) { GlassKey.of(topKeys) }, left = remember(leftKeys) { GlassKey.of(leftKeys) }, right = remember(rightKeys) { GlassKey.of(rightKeys) },
                    lit = buildSet {
                        if (watching != Watching.Next) add(GlassKey.Repeat)
                        if (shuffled) add(GlassKey.Shuffle)
                        if (now.loop != null) add(GlassKey.Loop)
                        if (anime != Anime.Off) add(GlassKey.Picture)
                        if (turned.first) add(GlassKey.Mirror)
                        if (turned.second) add(GlassKey.Upside)
                    },
                    beside = buildMap {
                        if (now.speed != 1f) put(GlassKey.Speed, speedName(now.speed))
                        put(GlassKey.Leap, "${prefs.longSkip.value}")
                        if (now.chapters.isNotEmpty()) now.chapters.lastOrNull { it.startMs <= position }?.let { put(GlassKey.Chapters, it.title.take(18)) }
                        if (f.way == Way.Mpv) put(GlassKey.Engine, "mpv")
                    },
                    totalTime = totalTime, thinLine = thinLine, repeatOne = watching == Watching.One,
                ),
                { position }, { buffered }, feel, pad, door,
            )
            now.trouble?.let { Trouble(it, { play.retry() }, if (now.hasNext) ({ play.next() }) else null) { activity.finish() } }
            Sheet(panel != null, { panel = null }) { panel?.let { Panels(it, app, activity, now, { position }) { next -> panel = next } } }
        }
    }
}

@Composable
fun subLook(prefs: Prefs): SubLook {
    val size by prefs.subSize.live.collectAsState()
    val lift by prefs.subLift.live.collectAsState()
    val bold by prefs.subBold.live.collectAsState()
    val italic by prefs.subItalic.live.collectAsState()
    val font by prefs.subFont.live.collectAsState()
    val colour by prefs.subColour.live.collectAsState()
    val edge by prefs.subEdge.live.collectAsState()
    val edgeColour by prefs.subEdgeColour.live.collectAsState()
    val edgeWidth by prefs.subEdgeWidth.live.collectAsState()
    val boxColour by prefs.subBoxColour.live.collectAsState()
    val lean by prefs.subLean.live.collectAsState()
    val under by prefs.secondUnder.live.collectAsState()
    val plain by prefs.subPlain.live.collectAsState()
    val face = remember(font) { font.takeIf { it.isNotEmpty() }?.let { runCatching { android.graphics.Typeface.createFromFile(it) }.getOrNull() } }
    return SubLook(size, lift, bold, italic, face, colour, edge, edgeColour, edgeWidth, boxColour, lean, under, plain)
}

@Composable
private fun Trouble(text: String, onRetry: () -> Unit, onNext: (() -> Unit)?, onLeave: () -> Unit) {
    val print = LocalPrint.current
    Column(Modifier.fillMaxSize().background(Color(0xFF0E1512)).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Words("This one won't play", print.marquee, align = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Words(text, print.body, Modifier.widthIn(max = 420.dp), color = app.secondshow.ui.LocalHouse.current.dim, align = TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        Row {
            Key("Try again", icon = Icons.Restart, onClick = onRetry)
            Spacer(Modifier.width(10.dp))
            if (onNext != null) Key("Next film", main = false, onClick = onNext) else Key("Back", main = false, onClick = onLeave)
        }
        Spacer(Modifier.weight(1f))
    }
}
