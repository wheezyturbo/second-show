package app.secondshow.data

import android.content.Context
import android.net.Uri
import app.secondshow.model.Film
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class Playlist(val id: String, val name: String, val films: List<Film>, val source: String = "")

/** Lists of films their owner put together, or that came as an M3U file. */
class Playlists(context: Context, private val scope: CoroutineScope) {
    private val file = File(context.filesDir, "playlists.json")
    private val flow = MutableStateFlow(read())
    val all: StateFlow<List<Playlist>> get() = flow

    fun find(id: String) = flow.value.firstOrNull { it.id == id }

    fun make(name: String, films: List<Film> = emptyList(), source: String = ""): Playlist {
        val p = Playlist(UUID.randomUUID().toString().take(8), name.ifBlank { "Playlist ${flow.value.size + 1}" }, films, source)
        flow.value = flow.value + p
        write()
        return p
    }

    fun change(id: String, how: (Playlist) -> Playlist) { flow.value = flow.value.map { if (it.id == id) how(it) else it }; write() }
    fun add(id: String, films: List<Film>) = change(id) { p -> p.copy(films = p.films + films.filter { f -> p.films.none { it.uri == f.uri } }) }
    fun remove(id: String) { flow.value = flow.value.filter { it.id != id }; write() }

    private fun read(): List<Playlist> = runCatching {
        val a = JSONArray(file.readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val f = o.getJSONArray("films")
            Playlist(o.getString("id"), o.getString("name"), (0 until f.length()).map { n ->
                val x = f.getJSONObject(n)
                Film(x.getString("k"), x.getString("u"), x.getString("n"), x.optLong("d"), x.optLong("s"), folderId = x.optString("f"), folderName = x.optString("fn"))
            }, o.optString("source"))
        }
    }.getOrDefault(emptyList())

    private fun write() {
        val now = flow.value
        scope.launch(Dispatchers.IO) {
            val a = JSONArray()
            now.forEach { p ->
                a.put(JSONObject().put("id", p.id).put("name", p.name).put("source", p.source).put("films", JSONArray().also { f ->
                    p.films.forEach { f.put(JSONObject().put("k", it.key).put("u", it.uri).put("n", it.fileName).put("d", it.durationMs).put("s", it.size).put("f", it.folderId).put("fn", it.folderName)) }
                }))
            }
            synchronized(this@Playlists) { val part = File(file.path + ".part"); part.writeText(a.toString()); part.renameTo(file) }
        }
    }

    companion object {
        /** Reads an M3U list. [base] is where it came from, for entries that only say where they are from there. */
        fun parse(text: String, base: String): List<Film> {
            var title: String? = null
            var seconds = 0L
            val out = ArrayList<Film>()
            for (raw in text.lineSequence()) {
                val line = raw.trim().removePrefix("\uFEFF")
                if (line.startsWith("#EXTINF:")) {
                    seconds = line.removePrefix("#EXTINF:").takeWhile { it.isDigit() || it == '-' || it == '.' }.toFloatOrNull()?.toLong()?.coerceAtLeast(0) ?: 0
                    // Commas can stand inside quoted parts, so the title starts after the last quote's comma.
                    title = line.substring(line.lastIndexOf('"') + 1).substringAfter(',', "").trim().ifEmpty { null }
                } else if (line.isNotEmpty() && !line.startsWith("#")) {
                    val uri = when {
                        "://" in line || line.startsWith("content:") -> line
                        base.startsWith("http") -> runCatching { java.net.URI(base).resolve(line.replace(" ", "%20")).toString() }.getOrNull()
                        base.startsWith("net://") -> Uri.parse(base.substringBeforeLast('/') + "/").buildUpon().appendEncodedPath(Uri.encode(line.replace('\\', '/').trimStart('/'), "/")).build().toString()
                        else -> null
                    }
                    if (uri != null) out += Film(uri, uri, title ?: uri.substringBefore('?').trimEnd('/').substringAfterLast('/').let { n -> runCatching { java.net.URLDecoder.decode(n.replace("+", "%2B"), "UTF-8") }.getOrDefault(n) }, seconds * 1000)
                    title = null
                    seconds = 0
                }
            }
            return out
        }

        fun m3u(p: Playlist): String = "#EXTM3U\n" + p.films.joinToString("") { "#EXTINF:${if (it.durationMs > 0) it.durationMs / 1000 else -1},${it.fileName}\n${it.uri}\n" }
    }
}
