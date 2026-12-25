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

/**
 * Persistent favorites shown on Home. Kept in SharedPreferences like [PlaybackHistory]: a user-curated
 * list is small, so no database is needed. Newest favorites come first.
 */
@Stable
class FavoritesStore(
    private val store: KeyValueStore,
    private val storeKey: String = KEY_ITEMS,
    preloaded: List<FavoriteItem>? = null,
    /**
     * Start empty while the stored list is parsed on another thread ([adoptLoaded] delivers it). Until then
     * nothing is written back, so the stored favorites cannot be overwritten before they are read.
     */
    deferLoad: Boolean = false,
) {
    private var loaded = preloaded != null || !deferLoad

    var items by mutableStateOf(
        preloaded ?: if (deferLoad) emptyList() else parseStored(store.getString(storeKey, null)),
    )
        private set

    /** Delivers a list parsed on a background thread, keeping anything added in the meantime. */
    fun adoptLoaded(stored: List<FavoriteItem>) {
        if (loaded) return
        val known = stored.mapTo(HashSet()) { it.key }
        val madeMeanwhile = items.filter { it.key !in known }
        items = madeMeanwhile + stored
        loaded = true
        if (madeMeanwhile.isNotEmpty()) persist()
    }

    fun isFavorite(key: String): Boolean = items.any { it.key == key }

    fun add(item: FavoriteItem) {
        if (isFavorite(item.key)) return
        items = listOf(item.copy(addedAt = epochMillis())) + items
        persist()
    }

    fun remove(key: String) {
        val updated = items.filterNot { it.key == key }
        if (updated.size == items.size) return
        items = updated
        persist()
    }

    fun setFavorite(item: FavoriteItem, favorite: Boolean) {
        if (favorite) add(item) else remove(item.key)
    }

    /** Keeps a favorite pointing at a renamed local file. */
    fun rename(oldKey: String, newName: String) {
        val updated = items.map { if (it.key == oldKey) it.copy(name = newName) else it }
        if (updated == items) return
        items = updated
        persist()
    }

    /** Points a favorite at a new target, for libraries that identify a file by its name (iOS). */
    fun retarget(oldKey: String, newTarget: String, newName: String) {
        val updated = items.map { if (it.key == oldKey) it.copy(target = newTarget, name = newName) else it }
        if (updated == items) return
        items = updated
        persist()
    }

    fun removeWhere(predicate: (FavoriteItem) -> Boolean) {
        val updated = items.filterNot(predicate)
        if (updated.size == items.size) return
        items = updated
        persist()
    }

    /** Drops the favorites of a network source that was deleted. */
    fun removeSource(sourceId: Long) {
        val updated = items.filterNot {
            (it.kind == FavoriteKind.RemoteFolder || it.kind == FavoriteKind.RemoteFile || it.kind == FavoriteKind.EmbyTitle) &&
                it.sourceId == sourceId
        }
        if (updated.size == items.size) return
        items = updated
        persist()
    }

    private fun persist() {
        // A deferred load has not merged the stored list yet; writing now would drop it.
        if (!loaded) return
        val array = JsonArray(
            items.map { item ->
                buildJsonObject {
                    put(KEY_KIND, item.kind.name)
                    put(KEY_NAME, item.name)
                    put(KEY_TARGET, item.target)
                    put(KEY_SOURCE, item.sourceId)
                    put(KEY_VIDEO, item.isVideo)
                    put(KEY_THUMB, item.thumbnailUri.orEmpty())
                    put(KEY_ADDED, item.addedAt)
                    put(KEY_SITE, item.siteKey)
                    put(KEY_ARTIST, item.artist.orEmpty())
                    put(KEY_EXTRA, item.extra)
                }
            },
        )
        store.edit().putString(storeKey, array.toString()).apply()
    }

    companion object {
        const val PREFS_NAME = "favorites"
        const val KEY_ITEMS = "items"
        private const val KEY_KIND = "kind"
        private const val KEY_NAME = "name"
        private const val KEY_TARGET = "target"
        private const val KEY_SOURCE = "source"
        private const val KEY_VIDEO = "video"
        private const val KEY_THUMB = "thumb"
        private const val KEY_ADDED = "added"
        private const val KEY_SITE = "site"
        private const val KEY_ARTIST = "artist"
        private const val KEY_EXTRA = "extra"

        fun parseStored(raw: String?): List<FavoriteItem> {
            if (raw == null) return emptyList()
            return runCatching {
                parseJsonObjects(raw).mapNotNull { json ->
                    val kind = FavoriteKind.entries.firstOrNull { it.name == json.str(KEY_KIND) } ?: return@mapNotNull null
                    val target = json.str(KEY_TARGET)
                    if (target.isEmpty() && kind != FavoriteKind.RemoteFolder) return@mapNotNull null
                    FavoriteItem(
                        kind = kind,
                        name = json.str(KEY_NAME, target),
                        target = target,
                        sourceId = json.long(KEY_SOURCE),
                        isVideo = json.bool(KEY_VIDEO),
                        thumbnailUri = json.str(KEY_THUMB).takeIf { it.isNotEmpty() },
                        addedAt = json.long(KEY_ADDED),
                        siteKey = json.str(KEY_SITE),
                        artist = json.str(KEY_ARTIST).takeIf { it.isNotEmpty() },
                        extra = json.str(KEY_EXTRA),
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}
