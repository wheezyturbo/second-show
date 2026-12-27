package app.secondshow

import app.secondshow.library.Subtitles
import app.secondshow.model.FilmName
import app.secondshow.model.NaturalOrder
import app.secondshow.model.clock
import app.secondshow.model.quality
import app.secondshow.model.span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NamesTest {
    private fun name(file: String) = FilmName.parse(file).let { listOf(it.title, it.season, it.episode) }

    @Test fun readsEpisodes() {
        assertEquals(listOf("Some Show", 2, 5), name("Some.Show.S02E05.1080p.WEB-DL.x265-GRP.mkv"))
        assertEquals(listOf("Frieren", null, 12), name("[SubGroup] Frieren - 12 (1080p) [A1B2C3D4].mkv"))
        assertEquals(listOf("The Wire", 1, 3), name("The Wire 1x03 The Buys.avi"))
        assertEquals(listOf("Dark", 1, 1), name("Dark S01 E01 German.mkv"))
        assertEquals(listOf("Lecture", null, 7), name("Lecture Episode 7.mp4"))
    }

    @Test fun readsFilms() {
        assertEquals(listOf("Manichitrathazhu", null, null), name("Manichitrathazhu (1993) 4K Restored HDR.mkv"))
        assertEquals(listOf("Kumbalangi Nights", null, null), name("Kumbalangi.Nights.2019.1080p.BluRay.mkv"))
        assertEquals(listOf("2001 A Space Odyssey", null, null), name("2001.A.Space.Odyssey.1968.2160p.mkv"))
        assertEquals(listOf("1917", null, null), name("1917.2019.1080p.mkv"))
        assertEquals(listOf("മണിച്ചിത്രത്താഴ്", null, null), name("മണിച്ചിത്രത്താഴ്.1993.mkv"))
        assertEquals("holiday in Goa", FilmName.parse("holiday in Goa.mp4").title)
    }

    @Test fun leavesCameraFilesAlone() {
        assertEquals("VID 20261225 184212", FilmName.parse("VID_20261225_184212.mp4").title)
        assertEquals("20261225 184212", FilmName.parse("20261225_184212.mp4").title)
        assertEquals("VID-20261202-WA0001", FilmName.parse("VID-20261202-WA0001.mp4").title)
    }

    @Test fun neverComesBackEmpty() = listOf(".mkv", "1080p.mkv", "S01E01.mkv", "()", "...", "[x].mkv", "2019.mkv", "a").forEach {
        assertTrue(it, FilmName.parse(it).title.isNotBlank())
    }

    /** mpvEx 1.3.1 can crash while sorting. This order has to hold for any names at all. */
    @Test fun sortingIsATotalOrder() {
        val r = java.util.Random(4)
        val bits = listOf("a", "A", "1", "01", "001", "10", "2", " ", ".", "é", "ß", "İ", "Part ", "99999999999999999999999", "x")
        val names = List(400) { List(r.nextInt(6)) { bits[r.nextInt(bits.size)] }.joinToString("") }
        for (a in names) for (b in names) {
            assertEquals(Integer.signum(NaturalOrder.compare(a, b)), -Integer.signum(NaturalOrder.compare(b, a)))
        }
        repeat(300_000) {
            val (a, b, c) = List(3) { names[r.nextInt(names.size)] }
            if (NaturalOrder.compare(a, b) <= 0 && NaturalOrder.compare(b, c) <= 0) assertTrue("$a|$b|$c", NaturalOrder.compare(a, c) <= 0)
        }
        assertEquals(listOf("Part 1", "Part 2", "Part 10"), listOf("Part 10", "Part 2", "Part 1").sortedWith(NaturalOrder))
    }

    @Test fun subtitlesFindTheirFilm() {
        assertTrue(app.secondshow.library.Library.belongs("Show 1.en.srt", "show 1"))
        assertTrue(!app.secondshow.library.Library.belongs("Show 10.srt", "show 1"))
    }

    @Test fun writesTimes() {
        assertEquals("1:12:33", clock(4_353_000)); assertEquals("0:07", clock(7_400)); assertEquals("1 h 13 min", span(4_353_000)); assertEquals("45 s", span(45_000))
        assertEquals("4K", quality(3840, 1608)); assertEquals("1080p", quality(1920, 800)); assertEquals("1080p", quality(1080, 1920)); assertEquals("480p", quality(854, 480))
    }

    @Test fun readsOldSubtitleAlphabets() {
        assertEquals("héllo", Subtitles.decode("héllo".toByteArray(Charsets.UTF_8)))
        assertEquals("സിനിമ", Subtitles.decode(byteArrayOf(-1, -2) + "സിനിമ".toByteArray(Charsets.UTF_16LE)))
        assertEquals("café", Subtitles.decode("café".toByteArray(charset("windows-1252"))))
        assertEquals("ml", Subtitles.languageOf("Malayalam")); assertEquals("en", Subtitles.languageOf("eng")); assertEquals(null, Subtitles.languageOf("forced"))
    }

    @Test fun readsPlaylists() {
        val l = app.secondshow.data.Playlists.parse("#EXTM3U\n#EXTINF:125 tvg-name=\"A, b\",First one\nhttp://x.org/a.mp4\n\nsub/b.mkv\n", "http://y.org/lists/l.m3u")
        assertEquals(listOf("First one", "b.mkv"), l.map { it.fileName }); assertEquals(125_000, l[0].durationMs); assertEquals("http://y.org/lists/sub/b.mkv", l[1].uri)
    }

    @Test fun findsBranches() {
        fun f(p: String, n: String) = app.secondshow.model.Film(n, n, n, path = p)
        val all = listOf(f("Movies/Shows/A", "1"), f("Movies/Shows/B", "2"), f("Movies", "3"), f("DCIM/Camera", "4"))
        val top = app.secondshow.model.branch(all, "")
        assertEquals(listOf("DCIM", "Movies"), top.branches.map { it.name })
        val movies = app.secondshow.model.branch(all, "Movies")
        assertEquals(listOf("3"), movies.films.map { it.key }); assertEquals("Shows", movies.branches.single().name)
        assertEquals(listOf("A", "B"), app.secondshow.model.branch(all, "Movies/Shows").branches.map { it.name })
        assertEquals("a chain of single folders is skipped", "DCIM/Camera", app.secondshow.model.branch(all, "DCIM").path)
    }
}
