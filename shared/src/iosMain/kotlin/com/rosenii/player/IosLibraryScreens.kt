package com.rosenii.player

import com.rosenii.player.player.PlayerItem
import com.rosenii.player.library.toListenRecord
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.rosenii.player.ui.pages.PlaylistImportFailure
import com.rosenii.player.ui.pages.PlaylistImportResult
import com.rosenii.player.ui.pages.PlaylistDetailScreen
import com.rosenii.player.ui.PlaylistAddSheet
import com.rosenii.player.network.AudioSources
import com.rosenii.player.resources.*
import com.rosenii.player.ui.MediaManageDialog
import com.rosenii.player.ui.PlaylistPickSheet
import com.rosenii.player.ui.pages.PlaylistNameDialog
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.blur.Backdrop

/** The shared favorites page, fed with every favorite kind the app stores. */
@Composable
fun IosFavoritesScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenFavorite: (FavoriteItem) -> Unit,
) {
    val byPath = state.library.associateBy { it.uri }
    val favorites = state.sharedFavorites().filter { it.kind != FavoriteKind.LocalMedia || it.target in byPath }
    val proLocked = stringResource(Res.string.pro_locked_toast)

    // As on Android: a video brings the other videos of its folder, a song of the Music tab the favorites' queue.
    fun play(start: FavoriteItem, queue: List<FavoriteItem> = emptyList()) {
        val list = queue.ifEmpty { listOf(start) }
        val onlineInQueue = start.kind == FavoriteKind.NetworkSong || list.any { it.kind == FavoriteKind.NetworkSong }
        if (onlineInQueue) {
            val resolved = list.mapNotNull { item ->
                when (item.kind) {
                    FavoriteKind.LocalMedia -> byPath[item.target]?.toIosTrack()?.let { item.key to it }
                    FavoriteKind.NetworkSong -> state.networkFavoriteTrack(item)?.let { item.key to it }
                    else -> null
                }
            }
            val index = resolved.indexOfFirst { it.first == start.key }
            if (index < 0) return
            state.playQueue(resolved.map { it.second }, index)
            onOpenPlayer()
            return
        }
        val media = byPath[start.target] ?: return
        state.open(media, queue.mapNotNull { byPath[it.target] })
        onOpenPlayer()
    }

    FavoritesScreen(
        favorites = favorites,
        library = state.toSharedLibrary(),
        fileLayout = state.layout.layoutFor(ViewPage.Home),
        privateKeys = emptySet(),
        onBack = onBack,
        onOpenFavorite = onOpenFavorite,
        onPlayMusicQueue = { queue, start -> play(start, queue) },
        onSetFavorite = { item, favorite ->
            if (item.kind == FavoriteKind.LocalMedia) {
                byPath[item.target]?.let {
                    if (state.collections.isFavorite(it.fileName) != favorite) state.toggleFavorite(it)
                }
            } else {
                state.collections.setItem(item, favorite)
            }
        },
        onSetPrivate = { item, hide ->
            if (hide) {
                if (!state.proUnlocked) {
                    state.toast = IosToast(proLocked)
                } else if (item.kind == FavoriteKind.LocalFolder) {
                    state.hideFolder(item.target)
                } else if (item.kind == FavoriteKind.LocalMedia) {
                    byPath[item.target]?.let(state::hideMedia)
                }
            }
        },
        canSetPrivate = { it.kind == FavoriteKind.LocalMedia || it.kind == FavoriteKind.LocalFolder },
    )
}

/** The shared play history page: imported files and the network addresses that can be opened again. */
@Composable
fun IosHistoryScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val byPath = state.library.associateBy { it.uri }
    val byName = state.library.associateBy { it.fileName }
    val streams = state.history.streamEntries
    val streamByUrl = streams.associateBy { it.uri }
    val onlineByUri = streams.filter { it.siteKey.isNotEmpty() && it.itemId.isNotEmpty() }.associateBy { it.uri }
    val localRecords = state.history.entries.mapNotNull { recent ->
        val media = byName[recent.uri] ?: return@mapNotNull null
        ListenRecord(
            uri = media.uri,
            title = media.title,
            artist = media.artist,
            count = recent.listenCount,
            lastOpenedAt = recent.updatedAt,
            isVideo = media.isVideo,
        )
    }

    val records = localRecords + streams.map { it.toListenRecord() }

    fun queueItem(entry: MediaEntry): PlayerItem? {
        byPath[entry.uri]?.toIosTrack()?.let { return it }
        onlineByUri[entry.uri]?.let { recent ->
            val favorite = FavoriteItem(
                kind = FavoriteKind.NetworkSong,
                name = recent.title,
                target = recent.itemId,
                thumbnailUri = recent.artwork,
                siteKey = recent.siteKey,
                artist = recent.artist,
                extra = recent.extra,
            )
            return state.networkFavoriteTrack(favorite)
        }
        return streamByUrl[entry.uri]?.let { state.historyTrack(it.uri, it.title, it.isVideo, it.artist) }
    }

    fun play(start: MediaEntry, queue: List<MediaEntry>) {
        val media = byPath[start.uri]
        // A queue of files only keeps the library's own handling (folder siblings for videos, start speed).
        if (media != null && queue.all { it.uri in byPath }) {
            val position = state.history.localPosition(media.fileName)
            state.open(media, explicitStartMs = position)
        } else {
            val items = queue.ifEmpty { listOf(start) }.mapNotNull { entry -> queueItem(entry)?.let { entry.uri to it } }
            val index = items.indexOfFirst { it.first == start.uri }
            if (index < 0) return
            val position = if (media != null) {
                state.history.localPosition(media.fileName)
            } else {
                streamByUrl[start.uri]?.positionMs ?: 0L
            }
            // Only videos resume; music starts from the beginning.
            val resume = items[index].second.isVideo && state.playbackSettings.resumePlayback
            state.playQueue(items.map { it.second }, index, if (resume) position else 0L)
        }
        onOpenPlayer()
    }

    ListenHistoryScreen(
        records = records,
        library = state.toSharedLibrary(),
        fileLayout = state.layout.layoutFor(ViewPage.ListenHistory),
        view = state.layout.listenHistoryView,
        onViewChange = { state.updateLayout(state.layout.withView(ViewPage.ListenHistory, it)) },
        onBack = onBack,
        onPlay = { entry -> play(entry, emptyList()) },
        onPlayMusicQueue = { queue, start -> play(start, queue) },
        onRemove = { uri ->
            state.history.remove(uri)
            byPath[uri]?.let {
                state.history.removeLocal(it.fileName)
            }
        },
        onClear = { video ->
            state.history.clear(video)
        },
    )
}

/** The shared playlists page: imported files plus songs of music sources imported from a URL. */
@Composable
fun IosPlaylistsScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenFavoriteSheet: (FavoriteItem) -> Unit = {},
) {
    val byName = state.library.associateBy { it.fileName }
    // For display only: covers need the path, search needs the tags; deleted files are not shown.
    val playlists = state.collections.sharedPlaylists.map { playlist ->
        playlist.copy(
            songs = playlist.songs.mapNotNull { song ->
                if (song.kind == FavoriteKind.LocalMedia) {
                    byName[song.target]?.let {
                        song.copy(target = it.uri, name = it.title, artist = it.artist, isVideo = it.isVideo)
                    }
                } else {
                    song
                }
            },
        )
    }
    val defaultImportName = stringResource(Res.string.playlist_import_default_name)
    val importer = remember(state, defaultImportName) { IosPlaylistImport(state, defaultImportName) }
    val alertScope = rememberCoroutineScope()
    PlaylistsScreen(
        playlists = playlists,
        fileLayout = state.layout.layoutFor(ViewPage.Playlists),
        view = state.layout.playlistsView,
        onViewChange = { state.updateLayout(state.layout.withView(ViewPage.Playlists, it)) },
        onBack = onBack,
        onOpen = { onOpenPlaylist(it.id) },
        onCreate = { onOpenPlaylist(state.collections.createPlaylist(it).id) },
        importer = importer,
        onImported = { result ->
            val playlist = state.collections.addPlaylist(result.name, result.coverUrl, result.songs, result.sourceUrl)
            alertScope.launch {
                state.toast = IosToast(getString(Res.string.playlists_import_done, playlist.songs.size))
            }
        },
        onRefresh = { playlist, result ->
            when (result) {
                is PlaylistImportResult.Success -> {
                    val updated = state.collections.refreshPlaylist(
                        playlist.id, result.coverUrl, result.songs, result.sourceUrl,
                    )
                    val count = updated?.songs?.count { it.kind == FavoriteKind.NetworkSong } ?: result.songs.size
                    alertScope.launch {
                        state.toast = IosToast(getString(Res.string.playlists_import_done, count))
                    }
                }
                is PlaylistImportResult.Failed -> {
                    val message = when (result.reason) {
                        PlaylistImportFailure.NoLink -> Res.string.playlists_import_no_link
                        PlaylistImportFailure.NoSource -> Res.string.playlists_import_no_source
                        PlaylistImportFailure.NoSongs -> Res.string.playlists_import_no_songs
                    }
                    alertScope.launch {
                        state.toast = IosToast(getString(message))
                    }
                }
            }
        },
        onRename = state.collections::renamePlaylist,
        onDelete = state.collections::deletePlaylist,
        favoriteSheets = state.sharedFavorites().filter { it.kind == FavoriteKind.DiscoverSheet },
        onOpenFavoriteSheet = onOpenFavoriteSheet,
    )
}

/** The shared playlist page over the local files, with the same 导入 sheet as Android. */
@Composable
fun IosPlaylistDetailScreen(
    state: IosAppState,
    playlistId: Long,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val addScope = rememberCoroutineScope()
    val byName = state.library.associateBy { it.fileName }
    val byPath = state.library.associateBy { it.uri }
    // As on the playlists page: local songs point at paths for covers and tags, and deleted files are not shown;
    // songs of a music source are kept as they are.
    val playlist = state.collections.sharedPlaylists.firstOrNull { it.id == playlistId }?.let { stored ->
        stored.copy(
            songs = stored.songs.mapNotNull { song ->
                if (song.kind == FavoriteKind.LocalMedia) {
                    byName[song.target]?.let {
                        song.copy(target = it.uri, name = it.title, artist = it.artist, isVideo = it.isVideo)
                    }
                } else {
                    song
                }
            },
        )
    }

    fun resolveTrack(item: FavoriteItem): Pair<String, PlayerItem>? {
        val track = when (item.kind) {
            FavoriteKind.LocalMedia -> byPath[item.target]?.toIosTrack()
            FavoriteKind.NetworkSong -> state.networkFavoriteTrack(item)
            else -> null
        } ?: return null
        return item.key to track
    }

    fun play(queue: List<FavoriteItem>, start: FavoriteItem, restart: Boolean = false) {
        val resolved = queue.mapNotNull { resolveTrack(it) }
        val index = resolved.indexOfFirst { it.first == start.key }
        if (index < 0) return
        state.playQueue(resolved.map { it.second }, index, restart = restart)
    }

    PlaylistDetailScreen(
        playlist = playlist,
        library = state.toSharedLibrary(),
        onBack = onBack,
        onPlay = { queue, start ->
            play(queue, start)
            onOpenPlayer()
        },
        onNewQueue = { queue -> queue.firstOrNull()?.let { play(queue, it, restart = true) } },
        onPlayNext = { item ->
            if (item.kind == FavoriteKind.NetworkSong) {
                state.networkFavoriteTrack(item)?.let { track -> state.playback.playNext(listOf(track)) }
            }
        },
        canPlayNext = { it.kind == FavoriteKind.NetworkSong },
        onRemoveSong = removeSong@{ key ->
            val shown = playlist?.songs?.firstOrNull { it.key == key } ?: return@removeSong
            if (shown.kind == FavoriteKind.LocalMedia) {
                // The displayed key holds the path; the store is keyed by file name.
                byPath[shown.target]?.let {
                    state.collections.removePlaylistSong(playlistId, state.collections.localFileKey(it.fileName))
                }
            } else {
                state.collections.removePlaylistSong(playlistId, key)
            }
        },
        importSheet = { show, sheetBackdrop, dismiss ->
            val displayedSongs = playlist?.songs.orEmpty()
            PlaylistAddSheet(
                show = show,
                onDismiss = dismiss,
                backdrop = sheetBackdrop,
                library = state.toSharedLibrary(),
                favorites = state.sharedFavorites(),
                sources = AudioSources.list(state.network.subscriptions.entries),
                existingKeys = displayedSongs.mapTo(HashSet()) { it.key },
                onAdd = { picked ->
                    dismiss()
                    val mapped = picked.map { item ->
                        if (item.kind == FavoriteKind.LocalMedia) {
                            val media = byPath[item.target] ?: state.library.firstOrNull { it.uri == item.target }
                            item.copy(target = media?.fileName ?: item.target, name = media?.title ?: item.name)
                        } else {
                            item
                        }
                    }
                    val stored = state.collections.sharedPlaylists.firstOrNull { it.id == playlistId }?.songs.orEmpty()
                    val known = stored.mapTo(HashSet()) { it.key }
                    val fresh = mapped.count { known.add(it.key) }
                    state.collections.addSongsToPlaylist(playlistId, mapped)
                    addScope.launch { state.toast = IosToast(getString(Res.string.playlists_add_done, fresh)) }
                },
            )
        },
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
    target: MediaEntry?,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onAddToPlaylist: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit,
) {
    val renameFailed = stringResource(Res.string.ios_rename_failed)
    val proLocked = stringResource(Res.string.pro_locked_toast)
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
        onPrivateChange = { checked ->
            if (checked && target != null) {
                if (state.proUnlocked) {
                    state.hideMedia(target)
                    onDismiss()
                } else {
                    state.toast = IosToast(proLocked)
                }
            }
        },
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
    song: FavoriteItem?,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
) {
    // The sheet keeps showing this song's marks while it animates out.
    var shown by remember { mutableStateOf(song) }
    if (song != null && song != shown) shown = song
    var creatingFor by remember { mutableStateOf<FavoriteItem?>(null) }
    PlaylistPickSheet(
        show = song != null,
        onDismiss = onDismiss,
        backdrop = backdrop,
        playlists = state.collections.sharedPlaylists,
        key = { it.id },
        name = { it.name },
        songCount = { it.songs.size },
        holdsSong = { playlist ->
            shown?.let { item -> playlist.songs.any { it.key == item.key } } == true
        },
        onPick = { playlist ->
            song?.let { state.collections.addFavoriteToPlaylist(playlist.id, it) }
            onDismiss()
        },
        onCreate = {
            creatingFor = song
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
                state.collections.addFavoriteToPlaylist(state.collections.createPlaylist(name).id, it)
            }
            creatingFor = null
        },
    )
}
