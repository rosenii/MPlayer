package com.rosenii.player.ui.pages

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaFolder
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.toFavorite
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.FolderGridCard
import com.rosenii.player.ui.FolderRowCard
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.PageList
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
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Full-screen second-level library page opened from Home or Browse. Folders drill down one level;
 * the system back gesture and the back button both navigate the same way.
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
    onPlay: (MediaEntry) -> Unit,
    onRenameMedia: (MediaEntry, String) -> Unit,
    onDeleteMedia: (MediaEntry) -> Unit,
    favorites: List<FavoriteItem>,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    privateKeys: Set<String>,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
) {
    var folderPath by rememberSaveable(kind) { mutableStateOf(initialFolderPath) }
    var editingEntry by remember { mutableStateOf<MediaEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingEntry by remember { mutableStateOf<MediaEntry?>(null) }
    var managingFolder by remember { mutableStateOf<MediaFolder?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val sortAnchor = rememberGlassPopupAnchor()
    val addAnchor = rememberGlassPopupAnchor()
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
        },
    )
    val folderTitle = folder?.name?.ifBlank { stringResource(R.string.media_unknown_folder) }
        ?: folderPath?.substringAfterLast('/')?.ifBlank { stringResource(R.string.media_unknown_folder) }
    val title = if (folderPath != null) folderTitle ?: kindTitle else kindTitle

    // Opened straight into a favorite folder: back leaves the page instead of showing the folder list.
    val canGoUp = folderPath != null && initialFolderPath == null
    val closeOrGoUp: () -> Unit = { if (canGoUp) folderPath = null else onBack() }
    // Only enabled inside a folder: at the top level the back gesture falls through to NavDisplay, which
    // plays the predictive slide-out for the whole page.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = canGoUp,
        onBackCompleted = { folderPath = null },
    )

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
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
        showSortMenu = false
        showAddMenu = false
        showMoreMenu = false
        listState.scrollToItem(0)
    }
    // The music page gets the same three top-bar buttons as the private space: Sort, Add and More.
    val musicBar = kind == LibraryKind.Music

    // Glass dialogs render in the outermost Scaffold, so they need a host around the page.
    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = title,
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = closeOrGoUp) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    actions = {
                        if (musicBar) {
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
                                onClick = { showAddMenu = true },
                                modifier = Modifier.glassPopupAnchor(
                                    anchor = addAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                    floating = true,
                                ),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                                    contentDescription = stringResource(R.string.network_add),
                                    modifier = Modifier.size(28.dp).glassPopupAnchorContent(addAnchor),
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
                        } else {
                            GlassIconButton(onClick = onRefreshLibrary) {
                                if (loading) {
                                    InfiniteProgressIndicator(
                                        color = MiuixTheme.colorScheme.onSurface,
                                        size = 22.dp,
                                        strokeWidth = 2.dp,
                                        orbitingDotSize = 2.5.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                                        contentDescription = stringResource(R.string.browse_rescan),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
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
                                                    onClick = { folderPath = item.path },
                                                    onLongClick = { managingFolder = item },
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
                                            onClick = { folderPath = item.path },
                                            onLongClick = { managingFolder = item },
                                        )
                                    }
                                }
                            }

                            else -> {
                                item(key = "items-title") {
                                    val count = when (kind) {
                                        LibraryKind.Videos -> pluralStringResource(R.plurals.media_count_videos, entries.size, entries.size)
                                        LibraryKind.Music -> pluralStringResource(R.plurals.media_count_music, entries.size, entries.size)
                                        LibraryKind.Folders -> pluralStringResource(R.plurals.media_count_items, entries.size, entries.size)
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
                }
            }
        }

        if (musicBar) {
            PageViewMenu(
                show = showSortMenu,
                onDismissRequest = { showSortMenu = false },
                anchor = sortAnchor,
                backdrop = backdrop,
                page = ViewPage.Media,
                effectiveLayout = fileLayout,
                view = view,
                onViewChange = onViewChange,
            )

            val playAllLabel = stringResource(R.string.library_play_all)
            val playAllNextLabel = stringResource(R.string.library_play_all_next)
            GlassIconDropdownMenu(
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
                                text = playAllLabel,
                                onClick = {
                                    showAddMenu = false
                                    onPlayAll(entries)
                                },
                            ),
                            DropdownItem(
                                text = playAllNextLabel,
                                onClick = {
                                    showAddMenu = false
                                    onPlayAllNext(entries)
                                },
                            ),
                        ),
                    ),
                ),
                backdrop = backdrop,
                collapseOnSelection = true,
            )

            val selectLabel = stringResource(R.string.network_select)
            val refreshLabel = stringResource(R.string.network_refresh)
            val playNextSelectedLabel = stringResource(R.string.library_play_next_selected, selectedUris.size)
            val moreEntries = buildList {
                add(
                    DropdownEntry(
                        listOf(
                            DropdownItem(
                                text = selectLabel,
                                selected = selectionMode,
                                onClick = {
                                    showMoreMenu = false
                                    selectionMode = !selectionMode
                                    if (!selectionMode) selectedUris = emptySet()
                                },
                            ),
                            DropdownItem(
                                text = refreshLabel,
                                onClick = {
                                    showMoreMenu = false
                                    onRefreshLibrary()
                                },
                            ),
                        ),
                    ),
                )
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
                            ),
                        ),
                    )
                }
            }
            GlassIconDropdownMenu(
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

        val deleteEntry = deletingEntry
        GlassDialog(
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
