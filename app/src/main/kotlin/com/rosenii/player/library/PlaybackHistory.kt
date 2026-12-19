package com.rosenii.player.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.network.SearchSongs
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * One played item: the position it was left at (for "continue playing") and, for music, how often it was
 * validly listened to. It is the single record behind both Home's "Recently played" and the "Play history"
 * page, so an item is never listed twice.
 */
@Immutable
data class RecentPlay(
    val uri: String,
    val title: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    /** Last time the item was opened / played. */
    val updatedAt: Long,
    val artist: String? = null,
    /** Valid listens: a play counts once it has been heard for more than [PlaybackHistory.VALID_FRACTION] of the song. Videos stay 0. */
    val listenCount: Int = 0,
    /** Cover address of a streamed song (a small cached file), remembered so the history can show it; null for none. */
    val artwork: String? = null,
)

/** One row of the Play history page: a [RecentPlay] seen as "how often, and when last". */
@Immutable
data class ListenRecord(
    val uri: String,
    val title: String,
    val artist: String?,
    val count: Int,
    val lastOpenedAt: Long,
    /** Videos are listed too but never counted: [count] stays 0. */
    val isVideo: Boolean = false,
    val artwork: String? = null,
)

fun RecentPlay.toListenRecord() = ListenRecord(
    uri = uri,
    title = title,
    artist = artist,
    count = listenCount,
    lastOpenedAt = updatedAt,
    isVideo = isVideo,
    artwork = artwork,
)

/**
 * The one persistent playback history, used by Home ("recently played", "resume playback") and by the
 * Play history page (listen counts). It keeps a bounded list in SharedPreferences; no database is needed.
 *
 * Earlier versions kept a second store ("listen_stats") for the Play history page, which listed the same
 * items again; it is merged into this one the first time the history is loaded.
 */
@Stable
class PlaybackHistory(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val legacyPrefs = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)

    var entries by mutableStateOf(loadAndMigrate())
        private set

    /**
     * A music-source song is resolved to a different (signed) stream address on every play, so its address cannot
     * tell whether it is the same song: it is identified by its source and id (see [SearchSongs]). Anything else
     * is identified by its address.
     */
    private fun identityOf(uri: String): String =
        if (uri.startsWith("http", ignoreCase = true)) {
            SearchSongs.find(uri)?.let { "${it.siteKey}\u0000${it.itemId}" } ?: uri
        } else {
            uri
        }

    private fun entryFor(uri: String): RecentPlay? {
        val id = identityOf(uri)
        return entries.firstOrNull { identityOf(it.uri) == id }
    }

    private fun entriesWithout(uri: String): List<RecentPlay> {
        val id = identityOf(uri)
        return entries.filterNot { identityOf(it.uri) == id }
    }

    /** Folds entries of one song (same identity, e.g. plays recorded under different stream addresses) into one. */
    private fun mergeSameSong(list: List<RecentPlay>): List<RecentPlay> {
        val byId = LinkedHashMap<String, RecentPlay>()
        list.forEach { entry ->
            val id = identityOf(entry.uri)
            val first = byId[id]
            byId[id] = if (first == null) {
                entry
            } else {
                first.copy(
                    artist = first.artist ?: entry.artist,
                    listenCount = first.listenCount + entry.listenCount,
                    artwork = first.artwork ?: entry.artwork,
                )
            }
        }
        return byId.values.toList()
    }

    /** Stores [list] (newest first) with same-song entries merged, bounded. */
    private fun commit(list: List<RecentPlay>) {
        entries = mergeSameSong(list).take(MAX_ENTRIES)
        persist()
    }

    fun positionFor(uri: String): Long = entryFor(uri)?.positionMs ?: 0L

    /** Adds or updates an entry; frequent position-only updates are ignored while unchanged. */
    fun record(entry: RecentPlay) {
        val existing = entryFor(entry.uri)
        if (existing != null &&
            existing.uri == entry.uri &&
            existing.title == entry.title &&
            existing.isVideo == entry.isVideo &&
            abs(existing.positionMs - entry.positionMs) < POSITION_EPSILON_MS &&
            existing.durationMs == entry.durationMs
        ) {
            return
        }
        val merged = if (existing == null) {
            entry
        } else {
            entry.copy(
                artist = entry.artist ?: existing.artist,
                listenCount = existing.listenCount,
                artwork = entry.artwork ?: existing.artwork,
            )
        }
        commit(listOf(merged) + entriesWithout(entry.uri))
    }

    /** Remembers the cover of an item already in the history; the order and the other fields stay as they are. */
    fun setArtwork(uri: String, artwork: String) {
        val existing = entryFor(uri) ?: return
        if (existing.artwork == artwork) return
        val id = identityOf(uri)
        entries = entries.map { if (identityOf(it.uri) == id) it.copy(artwork = artwork) else it }
        persist()
    }

    /** A song or video started playing: adds it (count 0 if new) and refreshes its opened time and artist. */
    fun markOpened(
        uri: String,
        title: String,
        artist: String?,
        isVideo: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ) {
        val existing = entryFor(uri)
        val updated = existing?.copy(
            uri = uri,
            title = title.ifBlank { existing.title },
            artist = artist ?: existing.artist,
            isVideo = isVideo,
            updatedAt = now,
        ) ?: RecentPlay(
            uri = uri,
            title = title,
            isVideo = isVideo,
            durationMs = 0L,
            positionMs = 0L,
            updatedAt = now,
            artist = artist,
        )
        commit(listOf(updated) + entriesWithout(uri))
    }

    /** One valid listen was completed (heard past [VALID_FRACTION] of the song). */
    fun addValidListen(uri: String, title: String, artist: String?, now: Long = System.currentTimeMillis()) {
        val existing = entryFor(uri)
        val updated = existing?.copy(uri = uri, listenCount = existing.listenCount + 1)
            ?: RecentPlay(
                uri = uri,
                title = title,
                isVideo = false,
                durationMs = 0L,
                positionMs = 0L,
                updatedAt = now,
                artist = artist,
                listenCount = 1,
            )
        commit(listOf(updated) + entriesWithout(uri))
    }

    fun remove(uri: String) {
        val updated = entriesWithout(uri)
        if (updated.size == entries.size) return
        entries = updated
        persist()
    }

    fun clear() {
        if (entries.isEmpty()) return
        entries = emptyList()
        persist()
    }

    /** Clears one side of the history: the videos when [video], else the music. */
    fun clear(video: Boolean) {
        val kept = entries.filter { it.isVideo != video }
        if (kept.size == entries.size) return
        entries = kept
        persist()
    }

    private fun loadAndMigrate(): List<RecentPlay> {
        val current = parse(prefs.getString(KEY_ENTRIES, null))
        val legacyRaw = legacyPrefs.getString(LEGACY_KEY_RECORDS, null) ?: return dedupe(current)

        // Fold the old listening history in: same uri => one entry (listen count / artist from the old store,
        // position from this one, newest opened time wins).
        val byUri = LinkedHashMap<String, RecentPlay>()
        current.forEach { byUri.putIfAbsent(it.uri, it) }
        parseLegacy(legacyRaw).forEach { old ->
            val existing = byUri[old.uri]
            byUri[old.uri] = if (existing == null) {
                old
            } else {
                existing.copy(
                    artist = existing.artist ?: old.artist,
                    listenCount = maxOf(existing.listenCount, old.listenCount),
                    updatedAt = maxOf(existing.updatedAt, old.updatedAt),
                )
            }
        }
        val merged = dedupe(byUri.values.toList())
        prefs.edit().putString(KEY_ENTRIES, toJson(merged).toString()).apply()
        legacyPrefs.edit().remove(LEGACY_KEY_RECORDS).apply()
        return merged
    }

    /** Newest first, one entry per uri, bounded. */
    private fun dedupe(list: List<RecentPlay>): List<RecentPlay> =
        mergeSameSong(list.sortedByDescending { it.updatedAt }.distinctBy { it.uri }).take(MAX_ENTRIES)

    private fun parse(raw: String?): List<RecentPlay> {
        if (raw == null) return emptyList()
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
                            artist = json.optString(KEY_ARTIST, "").takeIf { it.isNotEmpty() },
                            listenCount = json.optInt(KEY_COUNT, 0),
                            artwork = json.optString(KEY_ARTWORK, "").takeIf { it.isNotEmpty() },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /** Reads the records of the retired "listen_stats" store (same JSON shape it always had). */
    private fun parseLegacy(raw: String): List<RecentPlay> = runCatching {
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
                        durationMs = 0L,
                        positionMs = 0L,
                        updatedAt = json.optLong(LEGACY_KEY_OPENED, 0L),
                        artist = json.optString(KEY_ARTIST, "").takeIf { it.isNotEmpty() },
                        listenCount = json.optInt(KEY_COUNT, 0),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun toJson(list: List<RecentPlay>): JSONArray {
        val array = JSONArray()
        list.forEach { entry ->
            array.put(
                JSONObject()
                    .put(KEY_URI, entry.uri)
                    .put(KEY_TITLE, entry.title)
                    .put(KEY_VIDEO, entry.isVideo)
                    .put(KEY_DURATION, entry.durationMs)
                    .put(KEY_POSITION, entry.positionMs)
                    .put(KEY_UPDATED, entry.updatedAt)
                    .put(KEY_ARTIST, entry.artist ?: "")
                    .put(KEY_COUNT, entry.listenCount)
                    .put(KEY_ARTWORK, entry.artwork ?: ""),
            )
        }
        return array
    }

    private fun persist() {
        prefs.edit().putString(KEY_ENTRIES, toJson(entries).toString()).apply()
    }

    companion object {
        /** A listen is valid once more than this share of the song has been heard. */
        const val VALID_FRACTION = 0.6f

        private const val PREFS_NAME = "playback_history"
        private const val KEY_ENTRIES = "entries"
        private const val KEY_URI = "uri"
        private const val KEY_TITLE = "title"
        private const val KEY_VIDEO = "video"
        private const val KEY_DURATION = "duration"
        private const val KEY_POSITION = "position"
        private const val KEY_UPDATED = "updated"
        private const val KEY_ARTIST = "artist"
        private const val KEY_COUNT = "count"
        private const val KEY_ARTWORK = "artwork"

        // The retired ListenStats store.
        private const val LEGACY_PREFS_NAME = "listen_stats"
        private const val LEGACY_KEY_RECORDS = "records"
        private const val LEGACY_KEY_OPENED = "opened"

        private const val MAX_ENTRIES = 500
        private const val POSITION_EPSILON_MS = 1_000L
    }
}
