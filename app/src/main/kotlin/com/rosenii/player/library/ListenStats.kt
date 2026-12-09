package com.rosenii.player.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** One song of the listening history: how often it was validly listened to and when it was last opened. */
@Immutable
data class ListenRecord(
    val uri: String,
    val title: String,
    val artist: String?,
    /** Valid listens: a play counts once it has been heard for more than [ListenStats.VALID_FRACTION] of the song. */
    val count: Int,
    /** Last time the song was opened (started playing). */
    val lastOpenedAt: Long,
    /** Videos are listed too but never counted: [count] stays 0. */
    val isVideo: Boolean = false,
)

/**
 * Persistent listening history of music, kept in SharedPreferences like [PlaybackHistory] (unbounded in
 * principle, but one small JSON object per song). Separate from [PlaybackHistory], which only keeps the
 * latest few positions for "continue playing".
 */
@Stable
class ListenStats(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var records by mutableStateOf(load())
        private set

    /** A song started playing: adds it to the history (count 0 if new) and refreshes its opened time. */
    fun markOpened(
        uri: String,
        title: String,
        artist: String?,
        isVideo: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ) {
        val existing = records.firstOrNull { it.uri == uri }
        val updated = existing?.copy(
            title = title.ifBlank { existing.title },
            artist = artist ?: existing.artist,
            lastOpenedAt = now,
        ) ?: ListenRecord(uri, title, artist, count = 0, lastOpenedAt = now, isVideo = isVideo)
        records = listOf(updated) + records.filterNot { it.uri == uri }
        persist()
    }

    /** One valid listen was completed (heard past [VALID_FRACTION] of the song). */
    fun addValidListen(uri: String, title: String, artist: String?, now: Long = System.currentTimeMillis()) {
        val existing = records.firstOrNull { it.uri == uri }
        val updated = (existing ?: ListenRecord(uri, title, artist, count = 0, lastOpenedAt = now))
            .copy(count = (existing?.count ?: 0) + 1)
        records = listOf(updated) + records.filterNot { it.uri == uri }
        persist()
    }

    fun remove(uri: String) {
        val updated = records.filterNot { it.uri == uri }
        if (updated.size == records.size) return
        records = updated
        persist()
    }

    fun clear() {
        if (records.isEmpty()) return
        records = emptyList()
        persist()
    }

    private fun load(): List<ListenRecord> {
        val raw = prefs.getString(KEY_RECORDS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val uri = json.optString(KEY_URI, "").takeIf { it.isNotEmpty() } ?: continue
                    add(
                        ListenRecord(
                            uri = uri,
                            title = json.optString(KEY_TITLE, uri),
                            artist = json.optString(KEY_ARTIST, "").takeIf { it.isNotEmpty() },
                            count = json.optInt(KEY_COUNT, 0),
                            lastOpenedAt = json.optLong(KEY_OPENED, 0L),
                            isVideo = json.optBoolean(KEY_VIDEO, false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        val array = JSONArray()
        records.forEach { r ->
            array.put(
                JSONObject()
                    .put(KEY_URI, r.uri)
                    .put(KEY_TITLE, r.title)
                    .put(KEY_ARTIST, r.artist ?: "")
                    .put(KEY_COUNT, r.count)
                    .put(KEY_OPENED, r.lastOpenedAt)
                    .put(KEY_VIDEO, r.isVideo),
            )
        }
        prefs.edit().putString(KEY_RECORDS, array.toString()).apply()
    }

    companion object {
        /** A listen is valid once more than this share of the song has been heard. */
        const val VALID_FRACTION = 0.6f

        private const val PREFS_NAME = "listen_stats"
        private const val KEY_RECORDS = "records"
        private const val KEY_URI = "uri"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_COUNT = "count"
        private const val KEY_OPENED = "opened"
        private const val KEY_VIDEO = "video"
    }
}
