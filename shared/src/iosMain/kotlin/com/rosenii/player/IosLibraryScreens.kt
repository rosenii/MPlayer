package com.rosenii.player

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.ui.pages.FavoritesScreen
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.library.ListenRecord
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.ui.pages.ListenHistoryScreen
import com.rosenii.player.ui.pages.PlaylistsScreen
import com.rosenii.player.ui.pages.PlaylistDetailScreen
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.resources.*
import com.rosenii.player.ui.MediaManageDialog
import com.rosenii.player.ui.PlaylistPickSheet
import com.rosenii.player.ui.pages.PlaylistNameDialog
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.blur.Backdrop

/** The shared favorites page, fed with the local files and the Emby titles. */
@Composable
fun IosFavoritesScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onMore: (LocalMedia) -> Unit,
    onOpenEmby: (sourceId: Long, itemId: String) -> Unit,
    onOpenVod: (site: String, itemId: String) -> Unit,
) {
    val byPath = state.library.associateBy { it.path }
    val favorites = IosEmbyFavorites.items.map {
        FavoriteItem(kind = FavoriteKind.EmbyTitle, name = it.name, target = it.itemId, sourceId = it.sourceId, isVideo = true)
    } + state.sharedFavorites().filter { it.kind == FavoriteKind.VodTitle || it.target in byPath }

    fun play(start: FavoriteItem, queue: List<FavoriteItem>) {
        val media = byPath[start.target] ?: return
        state.play(media, queue.mapNotNull { byPath[it.target] })
        onOpenPlayer()
    }

    FavoritesScreen(
        favorites = favorites,
        library = state.toSharedLibrary(),
        fileLayout = state.layout.layoutFor(ViewPage.Home),
        privateKeys = emptySet(),
        onBack = onBack,
        onOpenFavorite = { item ->
            if (item.kind == FavoriteKind.EmbyTitle) {
                onOpenEmby(item.sourceId, item.target)
            } else if (item.kind == FavoriteKind.VodTitle) {
                onOpenVod(item.siteKey, item.target)
            } else {
                play(item, favorites.filter { it.kind == FavoriteKind.LocalMedia && it.isVideo == item.isVideo })
            }
        },
        onPlayMusicQueue = { queue, start -> play(start, queue) },
        onSetFavorite = { item, favorite ->
            if (item.kind == FavoriteKind.VodTitle) {
                state.collections.setItem(item, favorite)
            } else if (item.kind == FavoriteKind.EmbyTitle) {
                if (IosEmbyFavorites.contains(item.sourceId, item.target) != favorite) {
                    IosEmbyFavorites.toggle(item.sourceId, item.target, item.name)
                }
            } else {
                byPath[item.target]?.let {
                    if (state.collections.isFavorite(it.fileName) != favorite) state.toggleFavorite(it)
                }
            }
        },
        showFolders = false,
        showMusicSubTabs = false,
        onManage = { item ->
            val media = if (item.kind == FavoriteKind.LocalMedia) byPath[item.target] else null
            media?.let(onMore)
            media != null
        },
    )
}

/** The shared play history page. iOS records imported files only, so streams are not listed. */
@Composable
fun IosHistoryScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onMore: (LocalMedia) -> Unit,
) {
    val byPath = state.library.associateBy { it.path }
    val byName = state.library.associateBy { it.fileName }
    val records = state.recents.mapNotNull { recent ->
        val media = byName[recent.fileName] ?: return@mapNotNull null
        ListenRecord(
            uri = media.path,
            title = media.title,
            artist = media.artist,
            count = recent.listenCount,
            lastOpenedAt = recent.playedAtMs,
            isVideo = media.isVideo,
        )
    }

    fun play(start: MediaEntry, queue: List<MediaEntry>) {
        val media = byPath[start.uri] ?: return
        val position = state.recents.firstOrNull { it.fileName == media.fileName }?.positionMs ?: 0L
        state.play(media, queue.mapNotNull { byPath[it.uri] }, explicitStartMs = position)
        onOpenPlayer()
    }

    val library = state.toSharedLibrary()
    ListenHistoryScreen(
        records = records,
        library = library,
        fileLayout = state.layout.layoutFor(ViewPage.ListenHistory),
        view = state.layout.listenHistoryView,
        onViewChange = { state.updateLayout(state.layout.withView(ViewPage.ListenHistory, it)) },
        onBack = onBack,
        onPlay = { entry ->
            val videos = records.filter { it.isVideo }.sortedByDescending { it.lastOpenedAt }
                .mapNotNull { record -> library.videos.firstOrNull { it.uri == record.uri } }
            play(entry, videos)
        },
        onPlayMusicQueue = { queue, start -> play(start, queue) },
        onRemove = { uri ->
            byPath[uri]?.let {
                state.localRecents.remove(it.fileName)
                state.updateRecents()
            }
        },
        onClear = { video ->
            state.localRecents.clearWhere { recent ->
                val isVideo = byName[recent.fileName]?.isVideo ?: (LocalMediaTypes.isVideo(recent.fileName) == true)
                isVideo == video
            }
            state.updateRecents()
        },
        onManage = { entry ->
            val media = byPath[entry.uri]
            media?.let(onMore)
            media != null
        },
    )
}

/** The shared playlists page. iOS has local files only, and no import from a URL yet. */
@Composable
fun IosPlaylistsScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
) {
    val byName = state.library.associateBy { it.fileName }
    // For display only: covers need the path, search needs the tags; deleted files are not shown.
    val playlists = state.collections.sharedPlaylists.map { playlist ->
        playlist.copy(
            songs = playlist.songs.mapNotNull { song ->
                byName[song.target]?.let {
                    song.copy(target = it.path, name = it.title, artist = it.artist, isVideo = it.isVideo)
                }
            },
        )
    }
    PlaylistsScreen(
        playlists = playlists,
        fileLayout = state.layout.layoutFor(ViewPage.Playlists),
        view = state.layout.playlistsView,
        onViewChange = { state.updateLayout(state.layout.withView(ViewPage.Playlists, it)) },
        onBack = onBack,
        onOpen = { onOpenPlaylist(it.id) },
        onCreate = { onOpenPlaylist(state.collections.createPlaylist(it).id) },
        importer = null,
        onImported = {},
        onRename = state.collections::renamePlaylist,
        onDelete = state.collections::deletePlaylist,
    )
}

/** The shared playlist page over the local files; iOS has no 导入 sheet yet. */
@Composable
fun IosPlaylistDetailScreen(
    state: IosAppState,
    playlistId: Long,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val byName = state.library.associateBy { it.fileName }
    val byPath = state.library.associateBy { it.path }
    // As on the playlists page: songs point at paths for covers and tags, and deleted files are not shown.
    val playlist = state.collections.sharedPlaylists.firstOrNull { it.id == playlistId }?.let { stored ->
        stored.copy(
            songs = stored.songs.mapNotNull { song ->
                byName[song.target]?.let {
                    song.copy(target = it.path, name = it.title, artist = it.artist, isVideo = it.isVideo)
                }
            },
        )
    }

    fun play(queue: List<FavoriteItem>, start: FavoriteItem) {
        val media = byPath[start.target] ?: return
        state.play(media, queue.mapNotNull { byPath[it.target] })
    }

    PlaylistDetailScreen(
        playlist = playlist,
        library = state.toSharedLibrary(),
        onBack = onBack,
        onPlay = { queue, start ->
            play(queue, start)
            onOpenPlayer()
        },
        onNewQueue = { queue -> queue.firstOrNull()?.let { play(queue, it) } },
        onPlayNext = {},
        canPlayNext = { false },
        onRemoveSong = { key ->
            // The displayed key holds the path; the store is keyed by file name.
            playlist?.songs?.firstOrNull { it.key == key }
                ?.let { byPath[it.target] }
                ?.let { state.collections.removeFromPlaylist(playlistId, it.fileName) }
        },
        importSheet = null,
        bottomBar = { backdrop, search ->
            IosPlayerFloatingBar(
                state = state,
                backdrop = backdrop,
                onSearch = search.onOpen,
                onPlaylists = null,
                onOpenPlayer = onOpenPlayer,
                stacked = false,
                onHome = onHome,
                search = search,
            )
        },
        onRename = { state.collections.renamePlaylist(playlistId, it) },
        onDelete = {
            state.collections.deletePlaylist(playlistId)
            onBack()
        },
    )
}

/** Long-press actions of one library file outside the media pages (home, favorites, history). */
@Composable
fun IosMediaManageDialog(
    state: IosAppState,
    target: LocalMedia?,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onAddToPlaylist: (LocalMedia) -> Unit,
    onDelete: (LocalMedia) -> Unit,
) {
    val renameFailed = stringResource(Res.string.ios_rename_failed)
    MediaManageDialog(
        fileName = target?.fileName,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        favorite = target != null && state.collections.isFavorite(target.fileName),
        onFavoriteChange = { checked ->
            if (target != null && state.collections.isFavorite(target.fileName) != checked) state.toggleFavorite(target)
        },
        onRename = { newName ->
            if (target != null && state.renameMedia(target, newName) == null) state.toast = IosToast(renameFailed)
        },
        onDelete = { target?.let(onDelete) },
        actions = {
            Card(modifier = Modifier.padding(bottom = 8.dp)) {
                BasicComponent(
                    title = stringResource(Res.string.library_play_next),
                    onClick = {
                        target?.let { state.playback.playNext(listOf(it.toIosTrack())) }
                        onDismiss()
                    },
                )
                BasicComponent(
                    title = stringResource(Res.string.playlists_pick_title),
                    onClick = {
                        target?.let(onAddToPlaylist)
                        onDismiss()
                    },
                )
            }
        },
    )
}

/**
 * The shared "add to playlist" sheet for the file [fileName] (null hides it), followed by the name dialog when the
 * user picks a new playlist.
 */
@Composable
fun IosAddToPlaylist(
    state: IosAppState,
    fileName: String?,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
) {
    // The sheet keeps showing this file's marks while it animates out.
    var shown by remember { mutableStateOf(fileName) }
    if (fileName != null && fileName != shown) shown = fileName
    var creatingFor by remember { mutableStateOf<String?>(null) }
    PlaylistPickSheet(
        show = fileName != null,
        onDismiss = onDismiss,
        backdrop = backdrop,
        playlists = state.collections.playlists,
        key = { it.id },
        name = { it.name },
        songCount = { it.fileNames.size },
        holdsSong = { playlist -> shown?.let { it in playlist.fileNames } == true },
        onPick = { playlist ->
            fileName?.let { state.collections.addToPlaylist(playlist.id, listOf(it)) }
            onDismiss()
        },
        onCreate = {
            creatingFor = fileName
            onDismiss()
        },
    )
    PlaylistNameDialog(
        show = creatingFor != null,
        title = stringResource(Res.string.playlists_create),
        initialName = "",
        confirmLabel = stringResource(Res.string.playlists_create_confirm),
        backdrop = backdrop,
        onDismiss = { creatingFor = null },
        onConfirm = { name ->
            creatingFor?.let {
                state.collections.addToPlaylist(state.collections.createPlaylist(name).id, listOf(it))
            }
            creatingFor = null
        },
    )
}
