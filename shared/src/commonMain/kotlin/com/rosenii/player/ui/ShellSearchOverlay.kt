package com.rosenii.player.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.search_label
import com.rosenii.player.resources.search_label_home
import com.rosenii.player.resources.search_label_music
import com.rosenii.player.resources.search_label_videos
import com.rosenii.player.resources.subscription_search_label
import com.rosenii.player.ui.pages.SearchResultsTopGap
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The main shell's full-screen search. [target] is the tab it was opened from and [kind] the scope of the page set
 * as Home, if any. With [tabbed] the results bring their own header, so the overlay's scroll band stays off.
 */
@Composable
fun ShellSearchOverlay(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    target: Destination,
    kind: LibraryKind?,
    list: LazyListState,
    blurEnabled: Boolean,
    tabbed: Boolean = false,
    content: @Composable (String) -> Unit,
) {
    GlassSearchOverlay(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        label = stringResource(
            when {
                target == Destination.Network -> Res.string.subscription_search_label
                target != Destination.Home -> Res.string.search_label
                kind == LibraryKind.Videos -> Res.string.search_label_videos
                kind == LibraryKind.Music -> Res.string.search_label_music
                kind != null -> Res.string.search_label
                else -> Res.string.search_label_home
            },
        ),
        scrollMaterialThreshold = if (tabbed) Dp.Unspecified else SearchResultsTopGap,
        scrollOffset = {
            if (tabbed) {
                0f
            } else if (list.firstVisibleItemIndex > 0) {
                Float.MAX_VALUE
            } else {
                list.firstVisibleItemScrollOffset.toFloat()
            }
        },
        blurEnabled = blurEnabled,
        style = AppGlass.style(MiuixTheme.colorScheme.background.luminance() < 0.5f),
        searchIcon = MiuixIcons.Symbol.Search.toImageVector(),
        closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
    ) { query -> content(query) }
}
