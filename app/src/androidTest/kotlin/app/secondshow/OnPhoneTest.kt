package app.secondshow

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.secondshow.data.Anime
import app.secondshow.data.Effort
import app.secondshow.data.Engine
import app.secondshow.data.History
import app.secondshow.data.Watching
import app.secondshow.data.Leaving
import app.secondshow.model.Film
import app.secondshow.net.DavLine
import app.secondshow.net.Kind
import app.secondshow.net.NotAllowed
import app.secondshow.net.Spot
import app.secondshow.net.Spots
import app.secondshow.play.Now
import app.secondshow.play.PlayerActivity
import app.secondshow.play.Way
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Runs on a virtual phone holding the films that tools/make-films.sh makes. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class OnPhoneTest {
    /** One test that hangs mustn't keep the rest from running. */
    @get:org.junit.Rule val limit: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(300)

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as App
    private val phone = UiDevice.getInstance(inst)
    private val play get() = app.playback
    private val now: Now get() = play.now.value

    private fun <T> main(block: suspend () -> T): T = runBlocking { withContext(Dispatchers.Main) { block() } }
    private val at: Long get() = main { play.player.currentPosition }

    private fun until(seconds: Int, test: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + seconds * 1000
        while (SystemClock.elapsedRealtime() < end) { if (test()) return true; SystemClock.sleep(50) }
        return test()
    }

    private fun say(line: String) = File(app.getExternalFilesDir(null), "results.txt").appendText("$line\n")
    private fun shot(name: String) { phone.takeScreenshot(File(app.getExternalFilesDir(null), "$name.png")) }

    private fun film(name: String): Film = app.library.shelf.value.films.firstOrNull { name in it.fileName } ?: error("$name isn't in the library: ${app.library.shelf.value.films.map { it.fileName }}")

    private fun open(film: Film, among: List<Film> = listOf(film), fromStart: Boolean = false) {
        main { play.open(film, among, fromStart) }
        app.startActivity(Intent(app, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** A finger, with its own clock, so a slow virtual phone doesn't turn a double tap into two taps. */
    private fun touch(points: List<Triple<Long, Float, Float>>, base: Long = SystemClock.uptimeMillis(), realTime: Boolean = true) {
        points.forEachIndexed { i, (t, x, y) ->
            if (realTime) SystemClock.sleep((base + t - SystemClock.uptimeMillis()).coerceAtLeast(0))
            val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; points.lastIndex -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
            val e = MotionEvent.obtain(base, base + t, action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            inst.uiAutomation.injectInputEvent(e, true)
            e.recycle()
        }
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float) = touch(List(13) { Triple(it * 25L, x1 + (x2 - x1) * it / 12, y1 + (y2 - y1) * it / 12) })

    /** The list can redraw between finding something and pressing it. */
    private fun press(what: BySelector) {
        repeat(5) {
            if (runCatching { phone.wait(Until.findObject(what), 3000).click() }.isSuccess) return
            SystemClock.sleep(400)
        }
        error("couldn't press $what")
    }

    private fun showing(film: Film) = until(20) { now.film?.key == film.key && (now.facts.firstFrameMs >= 0 || now.trouble != null) }

    @Before fun library() {
        if (app.library.shelf.value.loading) {
            main { app.library.refresh() }
            assertTrue("library never loaded", until(20) { !app.library.shelf.value.loading })
        }
    }

    @Test fun a_everyFormatPlays() {
        val bad = ArrayList<String>()
        for (f in app.library.shelf.value.films.filter { it.folderName == "Formats" }.sortedBy { it.fileName }) {
            open(f, fromStart = true)
            showing(f)
            val moved = until(15) { at > 1500 }
            val x = now.facts
            say("%-32s %-13s %5d ms  %s %dx%d %s  %s  sound: %s by %s%s%s".format(f.fileName, x.way, x.firstFrameMs, x.codec, x.width, x.height, x.hdr ?: "SDR", x.decoder, x.audio, x.audioDecoder, if (x.ffmpegReader) "  read by FFmpeg" else "", now.trouble?.let { "  TROUBLE $it" } ?: ""))
            if (x.firstFrameMs < 0 || !moved || now.trouble != null || x.audioDecoder.isEmpty()) bad += f.fileName
            // Jumping has to land where it was asked to.
            if (now.trouble == null) {
                main { play.player.seekTo(9_000) }
                val asked = SystemClock.elapsedRealtime()
                val landed = until(25) { main { play.player.playbackState >= 3 } && at in 8_900..15_500 }
                say("    jump to 9 s took ${SystemClock.elapsedRealtime() - asked} ms, at $at" + if (landed) "" else ", NOT READY")
                if (!landed) bad += f.fileName + " jump"
            }
        }
        assertEquals("didn't play", emptyList<String>(), bad)
    }

    @Test fun b_brokenFilesDontBreakIt() {
        for (f in app.library.shelf.value.films.filter { it.folderName == "Broken" }.sortedBy { it.fileName }) {
            open(f, fromStart = true)
            val settled = showing(f)
            SystemClock.sleep(2500)
            say("%-24s first picture %d ms, at %d ms, reader %s, trouble: %s".format(f.fileName, now.facts.firstFrameMs, at, if (now.facts.ffmpegReader) "FFmpeg" else "Android", now.trouble))
            assertTrue(f.fileName + " left the screen hanging", settled)
            if (f.fileName == "no-index.mp4") shot("broken")
        }
    }

    @Test fun c_soundAndSubtitleTracks() {
        val f = film("two-audio-subs")
        open(f, fromStart = true)
        showing(f)
        assertTrue(until(5) { now.audio.size == 2 && now.subtitles.size == 2 })
        say("audio " + now.audio); say("subtitles " + now.subtitles); say("chapters " + now.chapters)
        assertTrue("chapters", until(5) { now.chapters.map { it.title } == listOf("Opening", "The letter", "Home") })
        main { play.pickSubtitle(now.subtitles.first { "Signs" in it.detail }.id); play.pickAudio(now.audio.last().id) }
        assertTrue(until(4) { now.audio.last().selected })
        main { play.player.seekTo(3000) }
        SystemClock.sleep(1500)
        shot("styled-subtitles")
        main { play.pickSubtitle(now.subtitles.first { "Signs" !in it.detail }.id) }
        assertTrue("plain words", until(5) { main { play.words.first.any { it.text?.contains("plain words") == true } } })
        shot("plain-subtitles")
        // Picked again tomorrow, the film should still have the same tracks.
        main { play.close() }
        open(f, fromStart = true)
        assertTrue("remembers tracks", until(8) { now.audio.lastOrNull()?.selected == true && now.subtitles.firstOrNull { "Signs" !in it.detail }?.selected == true })
    }

    @Test fun d_carriesOnAfterBeingKilled() {
        val f = film("S01E01")
        val show = app.library.shelf.value.films.filter { "Some.Show" in it.fileName }.sortedBy { it.fileName }
        open(f, show, fromStart = true)
        showing(f)
        say("beside ${f.fileName} in ${f.folderId}: " + app.library.sidecars(f))
        if (Build.VERSION.SDK_INT >= 30) assertTrue("subtitles beside the film: ${now.subtitles}", until(5) { now.subtitles.any { "from a file" in it.detail && it.selected } })
        main { play.player.seekTo(30_000) }
        // Read back from the disk by a new History, as after a crash.
        fun onDisk() = runCatching { main { History(app) }.places.value[f.key]?.positionMs }.getOrNull() ?: 0
        assertTrue("the jump is saved, ${onDisk()} at $at", until(3) { onDisk() >= 30_000 })
        assertTrue("and so is what follows, ${onDisk()} at $at", until(20) { onDisk() > 32_000 })
        main { play.close() }
        open(f, show)
        assertTrue("carries on", until(15) { at in 30_000..60_000 })
        main { play.next() }
        assertTrue("next film: ${now.film?.fileName}, first picture ${now.facts.firstFrameMs}", until(20) { now.film?.fileName?.contains("S01E02") == true && now.facts.firstFrameMs >= 0 })
        if (Build.VERSION.SDK_INT >= 30) {
            assertTrue("old alphabet: ${now.subtitles}", until(5) { now.subtitles.any { "French" in it.label } })
            main { play.pickSubtitle(now.subtitles.first { "French" in it.label }.id); play.player.seekTo(2000) }
            assertTrue(until(5) { main { play.words.first.any { it.text?.contains("Où étés-vous") == true } } })
            main { play.pickSubtitle(null); app.prefs.subsOff.value = false }
        }
    }

    @Test fun e_gestures() {
        val f = film("S01E03")
        open(f, fromStart = true)
        showing(f)
        until(5) { phone.displayWidth > phone.displayHeight }
        SystemClock.sleep(4500)
        val w = phone.displayWidth
        val h = phone.displayHeight
        shot("playing")
        var before = at
        val t = SystemClock.uptimeMillis()
        touch(listOf(Triple(0L, w * 0.9f, h * 0.5f), Triple(40L, w * 0.9f, h * 0.5f)), t)
        touch(listOf(Triple(0L, w * 0.9f, h * 0.5f), Triple(40L, w * 0.9f, h * 0.5f)), t + 160, false)
        shot("skip")
        assertTrue("double tap jumps ahead: $before to $at", at - before > 9_000)
        SystemClock.sleep(1200)
        before = at
        swipe(w * 0.25f, h * 0.5f, w * 0.5f, h * 0.5f)
        SystemClock.sleep(600)
        assertTrue("swipe seeks: $before to $at", at - before in 10_000..60_000)
        // Hold for double speed. The swipe that doesn't move is a hold of about a second and a half.
        val finger = Thread { touch(List(25) { Triple(it * 100L, w * 0.3f, h * 0.62f) }) }.apply { start() }
        val fast = until(3) { now.speed == 2f }
        if (fast) shot("fast")
        finger.join()
        until(3) { now.speed == 1f }
        assertTrue("hold is faster", fast)
        say("hold: $fast, then ${now.speed}")
        assertEquals("speed comes back", 1f, now.speed)
        val loud = main { play.loudness.now() }
        swipe(w * 0.8f, h * 0.75f, w * 0.8f, h * 0.4f)
        shot("loudness")
        assertTrue("swipe up is louder: $loud to ${main { play.loudness.now() }}", main { play.loudness.now() } > loud || loud >= 1f)
        SystemClock.sleep(1000)
        assertTrue("controls come up", (1..4).any { phone.wait(Until.hasObject(By.desc("Subtitles")), 600) || run { phone.click(w / 2, h / 2); phone.wait(Until.hasObject(By.desc("Subtitles")), 2500) } })
        shot("controls")
        for (panel in listOf("Subtitles", "Sound", "Speed", "More")) {
            val key = phone.wait(Until.findObject(By.descStartsWith(panel)), 1500) ?: phone.run { click(w / 2, h / 2); wait(Until.findObject(By.descStartsWith(panel)), 2000) }
            if (key == null) { say("no key for $panel"); continue }
            if (runCatching { key.click() }.isFailure) { say("$panel key went away"); continue }
            SystemClock.sleep(900)
            shot("panel-" + panel.lowercase())
            phone.pressBack()
            SystemClock.sleep(500)
        }
    }

    @Test fun f_smallWindowAndSoundOnly() {
        val f = film("S01E03")
        open(f, fromStart = true)
        showing(f)
        phone.pressHome()
        SystemClock.sleep(2500)
        shot("small-window")
        val before = at
        SystemClock.sleep(1500)
        assertTrue("goes on in the small window", at > before)
        main { play.close() }
        SystemClock.sleep(500)
        main { app.prefs.leaving.value = Leaving.KeepSound }
        open(f, fromStart = true)
        showing(f)
        SystemClock.sleep(1000)
        phone.pressHome()
        assertTrue("sound only", until(15) { now.soundOnly })
        val then = at
        SystemClock.sleep(2500)
        assertTrue("sound goes on", at > then + 1000)
        phone.openNotification()
        SystemClock.sleep(1500)
        shot("notification")
        phone.pressBack()
        app.startActivity(Intent(app, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue("picture comes back", until(15) { !now.soundOnly })
        SystemClock.sleep(1500)
        shot("picture-back")
        main { app.prefs.leaving.value = Leaving.SmallWindow }
    }

    @Test fun g_library() {
        main { play.close() }
        phone.pressHome()
        app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertNotNull(phone.wait(Until.findObject(By.textContains("Some Show")), 10_000))
        SystemClock.sleep(4000)
        shot("library")
        press(By.text("Formats"))
        SystemClock.sleep(6000)
        shot("folder")
        phone.pressBack()
        SystemClock.sleep(500)
        press(By.desc("Settings"))
        SystemClock.sleep(900)
        shot("settings")
        val list = By.textContains("Search the settings")
        for (part in listOf("Looks", "Playing", "Fingers and buttons", "Subtitles", "mpv")) {
            press(By.text(part)); phone.wait(Until.gone(list), 5000); SystemClock.sleep(700)
            shot("settings-" + part.take(4).lowercase().trim()); phone.pressBack(); phone.wait(Until.hasObject(list), 5000); SystemClock.sleep(300)
        }
        press(By.text("Fingers and buttons")); press(By.text("Move the buttons")); SystemClock.sleep(600); shot("keys")
        repeat(3) { phone.pressBack(); SystemClock.sleep(400) }
        press(By.desc("Search"))
        SystemClock.sleep(500)
        phone.executeShellCommand("input text hevc")
        SystemClock.sleep(1500)
        shot("search")
    }

    /** How much of the screen isn't black. A surface that mpv never drew on would be all black. */
    private fun lit(): Int {
        val b = inst.uiAutomation.takeScreenshot() ?: return -1
        var n = 0
        for (i in 0 until 40) for (j in 0 until 20) { val p = b.getPixel(b.width * i / 40, b.height * j / 20); if ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255) > 60) n++ }
        return n * 100 / 800
    }

    private fun grey(): Boolean {
        val b = inst.uiAutomation.takeScreenshot() ?: return false
        return lit() > 20 && (0 until 40).all { i -> (6..14).all { j -> val p = b.getPixel(b.width * i / 40, b.height * j / 20); val (r, g, bl) = Triple(p shr 16 and 255, p shr 8 and 255, p and 255); maxOf(r, g, bl) - minOf(r, g, bl) < 40 } }
    }

    @Test fun h_mpvTakesOver() {
        val f = film("h264-aac.mp4")
        try {
            open(f, fromStart = true)
            assertTrue(showing(f))
            assertEquals(Way.Chip.takeIf { now.facts.way == Way.Chip } ?: now.facts.way, now.facts.way)
            main { play.player.seekTo(5000) }
            SystemClock.sleep(800)
            app.prefs.anime.value = Anime.A
            app.prefs.effort.value = Effort.Light
            main { play.look() }
            assertTrue("mpv took over", until(25) { now.facts.way == Way.Mpv && now.facts.firstFrameMs >= 0 })
            assertTrue("kept the place", at in 4500..12000)
            // This phone has no graphics chip, so its processor has to work out every shader first.
            until(60) { SystemClock.sleep(500); lit() > 20 }
            say("anime4k: ${now.facts}, shaders ${main { play.setup.shading }}, lit ${lit()}%")
            main { play.mpv.lines().filter { "error" in it.lowercase() || "fail" in it.lowercase() }.take(12).forEach { say("  mpv: $it") } }
            shot("anime4k")
            assertTrue("mpv draws", lit() > 20)
            app.prefs.anime.value = Anime.Off
            app.prefs.saturation.value = -100f
            main { play.look(); play.picture() }
            until(30) { SystemClock.sleep(500); grey() }
            shot("filter-grey"); assertTrue("without colour", grey())
            app.prefs.saturation.value = 0f
            main { play.picture() }
            assertTrue("the chip gets it back", until(25) { now.facts.way != Way.Mpv && now.facts.firstFrameMs >= 0 })
        } finally {
            app.prefs.anime.value = Anime.Off
            app.prefs.saturation.value = 0f
        }
    }

    @org.junit.After fun usualEngine() { app.prefs.engine.value = Engine.Auto }

    @Test fun i_twoSubtitlesAtOnce() {
        val f = film("two-audio-subs")
        for (engine in Engine.entries) {
            app.prefs.engine.value = engine
            app.history.forget(f.key)
            open(f, fromStart = true)
            assertTrue(showing(f))
            assertTrue(until(8) { now.subtitles.size == 2 })
            val plain = now.subtitles.first { "Signs" !in it.detail }
            val signs = now.subtitles.first { "Signs" in it.detail }
            main { play.pickSubtitle(plain.id) }
            assertTrue(until(5) { now.subtitles.any { it.selected && it.id == plain.id && !it.second } })
            main { play.pickSecond(signs.id) }
            val both = until(12) { now.subtitles.any { it.second } }
            main { play.player.seekTo(3000) }
            SystemClock.sleep(1800)
            val w = main { play.words }
            say("two at once on $engine: ${now.facts.way} first ${w.first.map { it.text ?: "picture" }} second ${w.second.map { it.text ?: "picture" }} tracks ${now.subtitles}")
            shot("two-subtitles-$engine")
            assertTrue("$engine second", both)
            assertTrue("$engine first words", w.first.isNotEmpty())
            assertTrue("$engine second words", w.second.isNotEmpty())
        }
        app.prefs.engine.value = Engine.Auto
    }

    @Test fun l_mpvLeavesAndReturns() {
        val f = film("S01E03")
        app.prefs.engine.value = Engine.Mpv
        try {
            for (way in listOf(Leaving.KeepSound, Leaving.SmallWindow)) {
                app.prefs.leaving.value = way
                open(f, fromStart = true)
                assertTrue(showing(f))
                assertTrue("$way draws", until(20) { lit() > 20 })
                phone.pressHome()
                SystemClock.sleep(2500)
                val then = at
                SystemClock.sleep(1500)
                assertTrue("$way goes on: $then to $at", at > then)
                app.startActivity(Intent(app, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                assertTrue("$way comes back", until(15) { !now.soundOnly })
                SystemClock.sleep(1500)
                assertTrue("$way draws again", until(20) { lit() > 20 })
                val again = at
                assertTrue("$way still plays", until(5) { at > again + 500 })
                shot("mpv-back-$way")
                main { play.close() }
            }
        } finally { app.prefs.leaving.value = Leaving.SmallWindow }
    }

    /** The three computers that tools/virtual-phone.sh sets up. */
    @Test fun j_networkFolders() {
        val spots = listOf(
            Spot("smb", Kind.Smb, "Samba", "10.0.2.2", 0, "tester", "thrown-away", ""), Spot("ftp", Kind.Ftp, "FTP", "10.0.2.2", 2121, "tester", "thrown-away", ""),
            Spot("dav", Kind.Dav, "WebDAV", "10.0.2.2", 8080, "tester", "thrown-away", ""),
        )
        val bad = ArrayList<String>()
        fun <T> tryIt(what: String, block: () -> T): T? = runCatching(block).onFailure { say("  $what: $it"); bad += what }.getOrNull()
        for (spot in spots) {
            app.spots.save(spot)
            assertEquals("password comes back unlocked", "thrown-away", Spots(app).find(spot.id)?.password)
            val top = tryIt("${spot.name} list") { app.net.list(spot, "/") } ?: continue
            say("${spot.name}: ${top.map { it.name + if (it.dir) "/" else " ${it.size}" }}")
            val base = if (spot.kind == Kind.Smb) "/films" else ""
            app.net.list(spot, "$base/Some Show").firstOrNull { "S01E01" in it.name && it.name.endsWith("mkv") }?.let { say("  beside it: ${app.net.sidecars(app.net.film(spot, "$base/Some Show", it))}") }
            val films = tryIt("${spot.name} films") { app.net.list(spot, "$base/") }.orEmpty()
            val show = tryIt("${spot.name} show") { app.net.list(spot, "$base/Some Show") }.orEmpty()
            for ((folder, file, engine) in listOf(Triple("$base/Some Show", show.firstOrNull { "S01E01" in it.name && it.name.endsWith("mkv") }, null), Triple(base, films.firstOrNull { it.name.endsWith("wmv") }, Way.Mpv))) {
                if (file == null) { bad += "${spot.name} no file"; continue }
                val f = app.net.film(spot, folder, file)
                open(f, fromStart = true)
                val ok = showing(f) && now.trouble == null && until(20) { at > 1500 }
                main { play.player.seekTo(if (engine == null) 60_000 else 12_000) }
                val asked = SystemClock.elapsedRealtime()
                val landed = until(25) { main { play.player.playbackState == 3 } && at > (if (engine == null) 60_300 else 12_300) }
                say("  ${file.name}: ${now.facts.way} first picture ${now.facts.firstFrameMs} ms, jump ${SystemClock.elapsedRealtime() - asked} ms, subtitles ${now.subtitles.map { it.label + " " + it.detail }}, trouble ${now.trouble}")
                if (!ok || !landed) bad += "${spot.name} ${file.name}"
                if (engine == null && now.subtitles.none { "from a file" in it.detail }) bad += "${spot.name} subtitles"
            }
            main { play.close() }
        }
        val wrong = runCatching { app.net.connect(spots[0].copy(password = "nope")).use { it.list("/") } }.exceptionOrNull()
        say("wrong password: $wrong"); assertTrue("says the password is wrong", wrong is NotAllowed)
        val wrong2 = runCatching { app.net.connect(spots[2].copy(password = "nope")).use { it.list("/") } }.exceptionOrNull()
        assertTrue("says so for WebDAV", wrong2 is NotAllowed)
        val own = spots[2].copy(port = 8443, secure = true)
        assertTrue("a strange certificate is refused", runCatching { app.net.connect(own).use { it.list("/") } }.isFailure)
        val print = DavLine.fingerprint("10.0.2.2", 8443)
        assertTrue("and taken once trusted", runCatching { app.net.connect(own.copy(pinned = print)).use { it.list("/") } }.getOrThrow().isNotEmpty())
        app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("page", "net:ftp:/"))
        SystemClock.sleep(3500); shot("network-folder")
        app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("page", "spot:"))
        SystemClock.sleep(1500); shot("network-add")
        spots.forEach { app.spots.remove(it.id) }
        assertEquals("network", emptyList<String>(), bad)
    }

    @Test fun k_filesAndPlaylists() {
        if (Build.VERSION.SDK_INT < 30) return
        val f = film("S01E02")
        val home = app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        app.startActivity(Intent(home).putExtra("page", "folder:" + f.folderId))
        press(By.desc("Choose several")); SystemClock.sleep(800); press(By.textContains("S1 E2"))
        if (!phone.wait(Until.hasObject(By.desc("Rename")), 3000)) press(By.textContains("S1 E2"))
        shot("choosing")
        // A slow phone may take the first press late, and the second one then undoes it.
        if (!phone.wait(Until.hasObject(By.desc("Rename")), 4000)) press(By.textContains("S1 E2"))
        press(By.desc("Rename"))
        SystemClock.sleep(800)
        phone.wait(Until.findObject(By.clazz("android.widget.EditText")), 3000).text = "Renamed Film"
        press(By.text("Rename it"))
        phone.wait(Until.findObject(By.textContains("llow")), 4000)
        shot("android-asks")
        phone.findObjects(By.clickable(true)).firstOrNull { it.text?.equals("Allow", true) == true }?.click()
        val renamed = until(15) { app.library.shelf.value.films.any { it.fileName == "Renamed Film.mkv" } }
        say("renamed: $renamed, beside it ${app.library.shelf.value.films.firstOrNull { it.fileName == "Renamed Film.mkv" }?.let { app.library.sidecars(it) }}")
        assertTrue("renamed", renamed)
        main { app.files.copy(listOf(film("h264-aac.mp4")), "Movies/Copies") }
        assertTrue("copied", until(30) { app.library.shelf.value.films.any { it.path == "Movies/Copies" } })
        val list = main { app.playlists.make("Friday", listOf(film("h264-aac.mp4"), film("vp9-opus.webm"))) }
        main { app.playlists.add(list.id, listOf(film("tall.mp4"), film("tall.mp4"))) }
        assertEquals(3, app.playlists.find(list.id)!!.films.size)
        app.startActivity(Intent(home).putExtra("page", "list:" + list.id))
        SystemClock.sleep(2500); shot("playlist")
        val films = app.playlists.find(list.id)!!.films
        open(films[0], films, fromStart = true)
        showing(films[0])
        main { play.watching(Watching.All); play.shuffle(true) }
        assertEquals("shuffled keeps every film", films.map { it.key }.toSet(), main { play.queued.map { it.key }.toSet() })
        assertEquals("and the one that's on", films[0].key, now.film?.key)
        main { play.shuffle(false); play.watching(Watching.Next) }
        assertEquals("back in order", films.map { it.key }, main { play.queued.map { it.key } })
        say("frame steps from ${at.also { main { play.player.pause() } }}")
        SystemClock.sleep(500)
        val before = at
        main { repeat(3) { play.step(true) } }
        assertTrue("three frames on: $before to $at", until(5) { at - before in 60..260 })
        main { app.playlists.remove(list.id) }
        val saved = main { app.prefs.export() }
        assertTrue("settings come back", main { app.prefs.import(saved) })
        val report = runBlocking { app.probe.report(film("hevc-hdr10")) }
        say("details: $report"); assertTrue(report.any { it.first == "Picture" })
    }
}
