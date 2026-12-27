package app.secondshow.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** Gets subtitle files ready to play: finds out what alphabet they were saved in, and says which language they are. */
object Subtitles {
    private val mimes = mapOf("srt" to "application/x-subrip", "vtt" to "text/vtt", "ass" to "text/x-ssa", "ssa" to "text/x-ssa", "ttml" to "application/ttml+xml", "dfxp" to "application/ttml+xml")

    fun isSubtitle(name: String) = name.substringAfterLast('.', "").lowercase() in mimes
    fun mime(name: String): String? = mimes[name.substringAfterLast('.', "").lowercase()]

    data class Ready(val uri: Uri, val mime: String, val label: String, val language: String?)

    /** Copies the file next to the app as UTF-8, because players guess wrong about old encodings. */
    fun prepare(context: Context, source: Uri, name: String, filmName: String, far: (Uri, Int) -> ByteArray = { _, _ -> ByteArray(0) }): Ready? = runCatching {
        val raw = if (source.scheme == "net") far(source, 16 shl 20) else context.contentResolver.openInputStream(source)!!.use { it.readNBytesUpTo(16 shl 20) }
        val text = decode(raw)
        val end = name.substringAfterLast('.', "").lowercase()
        val mime = mimes[end] ?: guess(text) ?: return null
        val file = File(context.cacheDir, "subs/${Integer.toHexString((source.toString() + raw.size).hashCode())}.${if (end in mimes) end else "srt"}")
        file.parentFile?.mkdirs()
        file.writeText(text)
        val tag = name.substringBeforeLast('.').removePrefix(filmName.substringBeforeLast('.')).trim('.', '_', '-', ' ')
        val language = tag.split('.', '_', '-', ' ').firstNotNullOfOrNull { languageOf(it) }
        val label = language?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) } ?: tag.ifEmpty { name }
        Ready(Uri.fromFile(file), mime, label, language)
    }.onFailure { android.util.Log.w("SecondShow", "Couldn't read the subtitles $name", it) }.getOrNull()

    fun nameOf(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.let { n -> return n } }
            }
        }
        return Uri.decode(uri.lastPathSegment ?: uri.toString()).substringAfterLast('/')
    }

    private fun guess(text: String): String? = when {
        text.trimStart().startsWith("WEBVTT") -> "text/vtt"
        text.contains("[Script Info]") -> "text/x-ssa"
        text.contains("-->") -> "application/x-subrip"
        else -> null
    }

    fun decode(raw: ByteArray): String {
        fun starts(vararg b: Int) = raw.size >= b.size && b.indices.all { raw[it] == b[it].toByte() }
        val text = when {
            starts(0xEF, 0xBB, 0xBF) -> String(raw, 3, raw.size - 3, Charsets.UTF_8)
            starts(0xFF, 0xFE) -> String(raw, 2, raw.size - 2, Charsets.UTF_16LE)
            starts(0xFE, 0xFF) -> String(raw, 2, raw.size - 2, Charsets.UTF_16BE)
            else -> strict(raw, Charsets.UTF_8) ?: String(raw, legacy())
        }
        return text.replace("\u0000", "")
    }

    private fun strict(raw: ByteArray, charset: Charset): String? = runCatching {
        charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString()
    }.getOrNull()

    /** Files that aren't UTF-8 were nearly always saved in the Windows alphabet of the reader's own language. */
    private fun legacy(): Charset {
        val name = when (Locale.getDefault().language) {
            "ru", "uk", "bg", "sr", "be", "mk" -> "windows-1251"
            "el" -> "windows-1253"
            "tr", "az" -> "windows-1254"
            "he", "iw" -> "windows-1255"
            "ar", "fa", "ur" -> "windows-1256"
            "pl", "cs", "sk", "hu", "sl", "hr", "ro" -> "windows-1250"
            "zh" -> "GB18030"
            "ja" -> "Shift_JIS"
            "ko" -> "EUC-KR"
            "th" -> "TIS-620"
            "vi" -> "windows-1258"
            else -> "windows-1252"
        }
        return runCatching { Charset.forName(name) }.getOrDefault(Charsets.ISO_8859_1)
    }

    private val names: Map<String, String> by lazy {
        HashMap<String, String>().apply {
            Locale.getISOLanguages().forEach { code ->
                val l = Locale.forLanguageTag(code)
                put(code, code)
                runCatching { put(l.isO3Language, code) }
                put(l.getDisplayLanguage(Locale.ENGLISH).lowercase(), code)
            }
        }
    }

    fun languageOf(tag: String): String? = tag.lowercase().takeIf { it.length in 2..20 }?.let { names[it] }

    private fun java.io.InputStream.readNBytesUpTo(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
