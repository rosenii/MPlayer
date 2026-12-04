package com.rosenii.player.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** A recently played item with the position it was left at. */
@Immutable
data class RecentPlay(
    val uri: String,
    val title: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val updatedAt: Long,
)

/**
 * Small persistent playback history used by the home screen and by "resume playback". It keeps a
 * bounded list in SharedPreferences; no database is needed for a few dozen entries.
 */
@Stable
class PlaybackHistory(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var entries by mutableStateOf(load())
        private set

    fun positionFor(uri: String): Long = entries.firstOrNull { it.uri == uri }?.positionMs ?: 0L

    /** Adds or updates an entry; frequent position-only updates are ignored while unchanged. */
    fun record(entry: RecentPlay) {
        val existing = entries.firstOrNull { it.uri == entry.uri }
        if (existing != null &&
            existing.title == entry.title &&
            existing.isVideo == entry.isVideo &&
            abs(existing.positionMs - entry.positionMs) < POSITION_EPSILON_MS &&
            existing.durationMs == entry.durationMs
        ) {
            return
        }
        entries = (listOf(entry) + entries.filterNot { it.uri == entry.uri }).take(MAX_ENTRIES)
        persist()
    }

    fun remove(uri: String) {
        val updated = entries.filterNot { it.uri == uri }
        if (updated.size == entries.size) return
        entries = updated
        persist()
    }

    fun clear() {
        if (entries.isEmpty()) return
        entries = emptyList()
        persist()
    }

    private fun load(): List<RecentPlay> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val uri = json.optString(KEY_URI, "").takeIf { it.isNotEmpty() } ?: continue
                    add(
                        RecentPlay(
                            uri = uri,
                            title = json.optString(KEY_TITLE, uri),
                            isVideo = json.optBoolean(KEY_VIDEO, false),
                            durationMs = json.optLong(KEY_DURATION, 0L),
                            positionMs = json.optLong(KEY_POSITION, 0L),
                            updatedAt = json.optLong(KEY_UPDATED, 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put(KEY_URI, entry.uri)
                    .put(KEY_TITLE, entry.title)
                    .put(KEY_VIDEO, entry.isVideo)
                    .put(KEY_DURATION, entry.durationMs)
                    .put(KEY_POSITION, entry.positionMs)
                    .put(KEY_UPDATED, entry.updatedAt),
            )
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "playback_history"
        const val KEY_ENTRIES = "entries"
        const val KEY_URI = "uri"
        const val KEY_TITLE = "title"
        const val KEY_VIDEO = "video"
        const val KEY_DURATION = "duration"
        const val KEY_POSITION = "position"
        const val KEY_UPDATED = "updated"
        const val MAX_ENTRIES = 30
        const val POSITION_EPSILON_MS = 1_000L
    }
}
