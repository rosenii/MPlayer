package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.library.ListenRecord
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.network.ArtistDirectory
import com.rosenii.player.network.ArtistRegion
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.NetworkInfoCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.SortKey
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.formatDuration
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.sortedFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** The artist directory: preset artists and groups by region (华语 / 欧美 / 日韩), with a search in the top bar. */
@Composable
fun ArtistDirectoryScreen(
    onBack: () -> Unit,
    onOpenArtist: (PluginSheet) -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val searchList = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val context = LocalContext.current
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissSearchInput: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    // The music source the Discover page was showing (else the first one).
    val source by produceState<AudioSource?>(null) {
        value = withContext(Dispatchers.IO) {
            val all = AudioSources.list(SubscriptionStore(context).load())
            all.firstOrNull { it.key == DiscoverCache.sourceKey } ?: all.firstOrNull()
        }
    }
    val regions = ArtistRegion.entries
    val regionLabels = listOf(
        stringResource(R.string.artist_region_chinese),
        stringResource(R.string.artist_region_western),
        stringResource(R.string.artist_region_japan_korea),
    )
    val columns = 3
    val gap = 12.dp
    val cardWidth: Dp = (minOf(LocalConfiguration.current.screenWidthDp, 600).dp - PageHorizontalPadding * 2 - gap * (columns - 1)) / columns

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.discover_artists),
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
                                contentDescription = stringResource(R.string.player_back),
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
                                tabs = regionLabels,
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
                        GlassIconButton(onClick = { searchExpanded = true }) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                contentDescription = stringResource(R.string.action_search),
                                modifier = Modifier.size(28.dp),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        val current = source
                        if (current == null) {
                            item(key = "loading") { NetworkInfoCard(stringResource(R.string.discover_loading), loading = true) }
                        } else {
                            val names = ArtistDirectory.of(regions[tabIndex.coerceIn(0, regions.lastIndex)])
                            artistGrid(current, names, columns, cardWidth, gap, "region-$tabIndex", onOpenArtist)
                        }
                    }
                }
            }
        }

        GlassSearchOverlay(
            expanded = searchExpanded,
            onDismissRequest = { searchExpanded = false },
            label = stringResource(R.string.artist_search_hint),
            scrollMaterialThreshold = SearchResultsTopGap,
            scrollOffset = {
                if (searchList.firstVisibleItemIndex > 0) Float.MAX_VALUE else searchList.firstVisibleItemScrollOffset.toFloat()
            },
            blurEnabled = blurEnabled,
            style = style,
            searchIcon = MiuixIcons.Symbol.Search.toImageVector(),
            closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
        ) { query ->
            val trimmed = query.trim()
            val current = source
            if (trimmed.isEmpty() || current == null) return@GlassSearchOverlay
            val matches = remember(trimmed) { ArtistDirectory.all.filter { it.contains(trimmed, ignoreCase = true) } }
            val contentTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + SearchResultsTopGap
            LaunchedEffect(trimmed) { searchList.scrollToItem(0) }
            LazyColumn(
                state = searchList,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = contentTop, bottom = 24.dp),
            ) {
                // Anyone not in the preset lists can still be looked up by name in the music source.
                item(key = "by-name") {
                    Text(
                        text = stringResource(R.string.artist_search_in_source, trimmed),
                        color = MiuixTheme.colorScheme.primary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                dismissSearchInput()
                                onOpenArtist(MusicPluginEngine.namedArtistSheet(current, trimmed))
                            }
                            .padding(horizontal = PageHorizontalPadding, vertical = 14.dp),
                    )
                }
                artistGrid(current, matches, columns, cardWidth, gap, "search", { dismissSearchInput(); onOpenArtist(it) })
            }
        }
    }
}

/** The artists as rows of [columns] cards; each card fills in the plugin's avatar once its lookup is done. */
private fun androidx.compose.foundation.lazy.LazyListScope.artistGrid(
    source: AudioSource,
    names: List<String>,
    columns: Int,
    cardWidth: Dp,
    gap: Dp,
    keyPrefix: String,
    onOpenArtist: (PluginSheet) -> Unit,
) {
    val rows = names.chunked(columns)
    items(rows.size, key = { "$keyPrefix-${rows[it].first()}" }) { index ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            rows[index].forEach { name -> DirectoryArtist(source, name, cardWidth, onOpenArtist) }
        }
    }
}

@Composable
private fun DirectoryArtist(source: AudioSource, name: String, width: Dp, onOpenArtist: (PluginSheet) -> Unit) {
    var sheet by remember(source.key, name) { mutableStateOf(MusicPluginEngine.cachedArtist(source, name)) }
    LaunchedEffect(source.key, name) {
        if (sheet == null) sheet = MusicPluginEngine.presetArtist(source, name)
    }
    val shown = sheet ?: MusicPluginEngine.namedArtistSheet(source, name)
    ArtistCard(shown, width) { onOpenArtist(shown) }
}
