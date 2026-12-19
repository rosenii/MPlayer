package com.rosenii.player.ui.pages

import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import com.rosenii.player.ui.AudioSearch
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.MoreResults
import com.rosenii.player.ui.MusicNetworkSearch
import com.rosenii.player.ui.NetworkInfoCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.SiteSearch
import com.rosenii.player.ui.audioSourceResults
import com.rosenii.player.ui.searchAudio
import com.rosenii.player.ui.searchAudioMore
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.networkSiteResults
import com.rosenii.player.ui.searchSite
import com.rosenii.player.ui.searchSiteMore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Gap between the search input capsule and the first result row. */
val SearchResultsTopGap: Dp = GlassSearchOverlayDefaults.BarHeight +
    GlassSearchOverlayDefaults.VerticalPadding * 2f + 12.dp

/** Typing pauses this long before the bound sites are asked (a spider call per keystroke would be wasteful). */
private const val NETWORK_DEBOUNCE_MS = 450L
private const val AUDIO_DEBOUNCE_MS = 300L

/**
 * Result area shown inside the glass search overlay, backed by the local media library. With [network] (the music
 * page) the results are split over three tabs: 本地 (the default), 音源 (a second row with one tab per music
 * source of the 音源订阅) and 站点 (a second row with one tab per bound site); see [MusicSearchResults].
 */
@Composable
fun SearchResults(
    query: String,
    state: LazyListState,
    layout: FileLayout,
    library: MediaLibrary,
    hasMediaPermission: Boolean,
    network: MusicNetworkSearch? = null,
    /** Room under the last result, e.g. for the floating player bar. */
    bottomPadding: Dp = 24.dp,
    onPlay: (MediaEntry) -> Unit,
) {
    if (query.isBlank()) return
    if (network != null) {
        MusicSearchResults(query, state, layout, library, hasMediaPermission, network, bottomPadding, onPlay)
        return
    }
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

/** Tabs of the music search, in this order: 本地 / 音源 / 站点. */
private const val TAB_LOCAL = 0
private const val TAB_AUDIO = 1
private const val TAB_SITES = 2

/**
 * The music page's search. A [GlassTabRow] on top picks 本地 / 音源 / 站点, kept in place under the search bar (like a
 * TabRow in the TopAppBar) while the results scroll beneath it. 音源 adds a scrollable row of the music sources of
 * the 音源订阅, 站点 one of the bound sites; the results of the picked one are listed below. Every bound
 * site is searched at once (debounced), so switching tabs shows what has arrived without waiting.
 */
@Composable
private fun MusicSearchResults(
    query: String,
    state: LazyListState,
    layout: FileLayout,
    library: MediaLibrary,
    hasMediaPermission: Boolean,
    network: MusicNetworkSearch,
    bottomPadding: Dp,
    onPlay: (MediaEntry) -> Unit,
) {
    val context = LocalContext.current
    val results = remember(query, library) { library.search(query) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // The bound sites, looked up again whenever the search opens or the binding changes; null until known.
    val boundKeys = network.boundKeys
    val resolvedSites by produceState<List<VodSiteEntry>?>(null, network, boundKeys) {
        value = if (boundKeys.isEmpty()) emptyList() else network.resolveSites()
    }
    val sites = resolvedSites.orEmpty()
    // The music sources of the 音源订阅 (enabled subscriptions, enabled plugins); null until read.
    val audioSources by produceState<List<AudioSource>?>(null, network) {
        value = withContext(Dispatchers.IO) { AudioSources.list(SubscriptionStore(context).load()) }
    }
    val audio = audioSources.orEmpty()

    val siteStates = remember { mutableStateMapOf<String, SiteSearch>() }
    LaunchedEffect(query, resolvedSites) {
        siteStates.clear()
        val active = resolvedSites.orEmpty()
        if (active.isEmpty()) return@LaunchedEffect
        active.forEach { siteStates[it.bindKey] = SiteSearch.Loading }
        delay(NETWORK_DEBOUNCE_MS)
        coroutineScope {
            active.forEach { site ->
                launch { siteStates[site.bindKey] = searchSite(network, site, query) }
            }
        }
    }

    // Only the picked music source is searched (a plugin script runs per search); finished searches are kept per
    // query and source, so switching back shows them at once.
    val audioStates = remember { mutableStateMapOf<String, AudioSearch>() }
    var tab by rememberSaveable { mutableIntStateOf(TAB_LOCAL) }
    var siteIndex by rememberSaveable { mutableIntStateOf(0) }
    var audioIndex by rememberSaveable { mutableIntStateOf(0) }
    val siteSelected = siteIndex.coerceIn(0, (sites.size - 1).coerceAtLeast(0))
    val audioSelected = audioIndex.coerceIn(0, (audio.size - 1).coerceAtLeast(0))

    val pickedAudio = audio.getOrNull(audioSelected)
    // Not tied to the visible tab: the picked source is searched as soon as the query settles (like the bound sites),
    // so its results are usually there when the 音源 tab is opened, and leaving the tab does not cancel the search.
    LaunchedEffect(query, pickedAudio?.key) {
        if (pickedAudio == null || query.isBlank()) return@LaunchedEffect
        val key = "$query\u0000${pickedAudio.key}"
        if (audioStates[key] is AudioSearch.Done) return@LaunchedEffect
        audioStates.remove(key)
        delay(AUDIO_DEBOUNCE_MS)
        audioStates[key] = searchAudio(pickedAudio, query)
    }

    // The picked site / source gets its next page when the end of its list comes close. The request is not tied to
    // the visible tab; one for an outdated query is cancelled.
    val moreScope = rememberCoroutineScope()
    val moreJobs = remember { mutableListOf<Job>() }
    LaunchedEffect(query, resolvedSites) {
        moreJobs.forEach { it.cancel() }
        moreJobs.clear()
    }
    val pickedSite = sites.getOrNull(siteSelected)
    val siteShown = pickedSite?.let { siteStates[it.bindKey] } as? SiteSearch.Done
    val audioKey = pickedAudio?.let { "$query\u0000${it.key}" }
    val audioShown = audioKey?.let { audioStates[it] } as? AudioSearch.Done

    fun loadMoreSite() {
        val site = pickedSite ?: return
        val shown = siteStates[site.bindKey] as? SiteSearch.Done ?: return
        if (shown.query != query || shown.more == MoreResults.Loading || shown.more == MoreResults.End) return
        val loading = shown.copy(more = MoreResults.Loading)
        siteStates[site.bindKey] = loading
        moreJobs += moreScope.launch {
            val result = searchSiteMore(network, site, shown)
            // Dropped when the list was replaced meanwhile.
            if (siteStates[site.bindKey] === loading) siteStates[site.bindKey] = result
        }
    }

    fun loadMoreAudio() {
        val source = pickedAudio ?: return
        val key = audioKey ?: return
        val shown = audioStates[key] as? AudioSearch.Done ?: return
        if (shown.more == MoreResults.Loading || shown.more == MoreResults.End) return
        val loading = shown.copy(more = MoreResults.Loading)
        audioStates[key] = loading
        val asked = query
        moreJobs += moreScope.launch {
            var result = shown
            try {
                result = searchAudioMore(source, asked, shown)
            } finally {
                // Also on cancel: these results are kept per query, so they must not stay "loading".
                if (audioStates[key] === loading) audioStates[key] = result
            }
        }
    }

    val wanted: Any? = when (tab) {
        TAB_SITES -> siteShown?.takeIf { it.query == query && it.more == MoreResults.Idle }
        TAB_AUDIO -> audioShown?.takeIf { it.more == MoreResults.Idle }
        else -> null
    }
    LaunchedEffect(state, tab, siteSelected, audioSelected, wanted) {
        if (wanted == null) return@LaunchedEffect
        // Let the list lay out what it was just given, or the old layout would still read as "at the end".
        withFrameNanos { }
        withFrameNanos { }
        snapshotFlow {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }.first { it }
        if (tab == TAB_SITES) loadMoreSite() else loadMoreAudio()
    }

    // Only touch the list state while the result list is attached; a new query or tab starts at the top.
    LaunchedEffect(query, tab, siteSelected, audioSelected) { state.scrollToItem(0) }
    val tabLabels = listOf(
        stringResource(R.string.music_search_local),
        stringResource(R.string.music_search_audio),
        stringResource(R.string.music_search_sites),
    )
    // The tab rows are the bottom content of a title-less top bar, so its progressive blur starts at them. The list
    // starts below the bar (whose height is measured, as the second row comes and goes with the tab).
    val density = LocalDensity.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var barHeight by remember { mutableStateOf(topInset + SearchResultsTopGap + GlassTabRowDefaults.NeutralHeight) }
    // Records the results only: the bar and its tabs sample it, so they must not be part of it.
    val listBackdrop = rememberLayerBackdrop()
    val contentScrolled by remember(state) { derivedStateOf { state.canScrollBackward } }
    val tabSurface = if (contentScrolled) 1f else 0f
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(listBackdrop)
                .background(MiuixTheme.colorScheme.surface),
            contentPadding = PaddingValues(top = barHeight, bottom = bottomPadding),
        ) {
            when (tab) {
                TAB_LOCAL -> if (hasMediaPermission && results.isNotEmpty()) {
                    mediaItems(entries = results, layout = layout, onClick = onPlay)
                } else {
                    item(key = "local-empty") {
                        NetworkInfoCard(stringResource(if (hasMediaPermission) R.string.search_empty else R.string.search_permission))
                    }
                }

                TAB_SITES -> when {
                    resolvedSites == null -> item(key = "sites-loading") {
                        NetworkInfoCard(stringResource(R.string.music_search_searching), loading = true)
                    }

                    sites.isEmpty() -> item(key = "sites-none") {
                        NetworkInfoCard(stringResource(R.string.music_search_no_sites))
                    }

                    else -> {
                        val site = sites[siteSelected]
                        networkSiteResults(
                            site, siteStates[site.bindKey] ?: SiteSearch.Loading, layout, network,
                            onRetryMore = { loadMoreSite() },
                        ) { song, siblings ->
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            network.play(song, siblings)
                        }
                    }
                }

                TAB_AUDIO -> when {
                    audioSources == null -> item(key = "audio-loading") {
                        NetworkInfoCard(stringResource(R.string.music_search_searching), loading = true)
                    }

                    audio.isEmpty() -> item(key = "audio-none") {
                        NetworkInfoCard(stringResource(R.string.music_search_no_audio))
                    }

                    else -> {
                        val source = audio[audioSelected]
                        audioSourceResults(
                            source, audioStates["$query\u0000${source.key}"] ?: AudioSearch.Loading, layout, network,
                            onRetryMore = { loadMoreAudio() },
                        ) { song, siblings ->
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            network.playAudio(song, siblings)
                        }
                    }
                }
            }
        }
        // The bar's title row is left empty: the search overlay draws its input there (same 52dp height).
        GlassTopAppBar(
            title = "",
            isContentScrolled = contentScrolled,
            modifier = Modifier
                .align(Alignment.TopStart)
                .onSizeChanged { barHeight = with(density) { it.height.toDp() } },
            expandable = false,
            progressiveBlur = isRuntimeShaderSupported(),
            backdrop = listBackdrop,
            bottomContent = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(top = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassTabRow(
                        tabs = tabLabels,
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        backdrop = listBackdrop,
                        modifier = Modifier.fillMaxWidth(),
                        surfaceAlpha = tabSurface,
                        height = GlassTabRowDefaults.NeutralHeight,
                        colors = GlassTabRowDefaults.neutralColors(),
                    )
                    // Second row: one tab per music source / per bound site, in the scrollable style.
                    if (tab == TAB_AUDIO && audio.isNotEmpty()) {
                        GlassScrollableTabRow(
                            tabs = audio.map { it.name },
                            selectedIndex = audioSelected,
                            onSelect = { audioIndex = it },
                            backdrop = listBackdrop,
                            modifier = Modifier.fillMaxWidth(),
                            surfaceAlpha = tabSurface,
                        )
                    }
                    if (tab == TAB_SITES && sites.isNotEmpty()) {
                        GlassScrollableTabRow(
                            tabs = sites.map { it.name },
                            selectedIndex = siteSelected,
                            onSelect = { siteIndex = it },
                            backdrop = listBackdrop,
                            modifier = Modifier.fillMaxWidth(),
                            surfaceAlpha = tabSurface,
                        )
                    }
                }
            },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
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
