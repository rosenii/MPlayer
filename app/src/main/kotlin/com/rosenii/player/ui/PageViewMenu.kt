package com.rosenii.player.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The top-bar sort / view menu of Home, Media and Network: list or grid for this page only, a cascading
 * "Sort by" submenu, and ascending / descending. Stays open while options are changed.
 */
@Composable
fun BoxScope.PageViewMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    backdrop: Backdrop,
    page: ViewPage,
    effectiveLayout: FileLayout,
    view: PageView,
    onViewChange: (PageView) -> Unit,
    /** False for pages that only have a list (no list / grid choice). */
    showLayout: Boolean = true,
    /** Overrides the sort options the page offers. */
    keysOverride: List<SortKey>? = null,
) {
    val gridLabel = stringResource(R.string.settings_file_grid)
    val listLabel = stringResource(R.string.settings_file_list)
    val sortByLabel = stringResource(R.string.sort_by)
    val ascendingLabel = stringResource(R.string.sort_ascending)
    val descendingLabel = stringResource(R.string.sort_descending)
    val keyLabels = mapOf(
        SortKey.Default to stringResource(R.string.sort_default),
        SortKey.OpenDate to stringResource(R.string.sort_opened),
        SortKey.AddedDate to stringResource(R.string.sort_added),
        SortKey.Name to stringResource(R.string.sort_name),
        SortKey.PlayCount to stringResource(R.string.sort_play_count),
    )
    // Network sources, their files and private items have no "opened" time, so that option is not offered there; only the
    // listening history can be ordered by how often a song was heard.
    val keys = keysOverride ?: when (page) {
        ViewPage.Network, ViewPage.Remote, ViewPage.Private -> listOf(SortKey.Default, SortKey.AddedDate, SortKey.Name)
        ViewPage.ListenHistory -> listOf(SortKey.Default, SortKey.OpenDate, SortKey.PlayCount, SortKey.Name)
        // Videos have no watch count.
        ViewPage.VideoHistory -> listOf(SortKey.Default, SortKey.OpenDate, SortKey.Name)
        else -> listOf(SortKey.Default, SortKey.OpenDate, SortKey.AddedDate, SortKey.Name)
    }

    val layoutEntry = DropdownEntry(
            listOf(
                DropdownItem(
                    text = gridLabel,
                    selected = effectiveLayout == FileLayout.Grid,
                    onClick = { onViewChange(view.copy(layout = FileLayout.Grid)) },
                ),
                DropdownItem(
                    text = listLabel,
                    selected = effectiveLayout == FileLayout.List,
                    onClick = { onViewChange(view.copy(layout = FileLayout.List)) },
                ),
            ),
        )
    val entries = listOfNotNull(
        layoutEntry.takeIf { showLayout },
        DropdownEntry(
            listOf(
                DropdownItem(
                    text = sortByLabel,
                    summary = keyLabels[view.sort],
                    children = keys.map { key ->
                        DropdownItem(
                            text = keyLabels.getValue(key),
                            selected = view.sort == key,
                            onClick = {
                                onViewChange(
                                    view.copy(
                                        sort = key,
                                        // Names read A to Z first; dates newest first.
                                        ascending = if (key == view.sort) view.ascending else key == SortKey.Name,
                                    ),
                                )
                            },
                        )
                    },
                ),
            ),
        ),
        DropdownEntry(
            listOf(
                DropdownItem(
                    text = ascendingLabel,
                    selected = view.ascending,
                    onClick = { onViewChange(view.copy(ascending = true)) },
                ),
                DropdownItem(
                    text = descendingLabel,
                    selected = !view.ascending,
                    onClick = { onViewChange(view.copy(ascending = false)) },
                ),
            ),
        ),
    )

    GlassIconDropdownMenu(
        visuals = AppGlass.popupVisuals(),
        show = show,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        anchorContent = {
            Icon(
                imageVector = MiuixIcons.Symbol.Sort1.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(26.dp),
            )
        },
        entries = entries,
        backdrop = backdrop,
        collapseOnSelection = false,
    )
}
