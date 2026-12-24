package com.rosenii.player

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the stack trace of a crash (and of the spider-jar failures that were swallowed) in a file, so that the
 * cause is known the next time the app starts: [MainActivity] offers the last crash for copying.
 */
object CrashLog {
    private const val FATAL_FILE = "last-crash.txt"
    private const val EVENTS_FILE = "spider-events.txt"
    private const val MAX_EVENTS_BYTES = 40_000

    @Volatile
    private var dir: File? = null

    fun install(context: Context) {
        dir = context.applicationContext.filesDir
        // The "logging enabled" preference is read after the first frame: this runs before the first screen and
        // must not wait for SharedPreferences to load.
        AppLog.install(AndroidLogStorage(context), loadNow = false)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { File(dir, FATAL_FILE).writeText(format("FATAL on ${thread.name}", error) + recentEvents()) }
            runCatching { AppLog.crash(thread.name, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** A failure that did not end the app (a jar's callback, a swallowed jar crash). */
    fun event(what: String, error: Throwable) {
        AppLog.other(what, error)
        val folder = dir ?: return
        runCatching {
            val file = File(folder, EVENTS_FILE)
            if (file.length() > MAX_EVENTS_BYTES) file.delete()
            file.appendText(format(what, error))
        }
    }

    /** The last crash's text, removed from disk; null when the last run ended normally. */
    fun takeLastCrash(context: Context): String? {
        val file = File(context.filesDir, FATAL_FILE)
        if (!file.exists()) return null
        return runCatching { file.readText().also { file.delete() } }.getOrNull()
    }

    private fun recentEvents(): String {
        val file = File(dir, EVENTS_FILE)
        if (!file.exists()) return ""
        return runCatching { "\n--- earlier swallowed spider failures ---\n" + file.readText().takeLast(8_000) }.getOrDefault("")
    }

    private fun format(what: String, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return "[$time] $what\n${trace.take(6_000)}\n"
    }
}
