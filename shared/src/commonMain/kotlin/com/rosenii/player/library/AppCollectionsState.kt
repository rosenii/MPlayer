package com.rosenii.player.library

import androidx.compose.runtime.Stable

/**
 * The app-level collections shared by Android and iOS: favorites and user playlists. Both platforms keep their
 * existing storage files ([FavoritesStore] / [PlaylistStore]); this holder owns the two stores together and gives
 * the root state one place for every collection operation.
 *
 * Local files are identified by their platform target: a content URI on Android, a file name on iOS. The caller
 * passes that target in [localFileKey]; the file-name helpers below keep the iOS key rule in one place.
 */
@Stable
class AppCollectionsState(
    val favorites: FavoritesStore,
    val playlists: PlaylistStore,
) {
    val favoriteItems: List<FavoriteItem> get() = favorites.items
    val playlistItems: List<Playlist> get() = playlists.playlists

    val sharedPlaylists: List<Playlist> get() = playlistItems

    fun isFavoriteKey(key: String): Boolean = favorites.isFavorite(key)

    fun isFavorite(item: FavoriteItem): Boolean = favorites.isFavorite(item.key)

    fun setFavorite(item: FavoriteItem, favorite: Boolean) = favorites.setFavorite(item, favorite)

    fun toggleFavorite(item: FavoriteItem) = setFavorite(item, !isFavorite(item))

    fun removeFavorite(key: String) = favorites.remove(key)

    /** Drops the favorites of network sources that no longer exist. */
    fun removeSourceFavorites(ids: Set<Long>) = ids.forEach(favorites::removeSource)

    /** VOD and Emby titles, shown in the Videos tab of the favorites page. */
    fun favoriteTitles(): List<FavoriteItem> =
        favoriteItems.filter { it.kind == FavoriteKind.VodTitle || it.kind == FavoriteKind.EmbyTitle }

    // ---- local media favorites -------------------------------------------------------------

    fun localFileKey(target: String): String = favoriteKey(FavoriteKind.LocalMedia, 0L, target)

    fun isLocalFavorite(target: String): Boolean = favorites.isFavorite(localFileKey(target))

    fun localFavoriteItems(): List<FavoriteItem> =
        favoriteItems.filter { it.kind == FavoriteKind.LocalMedia }

    fun localFavoriteItem(target: String, name: String = target, isVideo: Boolean = false): FavoriteItem =
        FavoriteItem(kind = FavoriteKind.LocalMedia, name = name, target = target, isVideo = isVideo)

    fun toggleLocalFavorite(target: String, name: String = target, isVideo: Boolean = false) =
        toggleFavorite(localFavoriteItem(target, name, isVideo))

    /** Keeps favorites and playlist songs pointing at a renamed local file. */
    fun renameLocalFile(oldTarget: String, newTarget: String, newName: String) {
        val oldKey = localFileKey(oldTarget)
        favorites.retarget(oldKey, newTarget, newName)
        playlists.retargetSong(oldKey, newTarget, newName)
    }

    /** Drops a deleted local file from favorites and from every playlist. */
    fun removeLocalFile(target: String) {
        favorites.remove(localFileKey(target))
        playlists.removeSongsWhere { it.kind == FavoriteKind.LocalMedia && it.target == target }
    }

    /** Drops everything that points at the local library (used when all imported media is removed). */
    fun clearLocal() {
        favorites.removeWhere { it.kind == FavoriteKind.LocalMedia }
        playlists.removeSongsWhere { it.kind == FavoriteKind.LocalMedia }
    }

    // ---- playlists -------------------------------------------------------------------------

    fun createPlaylist(name: String): Playlist = playlists.create(name.trim().ifEmpty { "Playlist" })

    fun addPlaylist(name: String, coverUrl: String?, songs: List<FavoriteItem>, sourceUrl: String): Playlist =
        playlists.add(name, coverUrl, songs, sourceUrl)

    fun refreshPlaylist(id: Long, coverUrl: String?, songs: List<FavoriteItem>, sourceUrl: String): Playlist? =
        playlists.refreshImported(id, coverUrl, songs, sourceUrl)

    fun renamePlaylist(id: Long, name: String) = playlists.rename(id, name)

    fun deletePlaylist(id: Long) = playlists.delete(id)

    fun addSongsToPlaylist(id: Long, songs: List<FavoriteItem>) = playlists.addSongs(id, songs)

    fun addFavoriteToPlaylist(id: Long, item: FavoriteItem) = playlists.addSongs(id, listOf(item))

    fun removePlaylistSong(id: Long, songKey: String) = playlists.removeSong(id, songKey)

    fun removePlaylistSongsWhere(predicate: (FavoriteItem) -> Boolean) = playlists.removeSongsWhere(predicate)

    fun playlistsContaining(songKey: String): List<Playlist> =
        playlists.playlists.filter { playlist -> playlist.songs.any { it.key == songKey } }
}
