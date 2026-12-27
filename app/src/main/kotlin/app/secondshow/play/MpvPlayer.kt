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
import android.os.Looper
import android.os.PowerManager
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

/**
 * mpv's engine, dressed as an Android player, so the rest of the app can't tell which of the two is running.
 *
 * It plays what the phone's own chip can't: WMV, old Flash films, RealMedia. It also does what a chip can't:
 * redraw every frame, for Anime4K, picture filters and mpv's own settings.
 */
@OptIn(UnstableApi::class)
class MpvPlayer(private val context: Context, private val audioSession: Int, private val setup: MpvSetup) :
    SimpleBasePlayer(Looper.getMainLooper()), MPVLib.EventObserver, MPVLib.LogObserver, SurfaceHolder.Callback {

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
    private val sideOf = HashMap<Int, String>()

    // ---- Starting and stopping the engine

    private fun ensure() {
        if (up) return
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
        up = true
        setup.after()
        MPVLib.setPropertyDouble("volume", gain * 100.0)
        holder?.let { h -> if (h.surface?.isValid == true) attach(h) }
    }

    /** Lets go of the engine and its memory. The next film starts it again, with whatever settings hold then. */
    fun shut() {
        if (!up) return
        up = false
        loaded = false
        MPVLib.removeObserver(this)
        MPVLib.removeLogObserver(this)
        if (attached) { MPVLib.setPropertyString("vo", "null"); MPVLib.detachSurface(); attached = false }
        MPVLib.destroy()
        main.removeCallbacksAndMessages(null)
        ears(false)
    }

    /** Runs [change] on the running engine, or does nothing when it is off. */
    fun live(change: () -> Unit) { if (up) runCatching(change).onFailure { Log.w("SecondShow", "mpv refused", it) } }

    val running: Boolean get() = up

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
        trouble = null
        state = STATE_BUFFERING
        loaded = false
        ending = false
        size = VideoSize.UNKNOWN
        tracks = Tracks.EMPTY
        ids.clear()
        sideOf.clear()
        atMs = at
        waitingFor = at
        lengthMs = 0
        readyMs = 0
        firstFrame = false
        onCues(emptyList(), emptyList())
        val item = entries[i].item
        val address = try { url(item) } catch (e: Exception) {
            fail(PlaybackException(e.message, e, if (e is SecurityException) PlaybackException.ERROR_CODE_IO_NO_PERMISSION else PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
            return
        }
        MPVLib.setPropertyBoolean("pause", !go)
        MPVLib.setPropertyDouble("speed", params.speed.toDouble())
        MPVLib.setPropertyString("alang", picks.preferredAudioLanguages.joinToString(",") { three(it) })
        MPVLib.setPropertyString("slang", picks.preferredTextLanguages.joinToString(",") { three(it) })
        MPVLib.setPropertyString("aid", "auto")
        MPVLib.setPropertyString("sid", if (C.TRACK_TYPE_TEXT in picks.disabledTrackTypes) "no" else "auto")
        MPVLib.setPropertyString("secondary-sid", "no")
        MPVLib.setPropertyString("vid", if (C.TRACK_TYPE_VIDEO in picks.disabledTrackTypes) "no" else "auto")
        setup.beforeFile(item)
        MPVLib.command("loadfile", address, "replace", "0", "start=${at / 1000.0}")
        if (go) ears(true)
    }

    private fun three(l: String): String = Util.normalizeLanguageCode(l).let { two -> runCatching { java.util.Locale.forLanguageTag(two).isO3Language }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { "$two,$it" } ?: two }

    private fun fail(e: PlaybackException) {
        trouble = e
        state = STATE_IDLE
        ears(false)
        invalidateState()
    }

    // ---- What mpv reports. All of this arrives on mpv's own thread.

    override fun eventProperty(name: String) = main.post { gone(name) }.let { }

    override fun eventProperty(name: String, v: Double) {
        when (name) {
            "time-pos" -> if (waitingFor < 0) atMs = (v * 1000).toLong().coerceAtLeast(0)
            "demuxer-cache-time" -> readyMs = (v * 1000).toLong()
            "duration" -> { lengthMs = (v * 1000).toLong(); main.post { invalidateState() } }
            "speed" -> main.post { if (up && kotlin.math.abs(v - params.speed) > 0.001) { params = params.withSpeed(v.toFloat()); invalidateState() } }
        }
    }

    override fun eventProperty(name: String, v: Long) {
        main.post {
            if (!up) return@post
            when (name) {
                "track-list/count" -> readTracks()
                "video-out-params/dw", "video-out-params/dh" -> readSize()
            }
        }
    }

    override fun eventProperty(name: String, v: Boolean) {
        main.post {
            if (!up) return@post
            when (name) {
                "paused-for-cache" -> if (loaded && state != STATE_ENDED && state != STATE_IDLE) { state = if (v) STATE_BUFFERING else STATE_READY; invalidateState() }
                "seekable" -> { seekable = v; invalidateState() }
                "eof-reached" -> if (v && loaded) ended()
                // A key or a script of the owner's may pause as well.
                "pause" -> if (loaded && !ending && android.os.SystemClock.elapsedRealtime() - steppedAt > 700 && v == go && state == STATE_READY) { go = !v; why = PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST; if (go) ears(true); invalidateState() }
            }
        }
    }

    override fun eventProperty(name: String, v: String) {
        main.post {
            if (!up) return@post
            when (name) {
                "sid", "secondary-sid", "aid" -> readTracks()
                "sub-text", "secondary-sub-text" -> readWords()
                "hwdec-current" -> onFacts()
            }
        }
    }

    override fun eventProperty(name: String, node: MPVNode) = Unit

    private fun gone(name: String) {
        if (!up) return
        when (name) {
            "sub-text", "secondary-sub-text" -> readWords()
            "sid", "secondary-sid", "aid" -> readTracks()
        }
    }

    override fun event(id: Int, node: MPVNode) {
        when (id) {
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> main.post { if (up) opened() }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> main.post {
                if (!up || !loaded) return@post
                waitingFor = -1
                atMs = ((MPVLib.getPropertyDouble("time-pos") ?: (atMs / 1000.0)) * 1000).toLong().coerceAtLeast(0)
                if (state == STATE_BUFFERING || state == STATE_ENDED && MPVLib.getPropertyBoolean("eof-reached") != true) state = STATE_READY
                val first = !firstFrame
                firstFrame = true
                readSize()
                onFacts()
                newFrame = first
                invalidateState()
                newFrame = false
            }
            MPVLib.MpvEvent.MPV_EVENT_VIDEO_RECONFIG -> main.post { if (up) { readSize(); onFacts() } }
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                val reason = runCatching { node.get("reason")?.asString() }.getOrNull()
                val text = runCatching { node.get("file_error")?.asString() ?: node.get("error")?.asString() }.getOrNull()
                main.post {
                    if (!up) return@post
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

    private fun opened() {
        loaded = true
        ids.clear()
        val item = entries.getOrNull(index)?.item ?: return
        item.localConfiguration?.subtitleConfigurations?.forEach { s ->
            val path = if (s.uri.scheme == "file") s.uri.path!! else s.uri.toString()
            MPVLib.command("sub-add", path, "auto", s.label ?: "", s.language ?: "")
            sideOf[-1 - sideOf.size] = path
        }
        for ((path, title) in setup.sounds(item)) MPVLib.command("audio-add", path, "auto", title)
        readTracks()
        choose()
        readChapters()
        onFacts()
    }

    private fun readChapters() {
        val n = MPVLib.getPropertyInt("chapter-list/count") ?: 0
        onChapters((0 until n).map { i ->
            Chapter(MPVLib.getPropertyString("chapter-list/$i/title")?.takeIf { it.isNotBlank() } ?: "Chapter ${i + 1}", ((MPVLib.getPropertyDouble("chapter-list/$i/time") ?: 0.0) * 1000).toLong())
        })
    }

    private fun readSize() {
        val w = MPVLib.getPropertyInt("video-out-params/dw") ?: MPVLib.getPropertyInt("dwidth") ?: 0
        val h = MPVLib.getPropertyInt("video-out-params/dh") ?: MPVLib.getPropertyInt("dheight") ?: 0
        if (w <= 0 || h <= 0) return
        val turned = (MPVLib.getPropertyInt("video-out-params/rotate") ?: 0) % 180 != 0
        val new = if (turned) VideoSize(h, w) else VideoSize(w, h)
        if (new != size) { size = new; invalidateState() }
    }

    private fun readTracks() {
        if (!loaded) return
        ids.clear()
        val groups = ArrayList<Tracks.Group>()
        val n = MPVLib.getPropertyInt("track-list/count") ?: 0
        for (i in 0 until n) {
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
        val new = Tracks(groups)
        val changed = new != tracks
        tracks = new
        ownWords()
        if (changed) invalidateState()
    }

    /** Which subtitles mpv shows itself: styled and picture ones. Plain words are drawn by the app, the same way for both engines. */
    private var painted = false
    private var paintedSecond = false
    private fun kind(sid: String?): String? {
        val id = sid?.toIntOrNull() ?: return null
        val n = MPVLib.getPropertyInt("track-list/count") ?: 0
        for (i in 0 until n) if (MPVLib.getPropertyString("track-list/$i/type") == "sub" && MPVLib.getPropertyInt("track-list/$i/id") == id) return MPVLib.getPropertyString("track-list/$i/codec")
        return null
    }

    fun plain() = live { if (loaded) ownWords() }

    private fun ownWords() {
        painted = kind(MPVLib.getPropertyString("sid"))?.let { it in styled && !setup.plainWords || it in pictures } == true
        paintedSecond = kind(MPVLib.getPropertyString("secondary-sid"))?.let { it in pictures } == true
        MPVLib.setPropertyBoolean("sub-visibility", painted)
        MPVLib.setPropertyBoolean("secondary-sub-visibility", paintedSecond)
        readWords()
    }

    private fun readWords() {
        fun cues(property: String, skip: Boolean): List<Cue> {
            if (skip) return emptyList()
            val t = MPVLib.getPropertyString(property)?.trim().orEmpty()
            return if (t.isEmpty()) emptyList() else listOf(Cue.Builder().setText(t).build())
        }
        onCues(cues("sub-text", painted), cues("secondary-sub-text", paintedSecond))
    }

    private fun ended() {
        if (state == STATE_ENDED || ending) return
        if (lengthMs > 0) atMs = lengthMs
        when {
            repeat == REPEAT_MODE_ONE -> { waitingFor = 0; atMs = 0; MPVLib.command("seek", "0", "absolute"); MPVLib.setPropertyBoolean("pause", !go) }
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
            if (on && loaded && MPVLib.getPropertyBoolean("eof-reached") == true && index < entries.size - 1 && state == STATE_READY) { load(index + 1, 0) } else MPVLib.setPropertyBoolean("pause", !on)
        }
        return done
    }

    override fun handlePrepare(): ListenableFuture<*> {
        if (entries.isNotEmpty() && state == STATE_IDLE) load(index, atMs)
        return done
    }

    override fun handleStop(): ListenableFuture<*> {
        if (up) MPVLib.command("stop")
        loaded = false
        state = STATE_IDLE
        trouble = null
        ears(false)
        onCues(emptyList(), emptyList())
        return done
    }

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
        if (items.isEmpty()) { if (up) MPVLib.command("stop"); state = STATE_IDLE } else if (was != STATE_IDLE) load(index, atMs)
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
            if (entries.isEmpty()) { if (up) MPVLib.command("stop"); state = STATE_IDLE } else if (state != STATE_IDLE) load(index, 0)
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
        MPVLib.command("seek", (to / 1000.0).toString(), if (setup.exactSeek && !rough) "absolute+exact" else "absolute+keyframes")
        MPVLib.setPropertyBoolean("pause", !go)
        return done
    }

    private var steppedAt = 0L

    /** mpv lets go and stops again for each frame. That isn't the film being played. */
    fun step(forward: Boolean) = live {
        steppedAt = android.os.SystemClock.elapsedRealtime()
        MPVLib.command(if (forward) "frame-step" else "frame-back-step")
    }

    /** While a finger drags along the film, near enough is good enough, and much faster. */
    var rough = false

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
        for ((type, property) in listOf(C.TRACK_TYPE_AUDIO to "aid", C.TRACK_TYPE_TEXT to "sid", C.TRACK_TYPE_VIDEO to "vid")) {
            val off = type in picks.disabledTrackTypes
            val over = picks.overrides.values.firstOrNull { it.type == type }?.takeIf { it.trackIndices.isNotEmpty() }
            val want = when {
                off -> "no"
                over != null -> ids[over.mediaTrackGroup.getFormat(0).id]?.toString() ?: continue
                else -> if (MPVLib.getPropertyString(property) == "no") "auto" else continue
            }
            if (MPVLib.getPropertyString(property) != want) MPVLib.setPropertyString(property, want)
        }
        if (C.TRACK_TYPE_VIDEO in picks.disabledTrackTypes) { size = VideoSize.UNKNOWN }
        readTracks()
    }

    /** The second subtitle, or none. */
    fun second(id: String?) = live {
        MPVLib.setPropertyString("secondary-sid", id?.let { ids[it] }?.toString() ?: "no")
        ownWords()
    }

    fun secondId(): String? = if (!up || !loaded) null else MPVLib.getPropertyString("secondary-sid")?.toIntOrNull()?.let { n -> ids.entries.firstOrNull { it.value == n && it.key.startsWith("mpv:${C.TRACK_TYPE_TEXT}:") }?.key }

    // ---- The screen

    private var holder: SurfaceHolder? = null
    private var attached = false

    override fun handleSetVideoOutput(output: Any): ListenableFuture<*> {
        val h = when (output) { is SurfaceView -> output.holder; is SurfaceHolder -> output; else -> return done }
        if (h === holder) return done
        holder?.removeCallback(this)
        holder = h
        h.addCallback(this)
        if (up && h.surface?.isValid == true) attach(h)
        return done
    }

    override fun handleClearVideoOutput(output: Any?): ListenableFuture<*> {
        holder?.removeCallback(this)
        holder = null
        detach()
        return done
    }

    private fun attach(h: SurfaceHolder) {
        if (attached) return
        MPVLib.attachSurface(h.surface)
        attached = true
        val r = h.surfaceFrame
        MPVLib.setPropertyString("android-surface-size", "${r.width()}x${r.height()}")
        MPVLib.setOptionString("force-window", "yes")
        MPVLib.setPropertyString("vo", setup.vo)
    }

    private fun detach() {
        if (!attached || !up) return
        MPVLib.setPropertyString("vo", "null")
        MPVLib.setPropertyString("force-window", "no")
        MPVLib.detachSurface()
        attached = false
    }

    override fun surfaceCreated(h: SurfaceHolder) { if (up) attach(h) }
    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) { if (attached) MPVLib.setPropertyString("android-surface-size", "${w}x$height") }
    override fun surfaceDestroyed(h: SurfaceHolder) = detach()

    // ---- Manners: sharing the sound with other apps, and keeping the phone from dozing off

    private val audio = context.getSystemService(AudioManager::class.java)
    private var resume = false
    private val ear = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (go) {
                resume = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                go = false
                why = PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                live { MPVLib.setPropertyBoolean("pause", true) }
                invalidateState()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> live { MPVLib.setPropertyDouble("volume", gain * 25.0) }
            AudioManager.AUDIOFOCUS_GAIN -> {
                live { MPVLib.setPropertyDouble("volume", gain * 100.0) }
                if (resume) { resume = false; go = true; live { MPVLib.setPropertyBoolean("pause", false) }; invalidateState() }
            }
        }
    }
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setOnAudioFocusChangeListener(ear, main).build()
    private val awake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "secondshow:mpv").apply { setReferenceCounted(false) }
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (go) { go = false; why = PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY; live { MPVLib.setPropertyBoolean("pause", true) }; ears(false); invalidateState() }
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
