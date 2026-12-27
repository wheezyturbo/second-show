package app.secondshow.play

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import app.secondshow.model.Chapter
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * mpv's engine, dressed as an Android player, so the rest of the app can't tell which of the two is running.
 *
 * It plays what the phone's own chip can't: WMV, old Flash films, RealMedia. It also does what a chip can't:
 * redraw every frame, for Anime4K, picture filters and mpv's own settings.
 *
 * mpv answers when it has time, and a decoder that hangs can keep it busy for ever. So nothing here waits for it on the
 * thread that draws the app: every word to mpv goes through [hand], in order, and the answers come back through [main].
 */
@OptIn(UnstableApi::class)
class MpvPlayer(private val context: Context, private val audioSession: Int, private val setup: MpvSetup) :
    SimpleBasePlayer(Looper.getMainLooper()), MPVLib.EventObserver, MPVLib.LogObserver {

    private class Entry(val uid: Any, val item: MediaItem)

    private val main = Handler(Looper.getMainLooper())
    private var entries: List<Entry> = emptyList()
    private var index = 0
    private var up = false
    private var state = STATE_IDLE
    private var go = false
    private var why = PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
    private var trouble: PlaybackException? = null
    private var params = PlaybackParameters.DEFAULT
    private var picks = TrackSelectionParameters.DEFAULT
    private var gain = 1f
    private var repeat = REPEAT_MODE_OFF
    private var size = VideoSize.UNKNOWN
    private var tracks = Tracks.EMPTY
    private var firstFrame = false
    private var jump: Pair<Int, Long>? = null
    private var seekable = false

    /** Which load an event belongs to. Events of the file before it come late. */
    private var loaded = false
    private var atEnd = false
    private val waiting = AtomicInteger()
    private var ending = false

    @Volatile private var atMs = 0L
    @Volatile private var waitingFor = -1L
    @Volatile private var lengthMs = 0L
    @Volatile private var readyMs = 0L

    var pauseAtEnd = false
    var onCues: (List<Cue>, List<Cue>) -> Unit = { _, _ -> }
    var onFacts: () -> Unit = {}
    var onChapters: (List<Chapter>) -> Unit = {}

    /** The last lines mpv said, for when something won't play. */
    val said = ArrayDeque<String>()

    private val ids = HashMap<String, Int>()

    private val hand by lazy { Handler(HandlerThread("mpv-hand").apply { start() }.looper) }
    /** Counts the engine's lives and the films put into it, so that late news about an earlier one is recognised. */
    @Volatile private var life = 0
    @Volatile private var turn = 0
    /** These belong to [hand]. */
    private var alive = false
    private var address = ""
    private var inside: MediaItem? = null
    /** The picture is switched off because there is no screen to show it on. */
    private var resting = false
    /** A film that waits for the screen. */
    private var held: (() -> Unit)? = null
    private var paused = true
    @Volatile private var busySince = 0L

    private fun tell(say: () -> Unit) {
        hand.post {
            if (!alive) return@post
            busySince = SystemClock.elapsedRealtime()
            runCatching(say).onFailure { Log.w("SecondShow", "mpv refused", it) }
            busySince = 0
        }
    }

    /** Asks mpv something and brings the answer back, unless the engine has gone since. */
    fun <T> ask(read: () -> T, then: (T) -> Unit) = tell {
        val l = life
        val answer = read()
        main.post { if (up && l == life) then(answer) }
    }

    /** News from mpv's own thread. It queues behind what mpv is being told, so that everything arrives in order. */
    private fun news(then: () -> Unit) = ask({ }) { then() }

    private fun pause(on: Boolean) = tell { paused = on; MPVLib.setPropertyBoolean("pause", on) }

    // ---- Starting and stopping the engine

    private fun ensure() {
        if (up) return
        up = true
        life++
        hand.post {
            busySince = SystemClock.elapsedRealtime()
            MPVLib.create(context.applicationContext)
            setup.before(audioSession)
            MPVLib.init()
            MPVLib.addObserver(this)
            MPVLib.addLogObserver(this)
            val f = MPVLib.MpvFormat
            for ((name, format) in listOf(
                "pause" to f.MPV_FORMAT_FLAG, "paused-for-cache" to f.MPV_FORMAT_FLAG, "eof-reached" to f.MPV_FORMAT_FLAG, "seekable" to f.MPV_FORMAT_FLAG,
                "duration" to f.MPV_FORMAT_DOUBLE, "time-pos" to f.MPV_FORMAT_DOUBLE, "demuxer-cache-time" to f.MPV_FORMAT_DOUBLE, "speed" to f.MPV_FORMAT_DOUBLE,
                "track-list/count" to f.MPV_FORMAT_INT64, "sid" to f.MPV_FORMAT_STRING, "secondary-sid" to f.MPV_FORMAT_STRING, "aid" to f.MPV_FORMAT_STRING,
                "sub-text" to f.MPV_FORMAT_STRING, "secondary-sub-text" to f.MPV_FORMAT_STRING, "hwdec-current" to f.MPV_FORMAT_STRING,
                "video-out-params/dw" to f.MPV_FORMAT_INT64, "video-out-params/dh" to f.MPV_FORMAT_INT64,
            )) MPVLib.observeProperty(name, format)
            alive = true
            setup.after()
            busySince = 0
        }
        val v = gain * 100.0
        tell { MPVLib.setPropertyDouble("volume", v) }
        window?.let { if (it.h.surface?.isValid == true) attach(it.h) }
    }

    /** Lets go of the engine and its memory. The next film starts it again, with whatever settings hold then. */
    fun shut() {
        if (!up) return
        up = false
        loaded = false
        turn++
        hand.post {
            if (!alive) return@post
            held = null
            letGo()
            alive = false
            MPVLib.removeObserver(this)
            MPVLib.removeLogObserver(this)
            MPVLib.destroy()
        }
        ears(false)
    }

    /** Runs [change] on the running engine, or does nothing when it is off. */
    fun live(change: () -> Unit) { if (up) tell(change) }

    /** Settings that only count from the start of the engine. The film carries on from the same second. */
    fun restart() {
        if (!up) return
        val at = atMs
        val had = entries.isNotEmpty() && state != STATE_IDLE
        shut()
        if (had) load(index, at)
        invalidateState()
    }

    private fun url(item: MediaItem): String = setup.address(item) ?: run {
        val uri = item.localConfiguration!!.uri
        if (uri.scheme == "content") {
            val fd = context.contentResolver.openFileDescriptor(uri, "r")!!.detachFd()
            "fdclose://$fd"
        } else if (uri.scheme == "file") uri.path!! else uri.toString()
    }

    private fun load(i: Int, at: Long) {
        ensure()
        index = i
        val mine = ++turn
        trouble = null
        state = STATE_BUFFERING
        loaded = false
        atEnd = false
        size = VideoSize.UNKNOWN
        tracks = Tracks.EMPTY
        ids.clear()
        subId = null
        underId = null
        atMs = at
        waitingFor = at
        lengthMs = 0
        readyMs = 0
        firstFrame = false
        onCues(emptyList(), emptyList())
        val item = entries[i].item
        val patient = !ending
        val stop = !go
        val speed = params.speed.toDouble()
        val sound = picks.preferredAudioLanguages.joinToString(",") { three(it) }
        val words = picks.preferredTextLanguages.joinToString(",") { three(it) }
        val noWords = C.TRACK_TYPE_TEXT in picks.disabledTrackTypes
        val noPicture = C.TRACK_TYPE_VIDEO in picks.disabledTrackTypes
        tell {
            if (mine != turn) return@tell
            address = try { url(item) } catch (e: Exception) {
                val code = if (e is SecurityException) PlaybackException.ERROR_CODE_IO_NO_PERMISSION else PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                main.post { if (up && mine == turn) fail(PlaybackException(e.message, e, code)) }
                return@tell
            }
            inside = item
            paused = stop
            MPVLib.setPropertyBoolean("pause", stop)
            MPVLib.setPropertyDouble("speed", speed)
            MPVLib.setPropertyString("alang", sound)
            MPVLib.setPropertyString("slang", words)
            MPVLib.setPropertyString("aid", "auto")
            MPVLib.setPropertyString("sid", if (noWords) "no" else "auto")
            MPVLib.setPropertyString("secondary-sid", "no")
            resting = false
            MPVLib.setPropertyString("vid", if (noPicture) "no" else "auto")
            setup.beforeFile(item)
            val go = { MPVLib.command("loadfile", address, "replace", "0", "start=${at / 1000.0}") }
            // Without a screen the decoder would start one way now and another way in a moment.
            if (attached != null || noPicture || !patient) { held = null; go() } else {
                held = go
                hand.postDelayed({ if (held === go) { held = null; if (alive) go() } }, 1500)
            }
        }
        ending = false
        watch(mine)
        if (go) ears(true)
    }

    /** A decoder that hangs takes mpv with it. Then at least say so. */
    private fun watch(mine: Int) {
        main.postDelayed({
            if (!up || mine != turn || loaded || state != STATE_BUFFERING) return@postDelayed
            val since = busySince
            if (since > 0 && SystemClock.elapsedRealtime() - since > 20_000) fail(PlaybackException("mpv is stuck", null, PlaybackException.ERROR_CODE_TIMEOUT)) else watch(mine)
        }, 5_000)
    }

    private fun three(l: String): String = Util.normalizeLanguageCode(l).let { two -> runCatching { java.util.Locale.forLanguageTag(two).isO3Language }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { "$two,$it" } ?: two }

    private fun fail(e: PlaybackException) {
        trouble = e
        state = STATE_IDLE
        ears(false)
        invalidateState()
    }

    // ---- What mpv reports. All of this arrives on mpv's own thread.

    override fun eventProperty(name: String) = news { gone(name) }

    override fun eventProperty(name: String, v: Double) {
        when (name) {
            "time-pos" -> if (waitingFor < 0) atMs = (v * 1000).toLong().coerceAtLeast(0)
            "demuxer-cache-time" -> readyMs = (v * 1000).toLong()
            "duration" -> news { if (loaded || state == STATE_BUFFERING) { lengthMs = (v * 1000).toLong(); invalidateState() } }
            "speed" -> ask({ MPVLib.getPropertyDouble("speed") ?: v }) { now -> if (kotlin.math.abs(now - params.speed) > 0.001) { params = params.withSpeed(now.toFloat()); invalidateState() } }
        }
    }

    override fun eventProperty(name: String, v: Long) {
        when (name) {
            "track-list/count" -> readTracks()
            "video-out-params/dw", "video-out-params/dh" -> readSize()
        }
    }

    override fun eventProperty(name: String, v: Boolean) {
        when (name) {
            "paused-for-cache" -> news { if (loaded && state != STATE_ENDED && state != STATE_IDLE) { state = if (v) STATE_BUFFERING else STATE_READY; invalidateState() } }
            "seekable" -> news { seekable = v; invalidateState() }
            "eof-reached" -> news { atEnd = v; if (v && loaded) ended() }
            // A key or a script of the owner's may pause as well.
            "pause" -> ask({ (MPVLib.getPropertyBoolean("pause") ?: paused).takeIf { it != paused } }) { now ->
                if (now != null && loaded && !ending && SystemClock.elapsedRealtime() - steppedAt > 700 && now == go && state == STATE_READY) {
                    go = !now
                    why = PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                    tell { paused = now }
                    if (go) ears(true)
                    invalidateState()
                }
            }
        }
    }

    override fun eventProperty(name: String, v: String) {
        when (name) {
            "sid", "secondary-sid", "aid" -> readTracks()
            "sub-text", "secondary-sub-text" -> readWords()
            "hwdec-current" -> news { onFacts() }
        }
    }

    override fun eventProperty(name: String, node: MPVNode) = Unit

    private fun gone(name: String) {
        when (name) {
            "sub-text", "secondary-sub-text" -> readWords()
            "sid", "secondary-sid", "aid" -> readTracks()
        }
    }

    override fun event(id: Int, node: MPVNode) {
        when (id) {
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> tell { opened() }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> ask({ MPVLib.getPropertyDouble("time-pos") to (MPVLib.getPropertyBoolean("eof-reached") == true) }) { (at, end) ->
                if (!loaded) return@ask
                if (waiting.get() == 0) {
                    waitingFor = -1
                    if (at != null) atMs = (at * 1000).toLong().coerceAtLeast(0)
                }
                if (state == STATE_BUFFERING || state == STATE_ENDED && !end) state = STATE_READY
                val first = !firstFrame
                firstFrame = true
                readSize()
                onFacts()
                newFrame = first
                invalidateState()
                newFrame = false
            }
            MPVLib.MpvEvent.MPV_EVENT_VIDEO_RECONFIG -> { readSize(); news { onFacts() } }
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                val reason = runCatching { node.get("reason")?.asString() }.getOrNull()
                val text = runCatching { node.get("file_error")?.asString() ?: node.get("error")?.asString() }.getOrNull()
                val mine = turn
                news {
                    if (mine != turn) return@news
                    if (reason == "error") fail(PlaybackException(text ?: "mpv couldn't play this", null, if (text?.contains("loading") == true) PlaybackException.ERROR_CODE_IO_UNSPECIFIED else PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
                    else if (reason == "eof" && loaded) ended()
                }
            }
        }
    }

    private var newFrame = false

    override fun logMessage(prefix: String, level: Int, text: String) {
        synchronized(said) { said += "[$prefix] ${text.trim()}"; while (said.size > 400) said.removeFirst() }
        if (level <= 30) Log.i("SecondShow", "mpv $prefix: ${text.trim()}")
    }

    fun lines(): List<String> = synchronized(said) { said.toList() }

    /** On [hand]: the film is open. The one that was asked for before it may still report in, so its name is checked. */
    private fun opened() {
        val mine = turn
        if (MPVLib.getPropertyString("path").let { it != null && it != address }) return
        val item = inside ?: return
        item.localConfiguration?.subtitleConfigurations?.forEach { s ->
            val path = if (s.uri.scheme == "file") s.uri.path!! else s.uri.toString()
            MPVLib.command("sub-add", path, "auto", s.label ?: "", s.language ?: "")
        }
        for ((path, title) in setup.sounds(item)) MPVLib.command("audio-add", path, "auto", title)
        val chapters = readChapters()
        val list = readList()
        main.post {
            if (!up || mine != turn) return@post
            loaded = true
            show(list)
            choose()
            onChapters(chapters)
            onFacts()
        }
    }

    private fun readChapters(): List<Chapter> = (0 until (MPVLib.getPropertyInt("chapter-list/count") ?: 0)).map { i ->
        Chapter(MPVLib.getPropertyString("chapter-list/$i/title")?.takeIf { it.isNotBlank() } ?: "Chapter ${i + 1}", ((MPVLib.getPropertyDouble("chapter-list/$i/time") ?: 0.0) * 1000).toLong())
    }

    private fun readSize() = ask({
        val w = MPVLib.getPropertyInt("video-out-params/dw") ?: MPVLib.getPropertyInt("dwidth") ?: 0
        val h = MPVLib.getPropertyInt("video-out-params/dh") ?: MPVLib.getPropertyInt("dheight") ?: 0
        val turned = (MPVLib.getPropertyInt("video-out-params/rotate") ?: 0) % 180 != 0
        if (w <= 0 || h <= 0) null else if (turned) VideoSize(h, w) else VideoSize(w, h)
    }) { new -> if (new != null && new != size) { size = new; invalidateState() } }

    /** What mpv found in the file, and which subtitles are on. */
    private class Found(val groups: List<Tracks.Group>, val ids: Map<String, Int>, val sub: String?, val under: String?)

    private fun readTracks() = ask(::readList) { if (loaded) show(it) }

    private fun show(found: Found) {
        ids.clear()
        ids.putAll(found.ids)
        subId = found.sub
        underId = found.under
        val new = Tracks(found.groups)
        val changed = new != tracks
        tracks = new
        if (changed) invalidateState()
        onTracks()
    }

    /** On [hand]. */
    private fun readList(): Found {
        val groups = ArrayList<Tracks.Group>()
        val ids = HashMap<String, Int>()
        val kinds = HashMap<String, String>()
        val words = HashMap<String, String>()
        for (i in 0 until (MPVLib.getPropertyInt("track-list/count") ?: 0)) {
            fun text(k: String) = MPVLib.getPropertyString("track-list/$i/$k")
            fun num(k: String) = MPVLib.getPropertyInt("track-list/$i/$k") ?: 0
            fun yes(k: String) = MPVLib.getPropertyBoolean("track-list/$i/$k") == true
            val type = when (text("type")) { "video" -> C.TRACK_TYPE_VIDEO; "audio" -> C.TRACK_TYPE_AUDIO; "sub" -> C.TRACK_TYPE_TEXT; else -> continue }
            if (type == C.TRACK_TYPE_VIDEO && (yes("image") || yes("albumart"))) continue
            val id = num("id")
            val from = text("external-filename")
            val codec = text("codec").orEmpty()
            val key = "mpv:${type}:$id" + if (from != null) ":side:$from" else ""
            ids[key] = id
            if (type == C.TRACK_TYPE_TEXT) { kinds["$id"] = codec; words["$id"] = key }
            var flags = 0
            if (yes("default")) flags = flags or C.SELECTION_FLAG_DEFAULT
            if (yes("forced")) flags = flags or C.SELECTION_FLAG_FORCED
            val format = Format.Builder().setId(key).setLanguage(text("lang")?.let(Util::normalizeLanguageCode)).setLabel(text("title"))
                .setSampleMimeType(mimeOf(type, codec)).setCodecs(codec).setChannelCount(num("demux-channel-count").takeIf { it > 0 } ?: Format.NO_VALUE)
                .setSampleRate(num("demux-samplerate").takeIf { it > 0 } ?: Format.NO_VALUE)
                .setWidth(num("demux-w").takeIf { it > 0 } ?: Format.NO_VALUE).setHeight(num("demux-h").takeIf { it > 0 } ?: Format.NO_VALUE)
                .setSelectionFlags(flags).build()
            groups += Tracks.Group(TrackGroup(key, format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(yes("selected")))
        }
        val sid = MPVLib.getPropertyString("sid")
        val second = MPVLib.getPropertyString("secondary-sid")
        // Styled and picture subtitles are mpv's to show. Plain words are drawn by the app, the same way for both engines.
        val was = painted to paintedSecond
        painted = kinds[sid]?.let { it in styled && !setup.plainWords || it in pictures } == true
        paintedSecond = kinds[second]?.let { it in pictures } == true
        if (!shown || was != painted to paintedSecond) {
            shown = true
            MPVLib.setPropertyBoolean("sub-visibility", painted)
            MPVLib.setPropertyBoolean("secondary-sub-visibility", paintedSecond)
        }
        readWords()
        return Found(groups, ids, words[sid], words[second])
    }

    /** These three belong to [hand]. */
    private var painted = false
    private var paintedSecond = false
    private var shown = false

    fun plain() = readTracks()

    private fun readWords() = ask({
        fun cues(property: String, skip: Boolean): List<Cue> {
            if (skip) return emptyList()
            val t = MPVLib.getPropertyString(property)?.trim().orEmpty()
            return if (t.isEmpty()) emptyList() else listOf(Cue.Builder().setText(t).build())
        }
        cues("sub-text", painted) to cues("secondary-sub-text", paintedSecond)
    }) { (a, b) -> if (loaded) onCues(a, b) }

    private fun ended() {
        if (state == STATE_ENDED || ending) return
        if (lengthMs > 0) atMs = lengthMs
        when {
            repeat == REPEAT_MODE_ONE -> { waitingFor = 0; atMs = 0; tell { MPVLib.command("seek", "0", "absolute") }; pause(!go) }
            pauseAtEnd && index < entries.size - 1 -> { go = false; why = PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM; ears(false); invalidateState() }
            index < entries.size - 1 || repeat == REPEAT_MODE_ALL && entries.isNotEmpty() -> {
                ending = true
                jump = DISCONTINUITY_REASON_AUTO_TRANSITION to 0L
                load(if (index < entries.size - 1) index + 1 else 0, 0)
                invalidateState()
                jump = null
            }
            else -> { state = STATE_ENDED; ears(false); invalidateState() }
        }
    }

    // ---- The state Android sees

    override fun getState(): State {
        val b = State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(go, why)
            .setPlaybackState(if (entries.isEmpty() && state != STATE_ENDED) STATE_IDLE else state)
            .setPlaybackParameters(params)
            .setTrackSelectionParameters(picks)
            .setAudioSessionId(audioSession)
            .setVolume(gain)
            .setRepeatMode(repeat)
            .setVideoSize(size)
            .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).setMaxSeekToPreviousPositionMs(4_000)
            .setNewlyRenderedFirstFrame(newFrame)
            .setPlaylist(entries.mapIndexed { i, e ->
                MediaItemData.Builder(e.uid).setMediaItem(e.item).apply {
                    if (i == index) {
                        setTracks(tracks)
                        setDurationUs(if (lengthMs > 0) lengthMs * 1000 else C.TIME_UNSET)
                        setIsSeekable(seekable || !loaded)
                    }
                }.build()
            })
        if (state == STATE_IDLE) b.setPlayerError(trouble)
        if (entries.isNotEmpty()) {
            b.setCurrentMediaItemIndex(index.coerceIn(0, entries.size - 1))
            b.setContentPositionMs { atMs }
            b.setContentBufferedPositionMs { maxOf(readyMs, atMs) }
            jump?.let { (reason, at) -> b.setPositionDiscontinuity(reason, at) }
        }
        return b.build()
    }

    private val done: ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleSetPlayWhenReady(on: Boolean): ListenableFuture<*> {
        if (on && !ears(true)) return done
        go = on
        why = PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
        if (!on) ears(false)
        if (up) {
            // At the last frame there is nothing left to play. Going on means the next film.
            if (on && loaded && atEnd && index < entries.size - 1 && state == STATE_READY) load(index + 1, 0) else pause(!on)
        }
        return done
    }

    override fun handlePrepare(): ListenableFuture<*> {
        if (entries.isNotEmpty() && state == STATE_IDLE) load(index, atMs)
        return done
    }

    override fun handleStop(): ListenableFuture<*> {
        halt()
        loaded = false
        state = STATE_IDLE
        trouble = null
        ears(false)
        onCues(emptyList(), emptyList())
        return done
    }

    private fun halt() { turn++; live { held = null; MPVLib.command("stop") } }

    override fun handleRelease(): ListenableFuture<*> { shut(); return done }

    override fun handleSetMediaItems(items: List<MediaItem>, start: Int, at: Long): ListenableFuture<*> {
        val was = state
        entries = items.map { Entry(Any(), it) }
        index = if (start == C.INDEX_UNSET) 0 else start.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        atMs = if (at == C.TIME_UNSET) 0 else at
        lengthMs = 0
        tracks = Tracks.EMPTY
        size = VideoSize.UNKNOWN
        loaded = false
        if (items.isEmpty()) { halt(); state = STATE_IDLE } else if (was != STATE_IDLE) load(index, atMs)
        return done
    }

    override fun handleAddMediaItems(i: Int, items: List<MediaItem>): ListenableFuture<*> {
        entries = entries.toMutableList().apply { addAll(i, items.map { Entry(Any(), it) }) }
        if (i <= index && entries.size > items.size) index += items.size
        return done
    }

    override fun handleRemoveMediaItems(from: Int, to: Int): ListenableFuture<*> {
        val current = index in from until to
        entries = entries.toMutableList().apply { subList(from, to).clear() }
        if (index >= to) index -= to - from else if (current) {
            index = from.coerceAtMost((entries.size - 1).coerceAtLeast(0))
            if (entries.isEmpty()) { halt(); state = STATE_IDLE } else if (state != STATE_IDLE) load(index, 0)
        }
        return done
    }

    override fun handleMoveMediaItems(from: Int, to: Int, new: Int): ListenableFuture<*> {
        val playing = entries.getOrNull(index)
        entries = entries.toMutableList().apply { val moved = subList(from, to).toList(); subList(from, to).clear(); addAll(new, moved) }
        index = entries.indexOfFirst { it === playing }.coerceAtLeast(0)
        return done
    }

    override fun handleReplaceMediaItems(from: Int, to: Int, items: List<MediaItem>): ListenableFuture<*> {
        entries = entries.toMutableList().apply { for (k in from until to) items.getOrNull(k - from)?.let { set(k, Entry(this[k].uid, it)) } }
        return done
    }

    override fun handleSeek(i: Int, at: Long, command: Int): ListenableFuture<*> {
        if (entries.isEmpty()) return done
        val to = if (at == C.TIME_UNSET) 0L else at
        val which = if (i == C.INDEX_UNSET) index else i
        if (which != index || !up || !loaded) {
            index = which.coerceIn(0, entries.size - 1)
            atMs = to
            if (state != STATE_IDLE) load(index, to)
            return done
        }
        atMs = to
        waitingFor = to
        if (state == STATE_ENDED) state = STATE_BUFFERING
        // A finger asks for places faster than mpv can go there. Only the newest one counts.
        waiting.incrementAndGet()
        val stop = !go
        tell {
            if (waiting.decrementAndGet() > 0) return@tell
            MPVLib.command("seek", (to / 1000.0).toString(), if (setup.exactSeek && !rough) "absolute+exact" else "absolute+keyframes")
            paused = stop
            MPVLib.setPropertyBoolean("pause", stop)
        }
        return done
    }

    private var steppedAt = 0L

    /** mpv lets go and stops again for each frame. That isn't the film being played. */
    fun step(forward: Boolean) {
        if (!up) return
        steppedAt = SystemClock.elapsedRealtime()
        tell { MPVLib.command(if (forward) "frame-step" else "frame-back-step") }
        // mpv says little while it's paused, so it is asked where it is.
        for (wait in listOf(120L, 400L, 900L)) main.postDelayed({
            ask({ MPVLib.getPropertyDouble("time-pos") }) { at -> if (at != null && loaded && !go && waiting.get() == 0) { atMs = (at * 1000).toLong().coerceAtLeast(0); invalidateState() } }
        }, wait)
    }

    /** While a finger drags along the film, near enough is good enough, and much faster. */
    @Volatile var rough = false

    override fun handleSetPlaybackParameters(p: PlaybackParameters): ListenableFuture<*> {
        params = p
        live { MPVLib.setPropertyDouble("speed", p.speed.toDouble()) }
        return done
    }

    override fun handleSetRepeatMode(mode: Int): ListenableFuture<*> { repeat = mode; return done }

    override fun handleSetVolume(v: Float, operation: Int): ListenableFuture<*> {
        gain = v
        live { MPVLib.setPropertyDouble("volume", v * 100.0) }
        return done
    }

    override fun handleSetTrackSelectionParameters(p: TrackSelectionParameters): ListenableFuture<*> {
        val before = picks
        picks = p
        if (loaded && before != p) choose()
        return done
    }

    private fun choose() {
        val wants = listOf(C.TRACK_TYPE_AUDIO to "aid", C.TRACK_TYPE_TEXT to "sid", C.TRACK_TYPE_VIDEO to "vid").mapNotNull { (type, property) ->
            val over = picks.overrides.values.firstOrNull { it.type == type }?.takeIf { it.trackIndices.isNotEmpty() }
            when {
                type in picks.disabledTrackTypes -> property to "no"
                over != null -> ids[over.mediaTrackGroup.getFormat(0).id]?.let { property to "$it" }
                else -> property to null
            }
        }
        if (C.TRACK_TYPE_VIDEO in picks.disabledTrackTypes) size = VideoSize.UNKNOWN
        tell {
            for ((property, want) in wants) {
                if (property == "vid" && resting) { if (want == "no") resting = false; continue }
                val now = MPVLib.getPropertyString(property)
                val to = want ?: if (now == "no") "auto" else continue
                if (now == to) continue
                // mpv refuses a subtitle that is already on as the other one.
                if (property == "sid" && to == MPVLib.getPropertyString("secondary-sid")) MPVLib.setPropertyString("secondary-sid", "no")
                MPVLib.setPropertyString(property, to)
            }
        }
        readTracks()
    }

    /** The second subtitle, or none. */
    fun second(id: String?) {
        val n = id?.let { ids[it] }?.toString() ?: "no"
        live { if (n == "no" || n != MPVLib.getPropertyString("sid")) MPVLib.setPropertyString("secondary-sid", n) }
        if (up) readTracks()
    }

    private var subId: String? = null
    private var underId: String? = null
    fun secondId(): String? = underId

    /** Called when the tracks or the choice among them changed, also when Android's own idea of them didn't. */
    var onTracks: () -> Unit = {}

    // ---- The screen

    private var window: Window? = null
    private val windows = HashMap<SurfaceHolder, Window>()
    /** Belongs to [hand]. */
    private var attached: SurfaceHolder? = null

    /** Follows one surface until Android takes it away. mpv has to let go of it before that. */
    private inner class Window(val h: SurfaceHolder) : SurfaceHolder.Callback {
        override fun surfaceCreated(h: SurfaceHolder) { if (up && window === this) attach(h) }
        override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) { live { if (attached === h) MPVLib.setPropertyString("android-surface-size", "${w}x$height") } }
        override fun surfaceDestroyed(h: SurfaceHolder) {
            val gone = CountDownLatch(1)
            hand.post { if (alive && attached === h) letGo(); gone.countDown() }
            // Not for ever: a hung decoder mustn't take the app with it.
            if (!gone.await(1500, TimeUnit.MILLISECONDS)) Log.w("SecondShow", "mpv didn't let go of the screen in time")
            if (window !== this) { h.removeCallback(this); windows -= h }
        }
    }

    override fun handleSetVideoOutput(output: Any): ListenableFuture<*> {
        val h = when (output) { is SurfaceView -> output.holder; is SurfaceHolder -> output; else -> return done }
        if (h === window?.h) return done
        val w = windows.getOrPut(h) { Window(h).also(h::addCallback) }
        window = w
        if (up && h.surface?.isValid == true) attach(h)
        return done
    }

    override fun handleClearVideoOutput(output: Any?): ListenableFuture<*> {
        val h = window?.h ?: return done
        window = null
        live { if (attached === h) letGo() }
        return done
    }

    private fun attach(h: SurfaceHolder) {
        val surface = h.surface
        val r = h.surfaceFrame
        val across = "${r.width()}x${r.height()}"
        tell {
            if (attached === h || !surface.isValid) return@tell
            letGo()
            MPVLib.attachSurface(surface)
            attached = h
            MPVLib.setPropertyString("android-surface-size", across)
            MPVLib.setOptionString("force-window", "yes")
            MPVLib.setPropertyString("vo", setup.vo)
            held?.let { held = null; it() }
            if (resting) { resting = false; MPVLib.setPropertyString("vid", "auto") }
        }
    }

    /** On [hand]. */
    private fun letGo() {
        if (attached == null) return
        attached = null
        // With its picture off, mpv closes the decoder in good order, and sound alone costs less battery. A silent film would end, so it keeps its picture.
        if (MPVLib.getPropertyBoolean("idle-active") == false && MPVLib.getPropertyString("vid") != "no" && (MPVLib.getPropertyString("aid") ?: "no") != "no") { resting = true; MPVLib.setPropertyString("vid", "no") }
        MPVLib.setPropertyString("vo", "null")
        MPVLib.setPropertyString("force-window", "no")
        MPVLib.detachSurface()
    }

    // ---- Manners: sharing the sound with other apps, and keeping the phone from dozing off

    private val audio = context.getSystemService(AudioManager::class.java)
    private var resume = false
    private val ear = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (go) {
                resume = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                go = false
                why = PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                pause(true)
                invalidateState()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> { val v = gain * 25.0; live { MPVLib.setPropertyDouble("volume", v) } }
            AudioManager.AUDIOFOCUS_GAIN -> {
                val v = gain * 100.0
                live { MPVLib.setPropertyDouble("volume", v) }
                if (resume) { resume = false; go = true; pause(false); invalidateState() }
            }
        }
    }
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setOnAudioFocusChangeListener(ear, main).build()
    private val awake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "secondshow:mpv").apply { setReferenceCounted(false) }
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (go) { go = false; why = PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY; pause(true); ears(false); invalidateState() }
        }
    }
    private var listening = false

    private fun ears(on: Boolean): Boolean {
        if (on == listening) return true
        if (on) {
            if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
            context.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            awake.acquire(6 * 60 * 60 * 1000L)
        } else {
            // Focus is kept while another app has only borrowed it, so the film can carry on by itself afterwards.
            if (!resume) audio.abandonAudioFocusRequest(focus)
            runCatching { context.unregisterReceiver(unplugged) }
            runCatching { awake.release() }
        }
        listening = on
        return true
    }

    companion object {
        private val styled = setOf("ass", "ssa")
        private val pictures = setOf("hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub", "dvb_teletext", "arib_caption")

        private val commands: Player.Commands = Player.Commands.Builder().addAllCommands().removeAll(
            COMMAND_SET_DEVICE_VOLUME, COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS, COMMAND_ADJUST_DEVICE_VOLUME, COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS, COMMAND_GET_DEVICE_VOLUME,
            COMMAND_SET_SHUFFLE_MODE, COMMAND_SET_PLAYLIST_METADATA, COMMAND_SET_AUDIO_ATTRIBUTES, COMMAND_GET_TEXT,
        ).build()

        fun mimeOf(type: Int, codec: String): String = when (type) {
            C.TRACK_TYPE_AUDIO -> when (codec) {
                "aac", "aac_latm" -> MimeTypes.AUDIO_AAC; "ac3" -> MimeTypes.AUDIO_AC3; "eac3" -> MimeTypes.AUDIO_E_AC3; "truehd" -> MimeTypes.AUDIO_TRUEHD
                "dts" -> MimeTypes.AUDIO_DTS; "opus" -> MimeTypes.AUDIO_OPUS; "flac" -> MimeTypes.AUDIO_FLAC; "vorbis" -> MimeTypes.AUDIO_VORBIS; "mp3", "mp3float", "mp2" -> MimeTypes.AUDIO_MPEG
                "wmav1", "wmav2", "wmapro" -> "audio/WMA"
                else -> "audio/" + codec.substringBefore('_')
            }
            C.TRACK_TYPE_TEXT -> when (codec) {
                "ass", "ssa" -> MimeTypes.TEXT_SSA; "hdmv_pgs_subtitle" -> MimeTypes.APPLICATION_PGS; "dvd_subtitle" -> MimeTypes.APPLICATION_VOBSUB; "dvb_subtitle" -> MimeTypes.APPLICATION_DVBSUBS
                "webvtt" -> MimeTypes.TEXT_VTT; else -> MimeTypes.APPLICATION_SUBRIP
            }
            else -> videoMime(codec)
        }

        fun videoMime(codec: String): String = when (codec) {
            "h264" -> MimeTypes.VIDEO_H264; "hevc" -> MimeTypes.VIDEO_H265; "av1" -> MimeTypes.VIDEO_AV1; "vp9" -> MimeTypes.VIDEO_VP9; "vp8" -> MimeTypes.VIDEO_VP8
            "mpeg2video" -> MimeTypes.VIDEO_MPEG2; "mpeg4" -> MimeTypes.VIDEO_MP4V
            "wmv1" -> "video/WMV 7"; "wmv2" -> "video/WMV 8"; "wmv3" -> "video/WMV 9"; "flv1" -> "video/Sorenson H.263"; "vp6f", "vp6a", "vp6" -> "video/VP6"
            else -> "video/" + codec.replace("video", "")
        }
    }
}
