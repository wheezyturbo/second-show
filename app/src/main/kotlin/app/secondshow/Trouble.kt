package app.secondshow

import android.content.Context
import android.os.Build
import java.io.File
import java.text.DateFormat

/** Keeps the last crash and hands out a log when someone asks for one. Nothing ever leaves the phone by itself. */
object Trouble {
    private fun file(context: Context) = File(context.filesDir, "last-crash.txt")

    fun watch(context: Context) {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { file(context).writeText(DateFormat.getDateTimeInstance().format(System.currentTimeMillis()) + ", " + thread.name + "\n" + e.stackTraceToString()) }
            before?.uncaughtException(thread, e)
        }
    }

    fun report(app: App): String = buildString {
        appendLine("Second Show ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
        file(app).takeIf { it.exists() }?.let { appendLine("\nLast crash:"); appendLine(it.readText().take(8000)) }
        val own = runCatching { Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "400", "--pid=${android.os.Process.myPid()}")).inputStream.bufferedReader().readText() }.getOrDefault("")
        appendLine("\nThe app:"); append(own.takeLast(40_000))
        val mpv = app.playback.mpvLines()
        if (mpv.isNotEmpty()) { appendLine("\nmpv:"); mpv.forEach { appendLine(it) } }
    }
}
