package app.secondshow.model

/** One video the library knows about. [key] survives the file being moved to another folder. */
data class Film(
    val key: String,
    val uri: String,
    val fileName: String,
    val durationMs: Long = 0,
    val size: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val folderId: String = "",
    val folderName: String = "",
    val addedAt: Long = 0,
    val hdr: Boolean = false,
    /** The folder it lies in, like "Movies/Shows", where Android tells. */
    val path: String = "",
) {
    /** Worked out when first shown. Doing it for a whole library would keep a big one waiting. */
    val name: FilmName by lazy(LazyThreadSafetyMode.PUBLICATION) { FilmName.parse(fileName) }
}

data class Folder(val id: String, val name: String, val films: List<Film>, val picked: Boolean = false) {
    val size: Long get() = films.sumOf { it.size }
}

/** Where someone left a film. */
data class Place(val key: String, val positionMs: Long, val durationMs: Long, val seenAt: Long, val finished: Boolean) {
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val leftMs: Long get() = (durationMs - positionMs).coerceAtLeast(0)
}

data class Chapter(val title: String, val startMs: Long)

/** A subtitle or audio track as the listener sees it. */
data class Track(val id: String, val label: String, val detail: String, val selected: Boolean, val second: Boolean = false)

enum class Order(val label: String) { Name("Name"), Newest("Newest first"), Longest("Longest first"), Biggest("Biggest first") }

fun List<Film>.sortedFor(order: Order, back: Boolean): List<Film> = sortedFor(order).let { if (back) it.asReversed() else it }

/** One level of the folder tree: the folders right under [path], and the films that lie in it. */
data class Branch(val path: String, val branches: List<Folder>, val films: List<Film>)

fun branch(films: List<Film>, path: String): Branch {
    val inside = if (path.isEmpty()) films else films.filter { it.path == path || it.path.startsWith("$path/") }
    val here = inside.filter { it.path == path }
    val under = inside.filter { it.path != path }.groupBy { (if (path.isEmpty()) it.path else it.path.removePrefix("$path/")).substringBefore('/') }
        .map { (name, list) -> Folder("branch:" + (if (path.isEmpty()) name else "$path/$name"), name, list) }.sortedWith(compareBy(NaturalOrder) { it.name })
    // A folder that only holds one other folder is one step too many.
    if (here.isEmpty() && under.size == 1) return branch(films, under[0].id.removePrefix("branch:"))
    return Branch(path, under, here)
}

fun List<Film>.sortedFor(order: Order): List<Film> = when (order) {
    Order.Name -> sortedWith(compareBy(NaturalOrder) { it.fileName })
    Order.Newest -> sortedWith(compareByDescending<Film> { it.addedAt }.thenBy(NaturalOrder) { it.fileName })
    Order.Longest -> sortedWith(compareByDescending<Film> { it.durationMs }.thenBy(NaturalOrder) { it.fileName })
    Order.Biggest -> sortedWith(compareByDescending<Film> { it.size }.thenBy(NaturalOrder) { it.fileName })
}

/** Sorts "Part 2" before "Part 10". A total order for any input, so a sort can never throw. */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca in '0'..'9' && cb in '0'..'9') {
                val si = i
                val sj = j
                while (i < a.length && a[i] in '0'..'9') i++
                while (j < b.length && b[j] in '0'..'9') j++
                val na = a.substring(si, i).trimStart('0')
                val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return na.length.compareTo(nb.length)
                val c = na.compareTo(nb)
                if (c != 0) return c
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        val rest = (a.length - i).compareTo(b.length - j)
        return if (rest != 0) rest else a.compareTo(b)
    }
}
