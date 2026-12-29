package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.rosenii.player.rememberSettingsStore
import com.rosenii.player.resources.*
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.toFavorite
import com.rosenii.player.ui.LocalWideNav
import com.rosenii.player.ui.WideNav
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.SelectionActionBar
import com.rosenii.player.ui.SelectionBarClearance
import com.rosenii.player.ui.SelectionDeleteDialog
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.symbol.More
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.ui.ImageThumb
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.ViewerImage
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
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Sort
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.rosenii.player.ui.Route
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.theme.MiuixTheme
import org.jetbrains.compose.resources.stringResource

/** "图像和写真": every picture of the device in a grid (grouped and ordered from the top-bar menu); a tap opens the viewer at that picture. */
@Composable
fun ImagesScreen(
    library: MediaLibrary,
    loading: Boolean,
    /** Whether the platform lets the app read its pictures; the page shows the permission card while false. */
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onBack: () -> Unit,
    onOpenImage: (images: List<ViewerImage>, index: Int) -> Unit,
    /** Formats a day heading of the "group by date" view in the device's locale, e.g. "December 24, 2026". */
    formatDate: (Long) -> String,
    /** Pictures of Photos on iOS cannot be renamed by an app; the page hides the rename field there. */
    allowRename: Boolean = true,
    /** Keys of the pictures hidden in the private space (the manage dialog's switch). */
    privateKeys: Set<String> = emptySet(),
    /** Whether this platform can hide pictures in the private space. */
    privateEnabled: Boolean = true,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit = { _, _ -> },
    /** The more menu's 加入到隐私空间 for the selected pictures, all in one go. */
    onSetPrivateMany: (List<FavoriteItem>) -> Unit = { list -> list.forEach { onSetPrivate(it, true) } },
    onRenameMedia: (MediaEntry, String) -> Unit = { _, _ -> },
    onDeleteMedia: (MediaEntry) -> Unit = {},
    /** Deletes several pictures with one system consent request (the select bar's 全部删除). */
    onDeleteMediaMany: (List<MediaEntry>) -> Unit = { list -> list.forEach(onDeleteMedia) },
    /** Shown as the app's Home tab (no back button, above [bottomPadding] of bottom bar) instead of as a pushed page. */
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    isHomePage: Boolean = false,
    onToggleHomePage: (() -> Unit)? = null,
) {
    val store = rememberSettingsStore()
    var view by remember { mutableStateOf(ImagesView.read(store)) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val sortAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmingDeleteSelected by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<MediaEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingEntry by remember { mutableStateOf<MediaEntry?>(null) }
    val updateView: (ImagesView) -> Unit = { updated ->
        view = updated
        ImagesView.write(store, updated)
    }

    val screenWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val defaultColumns = if (screenWidth >= 600.dp) 5 else 3
    // Pictures per row: pinch the grid to change it (1..16); the choice is remembered.
    var columns by remember { mutableStateOf(ImagesView.loadColumns(store, defaultColumns)) }
    val gap = when {
        columns <= 4 -> 4.dp
        columns <= 8 -> 3.dp
        else -> 2.dp
    }
    val corner = when {
        columns <= 4 -> 8.dp
        columns <= 8 -> 4.dp
        else -> 2.dp
    }
    // A dense grid needs smaller thumbnails: there are many more on screen at once.
    val thumbPx = when {
        columns <= 3 -> 320
        columns <= 6 -> 200
        columns <= 10 -> 128
        else -> 96
    }
    val rootFolderLabel = stringResource(Res.string.images_root_folder)
    // The pictures ordered by the chosen key, then grouped; [images] is the order the grid (and the viewer) shows.
    val groups = remember(library.images, view, rootFolderLabel, formatDate) {
        val sorted = library.images.sortedWith(imageComparator(view))
        when (view.group) {
            ImageGroup.Flat -> listOf(ImageSection("all", null, sorted))
            ImageGroup.Folder -> sorted.groupBy { it.folderPath }.map { (path, list) ->
                ImageSection("f:$path", path.substringAfterLast('/').ifBlank { rootFolderLabel }, list)
            }
            ImageGroup.Date -> {
                // Grouping by the formatted local day keeps the headings in the device's calendar and time zone.
                sorted.groupBy { formatDate(imageTime(it, view.sort)) }.map { (day, list) ->
                    ImageSection("d:$day", day, list)
                }
            }
        }
    }
    val images = remember(groups) { groups.flatMap { it.items } }
    val viewerImages = remember(images) { images.map { ViewerImage(it.fileName, it.uri) } }
    val entries = remember(groups, columns) {
        buildList {
            var start = 0
            groups.forEach { section ->
                section.title?.let { add(ImageListEntry.Header("h-${section.key}", it, section.items.size)) }
                section.items.indices.chunked(columns).forEach { chunk ->
                    add(ImageListEntry.Row("r-${section.key}-${start + chunk.first()}", start + chunk.first(), chunk.size))
                }
                start += section.items.size
            }
        }
    }

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val lazyState = rememberLazyListState()
    val entriesNow by rememberUpdatedState(entries)
    val columnsNow by rememberUpdatedState(columns)
    // The first picture on screen when the column count changes: the grid is scrolled back to it afterwards.
    var anchorImage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(entries) {
        val anchor = anchorImage ?: return@LaunchedEffect
        anchorImage = null
        val row = entries.indexOfFirst { it is ImageListEntry.Row && anchor in it.start until it.start + it.count }
        // Item 0 of the list is the count title.
        if (row >= 0) lazyState.scrollToItem(row + 1)
    }
    fun firstVisibleImage(): Int? {
        val from = lazyState.firstVisibleItemIndex - 1
        if (from < 0) return 0
        return entriesNow.drop(from).firstNotNullOfOrNull { (it as? ImageListEntry.Row)?.start }
    }
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(lazyState, scrollBehavior) {
        computedStateOf { lazyState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    // As the Home tab of a wide window, the navigation capsule takes the title's place.
                    title = if (LocalWideNav.current == WideNav.Capsule) "" else stringResource(Res.string.browse_images),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        if (!embedded) {
                            GlassIconButton(onClick = onBack) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                    contentDescription = stringResource(Res.string.player_back),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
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
                                imageVector = MiuixIcons.Symbol.Sort.toImageVector(),
                                contentDescription = stringResource(Res.string.sort_title),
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
                                contentDescription = stringResource(Res.string.network_more),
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
            // Embedded as the Home tab, the floating bottom bar covers the end of the list; select mode adds its capsules.
            val innerPadding = PaddingValues(
                top = scaffoldPadding.calculateTopPadding(),
                bottom = scaffoldPadding.calculateBottomPadding() + bottomPadding +
                    if (selectionMode) SelectionBarClearance else 0.dp,
            )
            Box(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface)
                        .pointerInput(Unit) {
                            // Two fingers change the column count: spreading them makes the pictures bigger (fewer per
                            // row), pinching makes them smaller. Watched before the list, which keeps its own scrolling.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                val startColumns = columnsNow
                                var scale = 1f
                                var pinching = false
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.count { it.pressed } >= 2) {
                                        pinching = true
                                        scale *= event.calculateZoom()
                                        val target = (startColumns / scale).roundToInt().coerceIn(MIN_COLUMNS, MAX_COLUMNS)
                                        if (target != columnsNow) {
                                            if (anchorImage == null) anchorImage = firstVisibleImage()
                                            columns = target
                                        }
                                    }
                                    // Also after one finger has lifted: no scroll, fling or tap may follow a pinch.
                                    if (pinching) event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                                if (pinching) ImagesView.saveColumns(store, columnsNow)
                            }
                        },
                ) {
                    PageList(lazyState, scrollBehavior, innerPadding) {
                        if (!hasPermission) {
                            item(key = "images-permission") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(
                                        title = stringResource(Res.string.media_permission_title),
                                        summary = stringResource(Res.string.media_permission_summary),
                                        endActions = {
                                            TextButton(
                                                text = stringResource(Res.string.media_permission_grant),
                                                onClick = onRequestPermission,
                                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                            )
                                        },
                                        onClick = onRequestPermission,
                                    )
                                }
                            }
                        } else if (images.isEmpty()) {
                            item(key = "images-empty") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(title = stringResource(Res.string.library_empty_images))
                                }
                            }
                        } else {
                            item(key = "images-title") {
                                SmallTitle(text = stringResource(Res.string.images_count, images.size))
                            }
                            items(entries.size, key = { entries[it].key }) { entryIndex ->
                                when (val entry = entries[entryIndex]) {
                                    is ImageListEntry.Header -> SmallTitle(text = "${entry.title} (${entry.count})")
                                    is ImageListEntry.Row -> Row(
                                        modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = gap),
                                        horizontalArrangement = Arrangement.spacedBy(gap),
                                    ) {
                                        for (index in entry.start until entry.start + entry.count) {
                                            val image = images[index]
                                            val selected = image.uri in selectedUris
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1f)
                                                    // The viewer expands out of this thumbnail and collapses back into it (一镜到底).
                                                    .navTransitionSource(
                                                        route = Route.ImageViewer,
                                                        cornerRadius = corner,
                                                        shape = RoundedCornerShape(corner),
                                                        containerColor = MiuixTheme.colorScheme.secondaryContainer,
                                                        sourceKey = "image-${image.uri}",
                                                    )
                                                    .clip(RoundedCornerShape(corner))
                                                    .pointerInput(image.uri, selectionMode, index) {
                                                        detectTapGestures(
                                                            onLongPress = {
                                                                // Select mode taps pick pictures; the manage dialog is for the normal mode.
                                                                if (!selectionMode) {
                                                                    editingEntry = image
                                                                    renameText = image.fileName
                                                                }
                                                            },
                                                            onTap = {
                                                                if (selectionMode) {
                                                                    selectedUris =
                                                                        if (selected) selectedUris - image.uri else selectedUris + image.uri
                                                                } else {
                                                                    onOpenImage(viewerImages, index)
                                                                }
                                                            },
                                                        )
                                                    },
                                            ) {
                                                ImageThumb(
                                                    source = image.uri,
                                                    px = thumbPx,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                                if (selectionMode && selected) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.25f))
                                                            .border(2.dp, MiuixTheme.colorScheme.primary, RoundedCornerShape(corner)),
                                                    )
                                                }
                                                // A check box fits only a thumbnail of some size; the tint marks the dense ones.
                                                if (selectionMode && columns <= 6) {
                                                    Checkbox(
                                                        state = if (selected) ToggleableState.On else ToggleableState.Off,
                                                        onClick = {
                                                            selectedUris =
                                                                if (selected) selectedUris - image.uri else selectedUris + image.uri
                                                        },
                                                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                                                    )
                                                }
                                            }
                                        }
                                        repeat(columns - entry.count) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
                SelectionActionBar(
                    visible = selectionMode,
                    backdrop = backdrop,
                    selectedCount = selectedUris.size,
                    onSelectAll = { selectedUris = images.mapTo(HashSet()) { it.uri } },
                    onInvert = { selectedUris = images.mapTo(HashSet()) { it.uri } - selectedUris },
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

        val selectLabel = stringResource(Res.string.network_select)
        val refreshLabel = stringResource(Res.string.network_refresh)
        val setHomeLabel = stringResource(Res.string.home_page_set)
        val privateSelectedLabel = stringResource(Res.string.library_private_selected, selectedUris.size)
        val unsetHomeLabel = stringResource(Res.string.home_page_unset)
        // The same menu as the Videos page: select and refresh, then (its own group) set as the app's Home.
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
            onToggleHomePage?.let { toggle ->
                add(
                    DropdownEntry(
                        listOf(
                            DropdownItem(
                                text = if (isHomePage) unsetHomeLabel else setHomeLabel,
                                onClick = {
                                    showMoreMenu = false
                                    toggle()
                                },
                            ),
                        ),
                    ),
                )
            }
            if (privateEnabled && selectionMode && selectedUris.isNotEmpty()) {
                add(
                    DropdownEntry(
                        listOf(
                            DropdownItem(
                                text = privateSelectedLabel,
                                onClick = {
                                    showMoreMenu = false
                                    onSetPrivateMany(images.filter { it.uri in selectedUris }.map { it.toFavorite() })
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

        // The long-press dialog every media file has, minus 加入收藏: a picture cannot be favorited.
        val managedEntry = editingEntry
        val managedFavorite = managedEntry?.toFavorite()
        ManageDialog(
            show = managedEntry != null,
            onDismissRequest = { editingEntry = null },
            backdrop = backdrop,
            name = managedEntry?.fileName,
            privateSpace = managedFavorite != null && managedFavorite.key in privateKeys,
            onPrivateChange = if (privateEnabled) {
                { checked -> if (managedFavorite != null) onSetPrivate(managedFavorite, checked) }
            } else {
                null
            },
        ) {
            if (allowRename) {
                TextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = stringResource(Res.string.media_rename_label),
                    singleLine = true,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassDialogButton(
                    onClick = {
                        deletingEntry = managedEntry
                        editingEntry = null
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(Res.string.media_delete), style = MiuixTheme.textStyles.button)
                }
                if (allowRename) {
                    GlassDialogButton(
                        onClick = {
                            val entry = managedEntry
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
                        Text(text = stringResource(Res.string.media_save), style = MiuixTheme.textStyles.button)
                    }
                } else {
                    GlassDialogButton(
                        onClick = { editingEntry = null },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    ) {
                        Text(text = stringResource(Res.string.action_done), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }

        val doomedEntry = deletingEntry
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = doomedEntry != null,
            onDismissRequest = { deletingEntry = null },
            backdrop = backdrop,
            title = stringResource(Res.string.media_delete_title),
            summary = stringResource(Res.string.media_delete_summary, doomedEntry?.fileName.orEmpty()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassDialogButton(onClick = { deletingEntry = null }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        doomedEntry?.let(onDeleteMedia)
                        deletingEntry = null
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(Res.string.media_delete), style = MiuixTheme.textStyles.button)
                }
            }
        }

        SelectionDeleteDialog(
            show = confirmingDeleteSelected,
            backdrop = backdrop,
            summary = stringResource(Res.string.selection_delete_media_summary, selectedUris.size),
            onConfirm = {
                val doomed = images.filter { it.uri in selectedUris }
                confirmingDeleteSelected = false
                selectionMode = false
                selectedUris = emptySet()
                if (doomed.isNotEmpty()) onDeleteMediaMany(doomed)
            },
            onDismiss = { confirmingDeleteSelected = false },
        )

        val viewLabels = mapOf(
            ImageGroup.Folder to stringResource(Res.string.images_view_folder),
            ImageGroup.Date to stringResource(Res.string.images_view_date),
            ImageGroup.Flat to stringResource(Res.string.images_view_flat),
        )
        val sortLabels = mapOf(
            ImageSortKey.Taken to stringResource(Res.string.images_sort_taken),
            ImageSortKey.Added to stringResource(Res.string.images_sort_added),
        )
        val sortByLabels = mapOf(
            ImageSortKey.Taken to stringResource(Res.string.images_sort_by_taken),
            ImageSortKey.Added to stringResource(Res.string.images_sort_by_added),
        )
        GlassIconDropdownMenu(
            visuals = AppGlass.popupVisuals(),
            show = showSortMenu,
            onDismissRequest = { showSortMenu = false },
            anchor = sortAnchor,
            anchorContent = {
                Icon(
                    imageVector = MiuixIcons.Symbol.Sort.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(26.dp),
                )
            },
            entries = listOf(
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = stringResource(Res.string.images_view),
                            summary = viewLabels[view.group],
                            children = ImageGroup.entries.map { group ->
                                DropdownItem(
                                    text = viewLabels.getValue(group),
                                    selected = view.group == group,
                                    onClick = { updateView(view.copy(group = group)) },
                                )
                            },
                        ),
                    ),
                ),
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = sortByLabels.getValue(view.sort),
                            children = ImageSortKey.entries.map { key ->
                                DropdownItem(
                                    text = sortLabels.getValue(key),
                                    selected = view.sort == key,
                                    onClick = { updateView(view.copy(sort = key)) },
                                )
                            },
                        ),
                    ),
                ),
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = stringResource(Res.string.sort_ascending),
                            selected = view.ascending,
                            onClick = { updateView(view.copy(ascending = true)) },
                        ),
                        DropdownItem(
                            text = stringResource(Res.string.sort_descending),
                            selected = !view.ascending,
                            onClick = { updateView(view.copy(ascending = false)) },
                        ),
                    ),
                ),
            ),
            backdrop = backdrop,
            collapseOnSelection = false,
        )
    }
}

private const val DAY_MS = 86_400_000L

private class ImageSection(val key: String, val title: String?, val items: List<MediaEntry>)

private sealed interface ImageListEntry {
    val key: String

    class Header(override val key: String, val title: String, val count: Int) : ImageListEntry
    class Row(override val key: String, val start: Int, val count: Int) : ImageListEntry
}

/** The time a picture is ordered by; pictures without a "taken" time fall back to when they were added. */
private fun imageTime(entry: MediaEntry, key: ImageSortKey): Long = when (key) {
    ImageSortKey.Taken -> entry.dateTakenMs.takeIf { it > 0L } ?: entry.dateAddedMs
    ImageSortKey.Added -> entry.dateAddedMs
}

private fun imageComparator(view: ImagesView): Comparator<MediaEntry> {
    val ascending = compareBy<MediaEntry> { imageTime(it, view.sort) }
    return if (view.ascending) ascending else ascending.reversed()
}
