package com.rosenii.player.ui.pages

import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.rememberSettingsStore
import com.rosenii.player.resources.*
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.network.CachedMusicSong
import com.rosenii.player.network.DownloadKind
import com.rosenii.player.network.VideoDownloadState
import com.rosenii.player.network.VideoDownloadTask
import com.rosenii.player.ui.CoverPlaceholder
import com.rosenii.player.ui.LocalMusicCache
import com.rosenii.player.ui.LocalVideoDownloads
import com.rosenii.player.ui.RemoteImage
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.MediaArtwork
import com.rosenii.player.ui.MediaRowCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.SortKey
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Settings → Advanced → Cache and downloads. Like the favorites page it is a glass tab row under the top bar:
 * "Downloads" lists the network videos that are saved or being saved (tap plays, a failed one retries), "Cache" lists
 * the network music in the song cache (tap replays it, long-press edits or deletes it). Both use the app's own media
 * cards with a cover and a delete icon at the end; the top bar has the usual Search and Sort buttons.
 */
@Composable
fun CacheDownloadsScreen(
    onBack: () -> Unit,
    onPlayDownload: (uri: String, title: String) -> Unit,
    onPlayCached: (CachedMusicSong) -> Unit,
    initialTab: Int = 0,
    onPlayAudio: (uri: String, title: String) -> Unit = onPlayDownload,
    onOpenFile: (uri: String, title: String) -> Unit = { _, _ -> },
    /** Formats a byte count for the rows (Android: Formatter; iOS: the shared formatter). */
    formatSize: (Long) -> String = ::formatFileSize,
    /** A short message for the platform's toast. */
    onMessage: (String) -> Unit = {},
) {
    val downloadsApi = LocalVideoDownloads.current
    val musicCache = LocalMusicCache.current
    val scope = rememberCoroutineScope()
    var tabIndex by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    // Sort choice of this page (remembered between visits).
    val store = rememberSettingsStore()
    var view by remember { mutableStateOf(PageView.decode(store.getString(VIEW_PREF, null))) }
    var showSortMenu by remember { mutableStateOf(false) }
    val sortAnchor = rememberGlassPopupAnchor()
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val searchList = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    // ---- Downloads ---------------------------------------------------------------------------------
    var confirmDownload by remember { mutableStateOf<VideoDownloadTask?>(null) }
    val downloads = downloadsApi?.tasks.orEmpty().sortedForPage(view, { it.title }, { it.createdMs })

    // ---- Cache -------------------------------------------------------------------------------------
    var cacheRev by remember { mutableIntStateOf(0) }
    var cached by remember { mutableStateOf<List<CachedMusicSong>?>(null) }
    LaunchedEffect(cacheRev, musicCache) {
        cached = runCatching { musicCache?.list().orEmpty() }.getOrDefault(emptyList())
    }
    val cacheOn = remember(cacheRev, musicCache) { (musicCache?.limitMb() ?: 0) > 0 }
    // [list] is already newest-first, so "default" keeps that order and only the name sort re-orders it.
    val songs = cached?.let { list -> list.sortedForPage(view, { it.title }, null) }
    var managingSong by remember { mutableStateOf<CachedMusicSong?>(null) }
    var editingSong by remember { mutableStateOf<CachedMusicSong?>(null) }
    var editTitle by remember(editingSong) { mutableStateOf(editingSong?.title.orEmpty()) }
    var editArtist by remember(editingSong) { mutableStateOf(editingSong?.artist.orEmpty()) }
    val deletedLabel = stringResource(Res.string.cd_deleted)

    val deleteSong: (CachedMusicSong) -> Unit = { target ->
        cached = cached?.filterNot { it.key == target.key }
        scope.launch { runCatching { musicCache?.remove(target.key) } }
        onMessage(deletedLabel)
    }
    val openDownload: (VideoDownloadTask) -> Unit = { task ->
        when (task.state) {
            VideoDownloadState.Done -> task.uri?.let {
                when (task.kind) {
                    DownloadKind.Audio -> onPlayAudio(it, task.title)
                    DownloadKind.Video -> onPlayDownload(it, task.title)
                    DownloadKind.File -> onOpenFile(it, task.title)
                }
            }
            VideoDownloadState.Failed ->
                if (task.kind == DownloadKind.File) downloadsApi?.startFile(task.url, task.title)
                else downloadsApi?.start(task.url, task.title)
            VideoDownloadState.Downloading -> Unit
        }
    }
    val openSong: (CachedMusicSong) -> Unit = { song ->
        if (song.fullyCached && song.streamUrl != null) onPlayCached(song)
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(Res.string.cache_downloads_title),
                    isContentScrolled = contentUnderTopBar.value,
                    contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(Res.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    actions = {
                        GlassIconButton(onClick = { searchExpanded = true }) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                contentDescription = stringResource(Res.string.action_search),
                                modifier = Modifier.size(28.dp),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        GlassIconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.glassPopupAnchor(
                                anchor = sortAnchor,
                                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                floating = true,
                            ),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Sort1.toImageVector(),
                                contentDescription = stringResource(Res.string.sort_title),
                                modifier = Modifier.size(28.dp).glassPopupAnchorContent(sortAnchor),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                    bottomContent = {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = PageHorizontalPadding)
                                .padding(top = 6.dp, bottom = 12.dp),
                        ) {
                            GlassTabRow(
                                tabs = listOf(
                                    stringResource(Res.string.cd_tab_downloads),
                                    stringResource(Res.string.cd_tab_cache),
                                ),
                                selectedIndex = tabIndex,
                                onSelect = { tabIndex = it },
                                backdrop = backdrop,
                                surfaceAlpha = if (contentUnderTopBar.value) 1f else 0f,
                                height = GlassTabRowDefaults.NeutralHeight,
                                colors = GlassTabRowDefaults.neutralColors(),
                            )
                        }
                    },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        if (tabIndex == 0) {
                            item(key = "downloads-count") {
                                SmallTitle(text = pluralStringResource(Res.plurals.media_count_items, downloads.size, downloads.size))
                            }
                            if (downloads.isEmpty()) {
                                item(key = "downloads-empty") { EmptyCard(stringResource(Res.string.cd_downloads_empty)) }
                            } else {
                                listOf(
                                    DownloadKind.Audio to Res.string.cd_kind_music,
                                    DownloadKind.Video to Res.string.cd_kind_video,
                                    DownloadKind.File to Res.string.cd_kind_file,
                                ).forEach { (kind, label) ->
                                    val group = downloads.filter { it.kind == kind }
                                    if (group.isNotEmpty()) {
                                        item(key = "dl-title-$kind") { SmallTitle(text = stringResource(label)) }
                                        items(group, key = { "dl-" + it.id }) { task ->
                                            DownloadRow(task, formatSize, onClick = { openDownload(task) }, onDelete = { confirmDownload = task })
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = "cache-count") {
                                SmallTitle(text = pluralStringResource(Res.plurals.media_count_music, songs?.size ?: 0, songs?.size ?: 0))
                            }
                            if (!cacheOn) {
                                item(key = "cache-off") { EmptyCard(stringResource(Res.string.cd_cache_off)) }
                            } else if (songs != null && songs.isEmpty()) {
                                item(key = "cache-empty") { EmptyCard(stringResource(Res.string.cd_cache_empty)) }
                            } else if (songs != null) {
                                items(songs, key = { "c-" + it.key }) { song ->
                                    CachedRow(song, formatSize, onClick = { openSong(song) }, onLongClick = { managingSong = song }, onDelete = { deleteSong(song) })
                                }
                            }
                        }
                    }
                }
            }
        }

        PageViewMenu(
            show = showSortMenu,
            onDismissRequest = { showSortMenu = false },
            anchor = sortAnchor,
            backdrop = backdrop,
            page = ViewPage.Videos,
            effectiveLayout = FileLayout.List,
            view = view,
            onViewChange = {
                view = it
                store.edit().putString(VIEW_PREF, it.encode()).apply()
            },
            showLayout = false,
            keysOverride = listOf(SortKey.Default, SortKey.Name),
        )

        GlassSearchOverlay(
            expanded = searchExpanded,
            onDismissRequest = { searchExpanded = false },
            label = stringResource(Res.string.cd_search),
            scrollMaterialThreshold = SearchResultsTopGap,
            scrollOffset = {
                if (searchList.firstVisibleItemIndex > 0) Float.MAX_VALUE else searchList.firstVisibleItemScrollOffset.toFloat()
            },
            blurEnabled = blurEnabled,
            style = style,
            searchIcon = MiuixIcons.Symbol.Search.toImageVector(),
            closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
        ) { query ->
            if (query.isBlank()) return@GlassSearchOverlay
            val dismissInput = {
                focusManager.clearFocus()
                keyboardController?.hide()
            }
            val downloadHits = remember(query, downloads) { downloads.filter { it.title.contains(query, ignoreCase = true) } }
            val songHits = remember(query, songs) {
                songs.orEmpty().filter { it.title.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true) }
            }
            val contentTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + SearchResultsTopGap
            if ((tabIndex == 0 && downloadHits.isEmpty()) || (tabIndex == 1 && songHits.isEmpty())) {
                Text(
                    text = stringResource(Res.string.search_empty),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(top = contentTop, start = PageHorizontalPadding, end = PageHorizontalPadding),
                )
            } else {
                LaunchedEffect(query) { searchList.scrollToItem(0) }
                LazyColumn(
                    state = searchList,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = contentTop, bottom = 24.dp),
                ) {
                    if (tabIndex == 0) {
                        items(downloadHits, key = { "sdl-" + it.id }) { task ->
                            DownloadRow(task, formatSize, onClick = { dismissInput(); openDownload(task) }, onDelete = { confirmDownload = task })
                        }
                    } else {
                        items(songHits, key = { "sc-" + it.key }) { song ->
                            CachedRow(song, formatSize, onClick = { dismissInput(); openSong(song) }, onLongClick = { managingSong = song }, onDelete = { deleteSong(song) })
                        }
                    }
                }
            }
        }

        // Downloads: confirm before deleting (this also cancels a running download and removes the saved file).
        val dl = confirmDownload
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = dl != null,
            onDismissRequest = { confirmDownload = null },
            backdrop = backdrop,
            title = stringResource(Res.string.cd_delete),
            summary = dl?.title,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { confirmDownload = null }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        dl?.let { downloadsApi?.remove(it.id) }
                        confirmDownload = null
                        onMessage(deletedLabel)
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                ) {
                    Text(text = stringResource(Res.string.cd_delete), style = MiuixTheme.textStyles.button)
                }
            }
        }

        // Cache: long-press → edit / delete.
        val song = managingSong
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = song != null,
            onDismissRequest = { managingSong = null },
            backdrop = backdrop,
            title = stringResource(Res.string.manage_title),
            summary = song?.title,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(
                    onClick = {
                        editingSong = song
                        managingSong = null
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(Res.string.cd_edit), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        managingSong = null
                        song?.let(deleteSong)
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                ) {
                    Text(text = stringResource(Res.string.cd_delete), style = MiuixTheme.textStyles.button)
                }
            }
        }

        val editing = editingSong
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = editing != null,
            onDismissRequest = { editingSong = null },
            backdrop = backdrop,
            title = stringResource(Res.string.cd_edit_title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                NetworkTextField(label = stringResource(Res.string.cd_field_title), value = editTitle, onValueChange = { editTitle = it })
                NetworkTextField(label = stringResource(Res.string.cd_field_artist), value = editArtist, onValueChange = { editArtist = it })
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(onClick = { editingSong = null }, modifier = Modifier.weight(1f)) {
                        Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            val target = editing
                            val newTitle = editTitle.trim()
                            val newArtist = editArtist.trim()
                            editingSong = null
                            if (target != null && newTitle.isNotEmpty()) {
                                cached = cached?.map {
                                    if (it.key == target.key) it.copy(title = newTitle, artist = newArtist) else it
                                }
                                scope.launch {
                                    runCatching { musicCache?.updateInfo(target.key, newTitle, newArtist) }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                        enabled = editTitle.isNotBlank(),
                    ) {
                        Text(text = stringResource(Res.string.cd_save), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }
}

private const val VIEW_PREF = "cache_downloads_view"

/**
 * Orders a list by the page's sort choice. [natural] is the order the list already has (newest first): "default"
 * keeps it (reversed when ascending); the name sort is A to Z when ascending.
 */
private fun <T> List<T>.sortedForPage(view: PageView, name: (T) -> String, created: ((T) -> Long)?): List<T> = when (view.sort) {
    SortKey.Name -> if (view.ascending) sortedBy { name(it).lowercase() } else sortedByDescending { name(it).lowercase() }
    else -> when {
        created != null -> if (view.ascending) sortedBy(created) else sortedByDescending(created)
        else -> if (view.ascending) reversed() else this
    }
}

@Composable
private fun EmptyCard(text: String) {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        BasicComponent(title = text)
    }
}

/** The delete icon that ends a row. [modifier] carries the row's end padding. */
@Composable
private fun DeleteButton(modifier: Modifier, onClick: () -> Unit) {
    Icon(
        imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
        contentDescription = stringResource(Res.string.cd_delete),
        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = modifier.clip(CircleShape).clickable(onClick = onClick).padding(6.dp).size(24.dp),
    )
}

/** The generic cover shown until a real one is available (and for covers that never will be). */
@Composable
private fun GenericCover(modifier: Modifier, cornerRadius: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MiuixTheme.colorScheme.secondaryContainer),
    ) {
        CoverPlaceholder(Modifier.fillMaxSize())
    }
}

@Composable
private fun DownloadRow(
    task: VideoDownloadTask,
    formatSize: (Long) -> String,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val size = formatSize(if (task.totalBytes > 0L) task.totalBytes else task.bytes)
    val summary = when (task.state) {
        VideoDownloadState.Downloading ->
            if (task.progress < 0f) {
                stringResource(Res.string.cd_download_waiting)
            } else {
                stringResource(Res.string.cd_download_progress, (task.progress * 100).toInt(), size)
            }
        VideoDownloadState.Done -> size
        VideoDownloadState.Failed -> stringResource(Res.string.cd_download_failed_tap)
    }
    val done = task.state == VideoDownloadState.Done && task.uri != null
    val entry = remember(task.id, task.uri, task.title, task.state) {
        MediaEntry(
            id = task.id.hashCode().toLong(),
            uri = if (done) task.uri.orEmpty() else "download:" + task.id,
            fileName = task.title,
            title = task.title,
            artist = null,
            album = null,
            durationMs = 0L,
            dateAddedMs = task.createdMs,
            sizeBytes = task.totalBytes,
            mimeType = null,
            folderPath = "",
            folderName = "",
            isVideo = task.kind == DownloadKind.Video,
        )
    }
    MediaRowCard(
        entry = entry,
        onClick = onClick,
        description = summary,
        sourceKey = "cd-download-" + task.id,
        videoArtwork = task.kind == DownloadKind.Video,
        artwork = { modifier, radius, icon ->
            // A saved video shows its own frame; a running / failed one shows the generic cover.
            if (done && task.kind != DownloadKind.File) MediaArtwork(uri = task.uri, isVideo = task.kind == DownloadKind.Video, modifier = modifier, cornerRadius = radius, iconSize = icon)
            else GenericCover(modifier, radius)
        },
        trailing = { m -> DeleteButton(m, onDelete) },
    )
}

@Composable
private fun CachedRow(
    song: CachedMusicSong,
    formatSize: (Long) -> String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val size = formatSize(song.bytes)
    val state = stringResource(if (song.fullyCached) Res.string.cd_cache_full else Res.string.cd_cache_partial)
    val entry = remember(song.key, song.title, song.artist, song.bytes) {
        MediaEntry(
            id = song.key.hashCode().toLong(),
            uri = "netmusic-cache:" + song.key,
            fileName = song.title,
            title = song.title,
            artist = song.artist.ifBlank { null },
            album = null,
            durationMs = 0L,
            dateAddedMs = 0L,
            sizeBytes = song.bytes,
            mimeType = null,
            folderPath = "",
            folderName = "",
            isVideo = false,
        )
    }
    MediaRowCard(
        entry = entry,
        onClick = onClick,
        onLongClick = onLongClick,
        description = listOf(song.artist, size, state).filter { it.isNotBlank() }.joinToString(" · "),
        showPlayNext = false,
        showQualityBadge = false,
        sourceKey = "cd-cache-" + song.key,
        artwork = { modifier, radius, icon ->
            // The song's own cover when it is known, the generic one otherwise (RemoteImage falls back to the placeholder).
            if (song.coverUrl != null) RemoteImage(url = song.coverUrl, modifier = modifier, cornerRadius = radius)
            else GenericCover(modifier, radius)
        },
        trailing = { m -> DeleteButton(m, onDelete) },
    )
}
