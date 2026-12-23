package com.rosenii.player

import platform.Foundation.NSUserDefaults
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.library.Playlist
import com.rosenii.player.library.PlaylistStorage
import com.rosenii.player.library.PlaylistStore
import com.rosenii.player.library.favoriteKey
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One favorite of the local iOS library (the files live in Documents/Media, identified by their file name). */
@Immutable
data class LocalFavorite(
    val fileName: String,
    val addedAtMs: Long,
)

/** A user playlist of local files, newest first. Songs are file names, so a renamed file keeps its place. */
@Immutable
data class LocalPlaylist(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val fileNames: List<String> = emptyList(),
)

/**
 * The iOS view of the shared [FavoritesStore] and [PlaylistStore]: imported files are identified by their file name.
 * Data of the old line format is converted on first launch; the old keys are left in place.
 */
@Stable
class IosCollections(private val store: KeyValueStore) {
    private val favoriteStore: FavoritesStore
    private val playlistStore: PlaylistStore

    init {
        if (!store.contains(KEY_FAVORITES)) {
            val old = readOldFavorites()
            if (old.isNotEmpty()) {
                // Written through the shared format directly, so the original dates survive.
                store.edit().putString(KEY_FAVORITES, favoritesJson(old)).apply()
            }
        }
        favoriteStore = FavoritesStore(store, KEY_FAVORITES)
        if (!store.getBoolean(KEY_EMBY_MIGRATED, false)) {
            // Oldest first: add() puts each one in front.
            readOldEmbyFavorites().asReversed().forEach(favoriteStore::add)
            store.edit().putBoolean(KEY_EMBY_MIGRATED, true).apply()
        }
        val migratePlaylists = !store.contains(KEY_PLAYLISTS)
        playlistStore = PlaylistStore(DefaultsPlaylistStorage(store, KEY_PLAYLISTS))
        if (migratePlaylists) readOldPlaylists().takeIf { it.isNotEmpty() }?.let(playlistStore::restore)
    }

    val favorites: List<LocalFavorite>
        get() = favoriteStore.items.filter { it.kind == FavoriteKind.LocalMedia }.map { LocalFavorite(it.target, it.addedAt) }

    val playlists: List<LocalPlaylist>
        get() = playlistStore.playlists.map { it.toLocal() }

    /** The playlists as the shared pages read them; song targets are file names. */
    val sharedPlaylists: List<Playlist>
        get() = playlistStore.playlists

    /** Favorited VOD and Emby titles. */
    val titles: List<FavoriteItem>
        get() = favoriteStore.items.filter { it.kind == FavoriteKind.VodTitle || it.kind == FavoriteKind.EmbyTitle }

    fun isFavoriteKey(key: String): Boolean = favoriteStore.isFavorite(key)

    fun setItem(item: FavoriteItem, favorite: Boolean) = favoriteStore.setFavorite(item, favorite)

    fun isFavorite(fileName: String): Boolean = favoriteStore.isFavorite(keyOf(fileName))

    fun toggleFavorite(fileName: String) = favoriteStore.setFavorite(itemOf(fileName), !isFavorite(fileName))

    fun createPlaylist(name: String): LocalPlaylist = playlistStore.create(name.trim().ifEmpty { "Playlist" }).toLocal()

    fun renamePlaylist(id: Long, name: String) {
        if (name.isNotBlank()) playlistStore.rename(id, name)
    }

    fun deletePlaylist(id: Long) = playlistStore.delete(id)

    fun addToPlaylist(id: Long, fileNames: List<String>) =
        playlistStore.addSongs(id, fileNames.filter { it.isNotBlank() }.map { itemOf(it) })

    fun removeFromPlaylist(id: Long, fileName: String) = playlistStore.removeSong(id, keyOf(fileName))

    fun playlistsContaining(fileName: String): List<LocalPlaylist> = playlists.filter { fileName in it.fileNames }

    fun renameFile(oldName: String, newName: String) {
        if (oldName == newName) return
        favoriteStore.retarget(keyOf(oldName), newName, newName)
        playlistStore.retargetSong(keyOf(oldName), newName, newName)
    }

    fun removeFile(fileName: String) {
        favoriteStore.remove(keyOf(fileName))
        playlistStore.removeSongsWhere { it.key == keyOf(fileName) }
    }

    /** Drops everything that points at the local library (used when all imported media is removed). */
    fun clearAll() {
        favoriteStore.removeWhere { it.kind == FavoriteKind.LocalMedia }
        playlistStore.removeSongsWhere { it.kind == FavoriteKind.LocalMedia }
    }

    private fun keyOf(fileName: String) = favoriteKey(FavoriteKind.LocalMedia, 0L, fileName)

    private fun itemOf(fileName: String, addedAt: Long = 0L) =
        FavoriteItem(kind = FavoriteKind.LocalMedia, name = fileName, target = fileName, addedAt = addedAt)

    private fun Playlist.toLocal() = LocalPlaylist(id, name, createdAt, updatedAt, songs.map { it.target })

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

    private fun readOldFavorites(): List<FavoriteItem> =
        (store.getString("local_favorites_v1", null) ?: "").lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 2) return@mapNotNull null
            val name = unescape(p[0]).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            itemOf(name, p[1].toLongOrNull() ?: 0L)
        }

    /** The Emby favorites older builds kept apart, newest first: "source id, item id, name" separated by tabs. */
    private fun readOldEmbyFavorites(): List<FavoriteItem> =
        NSUserDefaults.standardUserDefaults.stringArrayForKey("emby_favorites").orEmpty().mapNotNull { line ->
            val parts = (line as? String)?.split('\t', limit = 3) ?: return@mapNotNull null
            if (parts.size < 3) return@mapNotNull null
            val sourceId = parts[0].toLongOrNull() ?: return@mapNotNull null
            FavoriteItem(kind = FavoriteKind.EmbyTitle, name = parts[2], target = parts[1], sourceId = sourceId, isVideo = true)
        }

    /** Drops the favorites of deleted network sources. */
    fun removeSources(ids: Set<Long>) = ids.forEach(favoriteStore::removeSource)

    private fun readOldPlaylists(): List<Playlist> =
        (store.getString("local_playlists_v1", null) ?: "").lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) return@mapNotNull null
            Playlist(
                id = p[0].toLongOrNull() ?: return@mapNotNull null,
                name = unescape(p[1]),
                createdAt = p[2].toLongOrNull() ?: 0L,
                updatedAt = p[3].toLongOrNull() ?: 0L,
                songs = p.drop(4).map { unescape(it) }.filter { it.isNotEmpty() }.map { itemOf(it) },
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

    private companion object {
        const val KEY_FAVORITES = "favorites_v2"
        const val KEY_PLAYLISTS = "playlists_v2"
        const val KEY_EMBY_MIGRATED = "emby_favorites_migrated"
    }
}

private class DefaultsPlaylistStorage(private val store: KeyValueStore, private val key: String) : PlaylistStorage {
    override fun <T> load(parse: (String?) -> T, deliver: (T) -> Unit) = deliver(parse(store.getString(key, null)))

    override fun save(produce: () -> String) = store.edit().putString(key, produce()).apply()
}
