package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.emby_search_hint
import com.rosenii.player.resources.library_empty_items
import com.rosenii.player.resources.network_refresh
import com.rosenii.player.resources.player_back
import kotlinx.coroutines.flow.filter
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val CategoryActionGap = 4.dp

@Composable
fun EmbyCategoryContent(
    title: String,
    entries: List<EmbyItem>,
    provider: EmbyBackend,
    detailSource: @Composable (EmbyItem) -> Modifier,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
    onSearch: () -> Unit = {},
    searchExpanded: Boolean = false,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
) {
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val loadingMoreState = rememberUpdatedState(loadingMore)
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    // Ask for the next page whenever the end of the list is close. The row count and the loading flag are part
    // of the snapshot, so a page that is too short to fill the screen (or a request that just finished) asks again.
    val currentHasMore by rememberUpdatedState(hasMore)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(last >= info.totalItemsCount - 4, info.totalItemsCount, loadingMoreState.value)
        }.filter { it.first && currentHasMore }.collect { currentOnLoadMore() }
    }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = searchBarAlpha.value }
            .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
        topBar = {
            GlassTopAppBar(
                contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                title = title,
                isContentScrolled = contentUnderTopBar.value,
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
                    GlassIconButton(onClick = onSearch) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                            contentDescription = stringResource(Res.string.emby_search_hint),
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Spacer(Modifier.width(CategoryActionGap))
                    GlassIconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                            contentDescription = stringResource(Res.string.network_refresh),
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp),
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
        // The backdrop layer sits on the content (not around the Scaffold), so the top bar blurs the
        // scrolling posters instead of sampling itself.
        Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                PageList(listState, scrollBehavior, innerPadding) {
                    item(key = "emby-category-top") { Spacer(Modifier.height(6.dp)) }
                    if (entries.isEmpty()) {
                        item(key = "emby-category-empty") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PageHorizontalPadding),
                            ) {
                                BasicComponent(title = stringResource(Res.string.library_empty_items))
                            }
                        }
                    } else {
                        items(entries.chunked(3), key = { row -> "category-${row.joinToString("|") { it.id }}" }) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PageHorizontalPadding)
                                    .padding(bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                row.forEach { item ->
                                    EmbyCategoryCell(
                                        item = item,
                                        provider = provider,
                                        onClick = { onOpenDetail(item) },
                                        modifier = Modifier.weight(1f).then(detailSource(item)),
                                    )
                                }
                                repeat(3 - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        if (hasMore) {
                            item(key = "emby-category-more") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    InfiniteProgressIndicator()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
