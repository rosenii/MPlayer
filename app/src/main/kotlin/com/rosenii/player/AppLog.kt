package com.rosenii.player

import android.content.Context
import android.os.Build
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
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

/** The player reported [error] while playing [item]; Android's Media3 details are added to the shared log. */
@UnstableApi
fun logPlaybackFailure(item: MediaItem?, positionMs: Long, error: PlaybackException) {
    if (!AppLog.enabled) return
    val detail = buildString {
        val name = item?.mediaMetadata?.title?.toString()
        if (!name.isNullOrBlank()) appendLine("title: $name")
        item?.localConfiguration?.uri?.let { appendLine("uri: ${AppLog.redact(it.toString())}") }
        item?.localConfiguration?.mimeType?.let { appendLine("mime: $it") }
        appendLine("position: ${positionMs}ms")
        appendLine("error: ${error.errorCodeName} (${error.errorCode})")
        // A refused request: what the server answered (a "referer not allowed" page, a CDN block, ...) says why.
        generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
            ?.let { http ->
                appendLine("http: ${http.responseCode} ${http.responseMessage.orEmpty()}")
                http.headerFields.forEach { (k, v) -> if (k != null) appendLine("  $k: ${v.joinToString(", ").take(200)}") }
                val body = runCatching { String(http.responseBody, Charsets.UTF_8).trim().take(300) }.getOrDefault("")
                if (body.isNotEmpty()) appendLine("body: ${AppLog.redact(body)}")
            }
        appendLine()
        append(StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString())
    }
    AppLog.playback("${error.errorCodeName}: ${error.message ?: error.javaClass.simpleName}", detail)
}
