package com.rosenii.player.ui.pages

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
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
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Full-screen second-level library page opened from Home or Browse. Folders drill down one level;
 * the system back gesture and the back button both navigate the same way.
 */
@Composable
fun LibraryScreen(
    kind: LibraryKind,
    library: MediaLibrary,
    fileLayout: FileLayout,
    loading: Boolean,
    hasMediaPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onBack: () -> Unit,
    onPlay: (MediaEntry) -> Unit,
    onRenameMedia: (MediaEntry, String) -> Unit,
    onDeleteMedia: (MediaEntry) -> Unit,
) {
    var folderPath by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    var editingEntry by remember { mutableStateOf<MediaEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingEntry by remember { mutableStateOf<MediaEntry?>(null) }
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

    val closeOrGoUp: () -> Unit = { if (folderPath != null) folderPath = null else onBack() }
    BackHandler(onBack = closeOrGoUp)

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    LaunchedEffect(kind, folderPath) { listState.scrollToItem(0) }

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
                                    SmallTitle(text = stringResource(R.string.media_count_folders, library.folders.size))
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
                                                    count = stringResource(R.string.media_count_items, item.items.size),
                                                    onClick = { folderPath = item.path },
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
                                        Card(
                                            modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp),
                                        ) {
                                            ArrowPreference(
                                                title = item.name.ifBlank { stringResource(R.string.media_unknown_folder) },
                                                summary = stringResource(R.string.media_count_items, item.items.size),
                                                startAction = {
                                                    Icon(
                                                        imageVector = MiuixIcons.Symbol.Folder.toImageVector(),
                                                        contentDescription = null,
                                                        tint = MiuixTheme.colorScheme.onBackground,
                                                        modifier = Modifier.padding(end = 16.dp),
                                                    )
                                                },
                                                onClick = { folderPath = item.path },
                                            )
                                        }
                                    }
                                }
                            }

                            else -> {
                                item(key = "items-title") {
                                    val count = when (kind) {
                                        LibraryKind.Videos -> stringResource(R.string.media_count_videos, entries.size)
                                        LibraryKind.Music -> stringResource(R.string.media_count_music, entries.size)
                                        LibraryKind.Folders -> stringResource(R.string.media_count_items, entries.size)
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
                                        onClick = onPlay,
                                        onLongClick = { entry ->
                                            editingEntry = entry
                                            renameText = entry.fileName
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val renameEntry = editingEntry
        GlassDialog(
            show = renameEntry != null,
            onDismissRequest = { editingEntry = null },
            backdrop = backdrop,
            title = stringResource(R.string.media_rename_title),
            summary = renameEntry?.fileName,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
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
                                onRenameMedia(entry, newName)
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
        }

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
private fun FolderGridCard(
    name: String,
    count: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier, onClick = onClick) {
        Column(modifier = Modifier.padding(12.dp)) {
            Icon(
                imageVector = MiuixIcons.Symbol.Folder.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = name,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = count,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
