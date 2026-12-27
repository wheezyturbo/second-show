package app.secondshow.play

import android.content.Context
import android.os.Build
import androidx.media3.common.MediaItem
import app.secondshow.data.Anime
import app.secondshow.data.Channels
import app.secondshow.data.Deband
import app.secondshow.data.Decoding
import app.secondshow.data.Edge
import app.secondshow.data.Effort
import app.secondshow.data.Lean
import app.secondshow.data.Prefs
import app.secondshow.net.Net
import `is`.xyz.mpv.MPVLib
import java.io.File
import java.util.Locale

/** Turns the app's choices into mpv's own language, and keeps the files its owner may add: mpv.conf, input.conf and scripts. */
class MpvSetup(private val context: Context, private val prefs: Prefs, private val net: Net) {
    val home = File(context.filesDir, "mpv").apply { mkdirs() }
    val fonts = File(context.filesDir, "fonts").apply { mkdirs() }
    val scripts = File(home, "scripts")
    private val shaders = File(context.filesDir, "shaders")

    val vo: String get() = if (prefs.gpuNext.value) "gpu-next" else "gpu"
    val plainWords: Boolean get() = prefs.subPlain.value
    val exactSeek: Boolean get() = prefs.exactSeek.value

    /** Mirrored and upside down belong to the film on screen, so they aren't kept. */
    @Volatile var mirrored = false
    @Volatile var upsideDown = false
    @Volatile var headers: Map<String, String> = emptyMap()
    var soundsFor: (String) -> List<Pair<String, String>> = { emptyList() }

    /** Things mpv must know before it starts. mpv.conf is read after these, so its owner has the last word. */
    fun before(audioSession: Int) {
        unpack("cacert.pem", File(context.filesDir, "cacert.pem"))
        fun set(k: String, v: String) = MPVLib.setOptionString(k, v)
        set("config", "yes")
        set("config-dir", home.path)
        set("gpu-shader-cache-dir", context.cacheDir.path)
        set("icc-cache-dir", context.cacheDir.path)
        set("profile", prefs.profile.value)
        set("vo", "null")
        set("force-window", "no")
        set("idle", "yes")
        set("keep-open", "yes")
        set("keep-open-pause", "no")
        set("gpu-context", if (prefs.vulkan.value && Build.VERSION.SDK_INT >= 28) "androidvk" else "android")
        if (!prefs.vulkan.value) set("opengl-es", "yes")
        set("hwdec", chip())
        set("hwdec-codecs", "all")
        set("vd-lavc-film-grain", "cpu")
        set("ao", "audiotrack,opensles")
        set("audiotrack-session-id", "$audioSession")
        set("audio-set-media-role", "yes")
        set("volume-max", "300")
        set("tls-verify", "yes")
        set("tls-ca-file", File(context.filesDir, "cacert.pem").path)
        set("input-default-bindings", "yes")
        set("osc", "no")
        set("osd-level", "1")
        set("osd-on-seek", "no")
        set("osd-bar", "no")
        set("save-position-on-quit", "no")
        set("ytdl", "no")
        set("sub-auto", "no")
        set("audio-file-auto", "no")
        set("subs-fallback", "yes")
        set("sub-fonts-dir", fonts.path)
        // The app gives mpv a surface that is just as big as the picture should be.
        set("keepaspect", "no")
        set("demuxer-max-bytes", "${64 shl 20}")
        set("demuxer-max-back-bytes", "${32 shl 20}")
        set("msg-level", if (prefs.chatty.value) "all=v" else "all=warn,cplayer=info")
        set("screenshot-directory", context.cacheDir.path)
        look(false)
        sound(false)
        words(false)
        picture(false)
    }

    /** Things that need the running engine. */
    fun after() { onStart() }
    @Volatile var onStart: () -> Unit = {}

    fun beforeFile(item: MediaItem) {
        val uri = item.localConfiguration!!.uri
        hdr = false
        chipNow = ""
        chooseChip()
        MPVLib.setPropertyString("cache", if (uri.scheme == "net" || uri.scheme?.startsWith("http") == true) "yes" else "auto")
        MPVLib.setPropertyString("http-header-fields", if (uri.scheme?.startsWith("http") == true) headers.entries.joinToString(",") { "${it.key}: ${it.value}".replace(",", "\\,") } else "")
        headers.entries.firstOrNull { it.key.equals("user-agent", true) }?.let { MPVLib.setPropertyString("user-agent", it.value) }
    }

    /** Where mpv finds the film, when it isn't somewhere mpv can go by itself. */
    fun address(item: MediaItem): String? {
        val uri = item.localConfiguration!!.uri
        return if (uri.scheme == "net") "fdclose://${net.descriptor(uri).detachFd()}" else null
    }

    fun sounds(item: MediaItem): List<Pair<String, String>> = soundsFor(item.mediaId)

    private fun put(live: Boolean, k: String, v: String) { if (live) MPVLib.setPropertyString(k, v) else MPVLib.setOptionString(k, v) }

    /** Anime4K, flips and extra sharpening are all shaders, so they share one list. */
    fun look(live: Boolean = true) {
        val list = ArrayList<File>()
        val q = when (prefs.effort.value) { Effort.Light -> "S"; Effort.Medium -> "M"; Effort.Strong -> "L" }
        // The second pass works on a bigger picture, so it uses the next lighter size.
        val q2 = when (prefs.effort.value) { Effort.Light -> "S"; Effort.Medium -> "S"; Effort.Strong -> "M" }
        fun add(name: String) { list += shader("Anime4K_$name.glsl") }
        when (prefs.anime.value) {
            Anime.Off -> Unit
            Anime.A -> { add("Clamp_Highlights"); add("Restore_CNN_$q"); add("Upscale_CNN_x2_$q"); add("AutoDownscalePre_x2"); add("AutoDownscalePre_x4"); add("Upscale_CNN_x2_$q2") }
            Anime.B -> { add("Clamp_Highlights"); add("Restore_CNN_Soft_$q"); add("Upscale_CNN_x2_$q"); add("AutoDownscalePre_x2"); add("AutoDownscalePre_x4"); add("Upscale_CNN_x2_$q2") }
            Anime.C -> { add("Clamp_Highlights"); add("Upscale_Denoise_CNN_x2_$q"); add("AutoDownscalePre_x2"); add("AutoDownscalePre_x4"); add("Upscale_CNN_x2_$q2") }
            Anime.AA -> { add("Clamp_Highlights"); add("Restore_CNN_$q"); add("Upscale_CNN_x2_$q"); add("Restore_CNN_$q2"); add("AutoDownscalePre_x2"); add("AutoDownscalePre_x4"); add("Upscale_CNN_x2_$q2") }
            Anime.BB -> { add("Clamp_Highlights"); add("Restore_CNN_Soft_$q"); add("Upscale_CNN_x2_$q"); add("AutoDownscalePre_x2"); add("AutoDownscalePre_x4"); add("Restore_CNN_Soft_$q2"); add("Upscale_CNN_x2_$q2") }
            Anime.CA -> { add("Clamp_Highlights"); add("Upscale_Denoise_CNN_x2_$q"); add("AutoDownscalePre_x2"); add("AutoDownscalePre_x4"); add("Restore_CNN_$q2"); add("Upscale_CNN_x2_$q2") }
        }
        if (mirrored || upsideDown) {
            val x = if (mirrored) "1.0 - HOOKED_pos.x" else "HOOKED_pos.x"
            val y = if (upsideDown) "1.0 - HOOKED_pos.y" else "HOOKED_pos.y"
            list += File(shaders.apply { mkdirs() }, "flip-$mirrored-$upsideDown.glsl").apply {
                writeText("//!HOOK MAIN\n//!BIND HOOKED\n//!DESC turn the picture round\nvec4 hook() { return HOOKED_tex(vec2($x, $y)); }\n")
            }
        }
        put(live, "glsl-shaders", list.joinToString(":") { it.path })
        shading = list.size
    }

    @Volatile var shading = 0
        private set

    private fun shader(name: String): File = File(shaders.apply { mkdirs() }, name).also { unpack("shaders/$name", it) }

    private fun unpack(asset: String, to: File) {
        if (to.exists() && to.length() > 0) return
        val part = File(to.path + ".part")
        context.assets.open(asset).use { a -> part.outputStream().use { a.copyTo(it) } }
        part.renameTo(to)
    }

    /**
     * Frames can go from the chip to mpv directly, but then their colours are already mixed. Anything that works on
     * colours needs them as the film has them, so those frames are copied. So are Anime4K's: changing the way in the middle
     * of a film would start the decoder again, and some hang on that.
     */
    @Volatile var hdr = false
    private fun chip(): String = when (prefs.decoding.value) {
        Decoding.Software -> "no"
        Decoding.Copied -> "mediacodec-copy,no"
        Decoding.Direct -> if (hdr || busy) "mediacodec-copy,no" else "mediacodec,mediacodec-copy,no"
    }
    private var chipNow = ""
    fun chooseChip() { val c = chip(); if (c != chipNow) { chipNow = c; MPVLib.setPropertyString("hwdec", c) } }

    private val tinted get() = listOf(prefs.brightness, prefs.contrast, prefs.saturation, prefs.gamma, prefs.hue).any { it.value != 0f }

    fun picture(live: Boolean = true) {
        if (live) chooseChip()
        put(live, "brightness", whole(prefs.brightness.value))
        put(live, "contrast", whole(prefs.contrast.value))
        put(live, "saturation", whole(prefs.saturation.value))
        put(live, "gamma", whole(prefs.gamma.value))
        put(live, "hue", whole(prefs.hue.value))
        put(live, "sharpen", String.format(Locale.ROOT, "%.2f", prefs.sharpen.value / 100f))
        put(live, "deband", if (prefs.deband.value == Deband.Fine) "yes" else "no")
        put(live, "deband-iterations", "${prefs.debandRounds.value}")
        put(live, "deband-threshold", "${prefs.debandThreshold.value}")
        put(live, "deband-range", "${prefs.debandRange.value}")
        put(live, "deband-grain", "${prefs.debandGrain.value}")
        val vf = listOfNotNull("format=yuv420p".takeIf { prefs.plainColour.value }, "@deband:lavfi=[gradfun=radius=12]".takeIf { prefs.deband.value == Deband.Quick })
        put(live, "vf", vf.joinToString(","))
    }

    /** True when something is asked of the picture that only mpv can do. */
    val busy: Boolean
        get() = prefs.anime.value != Anime.Off || mirrored || upsideDown || prefs.deband.value != Deband.Off || tinted || prefs.sharpen.value != 0f || prefs.plainColour.value

    fun sound(live: Boolean = true) {
        put(live, "audio-pitch-correction", if (prefs.keepPitch.value) "yes" else "no")
        put(live, "audio-channels", when (prefs.channels.value) { Channels.Mono -> "mono"; Channels.Stereo, Channels.Swapped -> "stereo"; Channels.Film -> "auto-safe" })
        put(live, "af", if (prefs.channels.value == Channels.Swapped) "lavfi=[pan=stereo|c0=c1|c1=c0]" else "")
    }

    /** Only styled subtitles are drawn by mpv. Plain ones are drawn by the app, whichever engine is on. */
    fun words(live: Boolean = true) {
        val plain = prefs.subPlain.value
        put(live, "sub-ass-override", if (plain) "force" else "no")
        put(live, "sub-scale", String.format(Locale.ROOT, "%.2f", if (plain) prefs.subSize.value else 1f))
        put(live, "sub-pos", if (plain) "${100 - (prefs.subLift.value * 100).toInt() + 6}".let { it.toInt().coerceIn(0, 100).toString() } else "100")
        put(live, "sub-color", colour(prefs.subColour.value))
        put(live, "sub-outline-color", colour(prefs.subEdgeColour.value))
        put(live, "sub-back-color", colour(prefs.subBoxColour.value))
        put(live, "sub-border-style", if (prefs.subEdge.value == Edge.Box) "background-box" else "outline-and-shadow")
        put(live, "sub-outline-size", String.format(Locale.ROOT, "%.2f", if (prefs.subEdge.value == Edge.Outline) prefs.subEdgeWidth.value * 1.65f else 0f))
        put(live, "sub-shadow-offset", if (prefs.subEdge.value == Edge.Shadow) "2" else "0")
        put(live, "sub-bold", if (prefs.subBold.value) "yes" else "no")
        put(live, "sub-italic", if (prefs.subItalic.value) "yes" else "no")
        put(live, "sub-align-x", when (prefs.subLean.value) { Lean.Left -> "left"; Lean.Middle -> "center"; Lean.Right -> "right" })
        FontFiles.familyOf(prefs.subFont.value)?.let { put(live, "sub-font", it) }
    }

    fun delays(sub: Int, sound: Int, speed: Float) {
        MPVLib.setPropertyDouble("sub-delay", sub / 1000.0)
        MPVLib.setPropertyDouble("secondary-sub-delay", sub / 1000.0)
        MPVLib.setPropertyDouble("sub-speed", 1.0 / speed.toDouble().coerceIn(0.1, 10.0))
        MPVLib.setPropertyDouble("audio-delay", sound / 1000.0)
    }

    private fun whole(v: Float) = Math.round(v).toString()
    private fun colour(c: Int) = String.format("#%08X", c)

    // ---- Files their owner may edit

    fun read(name: String): String = File(home, name).takeIf { it.exists() }?.readText().orEmpty()
    fun write(name: String, text: String) { File(home, name).apply { parentFile?.mkdirs() }.writeText(text) }
}

/** Finds the family name inside a font file, which is what subtitle engines go by. */
object FontFiles {
    fun familyOf(path: String): String? {
        val f = File(path).takeIf { path.isNotEmpty() && it.exists() } ?: return null
        return runCatching { f.readBytes().let(::family) }.getOrNull()
    }

    fun family(b: ByteArray): String? {
        fun u16(i: Int) = (b[i].toInt() and 255 shl 8) or (b[i + 1].toInt() and 255)
        fun u32(i: Int) = (u16(i) shl 16) or u16(i + 2)
        val start = if (String(b, 0, 4, Charsets.ISO_8859_1) == "ttcf") u32(12) else 0
        for (t in 0 until u16(start + 4)) {
            val at = start + 12 + t * 16
            if (String(b, at, 4, Charsets.ISO_8859_1) != "name") continue
            val table = u32(at + 8)
            val texts = table + u16(table + 4)
            var spare: String? = null
            for (r in 0 until u16(table + 2)) {
                val rec = table + 6 + r * 12
                if (u16(rec + 6) != 1) continue
                val platform = u16(rec)
                val raw = b.copyOfRange(texts + u16(rec + 10), texts + u16(rec + 10) + u16(rec + 8))
                val name = String(raw, if (platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE)
                if (platform == 3 && u16(rec + 4) == 0x409) return name
                spare = spare ?: name
            }
            return spare
        }
        return null
    }
}
