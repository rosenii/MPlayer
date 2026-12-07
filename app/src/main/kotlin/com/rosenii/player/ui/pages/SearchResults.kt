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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.MusicNetworkSearch
import com.rosenii.player.ui.NetworkSong
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.SiteSearch
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.networkSearchSections
import com.rosenii.player.ui.searchSite
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Gap between the search input capsule and the first result row. */
val SearchResultsTopGap: Dp = GlassSearchOverlayDefaults.BarHeight +
    GlassSearchOverlayDefaults.VerticalPadding * 2f + 12.dp

/** Typing pauses this long before the bound sites are asked (a spider call per keystroke would be wasteful). */
private const val NETWORK_DEBOUNCE_MS = 450L

/**
 * Result area shown inside the glass search overlay, backed by the local media library. With [network] (the music
 * page, with sites bound to it) the bound sites' results follow the local ones, one section per site, in the same
 * layout and with the same cards.
 */
@Composable
fun SearchResults(
    query: String,
    state: LazyListState,
    layout: FileLayout,
    library: MediaLibrary,
    hasMediaPermission: Boolean,
    network: MusicNetworkSearch? = null,
    onPlay: (MediaEntry) -> Unit,
) {
    if (query.isBlank()) return
    val results = remember(query, library) { library.search(query) }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val contentTop = topInset + SearchResultsTopGap
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // The bound sites, looked up again whenever the search opens or the binding changes; null until known.
    val boundKeys = network?.boundKeys.orEmpty()
    val resolvedSites by produceState<List<VodSiteEntry>?>(null, network, boundKeys) {
        value = if (network == null || boundKeys.isEmpty()) emptyList() else network.resolveSites()
    }
    val sites = resolvedSites.orEmpty()
    val networkActive = network != null && boundKeys.isNotEmpty() && (resolvedSites == null || sites.isNotEmpty())

    val siteStates = remember { mutableStateMapOf<String, SiteSearch>() }
    LaunchedEffect(query, resolvedSites) {
        siteStates.clear()
        val active = resolvedSites.orEmpty()
        if (network == null || active.isEmpty()) return@LaunchedEffect
        active.forEach { siteStates[it.bindKey] = SiteSearch.Loading }
        delay(NETWORK_DEBOUNCE_MS)
        coroutineScope {
            active.forEach { site ->
                launch { siteStates[site.bindKey] = searchSite(network, site, query) }
            }
        }
    }

    when {
        !networkActive && !hasMediaPermission -> SearchHint(stringResource(R.string.search_permission), contentTop)
        !networkActive && results.isEmpty() -> SearchHint(stringResource(R.string.search_empty), contentTop)
        else -> {
            // Only touch the list state while the result list is attached.
            LaunchedEffect(query) { state.scrollToItem(0) }
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = contentTop, bottom = 24.dp),
            ) {
                if (networkActive && network != null) {
                    item(key = "local-title") {
                        SmallTitle(
                            text = stringResource(R.string.music_search_local) +
                                if (hasMediaPermission && results.isNotEmpty()) " · ${results.size}" else "",
                        )
                    }
                }
                if (hasMediaPermission && results.isNotEmpty()) {
                    mediaItems(entries = results, layout = layout, onClick = onPlay)
                } else if (networkActive) {
                    item(key = "local-empty") {
                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                            BasicComponent(
                                title = stringResource(
                                    if (hasMediaPermission) R.string.search_empty else R.string.search_permission,
                                ),
                            )
                        }
                    }
                }
                if (networkActive && network != null) {
                    networkSearchSections(
                        sites = sites,
                        states = siteStates,
                        layout = layout,
                        network = network,
                    ) { song: NetworkSong, siblings: List<NetworkSong> ->
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        network.play(song, siblings)
                    }
                }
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
