package app.secondshow.net

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import app.secondshow.library.Library
import app.secondshow.library.Sidecar
import app.secondshow.library.Subtitles
import app.secondshow.model.Film
import app.secondshow.model.NaturalOrder
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/** Something in a folder on another computer. */
data class NetFile(val name: String, val path: String, val dir: Boolean, val size: Long = 0, val modified: Long = 0)

/** A way of talking to another computer. One of these is used by one reader at a time. */
interface Line : Closeable {
    fun list(path: String): List<NetFile>
    fun size(path: String): Long
    /** Opens [path] at byte [at]. */
    fun read(path: String, at: Long): InputStream
    /** False when the other side has hung up. */
    val alive: Boolean
}

class NotAllowed(message: String) : IOException(message)

/** Every folder on other computers, as addresses like net://spot/path. Passwords are never part of an address. */
class Net(private val context: Context, val spots: Spots) {
    private val idle = ConcurrentHashMap<String, ArrayDeque<Line>>()
    private val listed = ConcurrentHashMap<String, List<NetFile>>()

    fun connect(spot: Spot): Line = when (spot.kind) {
        Kind.Smb -> SmbLine(spot)
        Kind.Ftp -> FtpLine(spot)
        Kind.Dav -> DavLine(spot)
    }

    private fun spotOf(uri: Uri): Spot = spots.find(uri.authority ?: "") ?: throw FileNotFoundException("That network folder was removed")
    private fun pathOf(uri: Uri): String = uri.path?.ifEmpty { "/" } ?: "/"

    fun address(spot: Spot, path: String): String = Uri.Builder().scheme("net").authority(spot.id).path(path).build().toString()

    /** Signing in takes a while, so a line is handed on instead of hung up. */
    private fun <T> withLine(spot: Spot, work: (Line) -> T): T {
        val pool = idle.getOrPut(spot.id) { ArrayDeque() }
        val kept = synchronized(pool) { pool.removeLastOrNull() }
        if (kept != null) {
            runCatching { if (kept.alive) return work(kept).also { synchronized(pool) { pool.addLast(kept) } } }
                .onFailure { if (it is NotAllowed || it is FileNotFoundException) { runCatching { kept.close() }; throw it } }
            runCatching { kept.close() }
        }
        val line = connect(spot)
        try {
            val out = work(line)
            synchronized(pool) { if (pool.size < 2) pool.addLast(line) else line.close() }
            return out
        } catch (e: Throwable) {
            runCatching { line.close() }
            throw e
        }
    }

    /** What is in a folder: folders first, then videos, then everything else that matters. */
    fun list(spot: Spot, path: String): List<NetFile> = withLine(spot) { it.list(path) }
        .filter { !it.name.startsWith(".") && !(spot.kind == Kind.Smb && it.name.endsWith("$")) }
        .sortedWith(compareByDescending<NetFile> { it.dir }.then(compareBy(NaturalOrder) { it.name }))
        .also { listed[spot.id + "|" + path.trimEnd('/')] = it }

    fun film(spot: Spot, folder: String, f: NetFile): Film = Film(
        "${f.name}|${f.size}", address(spot, f.path), f.name, size = f.size, folderId = "net:${spot.id}:$folder", folderName = folder.trimEnd('/').substringAfterLast('/').ifEmpty { spot.title }, addedAt = f.modified,
    )

    /** Subtitles that lie beside a film over there. */
    fun sidecars(film: Film): List<Sidecar> {
        val uri = Uri.parse(film.uri)
        val spot = spots.find(uri.authority ?: "") ?: return emptyList()
        val folder = pathOf(uri).substringBeforeLast('/')
        val near = listed[spot.id + "|" + folder] ?: runCatching { list(spot, folder) }.getOrDefault(emptyList())
        val base = film.fileName.substringBeforeLast('.').lowercase()
        return near.filter { !it.dir && Subtitles.isSubtitle(it.name) && Library.belongs(it.name, base) }.map { Sidecar(Uri.parse(address(spot, it.path)), it.name) }
    }

    fun size(uri: Uri): Long = withLine(spotOf(uri)) { it.size(pathOf(uri)) }

    fun all(uri: Uri, most: Int): ByteArray = Stream(uri).use { s ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var at = 0L
        while (out.size() < most) {
            val n = s.read(at, buf, 0, buf.size)
            if (n <= 0) break
            out.write(buf, 0, n)
            at += n
        }
        out.toByteArray()
    }

    /**
     * Reads a file over there as if it were here. Players hop between the index and the film, so what was
     * read lately is kept, and a short hop forward reads on instead of asking again.
     */
    inner class Stream(uri: Uri) : Closeable {
        private val spot = spotOf(uri)
        private val path = pathOf(uri)
        private var line: Line? = null
        private var stream: InputStream? = null
        private var at = 0L
        private val block = 256 * 1024
        private val blocks = object : LinkedHashMap<Long, ByteArray>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>) = size > 24
        }
        val length: Long = open { it.size(path) }

        private fun <T> open(work: (Line) -> T): T {
            var last: Exception? = null
            for (go in 0..2) {
                try {
                    // Asking a busy line how it is would cut into the film it is sending.
                    val l = line?.takeIf { stream != null || it.alive } ?: connect(spot).also { line = it }
                    return work(l)
                } catch (e: NotAllowed) { throw e } catch (e: FileNotFoundException) { throw e } catch (e: Exception) {
                    last = e
                    hangUp()
                    if (go < 2) Thread.sleep(250L * (go + 1))
                }
            }
            throw if (last is IOException) last else IOException(last?.message ?: "The connection dropped", last)
        }

        private fun hangUp() {
            runCatching { stream?.close() }
            stream = null
            runCatching { line?.close() }
            line = null
        }

        @Synchronized
        fun read(from: Long, into: ByteArray, offset: Int, count: Int): Int {
            if (length in 1..from) return -1
            val n = from / block
            val b = blocks[n] ?: fetch(n).also { blocks[n] = it }
            val skip = (from - n * block).toInt()
            if (skip >= b.size) return -1
            val take = minOf(count, b.size - skip)
            System.arraycopy(b, skip, into, offset, take)
            return take
        }

        private fun fetch(n: Long): ByteArray {
            val from = n * block
            if (stream != null && (from < at || from - at > 4 * block)) { runCatching { stream?.close() }; stream = null }
            return open { l -> take(l, from) }
        }

        private fun take(l: Line, from: Long): ByteArray {
            var s = stream
            if (s != null && from > at) {
                var left = from - at
                val waste = ByteArray(64 * 1024)
                while (left > 0) { val k = s.read(waste, 0, minOf(waste.size.toLong(), left).toInt()); if (k < 0) break; left -= k; at += k }
            }
            if (s == null || from != at) {
                runCatching { s?.close() }
                stream = null
                s = l.read(path, from)
                stream = s
                at = from
            }
            val want = if (length > 0) minOf(block.toLong(), length - from).toInt() else block
            val out = ByteArray(want)
            var got = 0
            while (got < want) { val k = s!!.read(out, got, want - got); if (k < 0) break; got += k; at += k }
            if (got == 0 && want > 0) throw IOException("Nothing came")
            if (got < want && length > 0) throw IOException("The rest didn't come")
            return if (got == want) out else out.copyOf(got)
        }

        @Synchronized override fun close() = hangUp()
    }

    /** A file over there as a file descriptor, for engines that only know files. */
    fun descriptor(uri: Uri): ParcelFileDescriptor {
        val stream = Stream(uri)
        val thread = HandlerThread("net-file").apply { start() }
        return context.getSystemService(StorageManager::class.java).openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY,
            object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = stream.length
                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    var got = 0
                    try {
                        while (got < size) { val n = stream.read(offset + got, data, got, size - got); if (n <= 0) break; got += n }
                    } catch (e: Exception) { if (got == 0) throw ErrnoException("read", OsConstants.EIO) }
                    return got
                }
                override fun onRelease() { runCatching { stream.close() }; thread.quitSafely() }
            },
            Handler(thread.looper),
        )
    }

    /** The same file for Android's player. */
    @OptIn(UnstableApi::class)
    inner class Source : BaseDataSource(true) {
        private var stream: Stream? = null
        private var uri: Uri? = null
        private var at = 0L
        private var left = 0L

        override fun open(spec: DataSpec): Long {
            transferInitializing(spec)
            uri = spec.uri
            val s = Stream(spec.uri)
            stream = s
            at = spec.position
            if (s.length in 0 until at) throw androidx.media3.datasource.DataSourceException(androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            left = if (spec.length != C.LENGTH_UNSET.toLong()) spec.length else if (s.length > 0) s.length - at else C.LENGTH_UNSET.toLong()
            transferStarted(spec)
            return left
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (left == 0L) return C.RESULT_END_OF_INPUT
            val n = stream!!.read(at, buffer, offset, if (left > 0) minOf(length.toLong(), left).toInt() else length)
            if (n < 0) return C.RESULT_END_OF_INPUT
            at += n
            if (left > 0) left -= n
            bytesTransferred(n)
            return n
        }

        override fun getUri(): Uri? = uri
        override fun close() { val had = stream != null; stream?.close(); stream = null; uri = null; if (had) transferEnded() }
    }

    companion object {
        fun isNet(uri: String) = uri.startsWith("net://")
    }
}

/** Sends net:// addresses to other computers and everything else the usual way. */
@OptIn(UnstableApi::class)
class Post(private val net: Net, private val usual: DataSource.Factory) : DataSource.Factory {
    override fun createDataSource(): DataSource = object : DataSource {
        private val ears = ArrayList<TransferListener>()
        private var now: DataSource? = null
        override fun addTransferListener(l: TransferListener) { ears += l }
        override fun open(spec: DataSpec): Long {
            val d = if (spec.uri.scheme == "net") net.Source() else usual.createDataSource()
            ears.forEach(d::addTransferListener)
            now = d
            return d.open(spec)
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int) = now!!.read(buffer, offset, length)
        override fun getUri(): Uri? = now?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = now?.responseHeaders ?: emptyMap()
        override fun close() { now?.close(); now = null }
    }
}
