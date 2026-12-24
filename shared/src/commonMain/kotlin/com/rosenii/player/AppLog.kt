package com.rosenii.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Where [AppLog] keeps its records: a capped file plus the platform clock / formatters. */
interface AppLogStorage {
    fun read(): String?
    fun append(line: String, onDone: () -> Unit)
    fun appendSync(line: String)
    fun clear()
    fun loadEnabled(): Boolean
    fun saveEnabled(enabled: Boolean)
    fun now(): Long
    fun formatTime(time: Long): String
    fun exportHeader(count: Int): String
}

/**
 * The log behind Settings → Advanced → Debug, shared by both platforms. Three kinds of records are kept in one capped
 * file in the app's private storage (nothing is uploaded anywhere): crashes, playback failures and everything else
 * worth knowing when something looks wrong. Recording is a user switch ([enabled]).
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
    private const val MAX_DETAIL_CHARS = 12_000
    private const val MAX_TITLE_CHARS = 200

    private var storage: AppLogStorage? = null

    /** Bumped after every change of the log, so a screen showing it knows to reload. */
    var revision by mutableIntStateOf(0)
        private set

    private var recordingState by mutableStateOf(true)

    /** Whether new records are being written. On by default: a crash cannot be logged after the fact. */
    val enabled: Boolean get() = recordingState

    fun install(storage: AppLogStorage, loadNow: Boolean = true) {
        this.storage = storage
        if (loadNow) recordingState = storage.loadEnabled()
    }

    /** Applies the persisted recording switch; call after the first frame (or once prefs are loaded). */
    fun loadEnabled() {
        recordingState = storage?.loadEnabled() ?: true
    }

    fun setEnabled(on: Boolean) {
        recordingState = on
        storage?.saveEnabled(on)
    }

    /** The app is closing because of [error] on [threadName]. Written before returning: the process dies next. */
    fun crash(threadName: String, error: Throwable) {
        crashText(threadName, summary(error), trace(error))
    }

    /** Text form of [crash] for platforms whose crash handler gives no Kotlin Throwable (iOS). */
    fun crashText(threadName: String, message: String, detail: String) {
        if (!recordingState) return
        val entry = Entry(now(), Category.Crash, "FATAL on $threadName: $message", detail)
        storage?.appendSync(encode(entry))
        revision++
    }

    /** A playback request that failed before the player had a stream ([error] is what went wrong). */
    fun playbackError(title: String, error: Throwable, detail: String = "") {
        if (!recordingState) return
        queue(Category.Playback, "$title: ${summary(error)}", (if (detail.isNotEmpty()) detail + "\n\n" else "") + trace(error))
    }

    /** A playback problem that did not come from the player itself (a stream that could not be resolved, ...). */
    fun playback(title: String, detail: String = "") {
        if (recordingState) queue(Category.Playback, title, detail)
    }

    /** Anything else worth keeping when something looks wrong. */
    fun other(title: String, error: Throwable? = null) {
        if (recordingState) queue(Category.Other, title, error?.let { trace(it) }.orEmpty())
    }

    fun other(title: String, detail: String) {
        if (recordingState) queue(Category.Other, title, detail)
    }

    private fun queue(category: Category, title: String, detail: String) {
        val entry = Entry(now(), category, title, detail)
        val target = storage
        if (target == null) {
            revision++
            return
        }
        target.append(encode(entry)) { revision++ }
    }

    private fun encode(entry: Entry): String = buildJsonObject {
        put("t", entry.time)
        put("c", entry.category.key)
        put("m", redactAll(entry.title).take(MAX_TITLE_CHARS))
        put("d", redactAll(entry.detail).take(MAX_DETAIL_CHARS))
    }.toString()

    /** All records, newest first. Reads the file: call it off the main thread. */
    fun entries(): List<Entry> {
        val raw = storage?.read() ?: return emptyList()
        val result = ArrayList<Entry>()
        for (line in raw.lineSequence()) {
            if (line.isBlank()) continue
            val json = runCatching { Json.parseToJsonElement(line) as? JsonObject }.getOrNull() ?: continue
            fun text(key: String): String = (json[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val time = (json["t"] as? JsonPrimitive)?.longOrNull ?: 0L
            result += Entry(time, Category.of(text("c")), text("m"), text("d"))
        }
        result.reverse()
        return result
    }

    fun clear() {
        storage?.clear()
        revision++
    }

    fun formatTime(time: Long): String = storage?.formatTime(time) ?: time.toString()

    fun format(entry: Entry): String = buildString {
        append('[').append(formatTime(entry.time)).append("] [")
            .append(entry.category.key.uppercase()).append("] ")
        append(entry.title)
        if (entry.detail.isNotBlank()) append('\n').append(entry.detail.trimEnd())
    }

    /** Text to paste into a bug report: a header with the app and device, then [entries] as shown (newest first). */
    fun export(entries: List<Entry>): String = buildString {
        appendLine(storage?.exportHeader(entries.size) ?: "MPlayer")
        appendLine()
        entries.forEach {
            appendLine(format(it))
            appendLine()
        }
    }

    private fun now(): Long = storage?.now() ?: 0L

    private fun summary(error: Throwable): String =
        "${error::class.simpleName ?: "Error"}: ${error.message ?: ""}".trim()

    private fun trace(error: Throwable): String = error.stackTraceToString()

    /**
     * A media address without what must not end up in a bug report: the user info (`user:password@`) and the query
     * (tokens, signatures). Everything else is kept, it is what tells the failing source apart.
     */
    fun redact(url: String): String {
        val match = URL_PARTS.matchEntire(url) ?: return url.take(300)
        val scheme = match.groupValues[1]
        val authority = match.groupValues[2].substringAfterLast('@')
        val path = match.groupValues[3]
        val query = match.groupValues[4]
        if (authority.isBlank()) return url.take(300)
        return "$scheme$authority$path" + if (query.isNotEmpty()) "?…" else ""
    }

    /** Free text that may contain addresses: every `scheme://…` token goes through [redact]. */
    private fun redactAll(text: String): String =
        URL_PATTERN.replace(text) { redact(it.value) }

    private val URL_PARTS = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*://)([^/?#]*)([^?#]*)(\?.*)?$""")
    private val URL_PATTERN = Regex("""[a-zA-Z][a-zA-Z0-9+.-]*://[^\s"'<>]+""")
}
