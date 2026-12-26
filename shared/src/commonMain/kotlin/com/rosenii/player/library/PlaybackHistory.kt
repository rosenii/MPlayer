package com.rosenii.player.library

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.KeyValueStore
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
/**
 * The one persistent playback history, used by Home ("recently played", "resume playback") and by the
 * Play history page (listen counts). It keeps a bounded list in SharedPreferences; no database is needed.
 *
 * Earlier versions kept a second store ("listen_stats") for the Play history page, which listed the same
 * items again; it is merged into this one the first time the history is loaded.
 */
@Stable
class PlaybackHistory(
    private val store: KeyValueStore,
    private val legacyStore: KeyValueStore? = null,
    private val storeKey: String = KEY_ENTRIES,
    /** For a streamed (http) entry: an id that stays the same while its signed address changes; null = use the address. */
    private val streamIdentity: (String) -> String? = { null },
    /** Entries parsed ahead of time on a background thread; null reads them now. */
    initialEntries: List<RecentPlay>? = null,
    /**
     * Start empty while the stored history is parsed on another thread ([adoptLoaded] delivers it). Nothing is
     * written back until then, so the stored history cannot be overwritten before it is read.
     */
    deferLoad: Boolean = false,
) {
    private var loaded = initialEntries != null || !deferLoad

    var entries by mutableStateOf(
        initialEntries ?: if (deferLoad) emptyList() else loadAndMigrate(),
    )
        private set

    /** Delivers entries parsed on a background thread, keeping anything recorded since the load began. */
    fun adoptLoaded(stored: List<RecentPlay>) {
        if (loaded) return
        val current = entries
        entries = if (current.isEmpty()) stored else dedupe(current + stored)
        loaded = true
        if (current.isNotEmpty()) persist()
    }

    /**
     * A music-source song is resolved to a different (signed) stream address on every play, so its address cannot
     * tell whether it is the same song: it is identified by its source and id (see [streamIdentity]). Anything else
     * is identified by its address.
     */
    private fun identityOf(uri: String): String =
        if (uri.startsWith("http", ignoreCase = true)) {
            streamIdentity(uri) ?: uri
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
                    siteKey = first.siteKey.ifEmpty { entry.siteKey },
                    itemId = first.itemId.ifEmpty { entry.itemId },
                    extra = first.extra.ifEmpty { entry.extra },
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
                siteKey = entry.siteKey.ifEmpty { existing.siteKey },
                itemId = entry.itemId.ifEmpty { existing.itemId },
                extra = entry.extra.ifEmpty { existing.extra },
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
        now: Long = epochMillis(),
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
    fun addValidListen(
        uri: String,
        title: String,
        artist: String?,
        now: Long = epochMillis(),
        siteKey: String = "",
        itemId: String = "",
        extra: String = "",
    ) {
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
                siteKey = siteKey,
                itemId = itemId,
                extra = extra,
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

    fun removeWhere(predicate: (RecentPlay) -> Boolean) {
        val kept = entries.filterNot(predicate)
        if (kept.size == entries.size) return
        entries = kept
        persist()
    }

    /** Moves an entry to a new address (a renamed file of a name-keyed library). */
    fun retarget(oldUri: String, newUri: String, newTitle: String) {
        if (entryFor(oldUri) == null) return
        entries = entries.map { if (it.uri == oldUri) it.copy(uri = newUri, title = newTitle) else it }
        persist()
    }

    /** Appends entries of an older format (data migration), newest first. */
    fun restore(old: List<RecentPlay>) = commit(dedupe(entries + old))

    private fun loadAndMigrate(): List<RecentPlay> {
        val current = parse(store.getString(storeKey, null))
        val legacyRaw = legacyStore?.getString(LEGACY_KEY_RECORDS, null) ?: return dedupe(current)

        // Fold the old listening history in: same uri => one entry (listen count / artist from the old store,
        // position from this one, newest opened time wins).
        val byUri = LinkedHashMap<String, RecentPlay>()
        current.forEach { byUri.getOrPut(it.uri) { it } }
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
        store.edit().putString(storeKey, toJson(merged).toString()).apply()
        legacyStore?.edit()?.remove(LEGACY_KEY_RECORDS)?.apply()
        return merged
    }

    /** Newest first, one entry per uri, bounded. */
    private fun dedupe(list: List<RecentPlay>): List<RecentPlay> =
        mergeSameSong(list.sortedByDescending { it.updatedAt }.distinctBy { it.uri }).take(MAX_ENTRIES)

    private fun parse(raw: String?): List<RecentPlay> = parseEntries(raw, KEY_UPDATED)

    /** Reads the records of the retired "listen_stats" store (same JSON shape it always had). */
    private fun parseLegacy(raw: String): List<RecentPlay> = parseEntries(raw, LEGACY_KEY_OPENED)

    private fun parseEntries(raw: String?, updatedKey: String): List<RecentPlay> {
        if (raw == null) return emptyList()
        return runCatching {
            parseJsonObjects(raw).mapNotNull { json ->
                val uri = json.str(KEY_URI).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                RecentPlay(
                    uri = uri,
                    title = json.str(KEY_TITLE, uri),
                    isVideo = json.bool(KEY_VIDEO),
                    durationMs = json.long(KEY_DURATION),
                    positionMs = json.long(KEY_POSITION),
                    updatedAt = json.long(updatedKey),
                    artist = json.str(KEY_ARTIST).takeIf { it.isNotEmpty() },
                    listenCount = json.long(KEY_COUNT).toInt(),
                    artwork = json.str(KEY_ARTWORK).takeIf { it.isNotEmpty() },
                    siteKey = json.str(KEY_SITE),
                    itemId = json.str(KEY_ITEM),
                    extra = json.str(KEY_EXTRA),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun toJson(list: List<RecentPlay>): JsonArray = JsonArray(
        list.map { entry ->
            buildJsonObject {
                put(KEY_URI, entry.uri)
                put(KEY_TITLE, entry.title)
                put(KEY_VIDEO, entry.isVideo)
                put(KEY_DURATION, entry.durationMs)
                put(KEY_POSITION, entry.positionMs)
                put(KEY_UPDATED, entry.updatedAt)
                put(KEY_ARTIST, entry.artist ?: "")
                put(KEY_COUNT, entry.listenCount)
                put(KEY_ARTWORK, entry.artwork ?: "")
                put(KEY_SITE, entry.siteKey)
                put(KEY_ITEM, entry.itemId)
                put(KEY_EXTRA, entry.extra)
            }
        },
    )

    private fun persist() {
        // A deferred load has not merged the stored history yet; writing now would drop it.
        if (!loaded) return
        store.edit().putString(storeKey, toJson(entries).toString()).apply()
    }

    companion object {
        /** A listen is valid once more than this share of the song has been heard. */
        const val VALID_FRACTION = 0.6f

        const val PREFS_NAME = "playback_history"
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
        private const val KEY_SITE = "site"
        private const val KEY_ITEM = "item"
        private const val KEY_EXTRA = "extra"

        // The retired ListenStats store.
        const val LEGACY_PREFS_NAME = "listen_stats"
        private const val LEGACY_KEY_RECORDS = "records"
        private const val LEGACY_KEY_OPENED = "opened"

        private const val MAX_ENTRIES = 500
        private const val POSITION_EPSILON_MS = 1_000L
    }
}
