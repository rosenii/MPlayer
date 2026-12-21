package com.rosenii.player.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent favorites shown on Home. Kept in SharedPreferences like [PlaybackHistory]: a user-curated
 * list is small, so no database is needed. Newest favorites come first.
 */
@Stable
class FavoritesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var items by mutableStateOf(FavoritesWarmup.take() ?: load())
        private set

    fun isFavorite(key: String): Boolean = items.any { it.key == key }

    fun add(item: FavoriteItem) {
        if (isFavorite(item.key)) return
        items = listOf(item.copy(addedAt = System.currentTimeMillis())) + items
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

    private fun load(): List<FavoriteItem> = parseStored(prefs.getString(KEY_ITEMS, null))

    private fun persist() {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put(KEY_KIND, item.kind.name)
                    .put(KEY_NAME, item.name)
                    .put(KEY_TARGET, item.target)
                    .put(KEY_SOURCE, item.sourceId)
                    .put(KEY_VIDEO, item.isVideo)
                    .put(KEY_THUMB, item.thumbnailUri.orEmpty())
                    .put(KEY_ADDED, item.addedAt)
                    .put(KEY_SITE, item.siteKey)
                    .put(KEY_ARTIST, item.artist.orEmpty())
                    .put(KEY_EXTRA, item.extra),
            )
        }
        prefs.edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    companion object {
        const val PREFS_NAME = "favorites"
        const val KEY_ITEMS = "items"
        const val KEY_KIND = "kind"
        const val KEY_NAME = "name"
        const val KEY_TARGET = "target"
        const val KEY_SOURCE = "source"
        const val KEY_VIDEO = "video"
        const val KEY_THUMB = "thumb"
        const val KEY_ADDED = "added"
        const val KEY_SITE = "site"
        const val KEY_ARTIST = "artist"
        const val KEY_EXTRA = "extra"

        internal fun parseStored(raw: String?): List<FavoriteItem> {
            if (raw == null) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val json = array.optJSONObject(i) ?: continue
                        val kind = FavoriteKind.entries.firstOrNull { it.name == json.optString(KEY_KIND) } ?: continue
                        val target = json.optString(KEY_TARGET, "")
                        if (target.isEmpty() && kind != FavoriteKind.RemoteFolder) continue
                        add(
                            FavoriteItem(
                                kind = kind,
                                name = json.optString(KEY_NAME, target),
                                target = target,
                                sourceId = json.optLong(KEY_SOURCE, 0L),
                                isVideo = json.optBoolean(KEY_VIDEO, false),
                                thumbnailUri = json.optString(KEY_THUMB, "").takeIf { it.isNotEmpty() },
                                addedAt = json.optLong(KEY_ADDED, 0L),
                                siteKey = json.optString(KEY_SITE, ""),
                                artist = json.optString(KEY_ARTIST, "").takeIf { it.isNotEmpty() },
                                extra = json.optString(KEY_EXTRA, ""),
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

/**
 * Reads and parses the stored favorites on a background thread while the first screen is being set up (started by
 * PlayerApplication.onCreate). The first [FavoritesStore] takes the result, waiting only if it is still running;
 * when nothing was prewarmed the store reads them itself as before.
 */
object FavoritesWarmup {
    private var warm: java.util.concurrent.FutureTask<List<FavoriteItem>>? = null

    fun prewarm(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (warm != null) return
            val task = java.util.concurrent.FutureTask {
                FavoritesStore.parseStored(
                    app.getSharedPreferences(FavoritesStore.PREFS_NAME, Context.MODE_PRIVATE).getString(FavoritesStore.KEY_ITEMS, null),
                )
            }
            warm = task
            Thread(task, "favorites-warmup").apply { isDaemon = true }.start()
        }
    }

    internal fun take(): List<FavoriteItem>? {
        val task = synchronized(this) { warm.also { warm = null } } ?: return null
        return runCatching { task.get() }.getOrNull()
    }
}
