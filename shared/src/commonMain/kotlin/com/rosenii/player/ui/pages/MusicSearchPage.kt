package com.rosenii.player.ui.pages

import com.rosenii.player.resources.remote_retry
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.rosenii.player.ui.MediaGridCard
import com.rosenii.player.ui.MediaRowCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.NetworkInfoCard
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.MoreResults
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.mediaItems
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One bound site / music source shown in the music search's second tab row. */
data class SearchSourceItem(val key: String, val name: String)

/** One result of a site / plugin search, wrapped in the shared local-media card model. */
data class SearchResultSong(val entry: MediaEntry, val coverUrl: String? = null, val payload: Any? = null)

/** One page answered by the platform's site / plugin search implementation. */
sealed interface SearchPageResult {
    data class Done(val songs: List<SearchResultSong>, val more: MoreResults) : SearchPageResult
    data class Failed(val message: String = "") : SearchPageResult
}

/**
 * The one data interface of the music search (bound sites and MusicFree sources) on both platforms. A source list
 * is null while the platform is still reading it.
 */
interface MusicSearchData {
    val siteSources: List<SearchSourceItem>?
    val audioSources: List<SearchSourceItem>?
    suspend fun searchSite(source: SearchSourceItem, query: String, page: Int): SearchPageResult
    suspend fun searchAudio(source: SearchSourceItem, query: String, page: Int): SearchPageResult
    fun playSite(song: SearchResultSong, siblings: List<SearchResultSong>)
    fun playAudio(song: SearchResultSong, siblings: List<SearchResultSong>)
    fun playNextSite(song: SearchResultSong)
    fun playNextAudio(song: SearchResultSong)

    /** The cover of a network result; each platform loads it with its own image loader. */
    @Composable
    fun Artwork(source: SearchSourceItem, song: SearchResultSong, modifier: Modifier, cornerRadius: Dp, iconSize: Dp)
}

private sealed interface SearchState {
    data object Loading : SearchState
    data class Done(val songs: List<SearchResultSong>, val query: String, val more: MoreResults, val page: Int = 1) : SearchState
    data class Failed(val message: String = "") : SearchState
}

private const val SEARCH_TAB_LOCAL = 0
private const val SEARCH_TAB_AUDIO = 1
private const val SEARCH_TAB_SITES = 2

private const val SITE_DEBOUNCE_MS = 450L
private const val AUDIO_DEBOUNCE_MS = 300L
private const val SITE_TIMEOUT_MS = 25_000L
private const val AUDIO_TIMEOUT_MS = 40_000L

/**
 * The music page's search result area, shared by both platforms: 本地 / 音源 / 站点 tabs, a second row for the picked
 * bound site or music source, debounced site searches, one-at-a-time plugin searches and paging at the list end.
 * Platform code only supplies the site / plugin search calls and the playback actions, so iOS gets the exact
 * Android layout and search flow instead of a second implementation.
 */
@Composable
fun SharedMusicSearchResults(
    query: String,
    state: LazyListState,
    layout: FileLayout,
    library: MediaLibrary,
    hasMediaPermission: Boolean,
    data: MusicSearchData,
    bottomPadding: Dp = 24.dp,
    onPlayLocal: (MediaEntry) -> Unit,
) {
    if (query.isBlank()) return
    val siteSources = data.siteSources.orEmpty()
    val audioSources = data.audioSources.orEmpty()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun hideKeyboard() {
        focusManager.clearFocus()
        keyboard?.hide()
    }
    val results = remember(query, library) { library.search(query) }
    val siteStates = remember { mutableStateMapOf<String, SearchState>() }
    val audioStates = remember { mutableStateMapOf<String, SearchState>() }
    var tab by rememberSaveable { mutableIntStateOf(SEARCH_TAB_LOCAL) }
    var siteIndex by rememberSaveable { mutableIntStateOf(0) }
    var audioIndex by rememberSaveable { mutableIntStateOf(0) }
    val siteSelected = siteIndex.coerceIn(0, (siteSources.size - 1).coerceAtLeast(0))
    val audioSelected = audioIndex.coerceIn(0, (audioSources.size - 1).coerceAtLeast(0))
    val pickedAudio = audioSources.getOrNull(audioSelected)
    val audioKey = pickedAudio?.let { "$query\u0000${it.key}" }

    LaunchedEffect(query, data.siteSources) {
        siteStates.clear()
        siteSources.forEach { siteStates[it.key] = SearchState.Loading }
        if (siteSources.isEmpty()) return@LaunchedEffect
        delay(SITE_DEBOUNCE_MS)
        coroutineScope {
            siteSources.forEach { site ->
                launch { siteStates[site.key] = runSearch(query, SITE_TIMEOUT_MS) { data.searchSite(site, query, 1) } }
            }
        }
    }
    // Finished source searches are kept per query and source, so switching back shows them at once.
    LaunchedEffect(query, pickedAudio) {
        if (pickedAudio == null) return@LaunchedEffect
        val key = audioKey!!
        if (audioStates[key] is SearchState.Done) return@LaunchedEffect
        audioStates.remove(key)
        delay(AUDIO_DEBOUNCE_MS)
        audioStates[key] = runSearch(query, AUDIO_TIMEOUT_MS) { data.searchAudio(pickedAudio, query, 1) }
    }

    // Next-page requests of an outdated query are cancelled.
    val moreScope = rememberCoroutineScope()
    val moreJobs = remember { mutableListOf<Job>() }
    LaunchedEffect(query, data.siteSources) {
        moreJobs.forEach { it.cancel() }
        moreJobs.clear()
    }
    val pickedSite = siteSources.getOrNull(siteSelected)
    val siteShown = pickedSite?.let { siteStates[it.key] } as? SearchState.Done
    val audioShown = audioKey?.let { audioStates[it] } as? SearchState.Done
    fun loadMore(
        states: MutableMap<String, SearchState>,
        key: String,
        timeoutMs: Long,
        fetch: suspend (page: Int) -> SearchPageResult,
    ) {
        val shown = states[key] as? SearchState.Done ?: return
        if (shown.query != query || shown.more == MoreResults.Loading || shown.more == MoreResults.End) return
        val loading = shown.copy(more = MoreResults.Loading)
        states[key] = loading
        moreJobs += moreScope.launch {
            var result = shown
            try {
                result = appendPage(shown, runSearch(shown.query, timeoutMs) { fetch(shown.page + 1) })
            } finally {
                // Also on cancel, so a kept list never stays "loading"; skipped when the list was replaced.
                if (states[key] === loading) states[key] = result
            }
        }
    }
    fun loadMoreSite() {
        val site = pickedSite ?: return
        loadMore(siteStates, site.key, SITE_TIMEOUT_MS) { data.searchSite(site, query, it) }
    }
    fun loadMoreAudio() {
        val source = pickedAudio ?: return
        loadMore(audioStates, audioKey ?: return, AUDIO_TIMEOUT_MS) { data.searchAudio(source, query, it) }
    }
    // A retry that finishes after the query changed must not overwrite the new search.
    val latestQuery by rememberUpdatedState(query)
    fun retrySite(site: SearchSourceItem) {
        val asked = query
        siteStates[site.key] = SearchState.Loading
        moreScope.launch {
            val next = runSearch(asked, SITE_TIMEOUT_MS) { data.searchSite(site, asked, 1) }
            if (latestQuery == asked) siteStates[site.key] = next
        }
    }
    fun retryAudio(source: SearchSourceItem) {
        val asked = query
        val key = "$asked\u0000${source.key}"
        audioStates[key] = SearchState.Loading
        moreScope.launch {
            audioStates[key] = runSearch(asked, AUDIO_TIMEOUT_MS) { data.searchAudio(source, asked, 1) }
        }
    }
    val wanted: Any? = when (tab) {
        SEARCH_TAB_SITES -> siteShown?.takeIf { it.query == query && it.more == MoreResults.Idle }
        SEARCH_TAB_AUDIO -> audioShown?.takeIf { it.more == MoreResults.Idle }
        else -> null
    }
    LaunchedEffect(state, tab, siteSelected, audioSelected, wanted) {
        if (wanted == null) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        snapshotFlow {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }.first { it }
        if (tab == SEARCH_TAB_SITES) loadMoreSite() else loadMoreAudio()
    }
    LaunchedEffect(query, tab, siteSelected, audioSelected) { state.scrollToItem(0) }

    val tabLabels = listOf(
        stringResource(Res.string.music_search_local),
        stringResource(Res.string.music_search_audio),
        stringResource(Res.string.music_search_sites),
    )
    val density = LocalDensity.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var barHeight by remember { mutableStateOf(topInset + SearchResultsTopGap + GlassTabRowDefaults.NeutralHeight) }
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
                SEARCH_TAB_LOCAL -> if (hasMediaPermission && results.isNotEmpty()) {
                    mediaItems(entries = results, layout = layout, onClick = onPlayLocal)
                } else {
                    item(key = "local-empty") {
                        NetworkInfoCard(stringResource(if (hasMediaPermission) Res.string.search_empty else Res.string.search_permission))
                    }
                }

                SEARCH_TAB_SITES -> when {
                    data.siteSources == null -> item(key = "sites-loading") {
                        NetworkInfoCard(stringResource(Res.string.music_search_searching), loading = true)
                    }

                    siteSources.isEmpty() -> item(key = "sites-none") {
                        NetworkInfoCard(stringResource(Res.string.music_search_no_sites))
                    }

                    else -> {
                        val site = siteSources[siteSelected]
                        val current = siteStates[site.key] ?: SearchState.Loading
                        searchResultItems(
                            site, current, layout, data,
                            onMore = { loadMoreSite() },
                            onRetry = { retrySite(site) },
                            onPlayNext = data::playNextSite,
                        ) { song, siblings ->
                            hideKeyboard()
                            data.playSite(song, siblings)
                        }
                    }
                }

                SEARCH_TAB_AUDIO -> when {
                    data.audioSources == null -> item(key = "audio-loading") {
                        NetworkInfoCard(stringResource(Res.string.music_search_searching), loading = true)
                    }

                    audioSources.isEmpty() -> item(key = "audio-none") {
                        NetworkInfoCard(stringResource(Res.string.music_search_no_audio))
                    }

                    else -> {
                        val source = audioSources[audioSelected]
                        val current = audioKeys(audioStates, query, source.key)
                        searchResultItems(
                            source, current, layout, data,
                            onMore = { loadMoreAudio() },
                            onRetry = { retryAudio(source) },
                            onPlayNext = data::playNextAudio,
                        ) { song, siblings ->
                            hideKeyboard()
                            data.playAudio(song, siblings)
                        }
                    }
                }
            }
        }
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
                    if (tab == SEARCH_TAB_AUDIO && audioSources.isNotEmpty()) {
                        GlassScrollableTabRow(
                            tabs = audioSources.map { it.name },
                            selectedIndex = audioSelected,
                            onSelect = { audioIndex = it },
                            backdrop = listBackdrop,
                            modifier = Modifier.fillMaxWidth(),
                            surfaceAlpha = tabSurface,
                        )
                    }
                    if (tab == SEARCH_TAB_SITES && siteSources.isNotEmpty()) {
                        GlassScrollableTabRow(
                            tabs = siteSources.map { it.name },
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

private suspend fun runSearch(query: String, timeoutMs: Long, call: suspend () -> SearchPageResult): SearchState = try {
    when (val outcome = withTimeoutOrNull(timeoutMs) { call() }) {
        null -> SearchState.Failed()
        is SearchPageResult.Done -> {
            // Sites and plugins may repeat a song; list keys must be unique.
            val songs = outcome.songs.distinctBy { it.entry.uri }
            SearchState.Done(songs, query, if (songs.isEmpty()) MoreResults.End else outcome.more)
        }
        is SearchPageResult.Failed -> SearchState.Failed(outcome.message)
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    SearchState.Failed(e.message.orEmpty())
}

/** [shown] with the next page appended. A page with nothing new ends the list (some sites ignore the page number). */
private fun appendPage(shown: SearchState.Done, next: SearchState): SearchState.Done {
    if (next !is SearchState.Done) return shown.copy(more = MoreResults.Failed)
    val known = shown.songs.mapTo(hashSetOf()) { it.entry.uri }
    val fresh = next.songs.filter { it.entry.uri !in known }
    return if (fresh.isEmpty()) {
        shown.copy(more = MoreResults.End)
    } else {
        shown.copy(songs = shown.songs + fresh, page = shown.page + 1, more = next.more)
    }
}

private fun audioKeys(states: Map<String, SearchState>, query: String, key: String): SearchState =
    states["$query\u0000$key"] ?: SearchState.Loading

private fun LazyListScope.searchResultItems(
    source: SearchSourceItem,
    state: SearchState,
    layout: FileLayout,
    data: MusicSearchData,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    onPlayNext: (SearchResultSong) -> Unit,
    onPlay: (SearchResultSong, List<SearchResultSong>) -> Unit,
) {
    when (state) {
        SearchState.Loading -> item(key = "loading-${source.key}") {
            NetworkInfoCard(stringResource(Res.string.music_search_searching), loading = true)
        }

        is SearchState.Failed -> item(key = "failed-${source.key}") {
            val reason = state.message.takeIf { it.isNotBlank() }
            NetworkInfoCard(
                stringResource(Res.string.music_search_failed) + (if (reason != null) "\n$reason" else "") +
                    "\n" + stringResource(Res.string.remote_retry),
                onClick = onRetry,
            )
        }

        is SearchState.Done -> if (state.songs.isEmpty()) {
            item(key = "empty-${source.key}") { NetworkInfoCard(stringResource(Res.string.search_empty)) }
        } else {
            val artwork: (SearchResultSong) -> @Composable (Modifier, Dp, Dp) -> Unit = { song ->
                { modifier, cornerRadius, iconSize -> data.Artwork(source, song, modifier, cornerRadius, iconSize) }
            }
            when (layout) {
                FileLayout.List -> items(state.songs, key = { it.entry.uri }) { song ->
                    MediaRowCard(
                        entry = song.entry,
                        onClick = { onPlay(song, state.songs) },
                        artwork = artwork(song),
                        onPlayNext = { onPlayNext(song) },
                        showQualityBadge = false,
                    )
                }

                FileLayout.Grid -> items(
                    items = state.songs.chunked(2),
                    key = { chunk -> chunk.joinToString("|") { it.entry.uri } },
                ) { chunk ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PageHorizontalPadding)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        chunk.forEach { song ->
                            MediaGridCard(
                                entry = song.entry,
                                onClick = { onPlay(song, state.songs) },
                                artwork = artwork(song),
                                onPlayNext = { onPlayNext(song) },
                                showQualityBadge = false,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (chunk.size < 2) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            if (state.more != MoreResults.End) {
                item(key = "more-${source.key}") {
                    if (state.more == MoreResults.Failed) {
                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                            BasicComponent(title = stringResource(Res.string.music_search_more_failed), onClick = onMore)
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) { InfiniteProgressIndicator() }
                    }
                }
            }
        }
    }
}
