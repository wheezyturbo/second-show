package app.secondshow.model

/** Turns "Some.Show.S02E05.1080p.WEB-DL.x265-GRP.mkv" into "Some Show" and "S2 E5". */
data class FilmName(val title: String, val season: Int? = null, val episode: Int? = null, val year: Int? = null) {
    val isEpisode: Boolean get() = episode != null
    val episodeLabel: String?
        get() = when {
            episode == null -> null
            season == null -> "Ep $episode"
            else -> "S$season E$episode"
        }

    /** Same show, whatever the punctuation. */
    val showKey: String get() = title.lowercase().filter { it.isLetterOrDigit() }

    companion object {
        private val seasonEpisode = Regex("""(?i)(?<![a-z0-9])s(\d{1,2})[ ._-]{0,2}e(\d{1,3})(?:v\d)?(?!\d)""")
        private val crossed = Regex("""(?<!\d)(\d{1,2})x(\d{2,3})(?!\d)""")
        private val worded = Regex("""(?i)(?<![a-z])(?:episode|ep)[ ._-]{0,2}(\d{1,3})(?!\d)""")
        private val dashed = Regex("""\s-\s(\d{1,3})(?:v\d)?(?=\s|$|\[|\()""")
        private val yearRule = Regex("""(?<!\d)(19[2-9]\d|20[0-4]\d)(?!\d)""")
        private val junk = Regex(
            """(?i)(?<![a-z0-9])(2160p|1440p|1080p|1080i|720p|576p|540p|480p|360p|4k|8k|uhd|hdr10\+?|hdr|dolby ?vision|dv|web-?dl|webrip|web|blu-?ray|bdrip|brrip|bdremux|remux|dvdrip|dvdscr|hdtv|hdrip|hdcam|x26[45]|h ?26[45]|hevc|avc|av1|xvid|divx|10 ?bit|8 ?bit|aac[0-9. ]*|ddp?[0-9. ]+|dd\+[0-9. ]*|e?ac-?3|dts(?:-hd)?|truehd|atmos|flac|opus|proper|repack|extended|unrated|esubs?|msubs?|multi(?: subs?)?|dual[ -]audio)(?![a-z0-9])""",
        )
        private val brackets = Regex("""\[[^\]]*]|\{[^}]*\}""")
        private val spaces = Regex("""\s+""")

        fun parse(fileName: String): FilmName {
            val dot = fileName.lastIndexOf('.')
            val bare = if (dot > 0 && fileName.length - dot in 3..6) fileName.substring(0, dot) else fileName
            // Camera and app files keep their own names: there is no title hidden in them.
            if (bare.none { it.isLetter() } || Regex("""(?i)^(vid|video|img|pxl|mvi|dsc|screen[-_ ]?record(?:ing|er)?|whatsapp video)[-_ ]?.*\d{4,}.*""").matches(bare)) {
                return FilmName(bare.replace('_', ' ').trim().ifEmpty { fileName })
            }
            val dotted = bare.count { it == '.' } >= 2 && !bare.contains(". ") || !bare.contains(' ')
            var text = brackets.replace(bare, " ").replace('_', ' ')
            if (dotted) text = text.replace('.', ' ')
            text = spaces.replace(text, " ").trim()

            var season: Int? = null
            var episode: Int? = null
            var cut = text.length
            val hit = seasonEpisode.find(text) ?: crossed.find(text)
            if (hit != null) {
                season = hit.groupValues[1].toIntOrNull()
                episode = hit.groupValues[2].toIntOrNull()
                cut = hit.range.first
            } else {
                val lone = worded.find(text) ?: dashed.find(text)
                if (lone != null && lone.range.first > 0) {
                    episode = lone.groupValues[1].toIntOrNull()
                    cut = lone.range.first
                }
            }
            val year = yearRule.findAll(text).lastOrNull { it.range.first > 0 }
            if (year != null && year.range.first < cut) cut = year.range.first
            val junkAt = junk.find(text)
            if (junkAt != null && junkAt.range.first in 1 until cut) cut = junkAt.range.first
            val title = text.substring(0, cut).trim(' ', '-', '(', '.', ',', '[', '+')
            if (title.isBlank()) return FilmName(spaces.replace(bare.replace('_', ' '), " ").trim().ifEmpty { fileName })
            return FilmName(title, season, episode, year?.groupValues?.get(1)?.toIntOrNull())
        }
    }
}

/** 4353000 -> "1:12:33". Always the same width family, so the clock doesn't jump about. */
fun clock(ms: Long): String {
    val s = (ms.coerceAtLeast(0)) / 1000
    val h = s / 3600
    val m = s / 60 % 60
    val sec = s % 60
    return if (h > 0) "$h:${two(m)}:${two(sec)}" else "$m:${two(sec)}"
}

private fun two(n: Long) = if (n < 10) "0$n" else "$n"

/** 4353000 -> "1 h 12 min". */
fun span(ms: Long): String {
    val min = (ms + 30_000) / 60_000
    return when {
        ms < 60_000 -> "${ms / 1000} s"
        min < 60 -> "$min min"
        min % 60 == 0L -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60} min"
    }
}

fun bytes(n: Long): String = when {
    n >= 1L shl 30 -> oneDecimal(n / (1L shl 30).toDouble()) + " GB"
    n >= 1L shl 20 -> "${n / (1L shl 20)} MB"
    else -> "${n / 1024} KB"
}

private fun oneDecimal(d: Double): String {
    val t = Math.round(d * 10)
    return if (t % 10 == 0L) "${t / 10}" else "${t / 10}.${t % 10}"
}

fun quality(width: Int, height: Int): String? {
    val short = minOf(width, height)
    val long = maxOf(width, height)
    return when {
        long <= 0 -> null
        long >= 7000 -> "8K"
        long >= 3600 || short >= 2000 -> "4K"
        long >= 2400 || short >= 1400 -> "1440p"
        long >= 1800 || short >= 1000 -> "1080p"
        long >= 1200 || short >= 700 -> "720p"
        else -> "${short}p"
    }
}
