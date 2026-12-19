package com.rosenii.player

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import org.json.JSONObject

/**
 * The log behind Settings → Advanced → Debug. Three kinds of records are kept in one capped file in the app's private
 * storage (nothing is uploaded anywhere): crashes that closed the app, playback failures reported by the player, and
 * everything else worth knowing when something looks wrong (swallowed jar failures, local proxy errors, ...).
 *
 * Recording is a user switch ([enabled]); with it off nothing new is written, the existing records stay readable until
 * they are cleared. [CrashLog]'s "last crash" dialog is independent of this switch.
 *
 * Writes from the process's threads are serialized by [lock]. Crashes are written synchronously (the process is about
 * to die); every other record goes through a single background thread so that logging never blocks the UI.
 */
object AppLog {
    enum class Category(val key: String) {
        Crash("crash"),
        Playback("playback"),
        Other("other"),
        ;

        companion object {
            fun of(key: String?): Category = entries.firstOrNull { it.key == key } ?: Other
        }
    }

    data class Entry(val time: Long, val category: Category, val title: String, val detail: String)

    const val PREF_ENABLED = "debug_log_enabled"
    private const val PREFS = "settings"
    private const val FILE_NAME = "app-log.jsonl"
    private const val MAX_FILE_BYTES = 512 * 1024L
    private const val MAX_DETAIL_CHARS = 12_000
    private const val MAX_TITLE_CHARS = 200

    private val lock = Any()
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "app-log-writer").apply { isDaemon = true }
    }

    @Volatile
    private var file: File? = null

    @Volatile
    private var recording = true

    /** Bumped after every change of the file, so a screen showing the log knows to reload it. */
    var revision by mutableIntStateOf(0)
        private set

    // Compose-observable mirror of [recording], so the settings entry's summary follows the switch.
    private var recordingState by mutableStateOf(true)

    /** Whether new records are being written. On by default: a crash cannot be logged after the fact. */
    val enabled: Boolean get() = recordingState

    fun install(context: Context) {
        val app = context.applicationContext
        file = File(File(app.filesDir, "logs").apply { mkdirs() }, FILE_NAME)
        recording = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PREF_ENABLED, true)
        recordingState = recording
    }

    fun setEnabled(context: Context, on: Boolean) {
        recording = on
        recordingState = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, on).apply()
    }

    // ---- Writing ------------------------------------------------------------------------------------------------

    /** The app is closing because of [error] on [threadName]. Written before returning: the process dies next. */
    fun crash(threadName: String, error: Throwable) {
        if (!recording) return
        append(Entry(System.currentTimeMillis(), Category.Crash, "FATAL on $threadName: ${summary(error)}", trace(error)))
    }

    /** The player reported [error] while playing [item]. */
    @androidx.annotation.OptIn(UnstableApi::class)
    fun playbackFailure(item: MediaItem?, positionMs: Long, error: PlaybackException) {
        if (!recording) return
        val detail = buildString {
            val name = item?.mediaMetadata?.title?.toString()
            if (!name.isNullOrBlank()) appendLine("title: $name")
            item?.localConfiguration?.uri?.let { appendLine("uri: ${redact(it.toString())}") }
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
                    if (body.isNotEmpty()) appendLine("body: ${redactAll(body)}")
                }
            appendLine()
            append(trace(error))
        }
        queue(Category.Playback, "${error.errorCodeName}: ${error.message ?: error.javaClass.simpleName}", detail)
    }

    /** A playback request that failed before the player had a stream ([error] is what went wrong). */
    fun playbackError(title: String, error: Throwable, detail: String = "") {
        if (!recording) return
        queue(Category.Playback, "$title: ${summary(error)}", (if (detail.isNotEmpty()) detail + "\n\n" else "") + trace(error))
    }

    /** A playback problem that did not come from the player itself (a stream that could not be resolved, ...). */
    fun playback(title: String, detail: String = "") {
        if (recording) queue(Category.Playback, title, detail)
    }

    /** Anything else worth keeping when something looks wrong. */
    fun other(title: String, error: Throwable? = null) {
        if (recording) queue(Category.Other, title, error?.let { trace(it) }.orEmpty())
    }

    fun other(title: String, detail: String) {
        if (recording) queue(Category.Other, title, detail)
    }

    private fun queue(category: Category, title: String, detail: String) {
        val entry = Entry(System.currentTimeMillis(), category, title, detail)
        writer.execute { append(entry) }
    }

    private fun append(entry: Entry) {
        val target = file ?: return
        val line = JSONObject()
            .put("t", entry.time)
            .put("c", entry.category.key)
            .put("m", redactAll(entry.title).take(MAX_TITLE_CHARS))
            .put("d", redactAll(entry.detail).take(MAX_DETAIL_CHARS))
            .toString()
        runCatching {
            synchronized(lock) {
                if (target.length() > MAX_FILE_BYTES) trim(target)
                target.appendText(line + "\n")
            }
            revision++
        }
    }

    /** Drops the oldest half of the file (whole lines only). */
    private fun trim(target: File) {
        val lines = target.readLines()
        target.writeText(lines.drop(lines.size / 2).joinToString("\n", postfix = "\n"))
    }

    // ---- Reading ------------------------------------------------------------------------------------------------

    /** All records, newest first. Reads the file: call it off the main thread. */
    fun entries(): List<Entry> {
        val source = file ?: return emptyList()
        val lines = synchronized(lock) { if (source.exists()) runCatching { source.readLines() }.getOrDefault(emptyList()) else emptyList() }
        val result = ArrayList<Entry>(lines.size)
        for (line in lines) {
            val json = runCatching { JSONObject(line) }.getOrNull() ?: continue
            result.add(
                Entry(
                    time = json.optLong("t"),
                    category = Category.of(json.optString("c")),
                    title = json.optString("m"),
                    detail = json.optString("d"),
                ),
            )
        }
        result.reverse()
        return result
    }

    fun clear() {
        val target = file ?: return
        runCatching { synchronized(lock) { target.delete() } }
        revision++
    }

    // ---- Formatting ---------------------------------------------------------------------------------------------

    fun formatTime(time: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(time))

    fun format(entry: Entry): String = buildString {
        append('[').append(formatTime(entry.time)).append("] [").append(entry.category.key.uppercase(Locale.US)).append("] ")
        append(entry.title)
        if (entry.detail.isNotBlank()) append('\n').append(entry.detail.trimEnd())
    }

    /** Text to paste into a bug report: a header with the app and device, then [entries] as shown (newest first). */
    fun export(entries: List<Entry>): String = buildString {
        appendLine("MPlayer ${BuildConfig.VERSION_NAME}")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Exported ${formatTime(System.currentTimeMillis())}, ${entries.size} records")
        appendLine()
        entries.forEach {
            appendLine(format(it))
            appendLine()
        }
    }

    // ---- Helpers ------------------------------------------------------------------------------------------------

    private fun summary(error: Throwable): String = "${error.javaClass.name}: ${error.message ?: ""}".trim()

    private fun trace(error: Throwable): String =
        StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()

    /**
     * A media address without what must not end up in a bug report: the user info (`user:password@`) and the query
     * (tokens, signatures). Everything else is kept, it is what tells the failing source apart.
     */
    fun redact(url: String): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url.take(300)
        if (uri.scheme == null || uri.host == null) return url.take(300)
        val hostPart = buildString {
            append(uri.host)
            if (uri.port != -1) append(':').append(uri.port)
        }
        val tail = if (uri.query != null) "?…" else ""
        return "${uri.scheme}://$hostPart${uri.encodedPath.orEmpty()}$tail"
    }

    /** Free text that may contain addresses: every `scheme://…` token goes through [redact]. Applied to every record. */
    private fun redactAll(text: String): String =
        URL_PATTERN.replace(text) { redact(it.value) }

    private val URL_PATTERN = Regex("""[a-zA-Z][a-zA-Z0-9+.-]*://[^\s"'<>]+""")
}
