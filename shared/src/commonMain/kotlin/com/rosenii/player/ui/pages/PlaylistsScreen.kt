package com.rosenii.player.ui.pages

import top.yukonga.miuix.kmp.basic.CardDefaults
import com.rosenii.player.ui.AppGlass
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import com.rosenii.player.ui.Route
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.Playlist
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import com.rosenii.player.ui.CoverPlaceholder
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.MediaArtwork
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.SortKey
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.sortedFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Why a playlist could not be imported. */
enum class PlaylistImportFailure { NoLink, NoSource, NoSongs }

sealed interface PlaylistImportResult {
    data class Success(
        val name: String,
        val coverUrl: String?,
        val songs: List<FavoriteItem>,
        val sourceUrl: String,
    ) : PlaylistImportResult

    data class Failed(val reason: PlaylistImportFailure) : PlaylistImportResult
}

/** 从URL导入, implemented by the platforms that have music sources. */
interface PlaylistImportService {
    /** The platform a playlist came from, named for its card; null for a hand-made one. */
    fun sourceLabel(sourceUrl: String): String?

    suspend fun import(input: String): PlaylistImportResult
}

/** The sort options of the playlists page: the order they were made in (newest first), the day they were made, the name. */
private val PlaylistSortKeys = listOf(SortKey.Default, SortKey.AddedDate, SortKey.Name)

/**
 * 歌单: the user's playlists. Top bar: Search / Sort / Add, where Add opens a menu with "新建歌单" and "从URL导入".
 * Under it, the playlists as a list or a grid; a playlist's cover is the one it was imported with, or, when it has
 * none, the first four songs' covers put together. Tapping opens the playlist, long-pressing renames or deletes it.
 */
@Composable
fun PlaylistsScreen(
    playlists: List<Playlist>,
    fileLayout: FileLayout,
    view: PageView,
    onViewChange: (PageView) -> Unit,
    onBack: () -> Unit,
    onOpen: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    /** Null where importing is not available: Add then goes straight to the new-playlist dialog. */
    importer: PlaylistImportService?,
    onImported: (PlaylistImportResult.Success) -> Unit,
    /** A URL-imported playlist's refresh button: the caller updates the store with the new result. */
    onRefresh: ((Playlist, PlaylistImportResult) -> Unit)? = null,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    /** The Discover playlists / charts / albums the user favorited; shown under the user's own playlists. */
    favoriteSheets: List<FavoriteItem> = emptyList(),
    onOpenFavoriteSheet: (FavoriteItem) -> Unit = {},
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf<Playlist?>(null) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }
    var refreshingIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val refreshScope = rememberCoroutineScope()
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val searchList = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val sortAnchor = rememberGlassPopupAnchor()
    val addAnchor = rememberGlassPopupAnchor()

    val sorted = remember(playlists, view) {
        playlists.sortedFor(view, added = { it.createdAt }, name = { it.name })
    }
    val refreshPlaylist: ((Playlist) -> Unit)? = if (importer != null && onRefresh != null) {
        { playlist ->
            if (playlist.sourceUrl.isNotBlank() && playlist.id !in refreshingIds) {
                refreshingIds = refreshingIds + playlist.id
                refreshScope.launch {
                    val result = try {
                        importer.import(playlist.sourceUrl)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        PlaylistImportResult.Failed(PlaylistImportFailure.NoSongs)
                    }
                    refreshingIds = refreshingIds - playlist.id
                    onRefresh(playlist, result)
                }
            }
        }
    } else {
        null
    }

    val sortedFavorites = remember(favoriteSheets, view) {
        favoriteSheets.sortedFor(view, added = { it.addedAt }, name = { it.name })
    }

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        derivedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val dismissSearchInput: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(Res.string.playlists_title),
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
                        // The common trio: Search, Sort and Add.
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
                        Spacer(Modifier.width(4.dp))
                        GlassIconButton(
                            onClick = { if (importer != null) showAddMenu = true else creating = true },
                            modifier = Modifier.glassPopupAnchor(
                                anchor = addAnchor,
                                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                floating = true,
                            ),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                                contentDescription = stringResource(Res.string.network_add),
                                modifier = Modifier.size(28.dp).glassPopupAnchorContent(addAnchor),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { scaffoldPadding ->
            val innerPadding = PaddingValues(
                top = scaffoldPadding.calculateTopPadding(),
                bottom = scaffoldPadding.calculateBottomPadding(),
            )
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "playlists-title") {
                            SmallTitle(
                                text = pluralStringResource(Res.plurals.playlists_count, sorted.size, sorted.size),
                            )
                        }
                        if (sorted.isEmpty() && sortedFavorites.isEmpty()) {
                            item(key = "playlists-empty") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(
                                        title = stringResource(Res.string.playlists_empty),
                                        summary = stringResource(Res.string.playlists_empty_summary),
                                    )
                                }
                            }
                        } else {
                            playlistItems(
                                playlists = sorted,
                                layout = fileLayout,
                                importer = importer,
                                onRefresh = refreshPlaylist,
                                refreshingIds = refreshingIds,
                                onClick = onOpen,
                                onLongClick = { managing = it },
                            )
                        }
                        // 收藏的歌单: under the user's own and imported playlists.
                        if (sortedFavorites.isNotEmpty()) {
                            item(key = "favorite-sheets-title") {
                                SmallTitle(
                                    text = stringResource(Res.string.playlists_favorites_title, sortedFavorites.size),
                                )
                            }
                            favoriteSheetItems(
                                sheets = sortedFavorites,
                                layout = fileLayout,
                                onClick = onOpenFavoriteSheet,
                            )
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
            page = ViewPage.Playlists,
            effectiveLayout = fileLayout,
            view = view,
            onViewChange = onViewChange,
            keysOverride = PlaylistSortKeys,
        )

        val createLabel = stringResource(Res.string.playlists_create)
        val importLabel = stringResource(Res.string.playlists_import_url)
        GlassIconDropdownMenu(
            visuals = AppGlass.popupVisuals(),
            show = showAddMenu,
            onDismissRequest = { showAddMenu = false },
            anchor = addAnchor,
            anchorContent = {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(26.dp),
                )
            },
            entries = listOf(
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = createLabel,
                            onClick = {
                                showAddMenu = false
                                creating = true
                            },
                        ),
                        DropdownItem(
                            text = importLabel,
                            onClick = {
                                showAddMenu = false
                                importing = true
                            },
                        ),
                    ),
                ),
            ),
            backdrop = backdrop,
            collapseOnSelection = true,
        )

        GlassSearchOverlay(
            expanded = searchExpanded,
            onDismissRequest = { searchExpanded = false },
            label = stringResource(Res.string.playlists_search),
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
            // A playlist is found by its name and by the title or artist of any song in it.
            val results = remember(query, sorted) {
                sorted.filter { playlist ->
                    playlist.name.contains(query, ignoreCase = true) || playlist.songs.any { song ->
                        song.name.contains(query, ignoreCase = true) || song.artist?.contains(query, ignoreCase = true) == true
                    }
                }
            }
            val contentTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + SearchResultsTopGap
            if (results.isEmpty()) {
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
                    items(results, key = { "result-${it.id}" }) { playlist ->
                        PlaylistRowCard(
                            playlist = playlist,
                            importer = importer,
                            onRefresh = if (playlist.sourceUrl.isNotBlank()) refreshPlaylist else null,
                            refreshing = playlist.id in refreshingIds,
                            sourceKey = "playlist-search-${playlist.id}",
                            onClick = {
                                dismissSearchInput()
                                onOpen(playlist)
                            },
                        )
                    }
                }
            }
        }

        PlaylistNameDialog(
            show = creating,
            title = stringResource(Res.string.playlists_create),
            initialName = "",
            confirmLabel = stringResource(Res.string.playlists_create_confirm),
            backdrop = backdrop,
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                onCreate(name)
            },
        )

        val renameTarget = renaming
        PlaylistNameDialog(
            show = renameTarget != null,
            title = stringResource(Res.string.playlists_rename),
            initialName = renameTarget?.name.orEmpty(),
            confirmLabel = stringResource(Res.string.action_save),
            backdrop = backdrop,
            onDismiss = { renaming = null },
            onConfirm = { name ->
                if (renameTarget != null) onRename(renameTarget.id, name)
                renaming = null
            },
        )

        if (importer != null) PlaylistImportDialog(
            importer = importer,
            show = importing,
            backdrop = backdrop,
            onDismiss = { importing = false },
            onImported = { result ->
                importing = false
                onImported(result)
            },
        )

        val manageTarget = managing
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = manageTarget != null,
            onDismissRequest = { managing = null },
            backdrop = backdrop,
            title = manageTarget?.name.orEmpty(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GlassDialogButton(
                    onClick = {
                        renaming = manageTarget
                        managing = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(Res.string.playlists_rename), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        deleting = manageTarget
                        managing = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(Res.string.playlists_delete), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(onClick = { managing = null }, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
            }
        }

        val deleteTarget = deleting
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = deleteTarget != null,
            onDismissRequest = { deleting = null },
            backdrop = backdrop,
            title = stringResource(Res.string.playlists_delete),
            summary = stringResource(Res.string.playlists_delete_summary, deleteTarget?.name.orEmpty()),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { deleting = null }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        if (deleteTarget != null) onDelete(deleteTarget.id)
                        deleting = null
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(Res.string.playlists_delete), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** The playlists as rows or as a two-column grid, like the other pages' file lists. */
private fun androidx.compose.foundation.lazy.LazyListScope.playlistItems(
    playlists: List<Playlist>,
    layout: FileLayout,
    importer: PlaylistImportService?,
    onRefresh: ((Playlist) -> Unit)?,
    refreshingIds: Set<Long>,
    onClick: (Playlist) -> Unit,
    onLongClick: (Playlist) -> Unit,
) {
    when (layout) {
        FileLayout.List -> items(playlists, key = { "playlist-${it.id}" }) { playlist ->
            PlaylistRowCard(
                playlist = playlist,
                importer = importer,
                onClick = { onClick(playlist) },
                onLongClick = { onLongClick(playlist) },
                onRefresh = if (playlist.sourceUrl.isNotBlank()) onRefresh else null,
                refreshing = playlist.id in refreshingIds,
            )
        }

        FileLayout.Grid -> items(
            items = playlists.chunked(2),
            key = { chunk -> "playlists-${chunk.joinToString("|") { it.id.toString() }}" },
        ) { chunk ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chunk.forEach { playlist ->
                    PlaylistGridCard(
                        playlist = playlist,
                        importer = importer,
                        onRefresh = if (playlist.sourceUrl.isNotBlank()) onRefresh else null,
                        refreshing = playlist.id in refreshingIds,
                        onClick = { onClick(playlist) },
                        onLongClick = { onLongClick(playlist) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (chunk.size < 2) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/** The favorited Discover playlists as rows or as a two-column grid, like [playlistItems]. */
private fun androidx.compose.foundation.lazy.LazyListScope.favoriteSheetItems(
    sheets: List<FavoriteItem>,
    layout: FileLayout,
    onClick: (FavoriteItem) -> Unit,
) {
    when (layout) {
        FileLayout.List -> items(sheets, key = { "favorite-sheet-${it.key}" }) { sheet ->
            FavoriteSheetRowCard(sheet = sheet, onClick = { onClick(sheet) })
        }

        FileLayout.Grid -> items(
            items = sheets.chunked(2),
            key = { chunk -> "favorite-sheets-${chunk.joinToString("|") { it.key }}" },
        ) { chunk ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chunk.forEach { sheet ->
                    FavoriteSheetGridCard(sheet = sheet, onClick = { onClick(sheet) }, modifier = Modifier.weight(1f))
                }
                if (chunk.size < 2) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/** What a favorited Discover page is: a chart, an album or a playlist. */
@Composable
private fun favoriteSheetKind(sheet: FavoriteItem): String = stringResource(
    when {
        sheet.target.startsWith("t:") -> Res.string.discover_chart
        sheet.target.startsWith("a:") -> Res.string.discover_album
        else -> Res.string.discover_playlist
    },
)

@Composable
private fun FavoriteSheetRowCard(sheet: FavoriteItem, onClick: () -> Unit) {
    Card(
        modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RemoteCover(sheet, Modifier.size(56.dp), cornerRadius = 10.dp)
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = sheet.name,
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val kind = favoriteSheetKind(sheet)
                Text(
                    text = listOfNotNull(kind, sheet.artist?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FavoriteSheetGridCard(sheet: FavoriteItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier = modifier, onClick = onClick) {
        Column(modifier = Modifier.padding(8.dp)) {
            RemoteCover(sheet, Modifier.fillMaxWidth().aspectRatio(1f), cornerRadius = 10.dp)
            Text(
                text = sheet.name,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = favoriteSheetKind(sheet),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaylistRowCard(
    playlist: Playlist,
    importer: PlaylistImportService?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onRefresh: ((Playlist) -> Unit)? = null,
    refreshing: Boolean = false,
    sourceKey: String = "playlist-row-${playlist.id}",
) {
    Card(
        modifier = modifier
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp)
            .navTransitionSource(
                route = Route.PlaylistDetail(playlist.id),
                cornerRadius = CardDefaults.CornerRadius,
                // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
                shape = RoundedCornerShape(CardDefaults.CornerRadius),
                containerColor = MiuixTheme.colorScheme.surfaceContainer,
                sourceKey = sourceKey,
            ),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylistCover(playlist = playlist, modifier = Modifier.size(56.dp), cornerRadius = 10.dp)
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp, end = 32.dp)) {
                    Text(
                        text = playlist.name,
                        color = MiuixTheme.colorScheme.onBackground,
                        fontSize = MiuixTheme.textStyles.headline1.fontSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = pluralStringResource(Res.plurals.media_count_music, playlist.songs.size, playlist.songs.size),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // The import source only, at the card's bottom right.
                    val source = remember(playlist.sourceUrl) { importer?.sourceLabel(playlist.sourceUrl) }
                    if (source != null) {
                        Text(
                            text = source,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        )
                    }
                }
            }
            if (onRefresh != null) {
                RefreshOverlay(
                    refreshing = refreshing,
                    onClick = { onRefresh(playlist) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistGridCard(
    playlist: Playlist,
    importer: PlaylistImportService?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRefresh: ((Playlist) -> Unit)? = null,
    refreshing: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .navTransitionSource(
                route = Route.PlaylistDetail(playlist.id),
                cornerRadius = CardDefaults.CornerRadius,
                // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
                shape = RoundedCornerShape(CardDefaults.CornerRadius),
                containerColor = MiuixTheme.colorScheme.surfaceContainer,
                sourceKey = "playlist-grid-${playlist.id}",
            ),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                PlaylistCover(
                    playlist = playlist,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    cornerRadius = 10.dp,
                )
                if (onRefresh != null) {
                    RefreshOverlay(
                        refreshing = refreshing,
                        onClick = { onRefresh(playlist) },
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                    )
                }
            }
            Text(
                text = playlist.name,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = pluralStringResource(Res.plurals.media_count_music, playlist.songs.size, playlist.songs.size),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val source = remember(playlist.sourceUrl) { importer?.sourceLabel(playlist.sourceUrl) }
                if (source != null) {
                    Text(
                        text = source,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp).widthIn(max = 80.dp),
                    )
                }
            }
        }
    }
}

/** The refresh button at a imported playlist card's top right. */
@Composable
private fun RefreshOverlay(
    refreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .clickable(enabled = !refreshing, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (refreshing) {
            InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
        } else {
            Icon(
                imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                contentDescription = stringResource(Res.string.network_refresh),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * A playlist's cover: the cover it came with, else the covers of its first four songs in a 2 x 2 grid (a playlist of
 * one song shows that song's cover whole, an empty one the default placeholder).
 */
@Composable
fun PlaylistCover(playlist: Playlist, modifier: Modifier = Modifier, cornerRadius: Dp = 12.dp) {
    val cover = playlist.coverUrl
    if (cover != null) {
        val item = remember(playlist.id, playlist.name, cover) {
            FavoriteItem(kind = FavoriteKind.DiscoverSheet, name = playlist.name, target = "playlist:${playlist.id}", thumbnailUri = cover)
        }
        RemoteCover(item, modifier, cornerRadius)
        return
    }
    val first = remember(playlist.songs) { playlist.songs.take(4) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MiuixTheme.colorScheme.secondaryContainer),
    ) {
        when (first.size) {
            0 -> CoverPlaceholder(Modifier.fillMaxSize())
            1 -> SongCover(first[0], Modifier.fillMaxSize())
            else -> Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                for (rowStart in 0..2 step 2) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        for (index in rowStart..rowStart + 1) {
                            val song = first.getOrNull(index)
                            if (song != null) {
                                SongCover(song, Modifier.weight(1f).fillMaxSize())
                            } else {
                                Box(modifier = Modifier.weight(1f).fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One song's cover, square-cornered so it can be a cell of the collage. */
@Composable
private fun SongCover(song: FavoriteItem, modifier: Modifier) {
    when (song.kind) {
        FavoriteKind.LocalMedia -> MediaArtwork(
            uri = song.target,
            isVideo = song.isVideo,
            modifier = modifier,
            cornerRadius = 0.dp,
            iconSize = 16.dp,
        )

        else -> RemoteCover(song, modifier, cornerRadius = 0.dp, iconSize = 16.dp)
    }
}

/** A cover that is not a local file, drawn by the platform; the placeholder where the platform has no renderer. */
@Composable
private fun RemoteCover(item: FavoriteItem, modifier: Modifier, cornerRadius: Dp, iconSize: Dp = 28.dp) {
    val renderer = LocalFavoriteArtwork.current
    if (renderer != null) {
        renderer.Render(item, modifier, cornerRadius, iconSize)
    } else {
        CoverPlaceholder(modifier.clip(RoundedCornerShape(cornerRadius)))
    }
}

/** 新建歌单 / 重命名: a glass dialog with the name field. 确定 stays off while the name is blank. */
@Composable
fun PlaylistNameDialog(
    show: Boolean,
    title: String,
    initialName: String,
    confirmLabel: String,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    // Every opening starts from the playlist's current name (empty for a new one).
    LaunchedEffect(show, initialName) {
        if (show) name = initialName
    }
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = title,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            NetworkTextField(
                label = stringResource(Res.string.playlists_name),
                value = name,
                onValueChange = { name = it },
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = { onConfirm(name.trim()) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = name.isNotBlank(),
                ) {
                    Text(text = confirmLabel, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/**
 * 从URL导入: paste a playlist's share link (the whole share text works too); [PlaylistImportService] finds the playlist,
 * its name, cover and songs. Closing the dialog while it works cancels the import.
 */
@Composable
private fun PlaylistImportDialog(
    importer: PlaylistImportService,
    show: Boolean,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onImported: (PlaylistImportResult.Success) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<PlaylistImportFailure?>(null) }
    val job = remember { arrayOfNulls<Job>(1) }
    // Every opening starts with an empty field and no message.
    LaunchedEffect(show) {
        if (show) {
            address = ""
            busy = false
            failure = null
        }
    }
    val close: () -> Unit = {
        job[0]?.cancel()
        busy = false
        onDismiss()
    }
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = close,
        backdrop = backdrop,
        title = stringResource(Res.string.playlists_import_url),
    ) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            NetworkTextField(
                label = stringResource(Res.string.playlists_import_address),
                value = address,
                onValueChange = {
                    address = it
                    failure = null
                },
                keyboardType = KeyboardType.Uri,
                singleLine = false,
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(Res.string.playlists_import_hint))
            val problem = failure
            if (problem != null) {
                Text(
                    text = stringResource(
                        when (problem) {
                            PlaylistImportFailure.NoLink -> Res.string.playlists_import_no_link
                            PlaylistImportFailure.NoSource -> Res.string.playlists_import_no_source
                            PlaylistImportFailure.NoSongs -> Res.string.playlists_import_no_songs
                        },
                    ),
                    color = MiuixTheme.colorScheme.error,
                    fontSize = MiuixTheme.textStyles.footnote1.fontSize,
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 12.dp),
                )
            }
            if (busy) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    InfiniteProgressIndicator()
                    Text(
                        text = stringResource(Res.string.playlists_import_working),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = close, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        val text = address
                        busy = true
                        failure = null
                        job[0] = scope.launch {
                            try {
                                when (val result = importer.import(text)) {
                                    is PlaylistImportResult.Success -> {
                                        busy = false
                                        onImported(result)
                                    }

                                    is PlaylistImportResult.Failed -> {
                                        busy = false
                                        failure = result.reason
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                busy = false
                                failure = PlaylistImportFailure.NoSongs
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = !busy && address.isNotBlank(),
                ) {
                    Text(text = stringResource(Res.string.playlists_import_confirm), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
