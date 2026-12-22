package com.rosenii.player.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.emby_search_hint
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.pages.SearchResultsTopGap
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The glass search layer of the Emby pages, shared by both platforms. */
@Composable
fun EmbySearchOverlay(
    expanded: Boolean,
    onDismiss: () -> Unit,
    provider: EmbyBackend,
    searchList: LazyListState,
    detailSource: @Composable (EmbyItem) -> Modifier,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        GlassSearchOverlay(
            expanded = expanded,
            onDismissRequest = onDismiss,
            label = stringResource(Res.string.emby_search_hint),
            scrollMaterialThreshold = SearchResultsTopGap,
            scrollOffset = {
                if (searchList.firstVisibleItemIndex > 0) {
                    Float.MAX_VALUE
                } else {
                    searchList.firstVisibleItemScrollOffset.toFloat()
                }
            },
            blurEnabled = isRuntimeShaderSupported(),
            style = AppGlass.style(dark),
            searchIcon = MiuixIcons.Symbol.Search.toImageVector(),
            closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
        ) { query ->
            EmbySearchResults(
                provider = provider,
                detailSource = detailSource,
                query = query,
                state = searchList,
                onOpenDetail = onOpenDetail,
            )
        }
}
