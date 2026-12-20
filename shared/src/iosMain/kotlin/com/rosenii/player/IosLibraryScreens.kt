package com.rosenii.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.LocalRecent
import com.rosenii.player.library.LocalRecents
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.resources.*
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.SortKey
import com.rosenii.player.ui.musicEffective
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun sortMedia(items: List<LocalMedia>, view: PageView, recents: List<LocalRecent>): List<LocalMedia> {
    val sorted = when (view.sort) {
        SortKey.Name -> items.sortedBy { it.title.lowercase() }
        SortKey.AddedDate -> items.sortedBy { it.addedAtMs }
        SortKey.OpenDate -> items.sortedBy { item -> recents.firstOrNull { it.fileName == item.fileName }?.playedAtMs ?: 0L }
        SortKey.PlayCount -> items.sortedBy { item -> recents.firstOrNull { it.fileName == item.fileName }?.listenCount ?: 0 }
        SortKey.Default -> items.sortedBy { it.addedAtMs }
    }
    return if (view.ascending) sorted else sorted.reversed()
}

private fun matchesQuery(media: LocalMedia, query: String): Boolean {
    val text = query.trim()
    if (text.isEmpty()) return true
    return media.title.contains(text, ignoreCase = true) ||
        media.artist?.contains(text, ignoreCase = true) == true ||
        media.album?.contains(text, ignoreCase = true) == true ||
        media.folder.contains(text, ignoreCase = true) ||
        media.fileName.contains(text, ignoreCase = true)
}

@Composable
private fun EmptyCard(text: String, summary: String? = null) {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        BasicComponent(title = text, summary = summary)
    }
}

/** Home: recently played, favorites, recently added and the library entry points. */
@Composable
fun IosHomePage(
    state: IosAppState,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onOpenPlayer: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenBrowse: (LibraryKind) -> Unit,
    onMore: (LocalMedia) -> Unit,
) {
    val layout = state.layout
    val library = state.library
    val byName = remember(library) { library.associateBy { it.fileName } }
    val play: (LocalMedia, List<LocalMedia>, Long?) -> Unit = { media, source, start ->
        state.play(media, source, explicitStartMs = start)
        onOpenPlayer()
    }

    PageList(listState, scrollBehavior, contentPadding) {
        if (library.isEmpty()) {
            item(key = "home-empty") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp).padding(bottom = 12.dp)) {
                    BasicComponent(
                        title = stringResource(Res.string.media_empty),
                        summary = stringResource(Res.string.media_empty_summary),
                    )
                }
            }
        }

        if (layout.homeRecentLimit > 0) {
            item(key = "home-recent-title") { SmallTitle(text = stringResource(Res.string.home_recent_title)) }
            val rows = state.recents.mapNotNull { recent -> byName[recent.fileName]?.let { it to recent } }
            if (rows.isEmpty()) {
                item(key = "home-recent-empty") {
                    EmptyCard(stringResource(Res.string.home_recent_empty), stringResource(Res.string.home_recent_empty_summary))
                }
            } else {
                val shown = rows.take(layout.homeRecentLimit)
                val source = shown.map { it.first }
                items(shown, key = { "recent-${it.first.fileName}" }) { (media, recent) ->
                    IosMediaRow(
                        media = media,
                        summary = mediaSummary(media, includePosition = recent.positionMs),
                        favorite = state.collections.isFavorite(media.fileName),
                        onPlay = { play(media, source, recent.positionMs) },
                        onToggleFavorite = { state.toggleFavorite(media) },
                        onMore = { onMore(media) },
                    )
                }
            }
        }

        if (layout.homeFavoritesLimit > 0) {
            item(key = "home-fav-title") { SmallTitle(text = stringResource(Res.string.home_favorites)) }
            val favorites = state.favoriteTracks()
            if (favorites.isEmpty()) {
                item(key = "home-fav-empty") {
                    EmptyCard(stringResource(Res.string.home_favorites_empty), stringResource(Res.string.home_favorites_empty_summary))
                }
            } else {
                val shown = favorites.take(layout.homeFavoritesLimit)
                items(shown, key = { "fav-${it.fileName}" }) { media ->
                    IosMediaRow(
                        media = media,
                        summary = mediaSummary(media),
                        favorite = true,
                        onPlay = { play(media, shown, null) },
                        onToggleFavorite = { state.toggleFavorite(media) },
                        onMore = { onMore(media) },
                    )
                }
                if (favorites.size > shown.size) {
                    item(key = "home-fav-all") {
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                            TextButton(text = stringResource(Res.string.favorites_title), onClick = onOpenFavorites)
                        }
                    }
                }
            }
        }

        if (layout.homeAddedLimit > 0) {
            item(key = "home-added-title") { SmallTitle(text = stringResource(Res.string.home_recent_added)) }
            val added = library.take(layout.homeAddedLimit)
            if (added.isEmpty()) {
                item(key = "home-added-empty") {
                    EmptyCard(stringResource(Res.string.media_empty), stringResource(Res.string.media_empty_summary))
                }
            } else {
                items(added, key = { "added-${it.fileName}" }) { media ->
                    IosMediaRow(
                        media = media,
                        summary = mediaSummary(media),
                        favorite = state.collections.isFavorite(media.fileName),
                        onPlay = { play(media, added, null) },
                        onToggleFavorite = { state.toggleFavorite(media) },
                        onMore = { onMore(media) },
                    )
                }
            }
        }

        if (layout.homeLibraryVisible) {
            item(key = "home-library-title") { SmallTitle(text = stringResource(Res.string.home_library)) }
            item(key = "home-library") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    val videos = library.filter { it.isVideo }
                    val music = library.filter { !it.isVideo }
                    BasicComponent(
                        title = stringResource(Res.string.browse_videos),
                        summary = stringResource(Res.string.ios_library_stats, videos.size, formatFileSize(videos.sumOf { it.sizeBytes })),
                        onClick = { onOpenBrowse(LibraryKind.Videos) },
                    )
                    BasicComponent(
                        title = stringResource(Res.string.browse_music),
                        summary = stringResource(Res.string.ios_library_stats, music.size, formatFileSize(music.sumOf { it.sizeBytes })),
                        onClick = { onOpenBrowse(LibraryKind.Music) },
                    )
                    BasicComponent(
                        title = stringResource(Res.string.browse_folders),
                        summary = stringResource(Res.string.ios_library_stats, library.map { it.folder }.distinct().size, formatFileSize(library.sumOf { it.sizeBytes })),
                        onClick = { onOpenBrowse(LibraryKind.Folders) },
                    )
                    BasicComponent(
                        title = stringResource(Res.string.playlists_title),
                        summary = state.collections.playlists.firstOrNull()?.name ?: stringResource(Res.string.playlists_empty),
                        onClick = onOpenPlaylists,
                    )
                    BasicComponent(
                        title = stringResource(Res.string.listen_history_title),
                        summary = state.recents.firstOrNull()?.let { byName[it.fileName]?.title } ?: stringResource(Res.string.listen_history_empty),
                        onClick = onOpenHistory,
                    )
                }
            }
        }
    }
}

/** Media: Videos / Music / Folders with inline search, folder navigation and sorting from the top bar. */
@Composable
fun IosBrowsePage(
    state: IosAppState,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    onOpenPlayer: () -> Unit,
    onMore: (LocalMedia) -> Unit,
) {
    val kinds = listOf(LibraryKind.Videos, LibraryKind.Music, LibraryKind.Folders)
    val labels = listOf(
        stringResource(Res.string.browse_videos),
        stringResource(Res.string.browse_music),
        stringResource(Res.string.browse_folders),
    )
    var query by rememberSaveable { mutableStateOf("") }
    var openFolder by remember(state.browseKind) { mutableStateOf<String?>(null) }
    val kind = state.browseKind
    val base = when (kind) {
        LibraryKind.Music -> state.library.filter { !it.isVideo }
        LibraryKind.Folders -> state.library
        else -> state.library.filter { it.isVideo }
    }.filter { matchesQuery(it, query) }
    val view = state.layout.view(
        when (kind) {
            LibraryKind.Music -> com.rosenii.player.ui.ViewPage.Music
            LibraryKind.Folders -> com.rosenii.player.ui.ViewPage.Folders
            else -> com.rosenii.player.ui.ViewPage.Videos
        },
    ).let { if (kind == LibraryKind.Music) it.musicEffective() else it }
    val sorted = sortMedia(base, view, state.recents)
    val shown = if (kind == LibraryKind.Folders && openFolder != null) sorted.filter { it.folder == openFolder } else sorted

    PageList(listState, scrollBehavior, contentPadding) {
        item(key = "browse-tabs") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                GlassSegmentedTabRow(
                    tabs = labels,
                    selectedIndex = kinds.indexOf(kind).coerceAtLeast(0),
                    onSelect = { index ->
                        openFolder = null
                        state.browseKind = kinds.getOrElse(index) { LibraryKind.Videos }
                    },
                    backdrop = backdrop,
                    surfaceAlpha = 1f,
                )
            }
        }
        item(key = "browse-search") {
            TextField(
                value = query,
                onValueChange = { query = it },
                label = stringResource(Res.string.ios_search_hint),
                singleLine = true,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(top = 12.dp),
            )
        }
        if (kind == LibraryKind.Folders && openFolder != null) {
            item(key = "browse-folder-back") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                    BasicComponent(
                        title = stringResource(Res.string.player_back),
                        summary = openFolder?.substringAfterLast('/')?.ifEmpty { "Media" },
                        onClick = { openFolder = null },
                    )
                }
            }
        }
        item(key = "browse-spacer") { Spacer(Modifier.height(12.dp)) }

        if (kind == LibraryKind.Folders && openFolder == null) {
            val folders = sorted.groupBy { it.folder }.toList().sortedBy { (folder, _) ->
                folder.substringAfterLast('/').lowercase()
            }
            if (folders.isEmpty()) {
                item(key = "browse-empty") { EmptyCard(stringResource(Res.string.ios_browse_empty)) }
            } else {
                items(folders, key = { "folder-${it.first}" }) { (folder, entries) ->
                    val name = folder.substringAfterLast('/').ifEmpty { "Media" }
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                        BasicComponent(
                            title = name,
                            summary = stringResource(
                                Res.string.ios_library_stats,
                                entries.size,
                                formatFileSize(entries.sumOf { it.sizeBytes }),
                            ),
                            onClick = { openFolder = folder },
                        )
                    }
                }
            }
        } else if (shown.isEmpty()) {
            item(key = "browse-empty") { EmptyCard(stringResource(Res.string.ios_browse_empty)) }
        } else {
            val queue = shown
            items(shown, key = { "${kind.name}-${it.fileName}" }) { media ->
                IosMediaRow(
                    media = media,
                    summary = mediaSummary(media),
                    favorite = state.collections.isFavorite(media.fileName),
                    onPlay = {
                        state.play(media, queue, explicitStartMs = null)
                        onOpenPlayer()
                    },
                    onToggleFavorite = { state.toggleFavorite(media) },
                    onMore = { onMore(media) },
                )
            }
        }
    }
}

/** All favorites in two tabs: Songs and Videos. */
@Composable
fun IosFavoritesScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onMore: (LocalMedia) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val favorites = state.favoriteTracks()
    val shown = favorites.filter { if (tab == 0) !it.isVideo else it.isVideo }
    IosSubPage(title = stringResource(Res.string.favorites_title), onBack = onBack) { padding, backdrop, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            item(key = "fav-tabs") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                    GlassSegmentedTabRow(
                        tabs = listOf(stringResource(Res.string.favorites_sub_songs), stringResource(Res.string.browse_videos)),
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        backdrop = backdrop,
                        surfaceAlpha = 1f,
                    )
                }
            }
            item(key = "fav-spacer") { Spacer(Modifier.height(12.dp)) }
            if (shown.isEmpty()) {
                item(key = "fav-empty") { EmptyCard(stringResource(Res.string.favorites_tab_empty)) }
            } else {
                items(shown, key = { "fav-${it.fileName}" }) { media ->
                    IosMediaRow(
                        media = media,
                        summary = mediaSummary(media),
                        favorite = true,
                        onPlay = {
                            state.play(media, shown)
                            onOpenPlayer()
                        },
                        onToggleFavorite = { state.toggleFavorite(media) },
                        onMore = { onMore(media) },
                    )
                }
            }
        }
    }
}

/** Play history with listen counts and per-side clearing. */
@Composable
fun IosHistoryScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onMore: (LocalMedia) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val byName = remember(state.library) { state.library.associateBy { it.fileName } }
    val rows = state.recents.mapNotNull { recent -> byName[recent.fileName]?.let { it to recent } }
        .filter { (media, _) -> if (tab == 0) !media.isVideo else media.isVideo }
    val shown = rows.map { it.first }
    IosSubPage(title = stringResource(Res.string.listen_history_title), onBack = onBack) { padding, backdrop, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            item(key = "history-tabs") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                    GlassSegmentedTabRow(
                        tabs = listOf(stringResource(Res.string.browse_music), stringResource(Res.string.browse_videos)),
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        backdrop = backdrop,
                        surfaceAlpha = 1f,
                    )
                }
            }
            if (rows.isNotEmpty()) {
                item(key = "history-clear") {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(top = 8.dp)) {
                        TextButton(
                            text = stringResource(if (tab == 0) Res.string.play_history_clear_music else Res.string.play_history_clear_video),
                            onClick = { confirmClear = true },
                        )
                    }
                }
            }
            item(key = "history-spacer") { Spacer(Modifier.height(4.dp)) }
            if (rows.isEmpty()) {
                item(key = "history-empty") {
                    EmptyCard(
                        stringResource(if (tab == 0) Res.string.listen_history_empty else Res.string.play_history_empty_videos),
                    )
                }
            } else {
                items(rows, key = { "history-${it.first.fileName}" }) { (media, recent) ->
                    val summary = if (media.isVideo) {
                        mediaSummary(media, includePosition = recent.positionMs)
                    } else {
                        mediaSummary(media, includePosition = recent.positionMs) + " · " +
                            stringResource(Res.string.ios_listen_count, recent.listenCount)
                    }
                    IosMediaRow(
                        media = media,
                        summary = summary,
                        favorite = state.collections.isFavorite(media.fileName),
                        onPlay = {
                            state.play(media, shown, explicitStartMs = recent.positionMs)
                            onOpenPlayer()
                        },
                        onToggleFavorite = { state.toggleFavorite(media) },
                        onMore = { onMore(media) },
                    )
                }
            }
        }
        GlassDialog(
            material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
            stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
            show = confirmClear,
            onDismissRequest = { confirmClear = false },
            backdrop = backdrop,
            title = stringResource(if (tab == 0) Res.string.play_history_clear_music else Res.string.play_history_clear_video),
            summary = stringResource(if (tab == 0) Res.string.play_history_clear_music_summary else Res.string.play_history_clear_video_summary),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { confirmClear = false }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        val wantVideo = tab == 1
                        LocalRecents.clearWhere(state.store) { recent ->
                            val isVideo = byName[recent.fileName]?.isVideo ?: (LocalMediaTypes.isVideo(recent.fileName) == true)
                            isVideo == wantVideo
                        }
                        state.updateRecents()
                        confirmClear = false
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(Res.string.settings_net_music_cache_clear_action), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** All playlists, newest first, with a create action. */
@Composable
fun IosPlaylistsScreen(
    state: IosAppState,
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
) {
    var showCreate by remember { mutableStateOf(false) }
    IosSubPage(title = stringResource(Res.string.playlists_title), onBack = onBack) { padding, backdrop, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            item(key = "playlists-new") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp).padding(bottom = 12.dp)) {
                    BasicComponent(
                        title = stringResource(Res.string.playlists_create),
                        onClick = { showCreate = true },
                    )
                }
            }
            val playlists = state.collections.playlists
            if (playlists.isEmpty()) {
                item(key = "playlists-empty") {
                    EmptyCard(stringResource(Res.string.playlists_empty), stringResource(Res.string.playlists_empty_summary))
                }
            } else {
                items(playlists, key = { "playlist-${it.id}" }) { playlist ->
                    val media = state.mediaFor(playlist.fileNames)
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                        BasicComponent(
                            title = playlist.name,
                            summary = stringResource(Res.string.playlists_songs) + ": " + media.size + " · " +
                                com.rosenii.player.ui.formatDuration(media.sumOf { it.durationMs }),
                            onClick = { onOpenPlaylist(playlist.id) },
                        )
                    }
                }
            }
        }
        IosPlaylistNameDialog(
            show = showCreate,
            title = stringResource(Res.string.playlists_create),
            initial = "",
            confirmText = stringResource(Res.string.playlists_create_confirm),
            backdrop = backdrop,
            onDismiss = { showCreate = false },
            onConfirm = { name ->
                val playlist = state.collections.createPlaylist(name, nowMs())
                showCreate = false
                onOpenPlaylist(playlist.id)
            },
        )
    }
}

/** One playlist: play all, rename, delete and remove individual songs. */
@Composable
fun IosPlaylistDetailScreen(
    state: IosAppState,
    playlistId: Long,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onMore: (LocalMedia) -> Unit,
) {
    val playlist = state.collections.playlists.firstOrNull { it.id == playlistId }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    if (playlist == null) {
        IosSubPage(title = stringResource(Res.string.playlists_title), onBack = onBack) { padding, _, listState, scrollBehavior ->
            PageList(listState, scrollBehavior, padding) {
                item { EmptyCard(stringResource(Res.string.playlists_empty)) }
            }
        }
        return
    }
    val tracks = state.mediaFor(playlist.fileNames)
    IosSubPage(title = playlist.name, onBack = onBack) { padding, backdrop, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            item(key = "playlist-actions") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp).padding(bottom = 12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = stringResource(Res.string.library_play_all),
                            onClick = {
                                val first = tracks.firstOrNull()
                                if (first != null) {
                                    state.play(first, tracks)
                                    onOpenPlayer()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(Res.string.playlists_rename),
                            onClick = { showRename = true },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(Res.string.playlists_delete),
                            onClick = { showDelete = true },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (tracks.isEmpty()) {
                item(key = "playlist-empty") { EmptyCard(stringResource(Res.string.ios_playlist_empty)) }
            } else {
                items(tracks, key = { "playlist-song-${it.fileName}" }) { media ->
                    IosMediaRow(
                        media = media,
                        summary = mediaSummary(media),
                        favorite = state.collections.isFavorite(media.fileName),
                        onPlay = {
                            state.play(media, tracks)
                            onOpenPlayer()
                        },
                        onToggleFavorite = { state.toggleFavorite(media) },
                        onMore = { state.collections.removeFromPlaylist(playlist.id, media.fileName, nowMs()) },
                        moreLabel = "✕",
                    )
                }
            }
        }
        IosPlaylistNameDialog(
            show = showRename,
            title = stringResource(Res.string.playlists_rename),
            initial = playlist.name,
            confirmText = stringResource(Res.string.playlists_rename),
            backdrop = backdrop,
            onDismiss = { showRename = false },
            onConfirm = { name ->
                state.collections.renamePlaylist(playlist.id, name, nowMs())
                showRename = false
            },
        )
        GlassDialog(
            material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
            stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
            show = showDelete,
            onDismissRequest = { showDelete = false },
            backdrop = backdrop,
            title = stringResource(Res.string.playlists_delete),
            summary = stringResource(Res.string.playlists_delete_summary, playlist.name),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { showDelete = false }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        state.collections.deletePlaylist(playlist.id)
                        showDelete = false
                        onBack()
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(Res.string.media_delete), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** A small modal with one text field: create a playlist or rename one. */
@Composable
fun IosPlaylistNameDialog(
    show: Boolean,
    title: String,
    initial: String,
    confirmText: String,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(show, initial) { mutableStateOf(initial) }
    GlassDialog(
        material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = title,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(Res.string.playlists_name),
                singleLine = true,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = { onConfirm(name) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = name.isNotBlank(),
                ) {
                    Text(text = confirmText, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** Overflow actions for one library file. */
@Composable
fun IosMediaActionsSheet(
    target: LocalMedia?,
    backdrop: Backdrop,
    favorite: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: (LocalMedia) -> Unit,
    onAddToPlaylist: (LocalMedia) -> Unit,
    onToggleFavorite: (LocalMedia) -> Unit,
    onRename: (LocalMedia) -> Unit,
    onDelete: (LocalMedia) -> Unit,
) {
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = target != null,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = target?.title ?: "",
    ) {
        val media = target
        if (media != null) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Card {
                    BasicComponent(
                        title = stringResource(Res.string.library_play_next),
                        onClick = {
                            onDismiss()
                            onPlayNext(media)
                        },
                    )
                    BasicComponent(
                        title = stringResource(Res.string.ios_add_to_playlist),
                        onClick = {
                            onDismiss()
                            onAddToPlaylist(media)
                        },
                    )
                    BasicComponent(
                        title = stringResource(if (favorite) Res.string.ios_favorite_remove else Res.string.manage_favorite),
                        onClick = {
                            onDismiss()
                            onToggleFavorite(media)
                        },
                    )
                    BasicComponent(
                        title = stringResource(Res.string.media_rename_title),
                        onClick = {
                            onDismiss()
                            onRename(media)
                        },
                    )
                    BasicComponent(
                        title = stringResource(Res.string.media_delete),
                        onClick = {
                            onDismiss()
                            onDelete(media)
                        },
                    )
                }
            }
        }
    }
}

/** Picks an existing playlist or creates a new one for the selected song. */
@Composable
fun IosPlaylistPickerSheet(
    show: Boolean,
    playlists: List<LocalPlaylist>,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onPick: (LocalPlaylist) -> Unit,
    onCreate: () -> Unit,
) {
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.ios_add_to_playlist),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Card {
                if (playlists.isEmpty()) {
                    BasicComponent(
                        title = stringResource(Res.string.playlists_pick_empty),
                    )
                } else {
                    playlists.forEach { playlist ->
                        BasicComponent(
                            title = playlist.name,
                            summary = stringResource(Res.string.playlists_songs) + ": " + playlist.fileNames.size,
                            onClick = {
                                onDismiss()
                                onPick(playlist)
                            },
                        )
                    }
                }
                BasicComponent(
                    title = stringResource(Res.string.playlists_create),
                    onClick = {
                        onDismiss()
                        onCreate()
                    },
                )
            }
        }
    }
}

/** Rename dialog of a library file. [onRename] returns false when the name is taken. */
@Composable
fun IosRenameDialog(
    target: LocalMedia?,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onRename: (LocalMedia, String) -> Boolean,
) {
    var text by remember(target?.fileName) { mutableStateOf(target?.fileName ?: "") }
    var failed by remember(target?.fileName) { mutableStateOf(false) }
    GlassDialog(
        material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
        show = target != null,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.media_rename_title),
    ) {
        val media = target
        if (media != null) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        failed = false
                    },
                    label = stringResource(Res.string.media_rename_label),
                    singleLine = true,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                if (failed) {
                    Text(
                        text = stringResource(Res.string.ios_rename_failed),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = { if (onRename(media, text)) onDismiss() else failed = true },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                        enabled = text.isNotBlank(),
                    ) {
                        Text(text = stringResource(Res.string.action_confirm), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }
}

/** Sort + ascending choice for the current page; writes back through [onApply]. */
@Composable
fun IosSortSheet(
    show: Boolean,
    backdrop: Backdrop,
    view: PageView,
    onDismiss: () -> Unit,
    onApply: (PageView) -> Unit,
) {
    val keys = listOf(SortKey.Default, SortKey.Name, SortKey.AddedDate, SortKey.OpenDate)
    val labels = listOf(
        stringResource(Res.string.ios_sort_default),
        stringResource(Res.string.ios_sort_name),
        stringResource(Res.string.sort_added),
        stringResource(Res.string.sort_opened),
    )
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.ios_sort_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Card {
                top.yukonga.miuix.kmp.glass.GlassDropdownPreference(
                    title = stringResource(Res.string.sort_by),
                    items = labels,
                    selectedIndex = keys.indexOf(view.sort).coerceAtLeast(0),
                    onSelectedIndexChange = { onApply(view.copy(sort = keys.getOrElse(it) { SortKey.Default })) },
                    backdrop = backdrop,
                )
                top.yukonga.miuix.kmp.preference.SwitchPreference(
                    title = stringResource(Res.string.ios_sort_ascending),
                    checked = view.ascending,
                    onCheckedChange = { onApply(view.copy(ascending = it)) },
                )
            }
        }
    }
}
