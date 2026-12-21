package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.ui.*
import top.yukonga.miuix.kmp.basic.ScrollBehavior

/** The same list host and ordering for either platform. Subscription providers inject their sections. */
@Composable
fun SharedNetworkPage(
    listState: LazyListState, scrollBehavior: ScrollBehavior, contentPadding: PaddingValues,
    tab: Int, sources: List<NetworkSource>, view: PageView, layout: FileLayout,
    openSource: (NetworkSource) -> Unit, openEdit: (NetworkSource) -> Unit,
    refreshing: Boolean, statuses: Map<Long, SourceStatus>, selectionMode: Boolean,
    selectedIds: Set<Long>, toggleSelection: (Long) -> Unit,
    subscriptionContent: LazyListScope.() -> Unit,
) {
    val columns = windowGridColumns()
    val shown = remember(sources, view) { sources.sortedFor(view, added = { it.id }, name = { it.name }) }
    PageList(listState, scrollBehavior, contentPadding) {
        if (tab == 1) subscriptionContent()
        else networkSourceItems(shown, layout, openSource, openEdit, refreshing, statuses, selectionMode, selectedIds, toggleSelection, columns)
    }
}
