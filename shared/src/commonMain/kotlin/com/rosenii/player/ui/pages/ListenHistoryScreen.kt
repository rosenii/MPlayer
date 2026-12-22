package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.library.ListenRecord
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.SortKey
import com.rosenii.player.ui.formatDuration
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.sortedFor
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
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
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * "播放历史": everything that was played, split into a Music and a Videos tab by a neutral glass tab row under the
 * top bar (like the favorites page). Top bar: Search / Sort / More. Music cards end with their listen count (heard
 * past 60%) instead of the play-next "+"; videos are listed but not counted, so their sort menu has no listen
 * count. Tapping plays; long-pressing offers removing the item from the history.
 */
@Composable
fun ListenHistoryScreen(
    records: List<ListenRecord>,
    library: MediaLibrary,
    fileLayout: FileLayout,
    view: PageView,
    onViewChange: (PageView) -> Unit,
    onBack: () -> Unit,
    onPlay: (MediaEntry) -> Unit,
    /**
     * A song tapped in the Music tab: the list that was showing (local and streamed songs alike) and the tapped
     * song, so the whole list can become the play queue like the one of "My favorites".
     */
    onPlayMusicQueue: (List<MediaEntry>, MediaEntry) -> Unit = { _, entry -> onPlay(entry) },
    onRemove: (String) -> Unit,
    /** Clears the history of the tab that is showing (true = videos). */
    onClear: (Boolean) -> Unit,
    initialTab: Int = 0,
    /** Long press: return true when the platform shows its own actions instead of the remove dialog. */
    onManage: (MediaEntry) -> Boolean = { false },
) {
    var tabIndex by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    val videoTab = tabIndex == 1
    var showSortMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<MediaEntry?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val searchList = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val sortAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()

    // Items that are still in the library use their real entry (artwork, artist); others (network items, deleted
    // files) are shown from what the history remembers.
    val localMusic = remember(library) { library.music.associateBy { it.uri } }
    val localVideos = remember(library) { library.videos.associateBy { it.uri } }
    val counts = remember(records) { records.associate { it.uri to it.count } }
    // A listen count sort chosen on the Music tab falls back to Default on the Videos tab.
    val tabView = if (videoTab && view.sort == SortKey.PlayCount) view.copy(sort = SortKey.Default, ascending = false) else view
    val videoLabel = stringResource(Res.string.media_type_video)
    val entries = remember(records, localMusic, localVideos, tabView, videoTab) {
        records
            .filter { it.isVideo == videoTab }
            .sortedByDescending { it.lastOpenedAt }
            .sortedFor(
                tabView,
                opened = { it.lastOpenedAt },
                name = { it.title },
                count = { it.count },
            )
            .map { record -> (if (videoTab) localVideos else localMusic)[record.uri] ?: record.toPlaceholderEntry() }
    }
    // A video that is no longer in the library has no folder to describe it with.
    val descriptionOf: ((MediaEntry) -> String)? = if (videoTab) {
        { entry ->
            when {
                entry.folderName.isBlank() -> videoLabel
                entry.durationMs > 0L -> "${entry.folderName} · ${formatDuration(entry.durationMs)}"
                else -> entry.folderName
            }
        }
    } else {
        null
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
    val countTrailing: @Composable (MediaEntry, Modifier) -> Unit = { entry, modifier ->
        ListenCountLabel(count = counts[entry.uri] ?: 0, modifier = modifier)
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(Res.string.play_history_title),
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
                    bottomContent = {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = PageHorizontalPadding)
                                .padding(top = 6.dp, bottom = 12.dp),
                        ) {
                            GlassTabRow(
                                tabs = listOf(
                                    stringResource(Res.string.browse_music),
                                    stringResource(Res.string.browse_videos),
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
                    actions = {
                        // Same trio as the Music page: Search, Sort and More.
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
            val innerPadding = PaddingValues(
                top = scaffoldPadding.calculateTopPadding(),
                bottom = scaffoldPadding.calculateBottomPadding(),
            )
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "history-title-$tabIndex") {
                            SmallTitle(
                                text = pluralStringResource(
                                    if (videoTab) Res.plurals.media_count_videos else Res.plurals.media_count_music,
                                    entries.size,
                                    entries.size,
                                ),
                            )
                        }
                        if (entries.isEmpty()) {
                            item(key = "history-empty-$tabIndex") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(
                                        title = stringResource(
                                            if (videoTab) Res.string.play_history_empty_videos else Res.string.listen_history_empty,
                                        ),
                                    )
                                }
                            }
                        } else {
                            mediaItems(
                                entries = entries,
                                layout = fileLayout,
                                onClick = if (videoTab) onPlay else { entry -> onPlayMusicQueue(entries, entry) },
                                onLongClick = { if (!onManage(it)) removing = it },
                                descriptionOf = descriptionOf,
                                trailingOf = if (videoTab) null else countTrailing,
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
            page = if (videoTab) ViewPage.VideoHistory else ViewPage.ListenHistory,
            effectiveLayout = fileLayout,
            view = tabView,
            onViewChange = onViewChange,
        )

        val clearLabel = stringResource(if (videoTab) Res.string.play_history_clear_video else Res.string.play_history_clear_music)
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
            entries = listOf(
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = clearLabel,
                            onClick = {
                                showMoreMenu = false
                                if (entries.isNotEmpty()) confirmClear = true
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
            label = stringResource(Res.string.play_history_search),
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
            val results = remember(query, entries) {
                entries.filter {
                    it.title.contains(query, ignoreCase = true) || it.artist?.contains(query, ignoreCase = true) == true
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
                    mediaItems(
                        entries = results,
                        layout = fileLayout,
                        onClick = { entry ->
                            dismissSearchInput()
                            if (videoTab) onPlay(entry) else onPlayMusicQueue(results, entry)
                        },
                        descriptionOf = descriptionOf,
                        trailingOf = if (videoTab) null else countTrailing,
                    )
                }
            }
        }

        val removeEntry = removing
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = removeEntry != null,
            onDismissRequest = { removing = null },
            backdrop = backdrop,
            title = stringResource(Res.string.play_history_remove_title),
            summary = stringResource(Res.string.play_history_remove_summary, removeEntry?.title.orEmpty()),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { removing = null }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        if (removeEntry != null) onRemove(removeEntry.uri)
                        removing = null
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(Res.string.play_history_remove), style = MiuixTheme.textStyles.button)
                }
            }
        }

        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = confirmClear,
            onDismissRequest = { confirmClear = false },
            backdrop = backdrop,
            title = clearLabel,
            summary = stringResource(
                if (videoTab) Res.string.play_history_clear_video_summary else Res.string.play_history_clear_music_summary,
            ),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { confirmClear = false }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        onClear(videoTab)
                        confirmClear = false
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = clearLabel, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** The end of a history card: how many valid listens the song has, where the Music page has its "+". */
@Composable
private fun ListenCountLabel(count: Int, modifier: Modifier = Modifier) {
    Text(
        text = pluralStringResource(Res.plurals.listen_count, count, count),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        modifier = modifier.alpha(if (count > 0) 1f else 0.6f),
    )
}

private fun ListenRecord.toPlaceholderEntry() = MediaEntry(
    id = 0L,
    uri = uri,
    fileName = title,
    title = title,
    artist = artist,
    album = null,
    durationMs = 0L,
    dateAddedMs = 0L,
    sizeBytes = 0L,
    mimeType = null,
    folderPath = "",
    folderName = "",
    isVideo = isVideo,
    artwork = artwork,
)
