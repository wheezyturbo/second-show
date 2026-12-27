package app.secondshow.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import app.secondshow.model.Film
import app.secondshow.net.Net
import io.github.anilbeesetti.nextlib.mediainfo.MediaThumbnailRetriever
import `is`.xyz.mpv.MPVLib
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** A frame from each film. A black first frame is no use to anyone, so those are taken again from further in. */
class Stills(private val context: Context, private val net: Net) {
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val lanes = Semaphore(3)
    private val folder = File(context.cacheDir, "stills").apply { mkdirs() }
    private val failed = HashSet<String>()

    fun clear() {
        memory.evictAll()
        synchronized(failed) { failed.clear() }
        folder.listFiles()?.forEach { it.delete() }
    }

    fun ready(film: Film): Bitmap? = memory.get(film.key)

    suspend fun load(film: Film): Bitmap? {
        memory.get(film.key)?.let { return it }
        if (film.uri.startsWith("http") || synchronized(failed) { film.key in failed }) return null
        return withContext(Dispatchers.IO) {
            lanes.withPermit {
                memory.get(film.key)?.let { return@withPermit it }
                ensureActive()
                val file = File(folder, Integer.toHexString(film.key.hashCode()) + film.size.toString(36) + ".webp")
                val saved = if (file.exists()) runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() else null
                val made = saved ?: make(film)?.also { bitmap ->
                    runCatching {
                        file.outputStream().use {
                            @Suppress("DEPRECATION")
                            bitmap.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, 80, it)
                        }
                    }
                }
                if (made != null) memory.put(film.key, made) else synchronized(failed) { failed += film.key }
                made
            }
        }
    }

    private fun make(film: Film): Bitmap? {
        val uri = Uri.parse(film.uri)
        val quick = if (Build.VERSION.SDK_INT >= 29 && !film.folderId.startsWith("tree:") && uri.scheme == "content") {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(480, 480), null).software() }.getOrNull()
        } else null
        if (quick != null && !dull(quick)) return quick
        return dig(film, uri) ?: quick ?: old(film, uri)
    }

    /** The oldest formats need mpv's readers for their still as well. They are looked at one after another. */
    private fun old(film: Film, uri: Uri): Bitmap? = synchronized(this) {
        runCatching {
            if (Net.isNet(film.uri)) return null
            context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                if (!ready) { MPVLib.setThumbnailJavaVM(context); ready = true }
                // mpv opens files by name here. Android hands out the name behind its own door, so it is turned into the one apps may use.
                val behind = android.system.Os.readlink("/proc/self/fd/${fd.fd}")
                val name = when {
                    behind.startsWith("/data/media/") -> "/storage/emulated/" + behind.removePrefix("/data/media/")
                    behind.startsWith("/mnt/media_rw/") -> "/storage/" + behind.removePrefix("/mnt/media_rw/")
                    else -> behind
                }
                MPVLib.grabThumbnailFast(name, (film.durationMs * 0.2 / 1000).coerceAtLeast(1.0), 480, false)?.software()?.let(::shrink)
            }
        }.getOrNull()
    }
    private var ready = false

    private fun dig(film: Film, uri: Uri): Bitmap? = runCatching {
        (if (Net.isNet(film.uri)) net.descriptor(uri) else context.contentResolver.openFileDescriptor(uri, "r"))?.use { fd ->
            MediaThumbnailRetriever().use { r ->
                r.setDataSource(fd)
                val length = film.durationMs.takeIf { it > 0 } ?: r.durationMillis
                var best: Bitmap? = null
                for (part in listOf(0.12, 0.3, 0.55)) {
                    val frame = r.getFrameAtTime((length * part * 1000).toLong()) ?: continue
                    best = shrink(frame)
                    if (!dull(best)) break
                }
                best
            }
        }
    }.getOrNull()

    private fun shrink(b: Bitmap): Bitmap {
        val scale = 480f / maxOf(b.width, b.height)
        return if (scale >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * scale).toInt().coerceAtLeast(1), (b.height * scale).toInt().coerceAtLeast(1), true)
    }

    private fun Bitmap.software(): Bitmap = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this

    /** True for a frame that is all one shade, which is what a fade-in or a title card on black looks like. */
    private fun dull(b: Bitmap): Boolean {
        var lit = 0
        var seen = 0
        val dx = (b.width / 16).coerceAtLeast(1)
        val dy = (b.height / 10).coerceAtLeast(1)
        var y = dy / 2
        while (y < b.height) {
            var x = dx / 2
            while (x < b.width) {
                val p = b.getPixel(x, y)
                val v = ((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10
                if (v > 28) lit++
                seen++
                x += dx
            }
            y += dy
        }
        return seen == 0 || lit * 100 / seen < 8
    }
}
