package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.PRIVATE_ROOT
import com.rosenii.player.library.PrivateFolder
import com.rosenii.player.library.PrivateItem
import com.rosenii.player.library.PrivateSpaceStore
import com.rosenii.player.library.toMediaEntry
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.toFavorite
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.FolderGridCard
import com.rosenii.player.ui.FolderRowCard
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.MediaGridCard
import com.rosenii.player.ui.MediaRowCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.SelectionDeleteDialog
import com.rosenii.player.ui.SelectionBarClearance
import com.rosenii.player.ui.SelectionActionBar
import androidx.compose.foundation.layout.PaddingValues
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.sortedFor
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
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
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One row of the private space: a folder made here, or something imported from the library / a network source. */
private sealed interface PrivateRow {
    val key: String

    data class Folder(val folder: PrivateFolder, val count: Int) : PrivateRow {
        override val key: String get() = "v:${folder.id}"
    }

    data class Entry(val entry: PrivateItem) : PrivateRow {
        override val key: String get() = "i:${entry.item.key}"
    }
}

private const val LOCATION_FOLDER = "v:"
private const val LOCATION_LOCAL = "l:"

/**
 * The private space: a full-screen page with the same glass top bar as the other pages. The top-right buttons
 * are Sort, Add (Import / New folder) and More (Select / Refresh), like the Network page. Local files that are
 * imported are really moved in (and out again when they are removed); see [PrivateSpaceStore].
 */
@Composable
fun PrivateSpaceScreen(
    store: PrivateSpaceStore,
    /** True while files are being moved in or out, which can take a while for big videos. */
    busy: Boolean,
    /** Moves what was picked in the import sheet into the private folder [String] (see MPlayerApp.movePrivate). */
    onImport: (List<FavoriteItem>, String) -> Unit,
    /** Puts the given files (keys) and everything in the given folders (ids) back into the media library. */
    onRestore: (Set<String>, List<String>) -> Unit,
    library: MediaLibrary,
    fileLayout: FileLayout,
    view: PageView,
    onViewChange: (PageView) -> Unit,
    hasMediaPermission: Boolean,
    onRefreshLibrary: () -> Unit,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit = {},
    initialLocation: String? = null,
    /** A file of an imported device folder, with the files listed around it. */
    onPlay: (MediaEntry, List<MediaEntry>) -> Unit,
    /** A video moved into the private space, with the videos of the same private folder as listed. */
    onPlayVideo: (FavoriteItem, List<FavoriteItem>) -> Unit,
    onOpenItem: (FavoriteItem) -> Unit,
    favorites: List<FavoriteItem>,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
) {
    // Where the user is: null = the private root; "v:<id>" = a folder made here; "l:<path>" = a device
    // folder that was imported (its files are listed from the library). Each folder is its own nav page.
    val current = initialLocation
    val folderId = current?.takeIf { it.startsWith(LOCATION_FOLDER) }?.removePrefix(LOCATION_FOLDER)
    val localPath = current?.takeIf { it.startsWith(LOCATION_LOCAL) }?.removePrefix(LOCATION_LOCAL)
    val parentId = folderId ?: PRIVATE_ROOT

    val goUp: () -> Unit = onBack

    var selectionMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmingDeleteSelected by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var managingItem by remember { mutableStateOf<FavoriteItem?>(null) }
    var managingFolder by remember { mutableStateOf<PrivateFolder?>(null) }
    var renameText by remember { mutableStateOf("") }

    val sortAnchor = rememberGlassPopupAnchor()
    val addAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()

    val favoriteKeys = remember(favorites) { favorites.mapTo(HashSet()) { it.key } }
    val privateKeys = remember(store.items) { store.items.mapTo(HashSet()) { it.item.key } }

    // Rows of the current private folder: folders first, then files, both ordered by the page's sort choice.
    val rows = remember(store.items, store.folders, parentId, view) {
        val folderRows = store.folders
            .filter { it.parentId == parentId }
            .sortedFor(view, added = { it.addedAt }, name = { it.name })
            .map { folder ->
                PrivateRow.Folder(
                    folder = folder,
                    count = store.items.count { it.parentId == folder.id } +
                        store.folders.count { it.parentId == folder.id },
                )
            }
        val itemRows = store.items
            .filter { it.parentId == parentId }
            .sortedFor(view, added = { it.item.addedAt }, name = { it.item.name })
            .map { PrivateRow.Entry(it) }
        folderRows + itemRows
    }

    // Files of an imported device folder, read live from the library.
    val localFolder = localPath?.let { path -> library.folders.firstOrNull { it.path == path } }
    val localEntries = remember(localFolder, view) {
        localFolder?.items.orEmpty().sortedFor(view, added = { it.dateAddedMs }, name = { it.title })
    }

    val unknownFolder = stringResource(R.string.media_unknown_folder)
    val rootTitle = stringResource(R.string.private_title)
    val title = when {
        folderId != null -> store.folders.firstOrNull { it.id == folderId }?.name ?: rootTitle
        localPath != null -> localFolder?.name?.ifBlank { unknownFolder }
            ?: localPath.substringAfterLast('/').ifBlank { unknownFolder }

        else -> rootTitle
    }

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    LaunchedEffect(current) {
        selectionMode = false
        selectedKeys = emptySet()
        confirmingDeleteSelected = false
        showSortMenu = false
        showAddMenu = false
        showMoreMenu = false
        listState.scrollToItem(0)
    }

    val toggleSelection: (String) -> Unit = { key ->
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
    }
    val openRow: (PrivateRow) -> Unit = { row ->
        when (row) {
            is PrivateRow.Folder -> onOpenFolder(LOCATION_FOLDER + row.folder.id)
            is PrivateRow.Entry -> {
                val item = row.entry.item
                if (item.kind == FavoriteKind.LocalFolder) {
                    onOpenFolder(LOCATION_LOCAL + item.target)
                } else if (item.kind == FavoriteKind.LocalMedia && item.isVideo) {
                    val videos = rows.filterIsInstance<PrivateRow.Entry>().map { it.entry.item }
                        .filter { it.kind == FavoriteKind.LocalMedia && it.isVideo }
                    onPlayVideo(item, videos)
                } else {
                    onOpenItem(item)
                }
            }
        }
    }
    val manageRow: (PrivateRow) -> Unit = { row ->
        when (row) {
            is PrivateRow.Folder -> {
                renameText = row.folder.name
                managingFolder = row.folder
            }

            is PrivateRow.Entry -> managingItem = row.entry.item
        }
    }
    val removeSelected: () -> Unit = {
        val folderIds = selectedKeys.filter { it.startsWith("v:") }.map { it.removePrefix("v:") }
        val itemKeys = selectedKeys.filter { it.startsWith("i:") }.mapTo(HashSet()) { it.removePrefix("i:") }
        onRestore(itemKeys, folderIds)
        selectedKeys = emptySet()
        selectionMode = false
    }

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
                        GlassIconButton(onClick = goUp) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    actions = {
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
                                modifier = Modifier
                                    .size(28.dp)
                                    .glassPopupAnchorContent(sortAnchor),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        // Files of an imported device folder are read-only here, so there is nothing to add.
                        if (localPath == null) {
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
                                    modifier = Modifier
                                        .size(28.dp)
                                        .glassPopupAnchorContent(addAnchor),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                        }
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
                                modifier = Modifier
                                    .size(28.dp)
                                    .glassPopupAnchorContent(moreAnchor),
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
            // Select mode: the action capsules float over the end of the list.
            val selecting = selectionMode && localPath == null
            val innerPadding = if (selecting) {
                PaddingValues(
                    top = scaffoldPadding.calculateTopPadding(),
                    bottom = scaffoldPadding.calculateBottomPadding() + SelectionBarClearance,
                )
            } else {
                scaffoldPadding
            }
            Box(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                    Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                        PageList(listState, scrollBehavior, innerPadding) {
                            if (localPath != null) {
                                item(key = "local-title") {
                                    SmallTitle(
                                        text = pluralStringResource(
                                            R.plurals.media_count_items,
                                            localEntries.size,
                                            localEntries.size,
                                        ),
                                    )
                                }
                                if (localEntries.isEmpty()) {
                                    item(key = "local-empty") { PrivateEmptyCard(stringResource(R.string.library_empty_items)) }
                                } else {
                                    mediaItems(entries = localEntries, layout = fileLayout, onClick = { onPlay(it, localEntries) }, showPlayNext = false)
                                }
                            } else {
                                if (busy) {
                                    item(key = "private-busy") { PrivateEmptyCard(stringResource(R.string.private_working)) }
                                }
                                item(key = "private-title") {
                                    SmallTitle(
                                        text = pluralStringResource(R.plurals.media_count_items, rows.size, rows.size),
                                    )
                                }
                                if (rows.isEmpty()) {
                                    item(key = "private-empty") {
                                        PrivateEmptyCard(
                                            title = stringResource(R.string.private_empty),
                                            summary = stringResource(R.string.private_empty_summary),
                                        )
                                    }
                                } else if (fileLayout == FileLayout.Grid) {
                                    items(
                                        items = rows.chunked(2),
                                        key = { chunk -> chunk.joinToString("|") { it.key } },
                                    ) { chunk ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = PageHorizontalPadding)
                                                .padding(bottom = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            chunk.forEach { row ->
                                                PrivateRowView(
                                                    row = row,
                                                    grid = true,
                                                    library = library,
                                                    selectionMode = selectionMode,
                                                    selected = row.key in selectedKeys,
                                                    onClick = { if (selectionMode) toggleSelection(row.key) else openRow(row) },
                                                    onLongClick = { if (selectionMode) toggleSelection(row.key) else manageRow(row) },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            if (chunk.size < 2) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                } else {
                                    items(rows, key = { it.key }) { row ->
                                        PrivateRowView(
                                            row = row,
                                            grid = false,
                                            library = library,
                                            selectionMode = selectionMode,
                                            selected = row.key in selectedKeys,
                                            onClick = { if (selectionMode) toggleSelection(row.key) else openRow(row) },
                                            onLongClick = { if (selectionMode) toggleSelection(row.key) else manageRow(row) },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                SelectionActionBar(
                    visible = selecting,
                    backdrop = backdrop,
                    selectedCount = selectedKeys.size,
                    onSelectAll = { selectedKeys = rows.mapTo(HashSet()) { it.key } },
                    onInvert = { selectedKeys = rows.mapTo(HashSet()) { it.key } - selectedKeys },
                    onDelete = { if (selectedKeys.isNotEmpty()) confirmingDeleteSelected = true },
                    onCancel = {
                        selectionMode = false
                        selectedKeys = emptySet()
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    bottomInset = scaffoldPadding.calculateBottomPadding() + 8.dp,
                )
            }
        }

        SelectionDeleteDialog(
            show = confirmingDeleteSelected,
            backdrop = backdrop,
            summary = stringResource(R.string.selection_delete_private_summary, selectedKeys.size),
            onConfirm = {
                confirmingDeleteSelected = false
                removeSelected()
            },
            onDismiss = { confirmingDeleteSelected = false },
        )

        // Top-bar menus: Sort / view, Add, More.
        PageViewMenu(
            show = showSortMenu,
            onDismissRequest = { showSortMenu = false },
            anchor = sortAnchor,
            backdrop = backdrop,
            page = ViewPage.Private,
            effectiveLayout = fileLayout,
            view = view,
            onViewChange = onViewChange,
        )

        val importLabel = stringResource(R.string.private_import)
        val newFolderLabel = stringResource(R.string.private_new_folder)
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
                            text = importLabel,
                            onClick = {
                                showAddMenu = false
                                showImport = true
                            },
                        ),
                        DropdownItem(
                            text = newFolderLabel,
                            onClick = {
                                showAddMenu = false
                                newFolderName = ""
                                showNewFolder = true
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
        val removeLabel = stringResource(R.string.private_remove_selected, selectedKeys.size)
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
                                if (!selectionMode) selectedKeys = emptySet()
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
            if (selectionMode && selectedKeys.isNotEmpty()) {
                add(
                    DropdownEntry(
                        listOf(
                            DropdownItem(
                                text = removeLabel,
                                onClick = {
                                    showMoreMenu = false
                                    removeSelected()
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

        // Import: pick folders / videos / music from the media library.
        ImportSheet(
            show = showImport,
            onDismiss = { showImport = false },
            backdrop = backdrop,
            library = library,
            privateKeys = privateKeys,
            onImport = { picked -> onImport(picked, parentId) },
        )

        // New folder.
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = showNewFolder,
            onDismissRequest = { showNewFolder = false },
            backdrop = backdrop,
            title = stringResource(R.string.private_new_folder),
            summary = null,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = stringResource(R.string.private_folder_name),
                    singleLine = true,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButton(
                        onClick = { showNewFolder = false },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                    GlassDialogButton(
                        onClick = {
                            store.createFolder(newFolderName, parentId)
                            showNewFolder = false
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                        enabled = newFolderName.isNotBlank(),
                    ) {
                        Text(
                            text = stringResource(R.string.private_folder_create),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }

        // Long-press on something imported: the shared Manage dialog (turning the private switch off moves it back).
        val manageItem = managingItem
        ManageDialog(
            show = manageItem != null,
            onDismissRequest = { managingItem = null },
            backdrop = backdrop,
            name = manageItem?.name?.ifBlank { unknownFolder },
            favorite = manageItem != null && manageItem.key in favoriteKeys,
            onFavoriteChange = { checked ->
                if (manageItem != null) onSetFavorite(manageItem, checked)
            },
            privateSpace = manageItem != null && manageItem.key in privateKeys,
            onPrivateChange = { checked ->
                if (manageItem != null && !checked) {
                    onRestore(setOf(manageItem.key), emptyList())
                    managingItem = null
                }
            },
        )

        // Long-press on a folder made here: rename or delete it (its files go back to the library).
        val manageFolder = managingFolder
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = manageFolder != null,
            onDismissRequest = { managingFolder = null },
            backdrop = backdrop,
            title = stringResource(R.string.manage_title),
            summary = manageFolder?.name,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = stringResource(R.string.private_folder_name),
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
                            if (manageFolder != null) onRestore(emptySet(), listOf(manageFolder.id))
                            managingFolder = null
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
                            if (manageFolder != null) store.renameFolder(manageFolder.id, renameText)
                            managingFolder = null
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
        }
    }
}

@Composable
private fun PrivateEmptyCard(title: String, summary: String? = null) {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        BasicComponent(title = title, summary = summary)
    }
}

/** A row or grid cell of the private space, with a checkbox on top while the page is in selection mode. */
@Composable
private fun PrivateRowView(
    row: PrivateRow,
    grid: Boolean,
    library: MediaLibrary,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unknownFolder = stringResource(R.string.media_unknown_folder)
    val cardModifier = Modifier.fillMaxWidth()
    val folderRoute = when (row) {
        is PrivateRow.Folder -> Route.Private(LOCATION_FOLDER + row.folder.id)
        is PrivateRow.Entry -> {
            val item = row.entry.item
            when (item.kind) {
                FavoriteKind.LocalFolder -> Route.Private(LOCATION_LOCAL + item.target)
                FavoriteKind.RemoteFolder -> Route.Remote(item.sourceId, item.target)
                FavoriteKind.VodSite -> Route.Vod(item.target)
                else -> null
            }
        }
    }
    val folderSourceKey = "private-folder-${row.key}"
    Box(modifier = modifier) {
        when (row) {
            is PrivateRow.Folder -> {
                val summary = pluralStringResource(R.plurals.media_count_items, row.count, row.count)
                if (grid) {
                    FolderGridCard(
                        name = row.folder.name,
                        summary = summary,
                        onClick = onClick,
                        onLongClick = onLongClick,
                        modifier = cardModifier,
                        sourceRoute = folderRoute,
                        sourceKey = folderSourceKey,
                    )
                } else {
                    FolderRowCard(
                        name = row.folder.name,
                        summary = summary,
                        onClick = onClick,
                        onLongClick = onLongClick,
                        modifier = cardModifier,
                        sourceRoute = folderRoute,
                        sourceKey = folderSourceKey,
                    )
                }
            }

            is PrivateRow.Entry -> {
                val item = row.entry.item
                val file = row.entry.file
                // A file of the vault is no longer in the media library, so its list data comes from the private index.
                val resolved = if (file != null) {
                    ResolvedFavorite(item = item, media = file.toMediaEntry(), description = null, folderSummary = null)
                } else {
                    resolveFavorite(item, library)
                }
                if (item.isFolder) {
                    if (grid) {
                        FolderGridCard(
                            name = item.name.ifBlank { unknownFolder },
                            summary = resolved.folderSummary,
                            onClick = onClick,
                            onLongClick = onLongClick,
                            modifier = cardModifier,
                            sourceRoute = folderRoute,
                            sourceKey = folderSourceKey,
                        )
                    } else {
                        FolderRowCard(
                            name = item.name.ifBlank { unknownFolder },
                            summary = resolved.folderSummary,
                            onClick = onClick,
                            onLongClick = onLongClick,
                            modifier = cardModifier,
                            sourceRoute = folderRoute,
                            sourceKey = folderSourceKey,
                        )
                    }
                } else {
                    resolved.media?.let { media ->
                        if (grid) {
                            MediaGridCard(
                                entry = media,
                                onClick = onClick,
                                onLongClick = onLongClick,
                                description = resolved.description,
                                showPlayNext = false,
                                modifier = cardModifier,
                            )
                        } else {
                            MediaRowCard(
                                entry = media,
                                onClick = onClick,
                                onLongClick = onLongClick,
                                description = resolved.description,
                                showPlayNext = false,
                                modifier = cardModifier,
                            )
                        }
                    }
                }
            }
        }
        if (selectionMode) {
            Checkbox(
                state = if (selected) ToggleableState.On else ToggleableState.Off,
                onClick = onClick,
                modifier = Modifier
                    .align(if (grid) Alignment.TopEnd else Alignment.CenterEnd)
                    .padding(
                        top = if (grid) 16.dp else 0.dp,
                        end = if (grid) 16.dp else PageHorizontalPadding + 16.dp,
                    ),
            )
        }
    }
}

/** What the import sheet can offer: a library folder, video or music file that is not private yet. */
private class ImportCandidate(
    val item: FavoriteItem,
    val title: String,
    val itemCount: Int?,
    val subtitle: String?,
)

/**
 * Bottom sheet for "Import": switch between folders, videos and music of the media library, tick what should
 * move into the private space and confirm.
 */
@Composable
private fun ImportSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    library: MediaLibrary,
    privateKeys: Set<String>,
    onImport: (List<FavoriteItem>) -> Unit,
) {
    var tab by remember(show) { mutableIntStateOf(0) }
    var picked by remember(show) { mutableStateOf<Map<String, FavoriteItem>>(emptyMap()) }

    val folders = remember(library, privateKeys) {
        library.folders
            .map { folder ->
                ImportCandidate(folder.toFavorite(), folder.name, folder.items.size, null)
            }
            .filter { it.item.key !in privateKeys }
    }
    val videos = remember(library, privateKeys) {
        library.videos
            .map { ImportCandidate(it.toFavorite(), it.title, null, it.folderName) }
            .filter { it.item.key !in privateKeys }
    }
    val music = remember(library, privateKeys) {
        library.music
            .map { ImportCandidate(it.toFavorite(), it.title, null, it.artist ?: it.folderName) }
            .filter { it.item.key !in privateKeys }
    }
    val shown = when (tab) {
        0 -> folders
        1 -> videos
        else -> music
    }
    val unknownFolder = stringResource(R.string.media_unknown_folder)

    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.private_import_title),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(R.string.browse_folders, R.string.browse_videos, R.string.browse_music)
                    .forEachIndexed { index, label ->
                        if (tab == index) {
                            TextButton(
                                text = stringResource(label),
                                onClick = { tab = index },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        } else {
                            TextButton(
                                text = stringResource(label),
                                onClick = { tab = index },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
            }
            Text(
                text = stringResource(R.string.private_import_hint),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.footnote1.fontSize,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 8.dp),
            )
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                if (shown.isEmpty()) {
                    item(key = "import-empty") {
                        BasicComponent(title = stringResource(R.string.private_import_empty))
                    }
                }
                items(shown, key = { it.item.key }) { candidate ->
                    val key = candidate.item.key
                    val checked = key in picked
                    val toggle: () -> Unit = {
                        picked = if (checked) picked - key else picked + (key to candidate.item)
                    }
                    BasicComponent(
                        title = candidate.title.ifBlank { unknownFolder },
                        summary = candidate.itemCount?.let {
                            pluralStringResource(R.plurals.media_count_items, it, it)
                        } ?: candidate.subtitle,
                        startAction = {
                            Checkbox(
                                state = if (checked) ToggleableState.On else ToggleableState.Off,
                                onClick = toggle,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                        },
                        onClick = toggle,
                    )
                }
            }
            TextButton(
                text = stringResource(R.string.private_import_confirm, picked.size),
                onClick = {
                    onImport(picked.values.toList())
                    onDismiss()
                },
                enabled = picked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}
