package app.secondshow.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import app.secondshow.data.Prefs
import app.secondshow.model.Film
import app.secondshow.model.Folder
import app.secondshow.model.NaturalOrder
import app.secondshow.ui.PaperOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** A subtitle file that lies beside a film. */
data class Sidecar(val uri: Uri, val name: String)

data class Shelf(val folders: List<Folder> = emptyList(), val loading: Boolean = true) {
    val films: List<Film> = folders.flatMap { it.films }
    private val byKey: Map<String, Film> = films.associateBy { it.key }
    fun film(key: String): Film? = byKey[key]
}

/** Every video on the phone, kept up to date by itself. */
class Library(private val context: Context, private val prefs: Prefs, private val scope: CoroutineScope) {
    private val flow = MutableStateFlow(Shelf())
    val shelf: StateFlow<Shelf> get() = flow
    private var job: Job? = null
    private var soon: Job? = null
    private var watching = false

    /** Subtitles seen while reading picked folders, by the folder they are in. */
    @Volatile private var pickedSubs: Map<String, List<Sidecar>> = emptyMap()

    enum class Access { None, Some, All }

    fun access(): Access {
        fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        return when {
            Build.VERSION.SDK_INT < 33 -> if (has(Manifest.permission.READ_EXTERNAL_STORAGE)) Access.All else Access.None
            has(Manifest.permission.READ_MEDIA_VIDEO) -> Access.All
            Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.Some
            else -> Access.None
        }
    }

    /** While Android is still counting new files its news comes in bursts. One look after the burst is enough. */
    private fun refreshSoon() {
        soon?.cancel()
        soon = scope.launch { delay(1200); refresh() }
    }

    /** Asks Android to look at the usual places again, for films another app put there without saying so. */
    fun rescan() {
        val root = android.os.Environment.getExternalStorageDirectory()
        val places = (listOf("Movies", "Download", "DCIM", "Pictures").map { java.io.File(root, it) } + shelf.value.films.map { it.path }.distinct().map { java.io.File(root, it) }).map { it.path }.distinct()
        android.media.MediaScannerConnection.scanFile(context, places.toTypedArray(), null) { _, _ -> refreshSoon() }
        refresh()
    }

    fun refresh() {
        watch()
        // The very first look starts with the app itself. The screen asks for one too, and that is the same one.
        if (flow.value.loading && job?.isActive == true) return
        job?.cancel()
        job = scope.launch(Dispatchers.IO) {
            val began = android.os.SystemClock.elapsedRealtime()
            val stored = if (access() == Access.None) emptyList() else runCatching { readStore() }.getOrDefault(emptyList())
            val subs = HashMap<String, List<Sidecar>>()
            val picked = prefs.pickedFolders.value.mapNotNull { runCatching { readPicked(Uri.parse(it), subs) }.getOrNull() }.flatten()
            pickedSubs = subs
            val known = stored.mapTo(HashSet()) { it.key }
            val extra = picked.filter { it.key !in known }.distinctBy { it.key }
            val pickedIds = extra.mapTo(HashSet()) { it.folderId }
            val hidden = prefs.hiddenFolders.value
            val folders = (stored + extra).groupBy { it.folderId }
                .map { (id, films) -> Folder(id, films.first().folderName, films, id in pickedIds) }
                .filter { it.id !in hidden }
                .sortedWith(compareBy(NaturalOrder) { it.name })
            PaperOrder.ranks = folders.withIndex().associate { it.value.id to it.index }
            flow.value = Shelf(folders, false)
            android.util.Log.i("SecondShow", "Library: ${folders.sumOf { it.films.size }} videos in ${android.os.SystemClock.elapsedRealtime() - began} ms")
        }
    }

    private fun watch() {
        if (watching) return
        watching = true
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = refreshSoon()
        }
        runCatching { context.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer) }
    }

    private fun readStore(): List<Film> {
        val table = if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val want = buildList {
            add(MediaStore.Video.Media._ID); add(MediaStore.Video.Media.DISPLAY_NAME); add(MediaStore.Video.Media.DURATION); add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.WIDTH); add(MediaStore.Video.Media.HEIGHT); add(MediaStore.Video.Media.BUCKET_ID); add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Video.Media.DATE_ADDED)
            if (Build.VERSION.SDK_INT >= 29) add(MediaStore.Video.Media.ORIENTATION)
            if (Build.VERSION.SDK_INT >= 30) add(MediaStore.Video.Media.COLOR_TRANSFER)
            @Suppress("DEPRECATION") add(MediaStore.Video.Media.DATA)
        }
        val films = ArrayList<Film>()
        context.contentResolver.query(table, want.toTypedArray(), null, null, null)?.use { c ->
            val at = want.map { c.getColumnIndex(it) }
            @Suppress("DEPRECATION") val data = c.getColumnIndex(MediaStore.Video.Media.DATA)
            fun text(i: Int) = at.getOrNull(i)?.takeIf { it >= 0 }?.let { c.getString(it) }
            fun long(i: Int) = at.getOrNull(i)?.takeIf { it >= 0 }?.let { c.getLong(it) } ?: 0L
            while (c.moveToNext()) {
                val name = text(1) ?: continue
                val size = long(3)
                if (size <= 0) continue
                val turned = long(9) % 180 != 0L
                val transfer = long(10).toInt()
                films += Film(
                    key = "$name|$size", uri = ContentUris.withAppendedId(table, long(0)).toString(), fileName = name,
                    durationMs = long(2), size = size,
                    width = (if (turned) long(5) else long(4)).toInt(), height = (if (turned) long(4) else long(5)).toInt(),
                    folderId = text(6) ?: "", folderName = text(7) ?: "Phone storage", addedAt = long(8) * 1000,
                    hdr = transfer == 6 || transfer == 7, // MediaFormat.COLOR_TRANSFER_ST2084 and _HLG
                    path = if (data < 0) "" else tidy(c.getString(data).orEmpty()),
                )
            }
        }
        return films
    }

    /** "/storage/emulated/0/Movies/Shows/a.mkv" is "Movies/Shows" to people. A memory card keeps its name in front. */
    private fun tidy(full: String): String {
        val folder = full.substringBeforeLast('/', "")
        return if (folder.startsWith("/storage/emulated/")) folder.removePrefix("/storage/emulated/").substringAfter('/', "").ifEmpty { "Phone storage" }
        else folder.removePrefix("/storage/").let { "Memory card" + if ('/' in it) "/" + it.substringAfter('/') else "" }
    }

    private fun readPicked(tree: Uri, subs: HashMap<String, List<Sidecar>>): List<Film> {
        val films = ArrayList<Film>()
        val root = DocumentsContract.getTreeDocumentId(tree)
        fun walk(id: String, name: String, depth: Int, path: String) {
            val inside = ArrayList<Pair<String, String>>()
            val near = ArrayList<Sidecar>()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
            context.contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val child = c.getString(0)
                    val label = c.getString(1) ?: continue
                    val mime = c.getString(2).orEmpty()
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, child)
                    when {
                        mime == DocumentsContract.Document.MIME_TYPE_DIR -> inside += child to label
                        isFilm(label, mime) -> {
                            val size = c.getLong(3)
                            films += Film("$label|$size", uri.toString(), label, size = size, folderId = "tree:$id", folderName = name, addedAt = c.getLong(4), path = path)
                        }
                        Subtitles.isSubtitle(label) -> near += Sidecar(uri, label)
                    }
                }
            }
            if (near.isNotEmpty()) subs["tree:$id"] = near
            if (depth < 8) inside.forEach { (child, label) -> walk(child, label, depth + 1, "$path/$label") }
        }
        val first = root.substringAfterLast('/').substringAfterLast(':').ifEmpty { "Picked folder" }
        walk(root, first, 0, root.substringAfter(':').ifEmpty { first })
        return films
    }

    /** Subtitle files that belong to [film]: same folder, and a name that starts with the film's own. */
    fun sidecars(film: Film): List<Sidecar> {
        val base = film.fileName.substringBeforeLast('.').lowercase()
        val found = ArrayList<Sidecar>()
        pickedSubs[film.folderId]?.let { found += it }
        if (Build.VERSION.SDK_INT >= 30 && film.folderId.isNotEmpty() && !film.folderId.startsWith("tree:")) {
            runCatching {
                val table = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
                context.contentResolver.query(
                    table, arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME),
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? AND ${MediaStore.Files.FileColumns.BUCKET_ID}=?",
                    arrayOf("${MediaStore.Files.FileColumns.MEDIA_TYPE_SUBTITLE}", film.folderId), null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(1) ?: continue
                        if (Subtitles.isSubtitle(name)) found += Sidecar(ContentUris.withAppendedId(table, c.getLong(0)), name)
                    }
                }
            }
        }
        // Before Android 11 subtitles weren't in Android's list, but the folder itself can be read.
        if (Build.VERSION.SDK_INT < 30 && film.uri.startsWith("content:") && !film.folderId.startsWith("tree:")) runCatching {
            @Suppress("DEPRECATION")
            val place = context.contentResolver.query(Uri.parse(film.uri), arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            place?.let { java.io.File(it).parentFile }?.listFiles()?.filter { it.isFile && Subtitles.isSubtitle(it.name) }?.forEach { found += Sidecar(Uri.fromFile(it), it.name) }
        }
        return found.filter { belongs(it.name, base) }.distinctBy { it.name }.sortedWith(compareBy(NaturalOrder) { it.name })
    }

    fun addPicked(tree: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onFailure { runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        prefs.pickedFolders.value = prefs.pickedFolders.value + tree.toString()
        refresh()
    }

    fun removePicked(folder: Folder) {
        val id = folder.id.removePrefix("tree:")
        prefs.pickedFolders.value.filter { id.startsWith(DocumentsContract.getTreeDocumentId(Uri.parse(it))) }.forEach {
            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            prefs.pickedFolders.value = prefs.pickedFolders.value - it
        }
        refresh()
    }

    companion object {
        /** "Show 1.en.srt" belongs to "Show 1", and "Show 10.srt" doesn't. */
        fun belongs(subtitle: String, base: String): Boolean {
            val name = subtitle.lowercase()
            return name.startsWith(base) && name.getOrNull(base.length)?.isLetterOrDigit() != true
        }

        private val endings = setOf(
            "mkv", "mp4", "m4v", "webm", "avi", "mov", "ts", "m2ts", "mts", "flv", "wmv", "asf", "mpg", "mpeg", "vob", "3gp", "3g2", "ogv", "ogm", "divx", "f4v", "rmvb", "rm", "mxf",
        )

        fun isFilm(name: String, mime: String): Boolean {
            val end = name.substringAfterLast('.', "").lowercase()
            return end in endings && !(end == "ts" && mime.startsWith("text")) || mime.startsWith("video/")
        }
    }
}
