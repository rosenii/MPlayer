package com.rosenii.player

import platform.Foundation.NSUserDefaults
import com.rosenii.player.library.AppCollectionsState
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.library.Playlist
import com.rosenii.player.library.PlaylistStorage
import com.rosenii.player.library.PlaylistStore
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The iOS root's shared collections state over the files the app has always used. Older local favorites, Emby
 * favorites and playlists are converted on first launch; the old keys are left in place.
 */
fun createIosCollections(store: KeyValueStore): AppCollectionsState {
    if (!store.contains(KEY_FAVORITES)) {
        val old = readOldFavorites(store)
        if (old.isNotEmpty()) {
            // Written through the shared format directly, so the original dates survive.
            store.edit().putString(KEY_FAVORITES, favoritesJson(old)).apply()
        }
    }
    val favoriteStore = FavoritesStore(store, KEY_FAVORITES)
    if (!store.getBoolean(KEY_EMBY_MIGRATED, false)) {
        // Oldest first: add() puts each one in front.
        readOldEmbyFavorites().asReversed().forEach(favoriteStore::add)
        store.edit().putBoolean(KEY_EMBY_MIGRATED, true).apply()
    }
    val migratePlaylists = !store.contains(KEY_PLAYLISTS)
    val playlistStore = PlaylistStore(DefaultsPlaylistStorage(store, KEY_PLAYLISTS))
    if (migratePlaylists) readOldPlaylists(store).takeIf { it.isNotEmpty() }?.let(playlistStore::restore)
    return AppCollectionsState(favoriteStore, playlistStore)
}

/** Adds imported file names (the iOS local media target) to a playlist. */
fun AppCollectionsState.addToPlaylist(id: Long, fileNames: List<String>) =
    addSongsToPlaylist(id, fileNames.filter { it.isNotBlank() }.map { localFavoriteItem(it) })

fun AppCollectionsState.isFavorite(fileName: String): Boolean = isLocalFavorite(fileName)

fun AppCollectionsState.setItem(item: FavoriteItem, favorite: Boolean) = setFavorite(item, favorite)

fun AppCollectionsState.removeSources(ids: Set<Long>) = removeSourceFavorites(ids)

fun AppCollectionsState.toggleFavorite(fileName: String) {
    val item = localFavoriteItem(fileName)
    setFavorite(item, !isFavorite(item))
}

/** The local-file favorites (identified by file name) for the iOS library pages. */
fun AppCollectionsState.localFavorites(): List<FavoriteItem> = localFavoriteItems()

private const val KEY_FAVORITES = "favorites_v2"
private const val KEY_PLAYLISTS = "playlists_v2"
private const val KEY_EMBY_MIGRATED = "emby_favorites_migrated"

private fun favoritesJson(items: List<FavoriteItem>): String = JsonArray(
    items.map {
        buildJsonObject {
            put("kind", it.kind.name)
            put("name", it.name)
            put("target", it.target)
            put("added", it.addedAt)
        }
    },
).toString()

private fun readOldFavorites(store: KeyValueStore): List<FavoriteItem> =
    (store.getString("local_favorites_v1", null) ?: "").lines().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size < 2) return@mapNotNull null
        val name = unescape(p[0]).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        FavoriteItem(
            kind = FavoriteKind.LocalMedia,
            name = name,
            target = name,
            addedAt = p[1].toLongOrNull() ?: 0L,
        )
    }

/** The Emby favorites older builds kept apart, newest first: "source id, item id, name" separated by tabs. */
private fun readOldEmbyFavorites(): List<FavoriteItem> =
    NSUserDefaults.standardUserDefaults.stringArrayForKey("emby_favorites").orEmpty().mapNotNull { line ->
        val parts = (line as? String)?.split('\t', limit = 3) ?: return@mapNotNull null
        if (parts.size < 3) return@mapNotNull null
        val sourceId = parts[0].toLongOrNull() ?: return@mapNotNull null
        FavoriteItem(kind = FavoriteKind.EmbyTitle, name = parts[2], target = parts[1], sourceId = sourceId, isVideo = true)
    }

private fun readOldPlaylists(store: KeyValueStore): List<Playlist> =
    (store.getString("local_playlists_v1", null) ?: "").lines().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size < 4) return@mapNotNull null
        Playlist(
            id = p[0].toLongOrNull() ?: return@mapNotNull null,
            name = unescape(p[1]),
            createdAt = p[2].toLongOrNull() ?: 0L,
            updatedAt = p[3].toLongOrNull() ?: 0L,
            songs = p.drop(4).map { unescape(it) }.filter { it.isNotEmpty() }.map {
                FavoriteItem(kind = FavoriteKind.LocalMedia, name = it, target = it)
            },
        )
    }

private fun unescape(value: String): String = buildString(value.length) {
    var i = 0
    while (i < value.length) {
        if (value[i] == '%' && i + 2 < value.length) {
            val code = value.substring(i + 1, i + 3).toIntOrNull(16)
            if (code != null) {
                append(code.toChar())
                i += 3
                continue
            }
        }
        append(value[i])
        i++
    }
}

private class DefaultsPlaylistStorage(private val store: KeyValueStore, private val key: String) : PlaylistStorage {
    override fun <T> load(parse: (String?) -> T, deliver: (T) -> Unit) = deliver(parse(store.getString(key, null)))

    override fun save(produce: () -> String) = store.edit().putString(key, produce()).apply()
}
