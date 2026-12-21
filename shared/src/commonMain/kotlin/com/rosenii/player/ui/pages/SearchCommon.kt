package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Gap between the search input capsule and the first result row. */
val SearchResultsTopGap: Dp = GlassSearchOverlayDefaults.BarHeight +
    GlassSearchOverlayDefaults.VerticalPadding * 2f + 12.dp

/** Centered hint shown inside the search overlay when nothing matches. */
@Composable
fun SearchHint(text: String, topPadding: Dp) {
    Box(
        modifier = Modifier.fillMaxSize().padding(top = topPadding + 24.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Text(
            text = text,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
fun LocalSearchResults(query: String, state: LazyListState, layout: FileLayout, library: MediaLibrary,
                       hasMediaPermission: Boolean, bottomPadding: Dp = 24.dp, onPlay: (MediaEntry) -> Unit) {
    if (query.isBlank()) return
    val columns = com.rosenii.player.ui.windowGridColumns()
    val results = remember(query, library) { library.search(query) }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val contentTop = topInset + SearchResultsTopGap
    when {
        !hasMediaPermission -> SearchHint(stringResource(Res.string.search_permission), contentTop)
        results.isEmpty() -> SearchHint(stringResource(Res.string.search_empty), contentTop)
        else -> {
            // Only touch the list state while the result list is attached.
            LaunchedEffect(query) { state.scrollToItem(0) }
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = contentTop, bottom = bottomPadding),
            ) {
                mediaItems(columns = columns, entries = results, layout = layout, onClick = onPlay)
            }
        }
    }
}
