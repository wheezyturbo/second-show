package app.secondshow.library

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import app.secondshow.data.History
import app.secondshow.model.Film
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Renames, moves, copies and deletes films. Android asks the owner before each change to files the app didn't make,
 * so the app never needs the right to read and write everything on the phone.
 */
class Files(private val context: Context, private val library: Library, private val history: History, private val scope: CoroutineScope) {
    sealed interface Work {
        val films: List<Film>
        data class Rename(val film: Film, val name: String) : Work { override val films get() = listOf(film) }
        data class Move(override val films: List<Film>, val folder: String) : Work
        data class Delete(override val films: List<Film>) : Work
    }

    data class Going(val title: String, val done: Float)

    val going = MutableStateFlow<Going?>(null)
    val news = MutableStateFlow<String?>(null)
    private var copying: Job? = null
    private val resolver get() = context.contentResolver

    private fun stored(f: Film) = f.uri.startsWith("content://media/")
    private fun picked(f: Film) = f.folderId.startsWith("tree:")

    fun canChange(films: List<Film>) = films.isNotEmpty() && films.all { picked(it) || stored(it) && Build.VERSION.SDK_INT >= 30 }
    fun canMove(films: List<Film>) = Build.VERSION.SDK_INT >= 30 && films.isNotEmpty() && films.all(::stored)
    fun canCopy(films: List<Film>) = Build.VERSION.SDK_INT >= 29 && films.isNotEmpty() && films.none { it.uri.startsWith("http") }

    private fun beside(f: Film): List<Sidecar> = runCatching { library.sidecars(f) }.getOrDefault(emptyList())

    /** What Android has to ask first, or null when nothing needs asking. */
    fun question(work: Work): IntentSender? {
        val uris = work.films.filter(::stored).map { Uri.parse(it.uri) }
        if (uris.isEmpty() || Build.VERSION.SDK_INT < 30) return null
        if (work is Work.Delete) return MediaStore.createDeleteRequest(resolver, uris).intentSender
        // The subtitles beside a film go where it goes. Some phones only let films be asked about.
        val subs = work.films.filter(::stored).flatMap(::beside).map { it.uri }
        return runCatching { MediaStore.createWriteRequest(resolver, uris + subs) }.getOrElse { MediaStore.createWriteRequest(resolver, uris) }.intentSender
    }

    /** After the owner said yes. */
    fun go(work: Work) {
        scope.launch {
            val trouble = withContext(Dispatchers.IO) {
                when (work) {
                    is Work.Delete -> { work.films.filter(::picked).forEach { runCatching { DocumentsContract.deleteDocument(resolver, Uri.parse(it.uri)) } }; null }
                    is Work.Rename -> runCatching { rename(work.film, work.name) }.exceptionOrNull()
                    is Work.Move -> runCatching { work.films.forEach { move(it, work.folder) } }.exceptionOrNull()
                }
            }
            if (trouble != null) {
                android.util.Log.w("SecondShow", "File work", trouble)
                news.value = if (work is Work.Move) "Android doesn't let videos live in ${work.folder.trimEnd('/')}. Movies, DCIM and Pictures work." else "That didn't work. There may be a file with that name already."
            } else news.value = when (work) {
                is Work.Delete -> if (work.films.size == 1) "Deleted" else "${work.films.size} films deleted"
                is Work.Rename -> "Renamed"
                is Work.Move -> (if (work.films.size == 1) "Moved to " else "${work.films.size} films moved to ") + work.folder.trimEnd('/').substringAfterLast('/')
            }
            library.refresh()
        }
    }

    private fun rename(film: Film, name: String) {
        val end = film.fileName.substringAfterLast('.', "")
        val full = if (end.isEmpty() || name.endsWith(".$end", true)) name else "$name.$end"
        val uri = Uri.parse(film.uri)
        val subs = beside(film)
        if (picked(film)) DocumentsContract.renameDocument(resolver, uri, full) ?: error("not renamed")
        else check(resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, full) }, null, null) > 0)
        history.rename(film.key, "$full|${film.size}")
        val old = film.fileName.substringBeforeLast('.')
        val new = full.substringBeforeLast('.')
        subs.forEach { s ->
            runCatching {
                val to = new + s.name.drop(old.length)
                if (picked(film)) DocumentsContract.renameDocument(resolver, s.uri, to) else resolver.update(s.uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, to) }, null, null)
            }
        }
    }

    private fun move(film: Film, folder: String) {
        val to = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, folder.trimEnd('/') + "/") }
        val subs = beside(film)
        check(resolver.update(Uri.parse(film.uri), to, null, null) > 0)
        subs.forEach { runCatching { resolver.update(it.uri, to, null, null) } }
    }

    fun copy(films: List<Film>, folder: String) {
        if (Build.VERSION.SDK_INT < 29) return
        copying?.cancel()
        copying = scope.launch(Dispatchers.IO) {
            val all = films.sumOf { it.size }.coerceAtLeast(1)
            var done = 0L
            var made = 0
            for (f in films) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, f.fileName)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder.trimEnd('/') + "/")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                var out: Uri? = null
                try {
                    out = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: error("no place for it")
                    val source = if (app.secondshow.net.Net.isNet(f.uri)) android.os.ParcelFileDescriptor.AutoCloseInputStream((context.applicationContext as app.secondshow.App).net.descriptor(Uri.parse(f.uri))) else resolver.openInputStream(Uri.parse(f.uri))!!
                    source.use { from ->
                        resolver.openOutputStream(out)!!.use { to ->
                            val buf = ByteArray(1 shl 20)
                            while (isActive) {
                                val n = from.read(buf)
                                if (n < 0) break
                                to.write(buf, 0, n)
                                done += n
                                going.value = Going("Copying ${f.name.title}", done.toFloat() / all)
                            }
                        }
                    }
                    if (!isActive) { resolver.delete(out, null, null); break }
                    resolver.update(out, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                    made++
                } catch (e: Exception) {
                    android.util.Log.w("SecondShow", "Copy", e)
                    out?.let { runCatching { resolver.delete(it, null, null) } }
                    news.value = if (e is IllegalArgumentException) "Android doesn't let videos live in ${folder.trimEnd('/')}. Movies, DCIM and Pictures work." else "The copy stopped. The phone may be full."
                    going.value = null
                    library.refresh()
                    return@launch
                }
            }
            going.value = null
            news.value = if (made == 0) "The copy was stopped" else if (made == 1) "Copied to ${folder.trimEnd('/').substringAfterLast('/')}" else "$made films copied to ${folder.trimEnd('/').substringAfterLast('/')}"
            library.refresh()
        }
    }

    fun stopCopy() { copying?.cancel(); going.value = null }
}
