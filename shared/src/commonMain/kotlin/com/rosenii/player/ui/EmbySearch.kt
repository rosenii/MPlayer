package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.emby_search_no_result
import com.rosenii.player.ui.pages.SearchResultsTopGap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Results inside the glass search overlay: the source's own search, shown as a poster grid. */
@Composable
fun EmbySearchResults(
    provider: EmbyBackend,
    detailSource: @Composable (EmbyItem) -> Modifier,
    query: String,
    state: androidx.compose.foundation.lazy.LazyListState,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentTop = topInset + SearchResultsTopGap
    var results by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(provider, query) {
        val term = query.trim()
        if (term.isEmpty()) {
            results = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        delay(400)
        try {
            results = provider.search(term)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            results = emptyList()
        }
        loading = false
    }
    when {
        results.isNotEmpty() -> LazyColumn(
            state = state,
            contentPadding = PaddingValues(top = contentTop, bottom = navBottom + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(results.chunked(3), key = { row -> "search-${row.joinToString("|") { it.id }}" }) { row ->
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
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        loading -> Box(Modifier.fillMaxSize().padding(top = contentTop), contentAlignment = Alignment.TopCenter) {
            InfiniteProgressIndicator()
        }

        query.isNotBlank() -> Box(Modifier.fillMaxSize().padding(top = contentTop + 24.dp), contentAlignment = Alignment.TopCenter) {
            Text(
                text = stringResource(Res.string.emby_search_no_result),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
            )
        }
    }
}
