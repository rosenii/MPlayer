package com.rosenii.player.ui.pages

import androidx.compose.foundation.shape.CircleShape
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.rosenii.player.ui.HistoryIcon
import com.rosenii.player.ui.StarFillIcon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaFolder
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.toFavorite
import com.rosenii.player.ui.AlphabetIndexBar
import com.rosenii.player.ui.DiscoverFloatingBar
import com.rosenii.player.ui.FloatingBarClearance
import com.rosenii.player.ui.SelectionDeleteDialog
import com.rosenii.player.ui.SelectionBarClearance
import com.rosenii.player.ui.SelectionActionBar
import com.rosenii.player.ui.SearchResultsWithFloatingBar
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.SortKey
import com.rosenii.player.ui.FolderGridCard
import com.rosenii.player.ui.FolderRowCard
import com.rosenii.player.ui.LocalMusicNetworkSearch
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.MusicBindSheet
import com.rosenii.player.ui.toastProLocked
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.musicEffective
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.icon.symbol.XiaomiOneFingerLink
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Full-screen library page opened from Home or Browse. Every folder is pushed as its own nav page, so
 * opening and closing it runs the miuix expansion from the pressed folder card; back pops to the page
 * that opened it.
 */
@Composable
fun LibraryScreen(
    kind: LibraryKind,
    initialFolderPath: String?,
    library: MediaLibrary,
    fileLayout: FileLayout,
    view: PageView,
    onViewChange: (PageView) -> Unit,
    onPlayAll: (List<MediaEntry>) -> Unit,
    onPlayAllNext: (List<MediaEntry>) -> Unit,
    loading: Boolean,
    hasMediaPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onBack: () -> Unit,
    /** Opens a sibling folder as a new miuix-nav page, so it expands from the pressed folder card. */
    onOpenFolder: (String) -> Unit,
    onPlay: (MediaEntry) -> Unit,
    onRenameMedia: (MediaEntry, String) -> Unit,
    onDeleteMedia: (MediaEntry) -> Unit,
    /** Deletes several files with one system consent request (the select bar's 全部删除). */
    onDeleteMediaMany: (List<MediaEntry>) -> Unit = { list -> list.forEach(onDeleteMedia) },
    favorites: List<FavoriteItem>,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    privateKeys: Set<String>,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
    /** The more menu's 加入到隐私空间 for the selected files: all of them in one go (a move handles one batch at a time). */
    onSetPrivateMany: (List<FavoriteItem>) -> Unit = { list -> list.forEach { onSetPrivate(it, true) } },
    /** Music page only: how many songs are favorited, shown on the first row; null [onOpenFavoriteMusic] hides the row. */
    favoriteMusicCount: Int = 0,
    onOpenFavoriteMusic: (() -> Unit)? = null,
    /** Music page only: how many songs the listening history holds, shown on the history card next to the favorites. */
    listenHistoryCount: Int = 0,
    onOpenListenHistory: (() -> Unit)? = null,
    /** Music page only: the first card of the entry row; null hides it. */
    onOpenDiscover: (() -> Unit)? = null,
    /** Opens the playlists page (歌单); the floating player bar's left button, which replaces its home button on the Music page. */
    onOpenPlaylists: (() -> Unit)? = null,
    /** Shown as the app's Home tab (under the bottom bar, no back button) instead of as a pushed page. */
    embedded: Boolean = false,
    /** Extra space under the list for the floating bottom bar when [embedded]. */
    bottomPadding: Dp = 0.dp,
    /** This page is one of the pages set as app home; null [onToggleHomePage] hides the menu item (inside a folder). */
    isHomePage: Boolean = false,
    onToggleHomePage: (() -> Unit)? = null,
    /**
     * Whether the top bar shows its search button. A pushed page always does; [embedded] as the Home tab the bottom
     * bar's search button is used instead, and this button only appears while audio plays (the bottom one is the
     * cover button then).
     */
    showSearchButton: Boolean = !embedded,
    /** [embedded]: opens the shell's search overlay for this page's scope; a pushed page searches in its own overlay. */
    onOpenSearch: (() -> Unit)? = null,
) {
    val folderPath = initialFolderPath
    var editingEntry by remember { mutableStateOf<MediaEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingEntry by remember { mutableStateOf<MediaEntry?>(null) }
    var managingFolder by remember { mutableStateOf<MediaFolder?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmingDeleteSelected by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    // Music only: the sheet that binds VOD music sites to this page's search.
    var showBindSheet by remember { mutableStateOf(false) }
    val musicSearch = LocalMusicNetworkSearch.current
    // Music only: its 添加音源订阅 entry opens the Network page's 添加订阅 dialog on a state of its own (downloads outlive this page).
    // The state reads the source and subscription stores when it is made, so it is only made once the entry is used;
    // doing it with the page held up the page's first frame (and the opening transition) for nothing.
    var subscriptionsWanted by remember { mutableStateOf(false) }
    var addSubscriptionPending by remember { mutableStateOf(false) }
    val musicSubscriptions =
        if (kind == LibraryKind.Music && musicSearch != null && subscriptionsWanted) rememberNetworkPageState(appScope = true) else null
    LaunchedEffect(musicSubscriptions, addSubscriptionPending) {
        if (addSubscriptionPending && musicSubscriptions != null) {
            addSubscriptionPending = false
            musicSubscriptions.openSubscriptionAdd()
        }
    }
    val proUnlocked = LocalProUnlocked.current
    val context = LocalContext.current
    // Pushed pages search in their own overlay; the embedded Home tab uses the shell's one (see [onOpenSearch]).
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val searchList = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissSearchInput: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    val openSearch: () -> Unit = { if (embedded) onOpenSearch?.invoke() else searchExpanded = true }
    val sortAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    val favoriteKeys = remember(favorites) { favorites.mapTo(HashSet()) { it.key } }
    val folder = folderPath?.let { path -> library.folders.firstOrNull { it.path == path } }
    val entries: List<MediaEntry> = when {
        kind == LibraryKind.Folders && folder != null -> folder.items
        kind == LibraryKind.Videos -> library.videos
        kind == LibraryKind.Music -> library.music
        else -> emptyList()
    }
    val kindTitle = stringResource(
        when (kind) {
            LibraryKind.Videos -> R.string.browse_videos
            LibraryKind.Music -> R.string.browse_music
            LibraryKind.Folders -> R.string.browse_folders
            LibraryKind.Images -> R.string.browse_images
            LibraryKind.Aggregate -> R.string.aggregate_title
            LibraryKind.Emby -> R.string.browse_folders
        },
    )
    val folderTitle = folder?.name?.ifBlank { stringResource(R.string.media_unknown_folder) }
        ?: folderPath?.substringAfterLast('/')?.ifBlank { stringResource(R.string.media_unknown_folder) }
    val title = if (folderPath != null) folderTitle ?: kindTitle else kindTitle

    // The Music page pushed on top of the app (not the Home tab, which has the navigation bar) shows the same floating
    // bar as the Discover pages: 歌单 (playlists, where the others have home), the now-playing capsule and search. Search
    // then lives in the bar.
    val showFloatingBar = kind == LibraryKind.Music && !embedded && folderPath == null

    // Every folder is its own nav page; back always leaves this page (to the folder list, Home, ...).
    val closeOrGoUp: () -> Unit = onBack

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    LaunchedEffect(kind, folderPath) {
        selectionMode = false
        selectedUris = emptySet()
        confirmingDeleteSelected = false
        showSortMenu = false
        showMoreMenu = false
        listState.scrollToItem(0)
    }
    // The folder list itself has no files to select; inside a folder (and for videos / music) it does.
    val showingFolderList = kind == LibraryKind.Folders && folder == null

    // Glass dialogs render in the outermost Scaffold, so they need a host around the page.
    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            bottomBar = {
                if (showFloatingBar) DiscoverFloatingBar(backdrop = backdrop, onSearch = openSearch, onPlaylists = onOpenPlaylists)
            },
            topBar = {
                GlassTopAppBar(
                    title = title,
                    isContentScrolled = contentUnderTopBar.value,
                    contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        if (!embedded) {
                            GlassIconButton(onClick = closeOrGoUp) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                    contentDescription = stringResource(R.string.player_back),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        } else if (kind == LibraryKind.Music && folderPath == null && onOpenPlaylists != null && !com.rosenii.player.ui.LocalMusicHomeBar.current) {
                            // The Music page as the Home tab has no floating player bar (the navigation bar is there), so
                            // its 歌单 button sits at the top left instead.
                            GlassIconButton(
                                onClick = onOpenPlaylists,
                                modifier = Modifier.navTransitionSource(
                                    route = Route.Playlists,
                                    cornerRadius = 24.dp,
                                    containerColor = MiuixTheme.colorScheme.surfaceContainer,
                                    shape = CircleShape,
                                    sourceKey = "library-top-playlists",
                                ),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Playlist.toImageVector(),
                                    contentDescription = stringResource(R.string.discover_bar_playlists),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    },
                    actions = {
                        // Videos, Folders and Music share the same buttons: Search, Sort and More.
                        if (showSearchButton && !showFloatingBar) {
                            GlassIconButton(onClick = openSearch) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                    contentDescription = stringResource(R.string.action_search),
                                    modifier = Modifier.size(28.dp),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                        }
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
                                contentDescription = stringResource(R.string.sort_title),
                                modifier = Modifier.size(28.dp).glassPopupAnchorContent(sortAnchor),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        GlassIconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.glassPopupAnchor(
                                anchor = moreAnchor,
                                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                floating = true,
                            ),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.More.toImageVector(),
                                contentDescription = stringResource(R.string.network_more),
                                modifier = Modifier.size(28.dp).glassPopupAnchorContent(moreAnchor),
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
            // Embedded as the Home tab, the floating bottom bar covers the end of the list.
            val innerPadding = PaddingValues(
                top = scaffoldPadding.calculateTopPadding(),
                bottom = scaffoldPadding.calculateBottomPadding() + bottomPadding +
                    // Select mode: the action capsules float over the end of the list.
                    if (selectionMode && !showingFolderList) SelectionBarClearance else 0.dp,
            )
            Box(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                    Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                        PageList(listState, scrollBehavior, innerPadding) {
                            when {
                                !hasMediaPermission -> item(key = "permission") {
                                    PermissionCard(onRequestPermission)
                                }

                                loading && library.isEmpty -> item(key = "loading") {
                                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                        BasicComponent(
                                            title = stringResource(R.string.home_library_scanning),
                                            endActions = { InfiniteProgressIndicator() },
                                        )
                                    }
                                }

                                kind == LibraryKind.Folders && folder == null -> {
                                    item(key = "folders-title") {
                                        SmallTitle(text = pluralStringResource(R.plurals.media_count_folders, library.folders.size, library.folders.size))
                                    }
                                    if (library.folders.isEmpty()) {
                                        item(key = "folders-empty") {
                                            EmptyCard(stringResource(R.string.library_empty_folders))
                                        }
                                    } else if (fileLayout == FileLayout.Grid) {
                                        items(
                                            items = library.folders.chunked(2),
                                            key = { chunk -> "folders-${chunk.joinToString("|") { it.path }}" },
                                        ) { chunk ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = PageHorizontalPadding)
                                                    .padding(bottom = 8.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                chunk.forEach { item ->
                                                    FolderGridCard(
                                                        name = item.name.ifBlank { stringResource(R.string.media_unknown_folder) },
                                                        summary = pluralStringResource(R.plurals.media_count_items, item.items.size, item.items.size),
                                                        onClick = { onOpenFolder(item.path) },
                                                        onLongClick = { managingFolder = item },
                                                        sourceRoute = Route.Library(LibraryKind.Folders, item.path),
                                                        sourceKey = "library-folder-${item.path}",
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                                if (chunk.size < 2) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    } else {
                                        items(library.folders, key = { "folder-${it.path}" }) { item ->
                                            FolderRowCard(
                                                name = item.name.ifBlank { stringResource(R.string.media_unknown_folder) },
                                                summary = pluralStringResource(R.plurals.media_count_items, item.items.size, item.items.size),
                                                onClick = { onOpenFolder(item.path) },
                                                onLongClick = { managingFolder = item },
                                                sourceRoute = Route.Library(LibraryKind.Folders, item.path),
                                                sourceKey = "library-folder-${item.path}",
                                            )
                                        }
                                    }
                                }

                                else -> {
                                    // First row of the Music page: "My favorites" (left) and the listening history (right).
                                    if (kind == LibraryKind.Music && folder == null &&
                                        (onOpenDiscover != null || onOpenFavoriteMusic != null || onOpenListenHistory != null)
                                    ) {
                                        item(key = "music-entries") {
                                            MusicEntryRow(
                                                onOpenDiscover = onOpenDiscover,
                                                favoriteSummary = pluralStringResource(
                                                    R.plurals.media_count_music,
                                                    favoriteMusicCount,
                                                    favoriteMusicCount,
                                                ),
                                                onOpenFavorites = onOpenFavoriteMusic,
                                                historySummary = pluralStringResource(
                                                    R.plurals.media_count_music,
                                                    listenHistoryCount,
                                                    listenHistoryCount,
                                                ),
                                                onOpenHistory = onOpenListenHistory,
                                            )
                                        }
                                    }
                                    item(key = "items-title") {
                                        val count = when (kind) {
                                            LibraryKind.Videos -> pluralStringResource(R.plurals.media_count_videos, entries.size, entries.size)
                                            LibraryKind.Music -> pluralStringResource(R.plurals.media_count_music, entries.size, entries.size)
                                            LibraryKind.Folders, LibraryKind.Images, LibraryKind.Aggregate, LibraryKind.Emby -> pluralStringResource(R.plurals.media_count_items, entries.size, entries.size)
                                        }
                                        SmallTitle(text = count)
                                    }
                                    if (entries.isEmpty()) {
                                        item(key = "items-empty") {
                                            EmptyCard(
                                                stringResource(
                                                    when (kind) {
                                                        LibraryKind.Videos -> R.string.library_empty_videos
                                                        LibraryKind.Music -> R.string.library_empty_music
                                                        LibraryKind.Folders -> R.string.library_empty_items
                                                        LibraryKind.Images -> R.string.library_empty_images
                                                        LibraryKind.Aggregate, LibraryKind.Emby -> R.string.library_empty_items
                                                    },
                                                ),
                                            )
                                        }
                                    } else {
                                        mediaItems(
                                            entries = entries,
                                            layout = fileLayout,
                                            onClick = { entry ->
                                                if (selectionMode) {
                                                    selectedUris = if (entry.uri in selectedUris) selectedUris - entry.uri else selectedUris + entry.uri
                                                } else {
                                                    onPlay(entry)
                                                }
                                            },
                                            onLongClick = { entry ->
                                                editingEntry = entry
                                                renameText = entry.fileName
                                            },
                                            selectedUris = if (selectionMode) selectedUris else null,
                                        )
                                    }
                                }
                            }
                        }
                        if (kind == LibraryKind.Music && (view.sort == SortKey.Name || view.sort == SortKey.Default) && entries.isNotEmpty() &&
                            hasMediaPermission && !selectionMode
                        ) {
                            val columns = if (fileLayout == FileLayout.Grid) 2 else 1
                            AlphabetIndexBar(
                                names = entries.map { it.title },
                                ascending = view.musicEffective().ascending,
                                listState = listState,
                                // Item 0 is the count title; grid layouts put two entries in one lazy item.
                                lazyIndexOf = { 1 + it / columns },
                                modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding(), bottom = innerPadding.calculateBottomPadding()),
                            )
                        }
                    }
                }
                SelectionActionBar(
                    visible = selectionMode && !showingFolderList,
                    backdrop = backdrop,
                    selectedCount = selectedUris.size,
                    onSelectAll = { selectedUris = entries.mapTo(HashSet()) { it.uri } },
                    onInvert = { selectedUris = entries.mapTo(HashSet()) { it.uri } - selectedUris },
                    onDelete = { if (selectedUris.isNotEmpty()) confirmingDeleteSelected = true },
                    onCancel = {
                        selectionMode = false
                        selectedUris = emptySet()
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    bottomInset = scaffoldPadding.calculateBottomPadding() + bottomPadding + 8.dp,
                )
            }
        }

        run {
            PageViewMenu(
                show = showSortMenu,
                onDismissRequest = { showSortMenu = false },
                anchor = sortAnchor,
                backdrop = backdrop,
                page = when (kind) {
                    LibraryKind.Videos -> ViewPage.Videos
                    LibraryKind.Music -> ViewPage.Music
                    LibraryKind.Folders, LibraryKind.Images, LibraryKind.Aggregate, LibraryKind.Emby -> ViewPage.Folders
                },
                effectiveLayout = fileLayout,
                view = view,
                onViewChange = onViewChange,
            )

            val selectLabel = stringResource(R.string.network_select)
            val refreshLabel = stringResource(R.string.network_refresh)
            val playNextSelectedLabel = stringResource(R.string.library_play_next_selected, selectedUris.size)
            val privateSelectedLabel = stringResource(R.string.library_private_selected, selectedUris.size)
            val setHomeLabel = stringResource(R.string.home_page_set)
            val unsetHomeLabel = stringResource(R.string.home_page_unset)
            val bindMusicLabel = stringResource(R.string.music_bind_menu)
            val bindMusicCount = stringResource(R.string.music_bind_menu_count, musicSearch?.boundKeys?.size ?: 0)
            val addSourceLabel = stringResource(R.string.music_add_source)
            // Music page: select, refresh, set as home | bind music sites, add source. Other pages keep home in its own group.
            val musicMenu = kind == LibraryKind.Music && musicSearch != null
            val homeItem = onToggleHomePage?.let { toggle ->
                DropdownItem(
                    text = if (isHomePage) unsetHomeLabel else setHomeLabel,
                    onClick = {
                        showMoreMenu = false
                        toggle()
                    },
                )
            }
            val moreEntries = buildList {
                add(
                    DropdownEntry(
                        buildList {
                            if (!showingFolderList) {
                                add(
                                    DropdownItem(
                                        text = selectLabel,
                                        selected = selectionMode,
                                        onClick = {
                                            showMoreMenu = false
                                            selectionMode = !selectionMode
                                            if (!selectionMode) selectedUris = emptySet()
                                        },
                                    ),
                                )
                            }
                            add(
                                DropdownItem(
                                    text = refreshLabel,
                                    onClick = {
                                        showMoreMenu = false
                                        onRefreshLibrary()
                                    },
                                ),
                            )
                            if (musicMenu && homeItem != null) add(homeItem)
                        },
                    ),
                )
                if (musicMenu && musicSearch != null) {
                    val bound = musicSearch.boundKeys.size
                    add(
                        DropdownEntry(
                            listOf(
                                DropdownItem(
                                    text = bindMusicLabel,
                                    summary = if (bound > 0) bindMusicCount else null,
                                    onClick = {
                                        showMoreMenu = false
                                        if (proUnlocked) showBindSheet = true else context.toastProLocked()
                                    },
                                ),
                                DropdownItem(
                                    text = addSourceLabel,
                                    onClick = {
                                        showMoreMenu = false
                                        // 订阅源 is Pro only, so adding a subscription is too.
                                        if (proUnlocked) {
                                            if (musicSubscriptions != null) {
                                                musicSubscriptions.openSubscriptionAdd()
                                            } else {
                                                subscriptionsWanted = true
                                                addSubscriptionPending = true
                                            }
                                        } else {
                                            context.toastProLocked()
                                        }
                                    },
                                ),
                            ),
                        ),
                    )
                }
                if (!musicMenu && homeItem != null) add(DropdownEntry(listOf(homeItem)))
                if (selectionMode && selectedUris.isNotEmpty()) {
                    add(
                        DropdownEntry(
                            listOf(
                                DropdownItem(
                                    text = playNextSelectedLabel,
                                    onClick = {
                                        showMoreMenu = false
                                        onPlayAllNext(entries.filter { it.uri in selectedUris })
                                        selectionMode = false
                                        selectedUris = emptySet()
                                    },
                                ),
                                DropdownItem(
                                    text = privateSelectedLabel,
                                    onClick = {
                                        showMoreMenu = false
                                        onSetPrivateMany(entries.filter { it.uri in selectedUris }.map { it.toFavorite() })
                                        selectionMode = false
                                        selectedUris = emptySet()
                                    },
                                ),
                            ),
                        ),
                    )
                }
            }
            GlassIconDropdownMenu(
                visuals = AppGlass.popupVisuals(),
                show = showMoreMenu,
                onDismissRequest = { showMoreMenu = false },
                anchor = moreAnchor,
                anchorContent = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.More.toImageVector(),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(26.dp),
                    )
                },
                entries = moreEntries,
                backdrop = backdrop,
                collapseOnSelection = true,
            )
        }

        if (!embedded) {
            // The tabbed music search brings its own header blur (down to its tabs); the overlay's shorter band
            // would blur over them, so it is kept off (a zero scroll offset, and glass pills at all times).
            val ownHeader = kind == LibraryKind.Music && musicSearch != null
            GlassSearchOverlay(
                expanded = searchExpanded,
                onDismissRequest = { searchExpanded = false },
                label = stringResource(
                    when (kind) {
                        LibraryKind.Videos -> R.string.search_label_videos
                        LibraryKind.Music -> R.string.search_label_music
                        LibraryKind.Folders, LibraryKind.Images, LibraryKind.Aggregate, LibraryKind.Emby -> R.string.search_label
                    },
                ),
                scrollMaterialThreshold = if (ownHeader) Dp.Unspecified else SearchResultsTopGap,
                scrollOffset = {
                    if (ownHeader) 0f else if (searchList.firstVisibleItemIndex > 0) Float.MAX_VALUE else searchList.firstVisibleItemScrollOffset.toFloat()
                },
                blurEnabled = blurEnabled,
                style = style,
                searchIcon = MiuixIcons.Symbol.Search.toImageVector(),
                closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
            ) { query ->
                // Videos search the videos, Music the music, Folders every media file (Media's own scope).
                val results: @Composable () -> Unit = {
                    SearchResults(
                        query = query,
                        state = searchList,
                        layout = fileLayout,
                        library = library.scopedTo(kind),
                        hasMediaPermission = hasMediaPermission,
                        // Bound music sites add their results under the local ones.
                        network = if (kind == LibraryKind.Music) musicSearch else null,
                        bottomPadding = if (kind == LibraryKind.Music) FloatingBarClearance else 24.dp,
                    ) { entry ->
                        dismissSearchInput()
                        onPlay(entry)
                    }
                }
                // The music search carries the floating player bar, like the other music pages.
                if (kind == LibraryKind.Music) {
                    SearchResultsWithFloatingBar(
                        onClose = { dismissSearchInput(); searchExpanded = false },
                        onPlaylists = onOpenPlaylists,
                        content = results,
                    )
                } else {
                    results()
                }
            }
        }

        if (kind == LibraryKind.Music && musicSearch != null) {
            musicSubscriptions?.let { SubscriptionDialog(state = it, backdrop = backdrop, audio = true) }
            MusicBindSheet(
                show = showBindSheet,
                onDismiss = { showBindSheet = false },
                backdrop = backdrop,
                boundKeys = musicSearch.boundKeys,
                onConfirm = { keys ->
                    musicSearch.setBound(keys)
                    showBindSheet = false
                },
            )
        }

        val renameEntry = editingEntry
        val renameFavorite = renameEntry?.toFavorite()
        ManageDialog(
            show = renameEntry != null,
            onDismissRequest = { editingEntry = null },
            backdrop = backdrop,
            name = renameEntry?.fileName,
            favorite = renameFavorite != null && renameFavorite.key in favoriteKeys,
            onFavoriteChange = { checked ->
                if (renameFavorite != null) onSetFavorite(renameFavorite, checked)
            },
            privateSpace = renameFavorite != null && renameFavorite.key in privateKeys,
            onPrivateChange = { checked ->
                if (renameFavorite != null) onSetPrivate(renameFavorite, checked)
            },
        ) {
            TextField(
                value = renameText,
                onValueChange = { renameText = it },
                label = stringResource(R.string.media_rename_label),
                singleLine = true,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassDialogButton(
                    onClick = {
                        deletingEntry = renameEntry
                        editingEntry = null
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(
                        text = stringResource(R.string.media_delete),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                GlassDialogButton(
                    onClick = {
                        val entry = renameEntry
                        val newName = renameText.trim()
                        if (entry != null && newName.isNotEmpty()) {
                            // Only touch the file when the name actually changed.
                            if (newName != entry.fileName) onRenameMedia(entry, newName)
                            editingEntry = null
                        }
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = renameText.isNotBlank(),
                ) {
                    Text(
                        text = stringResource(R.string.media_save),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }

        val manageFolder = managingFolder
        val folderFavorite = manageFolder?.toFavorite()
        ManageDialog(
            show = manageFolder != null,
            onDismissRequest = { managingFolder = null },
            backdrop = backdrop,
            name = manageFolder?.name?.ifBlank { stringResource(R.string.media_unknown_folder) },
            favorite = folderFavorite != null && folderFavorite.key in favoriteKeys,
            onFavoriteChange = { checked ->
                if (folderFavorite != null) onSetFavorite(folderFavorite, checked)
            },
            privateSpace = folderFavorite != null && folderFavorite.key in privateKeys,
            onPrivateChange = { checked ->
                if (folderFavorite != null) onSetPrivate(folderFavorite, checked)
            },
        )

        SelectionDeleteDialog(
            show = confirmingDeleteSelected,
            backdrop = backdrop,
            summary = stringResource(R.string.selection_delete_media_summary, selectedUris.size),
            onConfirm = {
                val doomed = entries.filter { it.uri in selectedUris }
                confirmingDeleteSelected = false
                selectionMode = false
                selectedUris = emptySet()
                if (doomed.isNotEmpty()) onDeleteMediaMany(doomed)
            },
            onDismiss = { confirmingDeleteSelected = false },
        )

        val deleteEntry = deletingEntry
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = deleteEntry != null,
            onDismissRequest = { deletingEntry = null },
            backdrop = backdrop,
            title = stringResource(R.string.media_delete_title),
            summary = stringResource(R.string.media_delete_summary, deleteEntry?.fileName.orEmpty()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassDialogButton(
                    onClick = { deletingEntry = null },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                GlassDialogButton(
                    onClick = {
                        val entry = deleteEntry
                        if (entry != null) onDeleteMedia(entry)
                        deletingEntry = null
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(
                        text = stringResource(R.string.media_delete),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(onRequestPermission: () -> Unit) {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        BasicComponent(
            title = stringResource(R.string.media_permission_title),
            summary = stringResource(R.string.media_permission_summary),
            endActions = {
                TextButton(
                    text = stringResource(R.string.media_permission_grant),
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            },
            onClick = onRequestPermission,
        )
    }
}

@Composable
private fun EmptyCard(text: String) {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        BasicComponent(title = text)
    }
}

/**
 * First row of the Music page: "Discover", "My favorites" and "Listening history" as three equal cards side by
 * side. Each opens its page, which expands from the pressed card and closes back into it.
 */
@Composable
private fun MusicEntryRow(
    onOpenDiscover: (() -> Unit)?,
    favoriteSummary: String,
    onOpenFavorites: (() -> Unit)?,
    historySummary: String,
    onOpenHistory: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (onOpenDiscover != null) {
            MusicEntryCard(
                title = stringResource(R.string.discover_title),
                summary = stringResource(R.string.discover_summary),
                icon = MiuixIcons.Symbol.XiaomiOneFingerLink.toImageVector(),
                route = Route.Discover,
                sourceKey = "music-discover-entry",
                onClick = onOpenDiscover,
                modifier = Modifier.weight(1f),
            )
        }
        if (onOpenFavorites != null) {
            MusicEntryCard(
                title = stringResource(R.string.favorites_title),
                summary = favoriteSummary,
                icon = StarFillIcon,
                route = Route.Favorites(0),
                sourceKey = "music-favorites-entry",
                onClick = onOpenFavorites,
                modifier = Modifier.weight(1f),
            )
        }
        if (onOpenHistory != null) {
            MusicEntryCard(
                title = stringResource(R.string.listen_history_title),
                summary = historySummary,
                icon = HistoryIcon,
                route = Route.ListenHistory(0),
                sourceKey = "music-listen-history-entry",
                onClick = onOpenHistory,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MusicEntryCard(
    title: String,
    summary: String,
    icon: ImageVector,
    route: Route,
    sourceKey: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.navTransitionSource(
            route = route,
            cornerRadius = CardDefaults.CornerRadius,
            // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
            shape = RoundedCornerShape(CardDefaults.CornerRadius),
            containerColor = MiuixTheme.colorScheme.surfaceContainer,
            sourceKey = sourceKey,
        ),
        onClick = onClick,
    ) {
        // Icon and title share one row; the summary sits under it.
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = title,
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            Text(
                text = summary,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
