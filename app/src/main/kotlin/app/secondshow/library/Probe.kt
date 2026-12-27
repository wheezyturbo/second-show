package app.secondshow.library

import android.content.Context
import android.net.Uri
import app.secondshow.model.Film
import app.secondshow.model.bytes
import app.secondshow.model.span
import app.secondshow.net.Net
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The few things a row can show that Android doesn't know about a film. */
data class Seen(val rate: Float, val codec: String, val subtitles: Int, val width: Int, val height: Int, val lengthMs: Long)

/** Looks inside files for what Android's own list leaves out. One at a time, once per film, and only when asked. */
class Probe(private val context: Context, private val net: Net, private val scope: CoroutineScope) {
    private val file = File(context.cacheDir, "probe.txt")
    private val flow = MutableStateFlow<Map<String, Seen>>(emptyMap())
    val seen: StateFlow<Map<String, Seen>> get() = flow
    private val asked = HashSet<String>()
    private val one = Mutex()

    init {
        scope.launch(Dispatchers.IO) {
            val all = runCatching {
                file.readLines().mapNotNull { l ->
                    val p = l.split('\t')
                    if (p.size < 7) null else p[0] to Seen(p[1].toFloat(), p[2], p[3].toInt(), p[4].toInt(), p[5].toInt(), p[6].toLong())
                }.toMap()
            }.getOrDefault(emptyMap())
            flow.value = all + flow.value
        }
    }

    fun want(film: Film) {
        if (film.uri.startsWith("http") || flow.value.containsKey(film.key) || !synchronized(asked) { asked.add(film.key) }) return
        scope.launch(Dispatchers.IO) {
            one.withLock {
                val s = open(film) { i -> Seen(i.videoStream?.frameRate?.toFloat() ?: 0f, i.videoStream?.codecName.orEmpty(), i.subtitleStreams.size, i.videoStream?.frameWidth ?: 0, i.videoStream?.frameHeight ?: 0, i.duration) } ?: return@withLock
                flow.value = flow.value + (film.key to s)
                runCatching { file.appendText(listOf(film.key.replace('\t', ' '), s.rate, s.codec, s.subtitles, s.width, s.height, s.lengthMs).joinToString("\t") + "\n") }
            }
        }
    }

    private fun <T> open(film: Film, read: (io.github.anilbeesetti.nextlib.mediainfo.MediaInfo) -> T): T? = runCatching {
        val uri = Uri.parse(film.uri)
        (if (Net.isNet(film.uri)) net.descriptor(uri) else context.contentResolver.openFileDescriptor(uri, "r"))?.use { fd ->
            MediaInfoBuilder().from(fd).build()?.let { i -> try { read(i) } finally { i.release() } }
        }
    }.getOrNull()

    /** Everything there is to know, as heading and lines, for the details page and for copying. */
    suspend fun report(film: Film): List<Pair<String, List<Pair<String, String>>>> = withContext(Dispatchers.IO) {
        fun rate(bits: Long) = if (bits <= 0) null else if (bits > 1_000_000) String.format(Locale.ROOT, "%.1f Mb/s", bits / 1e6) else "${bits / 1000} kb/s"
        fun tongue(l: String?) = l?.takeIf { it.isNotBlank() && it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH).ifBlank { it } }
        val head = "File" to listOfNotNull(
            "Name" to film.fileName, film.folderName.takeIf { it.isNotEmpty() }?.let { "Folder" to it }, film.path.takeIf { it.isNotEmpty() }?.let { "Place" to it },
            film.size.takeIf { it > 0 }?.let { "Size" to bytes(it) }, film.durationMs.takeIf { it > 0 }?.let { "Length" to span(it) },
            film.addedAt.takeIf { it > 0 }?.let { "Added" to java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(it) },
        )
        val inside = open(film) { i ->
            buildList {
                add("Container" to listOfNotNull("Kind" to i.format, (if (i.duration > 0 && film.size > 0) rate(film.size * 8000 / i.duration) else null)?.let { "All together" to it }))
                i.videoStream?.let { v ->
                    add("Picture" to listOfNotNull("Codec" to v.codecName, "Size" to "${v.frameWidth}×${v.frameHeight}" + if (film.hdr) ", HDR" else "", v.frameRate.takeIf { it > 0 }?.let { "Frames" to String.format(Locale.ROOT, "%.3f a second", it) }, rate(v.bitRate)?.let { "Rate" to it }, v.rotation.takeIf { it != 0 }?.let { "Turned" to "$it°" }))
                }
                i.audioStreams.forEachIndexed { n, a ->
                    add((if (i.audioStreams.size > 1) "Sound ${n + 1}" else "Sound") to listOfNotNull(tongue(a.language)?.let { "Language" to it }, a.title?.takeIf { it.isNotBlank() }?.let { "Title" to it }, "Codec" to a.codecName, "Channels" to (a.channelLayout ?: "${a.channels}"), "Sampled at" to "${a.sampleRate / 1000.0} kHz", rate(a.bitRate)?.let { "Rate" to it }))
                }
                if (i.subtitleStreams.isNotEmpty()) add("Subtitles" to i.subtitleStreams.mapIndexed { n, s -> "${n + 1}" to listOfNotNull(tongue(s.language), s.title?.takeIf { it.isNotBlank() }, s.codecName).joinToString(", ") })
                if (i.chapters.size > 1) add("Chapters" to i.chapters.map { c -> app.secondshow.model.clock(c.start) to (c.title ?: "") })
            }
        }
        listOf(head) + inside.orEmpty()
    }
}
