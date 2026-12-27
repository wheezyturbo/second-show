package app.secondshow.play

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.ScrubbingModeParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.secondshow.data.Engine
import app.secondshow.data.History
import app.secondshow.data.Prefs
import app.secondshow.data.Watching
import app.secondshow.library.Library
import app.secondshow.library.Subtitles
import app.secondshow.model.Chapter
import app.secondshow.model.Film
import app.secondshow.model.Track
import app.secondshow.model.clock
import app.secondshow.net.Net
import app.secondshow.net.Post
import com.google.common.util.concurrent.ListenableFuture
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegMediaSourceFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegTextRenderer
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.withFfmpegSubtitles
import io.github.anilbeesetti.nextlib.media3ext.renderer.NextTextRenderer
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import `is`.xyz.mpv.MPVLib
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which part of the phone is turning the file into pictures. */
enum class Way { Chip, PhoneSoftware, OwnSoftware, Mpv }

data class Facts(
    val way: Way? = null,
    val decoder: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val rate: Float = 0f,
    val codec: String = "",
    val hdr: String? = null,
    val audio: String = "",
    val audioDecoder: String = "",
    val firstFrameMs: Long = -1,
    val ffmpegReader: Boolean = false,
)

data class Now(
    val film: Film? = null,
    val playing: Boolean = false,
    val waiting: Boolean = false,
    val ended: Boolean = false,
    val durationMs: Long = 0,
    val live: Boolean = false,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val speed: Float = 1f,
    val audio: List<Track> = emptyList(),
    val subtitles: List<Track> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val loop: Pair<Long, Long?>? = null,
    val facts: Facts = Facts(),
    val trouble: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val soundOnly: Boolean = false,
)

/**
 * The projector. There is one for the whole app, so a film carries on while screens come and go.
 *
 * Films go from the phone's own video chip straight to the screen. Nothing redraws the frames on the
 * way, which is what keeps HDR intact and the battery alone. When the chip can't take a film, or Android can't
 * read its container, FFmpeg takes over by itself and the film carries on from the same second. When a film needs
 * more than that, or someone asks for something a chip can't do, mpv's engine takes over the same way.
 */
@OptIn(UnstableApi::class)
class Playback(
    private val app: Context, private val prefs: Prefs, private val history: History, private val library: Library, private val net: Net, private val scope: CoroutineScope,
) {
    private val session = app.getSystemService(AudioManager::class.java).generateAudioSessionId()
    private val decoders = DecoderManager()
    val desk = SoundDesk(session)
    @Volatile private var shiftUs = 0L

    private val flow = MutableStateFlow(Now())
    val now: StateFlow<Now> get() = flow

    /** When the sleep timer stops the film: a time, 0 for the end of this film, or nothing. */
    val sleepAt = MutableStateFlow<Long?>(null)

    /** One-line messages for the person watching. */
    val notes = MutableStateFlow<Pair<Long, String>?>(null)

    private var queue: List<Film> = emptyList()
    /** Films that FFmpeg reads instead of Android's own readers, and the ones both have been tried on. */
    private val byFfmpeg = HashSet<String>()
    private val readersTried = HashSet<String>()

    /** Goes up with every film opened, so a screen that is still closing can't stop the film that came after it. */
    var opened = 0
        private set
    private val tried = HashMap<String, Int>()
    private val sidecars = HashMap<String, List<Subtitles.Ready>>()
    private var openedAt = 0L
    private var ticker: Job? = null
    private var reloading = false
    private var controller: ListenableFuture<MediaController>? = null
    private var chapterJob: Job? = null

    val setup = MpvSetup(app, prefs, net)

    /** The subtitle track the second set of renderers takes, and the first set leaves alone. */
    @Volatile private var secondFormat: Format? = null
    private val texts = ArrayList<Picky>()
    /** The player wraps its renderers, so they are known by their place: the second set was put in last. */
    private val secondsAt: List<Int> by lazy { (0 until chip.rendererCount).filter { chip.getRendererType(it) == C.TRACK_TYPE_TEXT }.takeLast(2) }

    private val renderers = object : NextRenderersFactory(app) {
        /** Two sets, for two subtitles at once. */
        override fun buildTextRenderers(context: Context, output: TextOutput, looper: Looper, mode: Int, out: ArrayList<Renderer>) {
            val under = object : TextOutput {
                override fun onCues(group: CueGroup) { if (!onMpv) { secondWords = group.cues; speak() } }
            }
            val sets = listOf(FfmpegTextRenderer(context, output, looper, setup.fonts), NextTextRenderer(output, looper)).map { Picky(it) { f -> f != secondFormat } } +
                listOf(FfmpegTextRenderer(context, under, looper, setup.fonts), NextTextRenderer(under, looper)).map { Picky(it) { f -> f == secondFormat } }
            texts += sets
            out += sets
        }

        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
            ShiftedSink(
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(Mixer { prefs.channels.value })).setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams).build(),
            ) { shiftUs }
    }.apply { setDecoderManager(decoders) }

    private val web = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)
    private val data = DefaultDataSource.Factory(app, Post(net, web))

    /** Sound files added to a film by hand. */
    private val sounds = HashMap<String, List<Pair<Uri, String>>>()

    /** Android's readers first, FFmpeg's for the containers Android can't open. */
    private val sources = object : MediaSource.Factory {
        private val usual = DefaultMediaSourceFactory(app, FfmpegSubtitleExtractorsFactory()).setDataSourceFactory(data).withFfmpegSubtitles(data)
        private val spare = FfmpegMediaSourceFactory(data)
        /** Turns styled subtitles into plain words, for people who want one look for everything. */
        private val plain = DefaultMediaSourceFactory(app).setDataSourceFactory(data)
        override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = apply { usual.setDrmSessionManagerProvider(provider) }
        override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = apply { usual.setLoadErrorHandlingPolicy(policy) }
        override fun getSupportedTypes(): IntArray = usual.supportedTypes
        override fun createMediaSource(item: MediaItem): MediaSource {
            val film = if (item.mediaId in byFfmpeg) spare.createMediaSource(item) else if (prefs.subPlain.value) plain.createMediaSource(item) else usual.createMediaSource(item)
            val extra = sounds[item.mediaId].orEmpty()
            return if (extra.isEmpty()) film else MergingMediaSource(
                true, false, film, *extra.map { (uri, _) -> ProgressiveMediaSource.Factory(data).createMediaSource(MediaItem.fromUri(uri)) }.toTypedArray(),
            )
        }
    }

    /** Android's player, on the video chip. */
    val chip: ExoPlayer = ExoPlayer.Builder(app, renderers, sources)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000)
        .setMaxSeekToPreviousPositionMs(4_000)
        .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMsForLocalPlayback(20_000, 40_000, 100, 200)
                .setBufferDurationsMsForStreaming(30_000, 60_000, 1_000, 2_000)
                .setBackBuffer(12_000, true).build(),
        )
        .setScrubbingModeParameters(ScrubbingModeParameters.DEFAULT.buildUpon().setFractionalSeekTolerance(0.0005, 0.0005).build())
        .build()

    /** mpv's engine. Nothing of it is loaded until a film needs it. */
    private val mpvLazy = lazy {
        MpvPlayer(app, session, setup).apply {
            onCues = { a, b -> if (onMpv) { firstWords = a; secondWords = b; speak() } }
            onFacts = { if (onMpv) mpvFacts() }
            onTracks = { if (onMpv) heard(player.currentTracks) }
            onChapters = { list -> if (onMpv && list.size > 1) flow.value = flow.value.copy(chapters = list) }
        }
    }
    val mpv: MpvPlayer by mpvLazy

    /** Whichever of the two is running. */
    var player: Player = chip
        private set
    val onMpv: Boolean get() = player !== chip

    val loudness = Loudness(app, { desk }) { player.volume = it }
    private val ear = Ear()
    private val listeners = arrayListOf<Player.Listener>(ear)

    init {
        decoders.attach(chip)
        chip.audioSessionId = session
        chip.addListener(ear)
        chip.addAnalyticsListener(Gauge())
        chip.skipSilenceEnabled = prefs.skipSilence.value
        setup.soundsFor = { key -> sounds[key].orEmpty().map { (uri, name) -> (runCatching { "fdclose://" + app.contentResolver.openFileDescriptor(uri, "r")!!.detachFd() }.getOrDefault(uri.toString())) to name } }
        ending()
        applyDesk()
    }

    // ---- Two engines, one player

    private var screen: FilmScreen? = null
    var onSwitch: (Player) -> Unit = {}

    fun listen(l: Player.Listener) { listeners += l; player.addListener(l) }
    fun unlisten(l: Player.Listener) { listeners -= l; player.removeListener(l) }

    fun show(s: FilmScreen) {
        screen?.let { if (it !== s) hide(it) }
        screen = s
        s.use(onMpv)
        player.setVideoSurfaceView(s.surface)
        speak()
    }

    fun hide(s: FilmScreen) {
        if (screen !== s) return
        player.clearVideoSurfaceView(s.surface)
        screen = null
    }

    private var firstWords: List<Cue> = emptyList()
    private var secondWords: List<Cue> = emptyList()
    val words: Pair<List<Cue>, List<Cue>> get() = firstWords to secondWords
    private fun speak() { screen?.show(firstWords, secondWords) }

    /** Films no chip and no phone knows. Going to mpv straight away saves trying everything else first. */
    private val mpvFirst = setOf("wmv", "asf", "rm", "rmvb", "ra", "wtv", "nsv", "nut", "roq", "vqa", "mlv", "drc")
    private val soundOnlyFiles = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "mka", "wma", "m4b", "oga", "aiff", "ape")
    private val byMpv = HashSet<String>()
    private var shutting: Job? = null

    private fun wantsMpv(film: Film) = prefs.engine.value == Engine.Mpv || setup.busy || film.key in byMpv || film.fileName.substringAfterLast('.', "").lowercase() in mpvFirst

    /** Changes engines with nothing on. The film is put in afterwards. */
    private fun use(other: Boolean) {
        if (other == onMpv) return
        val from = player
        listeners.forEach(from::removeListener)
        // Stopped first: a film that loses its screen while it plays would start its decoder again for nothing.
        from.stop()
        from.clearMediaItems()
        screen?.let { from.clearVideoSurfaceView(it.surface) }
        val to: Player = if (other) mpv else chip
        shutting?.cancel()
        // Memory is given back a little later, in case the film before this one comes back.
        if (!other) shutLater()
        player = to
        firstWords = emptyList()
        secondWords = emptyList()
        secondFormat = null
        to.volume = from.volume
        to.trackSelectionParameters = from.trackSelectionParameters.buildUpon().clearOverrides().build()
        listeners.forEach(to::addListener)
        screen?.let { it.use(other); to.setVideoSurfaceView(it.surface) }
        ending()
        speak()
        onSwitch(to)
    }

    private fun shutLater() {
        if (!mpvLazy.isInitialized()) return
        shutting?.cancel()
        shutting = scope.launch { delay(20_000); if (!onMpv || flow.value.film == null) mpv.shut() }
    }

    /** Hands the film that is on to the other engine, at the same second. */
    private fun swap(other: Boolean) {
        val i = player.currentMediaItemIndex
        val at = player.currentPosition
        val go = player.playWhenReady
        val speed = player.playbackParameters
        settled = emptySet()
        reloading = true
        use(other)
        reloading = false
        flow.value = flow.value.copy(facts = Facts(), trouble = null, waiting = true)
        flow.value.film?.let(::settle)
        player.playbackParameters = speed
        player.setMediaItems(queue.map(::item), i, at)
        player.playWhenReady = go
        player.prepare()
    }

    /** Something about the picture or the engine was changed in the panels. */
    fun rethink() {
        val film = flow.value.film ?: return
        val want = wantsMpv(film)
        if (want != onMpv) swap(want)
    }

    /** Mirrored and upside down, for the glass to show. */
    val turned = MutableStateFlow(false to false)
    fun mirror(across: Boolean, down: Boolean) {
        setup.mirrored = across
        setup.upsideDown = down
        turned.value = across to down
        look()
    }

    fun look() = redraw { setup.look() }
    fun picture() = redraw { setup.picture() }

    /** When the film is about to go back to the video chip, it goes first. Changing mpv under a film it is letting go of would start its decoder again for nothing. */
    private fun redraw(change: () -> Unit) {
        val leaving = onMpv && flow.value.film?.let { !wantsMpv(it) } == true
        if (leaving) rethink()
        mpvLive(change)
        if (!leaving) rethink()
    }
    fun mpvLive(change: () -> Unit) { if (mpvLazy.isInitialized()) mpv.live(change) }

    /** Styled subtitles are read another way when they have to look plain, so the film is put in again. */
    fun plainWords() {
        mpvLive { setup.words() }
        if (flow.value.film != null && flow.value.trouble == null) { settled = emptySet(); if (onMpv) mpv.plain() else reload() }
    }

    fun mpvLines(): List<String> = if (mpvLazy.isInitialized()) mpv.lines() else emptyList()

    /** For settings mpv only reads when it starts. */
    fun mpvAgain() {
        if (!mpvLazy.isInitialized()) return
        if (onMpv) mpv.restart() else mpv.shut()
        rethink()
    }

    private fun ending() {
        val stop = !prefs.autoNext.value || sleepAt.value == 0L
        chip.pauseAtEndOfMediaItems = stop
        if (mpvLazy.isInitialized()) mpv.pauseAtEnd = stop
        player.repeatMode = when (prefs.watching.value) { Watching.Next -> Player.REPEAT_MODE_OFF; Watching.One -> Player.REPEAT_MODE_ONE; Watching.All -> Player.REPEAT_MODE_ALL }
    }

    fun watching(w: Watching) { prefs.watching.value = w; ending(); tell() }

    private var ordered: List<Film> = emptyList()

    /** Mixes the films around the one that is on, or puts them back. */
    fun shuffle(on: Boolean) {
        prefs.shuffle.value = on
        val film = flow.value.film ?: return
        if (queue.size < 2) return
        if (on) ordered = queue
        rearrange(if (on) listOf(film) + queue.filter { it.key != film.key }.shuffled() else ordered.takeIf { l -> l.any { it.key == film.key } } ?: queue)
    }

    /** A new order for the queue. The film that is on doesn't notice. */
    fun rearrange(list: List<Film>) {
        val key = player.currentMediaItem?.mediaId ?: return
        val i = list.indexOfFirst { it.key == key }
        if (i < 0) return
        queue = list
        reloading = true
        val at = player.currentMediaItemIndex
        if (at + 1 < player.mediaItemCount) player.removeMediaItems(at + 1, player.mediaItemCount)
        if (at > 0) player.removeMediaItems(0, at)
        if (i + 1 < list.size) player.addMediaItems(1, list.subList(i + 1, list.size).map(::item))
        if (i > 0) player.addMediaItems(0, list.subList(0, i).map(::item))
        reloading = false
        tell()
    }

    // ---- Opening films

    fun open(film: Film, among: List<Film> = listOf(film), fromStart: Boolean = false, at: Long = -1, headers: Map<String, String> = emptyMap()) {
        ordered = if (among.any { it.uri == film.uri }) among else listOf(film)
        val list = if (prefs.shuffle.value) listOf(film) + ordered.filter { it.uri != film.uri }.shuffled() else ordered
        remember()
        opened++
        settled = emptySet()
        queue = list
        openedAt = SystemClock.elapsedRealtime()
        tried.clear()
        decoders.selectVideoDecoder(DecoderMode.AUTO)
        decoders.selectAudioDecoder(DecoderMode.AUTO)
        val index = list.indexOfFirst { it.uri == film.uri }.coerceAtLeast(0)
        val start = if (at >= 0) at else if (fromStart) 0L else placeFor(film)
        web.setDefaultRequestProperties(headers)
        setup.headers = headers
        setup.mirrored = false
        setup.upsideDown = false
        turned.value = false to false
        flow.value = Now(film = film, waiting = true, speed = prefs.speed.value, soundOnly = flow.value.soundOnly)
        val speed = if (prefs.keepSpeed.value) prefs.speed.value else 1f
        reloading = true
        use(wantsMpv(film))
        reloading = false
        player.playbackParameters = pace(speed)
        prefer()
        settle(film)
        mpvLive { setup.look() }
        opening?.cancel()
        opening = scope.launch {
            // Finding subtitles beside the film takes a few milliseconds, and having them now saves opening it twice.
            findSidecars(film)
            player.setMediaItems(list.map(::item), index, start)
            player.prepare()
            player.play()
            readChapters(film)
            connect()
            if (start > 0) note("Carrying on from ${clock(start)}")
            tick()
            readyNext()
        }
    }

    private var opening: Job? = null
    private val oldMpeg = setOf("mpg", "mpeg", "vob", "dat")

    fun startOver() {
        player.seekTo(0)
        player.play()
    }

    private fun placeFor(film: Film): Long {
        val p = history.places.value[film.key] ?: return 0
        return if (p.finished || p.positionMs < 5_000) 0 else p.positionMs
    }

    private fun item(film: Film): MediaItem {
        // Android's reader takes the oldest MPEG files for something else, and shows no picture.
        if (film.key !in readersTried && film.fileName.substringAfterLast('.').lowercase() in oldMpeg) byFfmpeg += film.key
        val subs = sidecars[film.key].orEmpty().map {
            MediaItem.SubtitleConfiguration.Builder(it.uri).setMimeType(it.mime).setLanguage(it.language).setLabel(it.label).setId("side:" + it.uri).build()
        }
        val uri = Uri.parse(film.uri)
        return MediaItem.Builder().setMediaId(film.key).setUri(uri)
            .apply { streamType(film.uri)?.let { setMimeType(it) } }
            .setSubtitleConfigurations(subs)
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(film.name.title).setSubtitle(film.name.episodeLabel).setArtist(film.name.episodeLabel ?: film.folderName.ifEmpty { null })
                    .setArtworkUri(uri.takeIf { !film.uri.startsWith("http") }).setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO).build(),
            ).build()
    }

    private fun streamType(uri: String): String? {
        val path = uri.substringBefore('?').lowercase()
        return when {
            path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            else -> null
        }
    }

    /** Puts the current film back in the projector at the same second, after something about it changed. */
    private fun reload() {
        val film = flow.value.film ?: return
        val i = player.currentMediaItemIndex
        val at = player.currentPosition
        val go = player.playWhenReady
        reloading = true
        player.addMediaItem(i + 1, item(film))
        player.seekTo(i + 1, at)
        player.removeMediaItem(i)
        reloading = false
        player.playWhenReady = go
        player.prepare()
    }

    private fun current(): Film? {
        val id = player.currentMediaItem?.mediaId ?: return null
        return queue.getOrNull(player.currentMediaItemIndex)?.takeIf { it.key == id } ?: queue.firstOrNull { it.key == id }
    }

    private var late = 0
    private var pace = 1f

    private fun settle(film: Film) {
        val picks = history.picks(film.key)
        shiftUs = (picks.audioDelay ?: prefs.soundDelay.value) * 1000L
        late = picks.subDelay ?: prefs.firstDelay.value
        pace = picks.subSpeed
        delays()
    }

    private fun delays() {
        texts.forEach { it.clock?.syncOffsetMilliseconds = late.toLong(); it.clock?.syncSpeedMultiplier = pace }
        val (words, sound, speed) = Triple(late, (shiftUs / 1000).toInt(), pace)
        setup.onStart = { setup.delays(words, sound, speed) }
        mpvLive { setup.onStart() }
    }

    /** Faster speech in its own voice, or higher with the speed like an old tape. */
    private fun pace(speed: Float) = PlaybackParameters(speed, if (prefs.keepPitch.value) 1f else speed)

    private suspend fun findSidecars(film: Film) {
        if (film.uri.startsWith("http") || sidecars.containsKey(film.key)) return
        val kept = history.picks(film.key).sidecar
        sidecars[film.key] = withContext(Dispatchers.IO) {
            val near = (if (Net.isNet(film.uri)) net.sidecars(film) else library.sidecars(film)).mapNotNull { Subtitles.prepare(app, it.uri, it.name, film.fileName, net::all) }
            val picked = kept?.let(Uri::parse)?.takeIf { u -> near.none { it.uri == u } && u.path?.let { java.io.File(it).exists() } == true }
            near + listOfNotNull(picked?.let { Subtitles.prepare(app, it, it.lastPathSegment ?: "", "") })
        }
    }

    /** The next film gets its subtitles while this one plays. Swapping an item that isn't on yet costs nothing. */
    private fun readyNext() {
        val i = player.currentMediaItemIndex + 1
        val next = queue.getOrNull(i) ?: return
        scope.launch {
            findSidecars(next)
            if (sidecars[next.key].orEmpty().isNotEmpty() && player.currentMediaItemIndex + 1 == i && queue.getOrNull(i)?.key == next.key && i < player.mediaItemCount) {
                player.replaceMediaItem(i, item(next))
            }
        }
    }

    /** Chapter names live inside the file. They come a moment after the first frame. */
    private fun readChapters(film: Film) {
        chapterJob?.cancel()
        chapterJob = scope.launch {
            if (film.uri.startsWith("http")) return@launch
            val chapters = withContext(Dispatchers.IO) {
                runCatching {
                    Uri.parse(film.uri).let { if (Net.isNet(film.uri)) net.descriptor(it) else app.contentResolver.openFileDescriptor(it, "r") }?.use { fd ->
                        MediaInfoBuilder().from(fd).build()?.let { info ->
                            val list = info.chapters.sortedBy { it.start }.mapIndexed { i, c -> Chapter(c.title?.takeIf { it.isNotBlank() } ?: "Chapter ${i + 1}", c.start) }
                            info.release()
                            list
                        }
                    }
                }.getOrNull().orEmpty()
            }
            if (flow.value.film?.key == film.key && chapters.isNotEmpty()) flow.value = flow.value.copy(chapters = chapters)
        }
    }

    // ---- Controls

    fun toggle() {
        when {
            player.playbackState == Player.STATE_ENDED -> { player.seekTo(0); player.play() }
            player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0 -> { player.prepare(); player.play() }
            player.isPlaying || player.playWhenReady && player.playbackState != Player.STATE_IDLE -> player.pause()
            else -> player.play()
        }
    }

    val queued: List<Film> get() = queue

    fun jump(index: Int) {
        if (index !in queue.indices || index == player.currentMediaItemIndex) return
        remember()
        player.seekTo(index, 0)
        player.play()
    }

    fun next() { if (player.hasNextMediaItem()) { remember(); player.seekToNextMediaItem() } }

    fun previous() {
        remember()
        if (player.currentPosition > 4_000 || !player.hasPreviousMediaItem()) player.seekTo(0) else player.seekToPreviousMediaItem()
    }

    fun skip(seconds: Int): Long {
        val end = length()
        val to = (player.currentPosition + seconds * 1000L).coerceIn(0, if (end > 0) (end - 500).coerceAtLeast(0) else Long.MAX_VALUE)
        player.seekTo(to)
        return to
    }

    private var scrubWasPlaying = false
    fun scrubStart() {
        scrubWasPlaying = player.playWhenReady
        if (onMpv) mpv.rough = true else chip.isScrubbingModeEnabled = true
    }

    fun scrubTo(ms: Long) = player.seekTo(ms.coerceIn(0, length().coerceAtLeast(0)))

    fun scrubEnd() {
        if (onMpv) { mpv.rough = false; player.seekTo(player.currentPosition) } else chip.isScrubbingModeEnabled = false
        player.playWhenReady = scrubWasPlaying
        remember()
    }

    fun speed(v: Float, keep: Boolean = true) {
        player.playbackParameters = pace(v)
        if (keep) prefs.speed.value = v
    }

    fun keepPitch(on: Boolean) {
        prefs.keepPitch.value = on
        player.playbackParameters = pace(player.playbackParameters.speed)
        mpvLive { setup.sound() }
    }

    /** One frame on or back. */
    fun step(forward: Boolean) {
        player.pause()
        if (onMpv) mpv.step(forward) else {
            val rate = flow.value.facts.rate.takeIf { it > 1f } ?: 24f
            val one = Math.round(1000.0 / rate).coerceAtLeast(1)
            chip.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
            chip.seekTo((chip.currentPosition + if (forward) one else -one).coerceIn(0, length()))
        }
    }


    fun length(): Long = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: flow.value.film?.durationMs ?: 0

    fun pickAudio(id: String) = pick(C.TRACK_TYPE_AUDIO, id)

    fun pickSubtitle(id: String?) {
        val key = flow.value.film?.key ?: return
        prefs.subsOff.value = id == null
        history.choose(key) { it.copy(subtitle = id ?: "off") }
        val second = flow.value.subtitles.firstOrNull { it.second }
        if (second != null && (id == null || second.id == id)) pickSecond(null)
        if (id == null) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        } else pick(C.TRACK_TYPE_TEXT, id)
    }

    /** A second subtitle at the same time as the first, for learning a language or watching together. */
    fun pickSecond(id: String?) {
        val key = flow.value.film?.key ?: return
        val main = flow.value.subtitles.firstOrNull { it.selected && !it.second }
        if (id != null && main == null) { pickSubtitle(id); return }
        if (id != null && main?.id == id) return
        history.choose(key) { it.copy(second = id ?: "off") }
        prefs.secondLanguage.value = id?.let { find(player.currentTracks, C.TRACK_TYPE_TEXT, it) }?.let { (g, i) -> g.getTrackFormat(i).language }.orEmpty()
        applySecond(id)
    }

    private fun applySecond(id: String?) {
        val found = id?.let { find(player.currentTracks, C.TRACK_TYPE_TEXT, it) }
        if (onMpv) { mpv.second(found?.first?.getTrackFormat(found.second)?.id); return }
        val format = found?.first?.getTrackFormat(found.second)
        if (format == secondFormat) return
        // The first one is named outright, or the player would take the second one for it.
        val main = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.firstNotNullOfOrNull { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) && g.getTrackFormat(it) != secondFormat && g.getTrackFormat(it) != format }?.let { g to it } }
        secondFormat = format
        val selector = chip.trackSelector as DefaultTrackSelector
        val b = selector.buildUponParameters()
        if (main != null) b.setOverrideForType(TrackSelectionOverride(main.first.mediaTrackGroup, main.second))
        for (r in secondsAt) {
            @Suppress("DEPRECATION") b.clearSelectionOverrides(r)
            if (found != null) @Suppress("DEPRECATION") b.setSelectionOverride(r, TrackGroupArray(found.first.mediaTrackGroup), DefaultTrackSelector.SelectionOverride(0, found.second))
        }
        selector.setParameters(b)
        if (format == null) { secondWords = emptyList(); speak() }
    }

    suspend fun addSound(uri: Uri) {
        val film = flow.value.film ?: return
        val name = withContext(Dispatchers.IO) { Subtitles.nameOf(app, uri) }
        sounds[film.key] = sounds[film.key].orEmpty().filter { it.first != uri } + (uri to name)
        choosingSound = true
        settled = emptySet()
        reload()
        note("Sound added: $name")
    }

    private var choosingSound = false

    private fun pick(type: Int, id: String) {
        val key = flow.value.film?.key ?: return
        val (group, i) = find(player.currentTracks, type, id) ?: return
        val language = group.getTrackFormat(i).language?.takeIf { it != C.LANGUAGE_UNDETERMINED }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i)).build()
        if (type == C.TRACK_TYPE_AUDIO) {
            history.choose(key) { it.copy(audio = id) }
            if (language != null) prefs.audioLanguage.value = language
        } else {
            history.choose(key) { it.copy(subtitle = id) }
            if (language != null) prefs.subLanguage.value = language
        }
    }

    private fun find(tracks: Tracks, type: Int, id: String): Pair<Tracks.Group, Int>? {
        val groups = tracks.groups.filter { it.type == type }
        groups.forEachIndexed { g, group -> for (i in 0 until group.length) if (idOf(group.getTrackFormat(i), g, i) == id) return group to i }
        // The other engine counts tracks its own way. What the track says it is still tells.
        val says = id.split('.', limit = 3).getOrNull(2)?.takeIf { it.length > 1 } ?: return null
        groups.forEachIndexed { g, group -> for (i in 0 until group.length) if (idOf(group.getTrackFormat(i), g, i).split('.', limit = 3).last() == says) return group to i }
        return null
    }

    /** A track's own number differs between readers, so tracks are known by order and what they say they are. */
    private fun idOf(f: Format, group: Int, index: Int) = "$group.$index.${f.language.orEmpty()}.${f.label.orEmpty()}"

    private fun prefer() {
        val b = player.trackSelectionParameters.buildUpon().clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, prefs.subsOff.value).setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .setSelectUndeterminedTextLanguage(true)
        prefs.audioLanguage.value.takeIf { it.isNotEmpty() }?.let { b.setPreferredAudioLanguage(it) }
        val sub = prefs.subLanguage.value.ifEmpty { Locale.getDefault().language }
        b.setPreferredTextLanguages(sub, "en")
        player.trackSelectionParameters = b.build()
    }

    suspend fun addSubtitle(uri: Uri, quiet: Boolean = false) {
        val film = flow.value.film ?: return
        val ready = withContext(Dispatchers.IO) { Subtitles.prepare(app, uri, Subtitles.nameOf(app, uri), film.fileName, net::all) }
        if (ready == null) {
            note("That file isn't a subtitle I can read. SRT, ASS and VTT work.")
            return
        }
        sidecars[film.key] = sidecars[film.key].orEmpty().filter { it.uri != ready.uri } + ready
        choosing = "side:" + ready.uri
        history.choose(film.key) { it.copy(sidecar = ready.uri.toString()) }
        prefs.subsOff.value = false
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        reload()
        if (!quiet) note("Subtitles added: ${ready.label}")
    }

    private var choosing: String? = null

    fun audioDelay(): Int = (shiftUs / 1000).toInt()
    fun audioDelay(ms: Int) {
        shiftUs = ms * 1000L
        delays()
        flow.value.film?.let { f -> history.choose(f.key) { it.copy(audioDelay = ms) } }
    }

    fun subSpeed(): Float = pace
    fun subSpeed(v: Float) {
        pace = v
        delays()
        flow.value.film?.let { f -> history.choose(f.key) { it.copy(subSpeed = v) } }
    }

    fun subDelay(): Int = late
    fun subDelay(ms: Int) {
        late = ms
        delays()
        flow.value.film?.let { f -> history.choose(f.key) { it.copy(subDelay = ms) } }
    }

    fun applyDesk() = desk.set(prefs.desk.value, prefs.bass.value, prefs.treble.value)

    fun skipSilence(on: Boolean) {
        prefs.skipSilence.value = on
        chip.skipSilenceEnabled = on
    }

    fun autoNext(on: Boolean) {
        prefs.autoNext.value = on
        ending()
    }

    /** First press marks the start, second the end, third lets go. */
    fun loop() {
        val at = player.currentPosition
        val l = flow.value.loop
        flow.value = flow.value.copy(
            loop = when {
                l == null -> { note("Loop starts here. Press again where it ends."); at to null }
                l.second == null && at > l.first + 500 -> { note("Looping"); player.seekTo(l.first); l.first to at }
                else -> { note("Loop off"); null }
            },
        )
    }

    fun decoder(own: Boolean) {
        decoders.selectVideoDecoder(if (own) DecoderMode.FFMPEG else DecoderMode.AUTO)
        if (onMpv) mpvLive { MPVLib.setPropertyString("hwdec", if (own) "no" else "mediacodec-copy,no") }
        flow.value.film?.let { tried[it.key] = if (own) 9 else 0 }
    }

    val ownDecoder: Boolean get() = decoders.videoMode == DecoderMode.FFMPEG

    fun soundOnly(on: Boolean) {
        if (flow.value.soundOnly == on) return
        flow.value = flow.value.copy(soundOnly = on)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, on).build()
    }

    // ---- Sleep

    private var sleeper: Job? = null

    /** [minutes] null cancels, 0 means at the end of this film. */
    fun sleep(minutes: Int?) {
        sleeper?.cancel()
        sleepAt.value = null
        ending()
        when (minutes) {
            null -> Unit
            0 -> { sleepAt.value = 0; ending() }
            else -> {
                sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
                sleeper = scope.launch {
                    delay(minutes * 60_000L - 8_000)
                    val full = player.volume
                    for (i in 20 downTo 0) { player.volume = full * i / 20; delay(400) }
                    player.pause()
                    player.volume = full
                    sleepAt.value = null
                }
            }
        }
    }

    // ---- Remembering

    /** Called every few seconds, and at every pause, jump and exit, so a crash or a kill costs seconds at most. */
    fun remember() {
        val film = current() ?: return
        keep(film, player.currentPosition, length())
    }

    private fun keep(film: Film, at: Long, length: Long) {
        if (length < 60_000 || player.isCurrentMediaItemLive || at < 0) return
        val credits = (length * (100 - prefs.watchedAt.value) / 100).coerceIn(5_000, 900_000)
        val done = at >= length - credits
        if (at < 3_000 && history.places.value[film.key] == null) return
        history.save(film.copy(durationMs = length), if (done) 0 else at, length, done)
    }

    private fun tick() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            var n = 0
            var stuck = 0
            while (isActive) {
                delay(100)
                val loop = flow.value.loop
                if (loop?.second != null && player.isPlaying && player.currentPosition >= loop.second!!) player.seekTo(loop.first)
                if (++n % 40 == 0 && player.isPlaying) remember()
                // A damaged file can keep a reader searching for ever. The other reader may do better.
                val f = flow.value.film
                if (f != null && player.playbackState == Player.STATE_BUFFERING && player.currentTracks.isEmpty && !f.uri.startsWith("http") && flow.value.trouble == null) {
                    if (++stuck == 80) { stuck = 0; stepDown(f.key, PlaybackException("nothing found", null, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)) }
                } else stuck = 0
            }
        }
    }

    /** Leaves the film: place saved, video chip free. */
    fun close() {
        opening?.cancel()
        remember()
        player.stop()
        player.clearMediaItems()
        shutLater()
        ticker?.cancel()
        sleep(null)
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        flow.value = Now()
    }

    /** Android shows and keeps the playback notification for whoever holds a controller. */
    private fun connect() {
        if (controller != null) return
        controller = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
    }

    fun note(text: String) {
        notes.value = SystemClock.elapsedRealtime() to text
    }

    // ---- What the player reports

    private fun tell() {
        val p = player
        flow.value = flow.value.copy(
            playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE,
            waiting = p.playbackState == Player.STATE_BUFFERING, ended = p.playbackState == Player.STATE_ENDED,
            durationMs = length(), live = p.isCurrentMediaItemLive, hasNext = p.hasNextMediaItem(),
            hasPrevious = p.hasPreviousMediaItem(), speed = p.playbackParameters.speed,
        )
    }

    private inner class Ear : Player.Listener {
        /** Styled subtitles are drawn as big as the picture is shown, so they stay sharp. */
        override fun onSurfaceSizeChanged(width: Int, height: Int) {
            if (!onMpv && width > 0 && height > 0) texts.forEach { chip.createMessage(it).setType(Renderer.MSG_SET_VIDEO_OUTPUT_RESOLUTION).setPayload(androidx.media3.common.util.Size(width, height)).send() }
        }

        override fun onCues(group: CueGroup) { if (!onMpv) { firstWords = group.cues; speak() } }

        override fun onEvents(p: Player, events: Player.Events) {
            tell()
            if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) && !p.playWhenReady) remember()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                queue.firstOrNull { it.key == old.mediaItem?.mediaId }?.let { keep(it, old.positionMs, flow.value.durationMs.coerceAtLeast(old.positionMs)) }
            } else if (reason == Player.DISCONTINUITY_REASON_SEEK && !reloading && !chip.isScrubbingModeEnabled && old.mediaItemIndex == new.mediaItemIndex) {
                current()?.let { keep(it, new.positionMs, length()) }
            }
        }

        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            if (reloading || item == null) return
            val film = current() ?: return
            if (film.key == flow.value.film?.key) return
            secondFormat = null
            val was = turned.value != (false to false)
            setup.mirrored = false
            setup.upsideDown = false
            turned.value = false to false
            if (was) mpvLive { setup.look() }
            flow.value = Now(film = film, waiting = true, speed = player.playbackParameters.speed, soundOnly = flow.value.soundOnly)
            openedAt = SystemClock.elapsedRealtime()
            settled = emptySet()
            if (tried.getOrDefault(film.key, 0) == 0 && decoders.videoMode != DecoderMode.AUTO) decoders.selectVideoDecoder(DecoderMode.AUTO)
            prefer()
            settle(film)
            readChapters(film)
            readyNext()
            val from = placeFor(film)
            if (wantsMpv(film) != onMpv) {
                // This one needs the other engine. The change waits until the player has finished telling everyone about it.
                scope.launch(Dispatchers.Main) {
                    if (flow.value.film?.key != film.key || wantsMpv(film) == onMpv) return@launch
                    if (from > 0) player.seekTo(from)
                    swap(!onMpv)
                }
                return
            }
            if (from > 0) {
                player.seekTo(from)
                note("Carrying on from ${clock(from)}")
            }
        }

        override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
            if (size.width > 0) flow.value = flow.value.copy(videoWidth = (size.width * size.pixelWidthHeightRatio).toInt(), videoHeight = size.height)
        }

        override fun onTracksChanged(tracks: Tracks) {
            val key = flow.value.film?.key ?: return
            choosing?.let { want ->
                tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.forEach { g ->
                    for (i in 0 until g.length) if (g.getTrackFormat(i).id?.contains(want) == true) {
                        choosing = null
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                        return
                    }
                }
            }
            if (choosingSound) {
                tracks.groups.lastOrNull { it.type == C.TRACK_TYPE_AUDIO }?.takeIf { tracks.groups.count { g -> g.type == C.TRACK_TYPE_AUDIO } > 1 }?.let { g ->
                    choosingSound = false
                    settled = setOf(key)
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)).build()
                    return
                }
            }
            if (choosing == null && tracks.groups.isNotEmpty() && !settled.contains(key)) {
                settled = setOf(key)
                val picks = history.picks(key)
                val b = player.trackSelectionParameters.buildUpon()
                var any = false
                picks.audio?.let { find(tracks, C.TRACK_TYPE_AUDIO, it) }?.let { (g, i) -> b.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)); any = true }
                if (picks.subtitle == "off") { b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true); any = true }
                else picks.subtitle?.let { find(tracks, C.TRACK_TYPE_TEXT, it) }?.let { (g, i) ->
                    b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)); any = true
                }
                if (any) player.trackSelectionParameters = b.build()
                heard(tracks)
                val second = when (picks.second) {
                    "off" -> null
                    null -> prefs.secondLanguage.value.takeIf { it.isNotEmpty() }?.let { l ->
                        tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.withIndex().firstNotNullOfOrNull { (g, group) -> (0 until group.length).firstOrNull { group.getTrackFormat(it).language == l && !group.isTrackSelected(it) }?.let { idOf(group.getTrackFormat(it), g, it) } }
                    }
                    else -> picks.second
                }
                if (second != null && !prefs.subsOff.value) scope.launch(Dispatchers.Main) { if (flow.value.film?.key == key && flow.value.subtitles.any { it.selected }) applySecond(second) }
            }
            heard(tracks)
            // Nothing here can show this picture. A decoder that only says the film is bigger than it promises still gets to try.
            val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            val film = flow.value.film
            when {
                onMpv || flow.value.soundOnly -> Unit
                video.isNotEmpty() && video.none { it.isSupported(true) } -> if (byMpv.add(key)) scope.launch(Dispatchers.Main) { if (flow.value.film?.key == key) rethink() } else stepDown(key, null)
                // Android's reader leaves out pictures it has never heard of, like ProRes, and plays the sound on its own.
                video.isEmpty() && tracks.groups.isNotEmpty() && film != null && !film.uri.startsWith("http") && film.fileName.substringAfterLast('.', "").lowercase() !in soundOnlyFiles && byMpv.add(key) ->
                    scope.launch(Dispatchers.Main) { if (flow.value.film?.key == key) rethink() }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val key = flow.value.film?.key ?: return
            android.util.Log.w("SecondShow", "Trouble ${error.errorCodeName} with ${player.currentMediaItem?.mediaId}", error)
            stepDown(key, error)
        }
    }

    private fun heard(tracks: Tracks) {
        flow.value = flow.value.copy(audio = listed(tracks, C.TRACK_TYPE_AUDIO), subtitles = listed(tracks, C.TRACK_TYPE_TEXT))
    }

    private var settled: Set<String> = emptySet()

    /** Something couldn't play. Try the next way of playing it, and only say so when there are none left. */
    private fun stepDown(key: String, error: PlaybackException?) {
        val code = error?.errorCode ?: PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
        val at = player.currentPosition
        val step = tried.getOrDefault(key, 0)
        val reading = code in 3000..3999 || code == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE || code == PlaybackException.ERROR_CODE_IO_UNSPECIFIED || code == PlaybackException.ERROR_CODE_UNSPECIFIED
        val showing = code in 4000..4999 || code == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK
        when {
            onMpv -> Unit
            // The phone's own software can't show HDR as HDR. mpv at least keeps its light and dark where they belong.
            showing && flow.value.facts.hdr != null && byMpv.add(key) -> { swap(true); return }
            code == PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED && step < 6 -> { tried[key] = step + 1; player.prepare(); return }
            reading && readersTried.add(key) -> { if (!byFfmpeg.add(key)) byFfmpeg -= key; reload(); return }
            // The sound's decoder can fail on its own. The picture then stays with the video chip.
            showing && (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType?.let(MimeTypes::isAudio) == true && decoders.audioMode != DecoderMode.FFMPEG -> {
                decoders.selectAudioDecoder(DecoderMode.FFMPEG)
                if (player.playbackState == Player.STATE_IDLE) { player.seekTo(at); player.prepare() }
                return
            }
            showing && decoders.videoMode != DecoderMode.FFMPEG -> {
                tried[key] = step + 1
                decoders.selectVideoDecoder(DecoderMode.FFMPEG)
                if (player.playbackState == Player.STATE_IDLE) { player.seekTo(at); player.prepare() }
                return
            }
            showing && key !in byFfmpeg -> { byFfmpeg += key; readersTried += key; reload(); return }
            code in 5000..5999 && step < 3 -> { tried[key] = step + 1; player.prepare(); return }
            code !in gone && byMpv.add(key) -> { swap(true); return }
        }
        flow.value = flow.value.copy(waiting = false, trouble = explain(code, error))
    }

    /** Troubles no other engine can help with. */
    private val gone = setOf(
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, PlaybackException.ERROR_CODE_IO_NO_PERMISSION, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    )

    private fun explain(code: Int, error: Throwable?): String {
        generateSequence(error) { it.cause }.firstOrNull { it is app.secondshow.net.NotAllowed || it is java.io.FileNotFoundException && flow.value.film?.uri?.let(Net::isNet) == true }?.let { return it.message!! }
        if (flow.value.film?.uri?.let(Net::isNet) == true && generateSequence(error) { it.cause }.any { it is java.io.IOException && it !is androidx.media3.common.ParserException }) return "The other computer doesn't answer. Check that it's on, and that this phone is on the same network."
        if (onMpv && code == PlaybackException.ERROR_CODE_TIMEOUT) return "mpv stopped answering. Swipe this app away from the recent apps, then open the film again."
        return if (onMpv && code !in gone) "This file is damaged, or it isn't a video." else explain(code)
    }

    private fun explain(code: Int): String = when (code) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "This file isn't there any more. It may have been moved or deleted."
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "Android didn't let me open this file. Open it again from the app it came from."
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "The connection dropped. Check the internet, then try again."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> "That link doesn't lead to a video."
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "Android blocks this kind of link."
        in 3000..3999 -> "This file is damaged, or it isn't a video."
        in 5000..5999 -> "The sound wouldn't start. Restarting the phone usually clears this."
        else -> "None of the players in here could open this file."
    }

    fun retry() {
        val film = flow.value.film
        film?.let { tried.remove(it.key); byFfmpeg.remove(it.key); readersTried.remove(it.key); byMpv.remove(it.key) }
        flow.value = flow.value.copy(trouble = null, waiting = true)
        decoders.selectVideoDecoder(DecoderMode.AUTO)
        if (film != null && wantsMpv(film) != onMpv) swap(!onMpv) else reload()
    }

    private fun listed(tracks: Tracks, type: Int): List<Track> = buildList {
        tracks.groups.filter { it.type == type }.forEachIndexed { g, group ->
            for (i in 0 until group.length) {
                val f = group.getTrackFormat(i)
                val language = f.language?.takeIf { it != C.LANGUAGE_UNDETERMINED }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }?.takeIf { it.isNotBlank() }
                val label = f.label?.takeIf { it.isNotBlank() && !it.equals(language, true) }
                val name = language ?: label ?: "Track ${size + 1}"
                val detail = listOfNotNull(
                    label.takeIf { language != null },
                    if (type == C.TRACK_TYPE_AUDIO) codecName(f.sampleMimeType ?: f.codecs) else subtitleKind(f),
                    if (type == C.TRACK_TYPE_AUDIO) channels(f.channelCount) else null,
                    "from a file".takeIf { f.id?.contains("side:") == true },
                    "forced".takeIf { f.selectionFlags and C.SELECTION_FLAG_FORCED != 0 },
                    "can't be played here".takeIf { !group.isTrackSupported(i) },
                ).joinToString("  ·  ")
                val under = type == C.TRACK_TYPE_TEXT && group.isTrackSelected(i) && if (onMpv) f.id != null && f.id == mpv.secondId() else f == secondFormat
                add(Track(idOf(f, g, i), name, detail, group.isTrackSelected(i), under))
            }
        }
    }

    private fun subtitleKind(f: Format): String? {
        // Media3 turns text subtitles into cues and keeps the first kind in "codecs".
        val m = (f.codecs ?: "") + (f.sampleMimeType ?: "")
        return when {
            "ssa" in m || "ass" in m -> "styled"
            "pgs" in m || "vobsub" in m || "dvbsub" in m -> "picture"
            else -> null
        }
    }

    private fun channels(n: Int): String? = when (n) { 1 -> "mono"; 2 -> "stereo"; 6 -> "5.1"; 8 -> "7.1"; in 3..16 -> "$n channels"; else -> null }

    /** Frames shown and dropped so far. */
    fun frames(): Pair<Int, Int>? {
        if (!onMpv) return chip.videoDecoderCounters?.let { it.ensureUpdated(); it.renderedOutputBufferCount to it.droppedBufferCount }
        mpv.live { drawn = (MPVLib.getPropertyInt("estimated-frame-number") ?: 0) to (MPVLib.getPropertyInt("frame-drop-count") ?: 0) + (MPVLib.getPropertyInt("decoder-frame-drop-count") ?: 0) }
        return drawn
    }

    @Volatile private var drawn: Pair<Int, Int>? = null

    private fun mpvFacts() {
        val since = openedAt
        mpv.ask({
            fun text(k: String) = MPVLib.getPropertyString(k)
            fun num(k: String) = MPVLib.getPropertyInt(k)
            val hdr = when (text("video-params/gamma")) { "pq" -> "HDR10"; "hlg" -> "HLG HDR"; else -> null }
            if (setup.hdr != (hdr != null)) { setup.hdr = hdr != null; setup.chooseChip() }
            Facts(
                way = Way.Mpv, decoder = text("hwdec-current")?.takeIf { it != "no" && it.isNotEmpty() } ?: "FFmpeg", hdr = hdr, ffmpegReader = true,
                width = num("width") ?: 0, height = num("height") ?: 0, rate = MPVLib.getPropertyDouble("container-fps")?.toFloat() ?: 0f,
                codec = text("video-format")?.let { c -> codecName(MpvPlayer.videoMime(c)) }.orEmpty(),
                audio = listOfNotNull(text("audio-codec-name")?.let { c -> codecName(MpvPlayer.mimeOf(C.TRACK_TYPE_AUDIO, c)) }, channels(num("audio-params/channel-count") ?: 0), num("audio-params/samplerate")?.let { r -> "${r / 1000.0} kHz" }).joinToString(" "),
                audioDecoder = text("current-ao").orEmpty(),
            )
        }) { new -> if (onMpv && since == openedAt) facts { new.copy(firstFrameMs = if (it.firstFrameMs >= 0) it.firstFrameMs else SystemClock.elapsedRealtime() - openedAt) } }
    }

    private inner class Gauge : AnalyticsListener {
        override fun onVideoDecoderInitialized(t: AnalyticsListener.EventTime, name: String, at: Long, took: Long) {
            val soft = name.startsWith("OMX.google") || name.startsWith("c2.android") || name.contains(".sw.")
            val own = name.contains("ffmpeg", true) || name.contains("libgav", true) || name.contains("dav1d", true)
            facts { it.copy(decoder = name, way = if (own) Way.OwnSoftware else if (soft) Way.PhoneSoftware else Way.Chip) }
        }

        override fun onAudioDecoderInitialized(t: AnalyticsListener.EventTime, name: String, at: Long, took: Long) = facts { it.copy(audioDecoder = name) }

        override fun onVideoInputFormatChanged(t: AnalyticsListener.EventTime, f: Format, reuse: DecoderReuseEvaluation?) = facts {
            it.copy(
                width = f.width, height = f.height, rate = f.frameRate.coerceAtLeast(0f), codec = codecName(f.sampleMimeType) ?: "",
                hdr = hdrName(f), ffmpegReader = flow.value.film?.key in byFfmpeg,
            )
        }

        override fun onAudioInputFormatChanged(t: AnalyticsListener.EventTime, f: Format, reuse: DecoderReuseEvaluation?) = facts {
            it.copy(audio = listOfNotNull(codecName(f.sampleMimeType), channels(f.channelCount), if (f.sampleRate > 0) "${f.sampleRate / 1000.0} kHz" else null).joinToString(" "))
        }

        override fun onRenderedFirstFrame(t: AnalyticsListener.EventTime, output: Any, at: Long) = facts {
            if (it.firstFrameMs >= 0) it else it.copy(firstFrameMs = SystemClock.elapsedRealtime() - openedAt)
        }
    }

    private fun facts(change: (Facts) -> Facts) {
        flow.value = flow.value.copy(facts = change(flow.value.facts))
    }

    private fun hdrName(f: Format): String? = when {
        f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
        f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG HDR"
        else -> null
    }

    private fun codecName(mime: String?): String? = when (mime) {
        null -> null
        MimeTypes.VIDEO_H264 -> "H.264"; MimeTypes.VIDEO_H265 -> "HEVC"; MimeTypes.VIDEO_AV1 -> "AV1"; MimeTypes.VIDEO_VP9 -> "VP9"; MimeTypes.VIDEO_VP8 -> "VP8"
        MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"; MimeTypes.VIDEO_MPEG2 -> "MPEG-2"; MimeTypes.VIDEO_MP4V -> "MPEG-4"
        MimeTypes.AUDIO_AAC -> "AAC"; MimeTypes.AUDIO_AC3 -> "Dolby Digital"; MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus"
        MimeTypes.AUDIO_TRUEHD -> "TrueHD"; MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"; MimeTypes.AUDIO_OPUS -> "Opus"; MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"; MimeTypes.AUDIO_MPEG -> "MP3"
        else -> mime.substringAfter('/').removePrefix("x-").uppercase()
    }
}
