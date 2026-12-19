package com.rosenii.player.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** What a favorite points at. */
enum class FavoriteKind {
    /** A folder of the local media library (identified by its MediaStore path). */
    LocalFolder,

    /** A local media file (identified by its content URI). */
    LocalMedia,

    /** A directory of a network source. */
    RemoteFolder,

    /** A media file of a network source. */
    RemoteFile,

    /** A VOD site of the 订阅源 → 站点 tab, identified by its unique display name. */
    VodSite,

    /** An IPTV list of the 订阅源 → IPTV tab, identified by its address. */
    VodLive,

    /** A song found by searching a bound music site: [FavoriteItem.siteKey] is the site, [FavoriteItem.target] the title's id. */
    NetworkSong,

    /**
     * A title page (detail page) of an Emby network source: [FavoriteItem.sourceId] is the source, [FavoriteItem.target]
     * the item id, [FavoriteItem.thumbnailUri] the poster. Listed with the videos, not the folders.
     */
    EmbyTitle,

    /** A title page of a VOD site: [FavoriteItem.siteKey] is the site's display name, [FavoriteItem.target] the item id, [FavoriteItem.thumbnailUri] the poster. */
    VodTitle,

    /**
     * A chart / playlist / album of a music source's Discover page: [FavoriteItem.siteKey] is the source's site key,
     * [FavoriteItem.target] is `<t|p|a>:<id>` (chart, playlist, album), [FavoriteItem.thumbnailUri] the cover and
     * [FavoriteItem.extra] the plugin's own item (JSON) needed to open the page again.
     */
    DiscoverSheet,

    /** An artist page of a music source's Discover page: [FavoriteItem.target] is the artist id (or name), the rest like [DiscoverSheet]. */
    DiscoverArtist,
}

/** Site songs and Discover pages have no file to measure, so their cards carry no audio-quality badge. */
val FavoriteKind.hasQualityBadge: Boolean
    get() = this != FavoriteKind.NetworkSong && this != FavoriteKind.DiscoverSheet && this != FavoriteKind.DiscoverArtist

/**
 * One favorite. [key] is unique and stable, so the same folder/file always maps to the same
 * favorite no matter which screen it is toggled from.
 *
 * - [LocalFolder]: [target] is the folder path.
 * - [LocalMedia]: [target] is the content URI.
 * - [RemoteFolder] / [RemoteFile]: [sourceId] is the network source and [target] the path relative to
 *   its root; [thumbnailUri] is only used for the artwork of remote files.
 * - [VodSite]: [target] is the site's display name. [VodLive]: [target] is the list's address.
 * - [NetworkSong]: [siteKey] is the music site's bind key (or `audio:<source key>` for a music source / plugin),
 *   [target] the search result's id, [thumbnailUri] its cover URL and [artist] the line under its title; the stream
 *   is resolved again when it is played ([extra] is the plugin's own item for a music source).
 */
@Immutable
data class FavoriteItem(
    val kind: FavoriteKind,
    val name: String,
    val target: String,
    val sourceId: Long = 0L,
    val isVideo: Boolean = false,
    val thumbnailUri: String? = null,
    val addedAt: Long = 0L,
    val siteKey: String = "",
    val artist: String? = null,
    /** [NetworkSong] of a music source: the plugin's own item (JSON), needed to resolve the stream again. */
    val extra: String = "",
) {
    val key: String
        get() = if (kind == FavoriteKind.NetworkSong) networkSongKey(siteKey, target) else favoriteKey(kind, sourceId, target, siteKey)

    val isFolder: Boolean
        get() = kind == FavoriteKind.LocalFolder || kind == FavoriteKind.RemoteFolder ||
            kind == FavoriteKind.VodSite || kind == FavoriteKind.VodLive
}

fun favoriteKey(kind: FavoriteKind, sourceId: Long, target: String, siteKey: String = ""): String = when (kind) {
    FavoriteKind.LocalFolder -> "lf:$target"
    FavoriteKind.LocalMedia -> "lm:$target"
    FavoriteKind.RemoteFolder -> "rf:$sourceId:$target"
    FavoriteKind.RemoteFile -> "rm:$sourceId:$target"
    FavoriteKind.VodSite -> "vs:$target"
    FavoriteKind.VodLive -> "vl:$target"
    FavoriteKind.NetworkSong -> "ns:$target"
    FavoriteKind.EmbyTitle -> "et:$sourceId:$target"
    FavoriteKind.VodTitle -> "vt:$siteKey:$target"
    FavoriteKind.DiscoverSheet -> "dp:$siteKey:$target"
    FavoriteKind.DiscoverArtist -> "da:$siteKey:$target"
}

fun networkSongKey(siteKey: String, itemId: String): String = "ns:$siteKey:$itemId"

fun MediaFolder.toFavorite(): FavoriteItem =
    FavoriteItem(kind = FavoriteKind.LocalFolder, name = name, target = path)

fun MediaEntry.toFavorite(): FavoriteItem = FavoriteItem(
    kind = FavoriteKind.LocalMedia,
    name = title,
    target = uri,
    isVideo = isVideo,
)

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
