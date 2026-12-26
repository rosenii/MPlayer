package com.rosenii.player

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Android's log file, its capped writes and the platform strings of the export header. */
class AndroidLogStorage(context: Context) : AppLogStorage {
    private val app = context.applicationContext
    private val file by lazy { File(File(app.filesDir, "logs").apply { mkdirs() }, FILE_NAME) }
    private val prefs by lazy { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val lock = Any()
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "app-log-writer").apply { isDaemon = true }
    }

    override fun read(): String? = synchronized(lock) {
        if (file.exists()) runCatching { file.readText() }.getOrNull() else null
    }

    override fun append(line: String, onDone: () -> Unit) {
        writer.execute {
            runCatching {
                synchronized(lock) {
                    if (file.length() > MAX_FILE_BYTES) trim()
                    file.appendText(line + "\n")
                }
                onDone()
            }
        }
    }

    override fun appendSync(line: String) {
        runCatching {
            synchronized(lock) {
                if (file.length() > MAX_FILE_BYTES) trim()
                file.appendText(line + "\n")
            }
        }
    }

    override fun clear() {
        runCatching { synchronized(lock) { file.delete() } }
    }

    override fun loadEnabled(): Boolean = prefs.getBoolean(AppLog.PREF_ENABLED, true)

    override fun saveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(AppLog.PREF_ENABLED, enabled).apply()
    }

    override fun now(): Long = System.currentTimeMillis()

    override fun formatTime(time: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(time))

    override fun exportHeader(count: Int): String = buildString {
        appendLine("MPlayer ${BuildConfig.VERSION_NAME}")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Exported ${formatTime(now())}, $count records")
    }

    /** Drops the oldest half of the file (whole lines only). */
    private fun trim() {
        val lines = file.readLines()
        file.writeText(lines.drop(lines.size / 2).joinToString("\n", postfix = "\n"))
    }

    private companion object {
        const val PREFS = "settings"
        const val FILE_NAME = "app-log.jsonl"
        const val MAX_FILE_BYTES = 512 * 1024L
    }
}
