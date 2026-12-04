package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.mediaItems
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Gap between the search input capsule and the first result row. */
val SearchResultsTopGap: Dp = GlassSearchOverlayDefaults.BarHeight +
    GlassSearchOverlayDefaults.VerticalPadding * 2f + 12.dp

/** Result area shown inside the glass search overlay, backed by the local media library. */
@Composable
fun SearchResults(
    query: String,
    state: LazyListState,
    layout: FileLayout,
    library: MediaLibrary,
    hasMediaPermission: Boolean,
    onPlay: (MediaEntry) -> Unit,
) {
    if (query.isBlank()) return
    val results = remember(query, library) { library.search(query) }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val contentTop = topInset + SearchResultsTopGap

    when {
        !hasMediaPermission -> SearchHint(stringResource(R.string.search_permission), contentTop)
        results.isEmpty() -> SearchHint(stringResource(R.string.search_empty), contentTop)
        else -> {
            // Only touch the list state while the result list is attached.
            LaunchedEffect(query) { state.scrollToItem(0) }
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = contentTop, bottom = 24.dp),
            ) {
                mediaItems(entries = results, layout = layout, onClick = onPlay)
            }
        }
    }
}

@Composable
internal fun SearchHint(text: String, topPadding: Dp) {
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
