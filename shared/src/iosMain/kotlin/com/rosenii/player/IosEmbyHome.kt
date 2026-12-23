package com.rosenii.player

import top.yukonga.miuix.kmp.basic.TextField
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import com.rosenii.player.ui.EmbySearchOverlay
import com.rosenii.player.ui.EmbyDetailContent
import com.rosenii.player.ui.EmbyCategoryContent
import com.rosenii.player.network.EmbyClient
import com.rosenii.player.network.EmbyFeaturedPick
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbyDetail
import androidx.compose.ui.Alignment
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.RemoteException
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.emby_search_hint
import com.rosenii.player.resources.network_refresh
import com.rosenii.player.resources.player_back
import com.rosenii.player.ui.EmbyHomeContent
import com.rosenii.player.ui.Route
import androidx.compose.foundation.shape.RoundedCornerShape
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import com.rosenii.player.ui.EmbyHeroChrome
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import com.rosenii.player.ui.FailureView
import com.rosenii.player.ui.LoadingView
import com.rosenii.player.ui.OverlayButton
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Pages already loaded in this run, so coming back from a detail page does not flash a spinner. */
private val LoadedHomes = mutableMapOf<IosNetworkSource, EmbyHome>()
private val LoadedLibraries = mutableMapOf<Pair<IosNetworkSource, String>, Pair<String, List<EmbyItem>>>()

/** Runs [load] when [key] changes or [retry] is called; keeps the previous value while reloading. */
private class Loader<T>(initial: T?) {
    var value by mutableStateOf(initial)
    var failure by mutableStateOf<Exception?>(null)
    var reload by mutableIntStateOf(0)
    fun retry() { reload++ }
}

@Composable
private fun <T> rememberLoader(key: Any, initial: T? = null, load: suspend () -> T): Loader<T> {
    val loader = remember(key) { Loader(initial) }
    LaunchedEffect(loader, loader.reload) {
        loader.failure = null
        try {
            loader.value = load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loader.failure = e
        }
    }
    return loader
}

/** Spinner or error card for a page that has nothing to show yet. */
@Composable
private fun Pending(failure: Exception?, onRetry: () -> Unit, onBack: () -> Unit) {
    if (failure == null) {
        LoadingView()
    } else {
        FailureView(
            reason = (failure as? RemoteException)?.reason ?: RemoteException.Reason.Network,
            detail = failure.message,
            onRetry = onRetry,
            onTrustCertificate = null,
            trustEnabled = false,
            onBack = onBack,
        )
    }
}

/** Back button on the left, [actions] on the right, over a full-bleed page. */
@Composable
private fun TopButtons(onBack: () -> Unit, actions: @Composable () -> Unit) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Row(Modifier.fillMaxWidth().padding(top = statusTop + 8.dp, start = 16.dp, end = 16.dp)) {
        OverlayButton(onBack, MiuixIcons.Symbol.Back.toImageVector(), stringResource(Res.string.player_back))
        Box(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

@Composable
private fun RefreshButton(onClick: () -> Unit) {
    OverlayButton(onClick, MiuixIcons.Symbol.Refresh.toImageVector(), stringResource(Res.string.network_refresh))
}

/** The tapped card expands into its page, with the same keys and shapes as on Android. */
@Composable
private fun detailSource(item: EmbyItem, sourceId: Long): Modifier =
    Modifier.navTransitionSource(
        route = Route.EmbyDetail(sourceId, item.id),
        cornerRadius = 12.dp,
        shape = RoundedCornerShape(12.dp),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "emby-detail-${item.id}",
    )

@Composable
private fun librarySource(item: EmbyItem, sourceId: Long): Modifier =
    Modifier.navTransitionSource(
        route = Route.Remote(sourceId, item.id),
        cornerRadius = 14.dp,
        shape = RoundedCornerShape(14.dp),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "emby-category-${item.id}",
    )

@Composable
fun IosEmbyHomeScreen(
    source: IosNetworkSource,
    onBack: () -> Unit,
    onOpenLibrary: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    var searching by rememberSaveable(source.id) { mutableStateOf(false) }
    val backend = embyBackend(source)
    val loader = rememberLoader(source, LoadedHomes[source]) { backend.home().also { LoadedHomes[source] = it } }
    // A refresh also picks the big cover again, as on Android.
    val refresh = {
        EmbyFeaturedPick.clear(backend.cacheKey)
        loader.retry()
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val home = loader.value
    Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
        if (home == null) {
            Pending(loader.failure, loader::retry, onBack)
        } else {
            EmbyHomeContent(
                home = home,
                provider = backend,
                bottomPadding = navBottom,
                onOpenLibrary = { onOpenLibrary(it.id) },
                onOpenDetail = { onOpenDetail(it.id) },
                detailSource = { detailSource(it, source.id) },
                librarySource = { librarySource(it, source.id) },
            ) { listState, background, content ->
                EmbyHeroChrome(
                    backdrop = rememberLayerBackdrop(), listState = listState, background = background,
                    onBack = onBack, onRefresh = refresh, onSearch = { searching = true }, searchExpanded = searching,
                    content = content,
                )
            }
        }
        if (home == null && loader.failure == null) {
            TopButtons(onBack) {
                OverlayButton(
                    { searching = true },
                    MiuixIcons.Symbol.Search.toImageVector(),
                    stringResource(Res.string.emby_search_hint),
                )
                RefreshButton(refresh)
            }
        }
        EmbySearchOverlay(searching, { searching = false }, backend, rememberLazyListState(), { detailSource(it, source.id) }) {
            onOpenDetail(it.id)
        }
    }
}

/** A library or folder as a poster grid. */
@Composable
fun IosEmbyCategoryScreen(
    source: IosNetworkSource,
    parentId: String,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    var searching by rememberSaveable(source.id, parentId) { mutableStateOf(false) }
    val backend = embyBackend(source)
    val key = source to parentId
    var refresh by remember(key) { mutableIntStateOf(0) }
    var loadingMore by remember(key) { mutableStateOf(false) }
    var endReached by remember(key, refresh) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val loader = rememberLoader(key, LoadedLibraries[key]) {
        // Keep the pages already loaded when coming back; only an explicit refresh starts over.
        LoadedLibraries[key]?.takeIf { refresh == 0 }
            ?: (backend.itemName(parentId).orEmpty() to backend.childrenPage(parentId, 1))
                .also { LoadedLibraries[key] = it }
    }
    val loaded = loader.value
    Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
        if (loaded == null) {
            Pending(loader.failure, loader::retry, onBack)
        } else {
            EmbyCategoryContent(
                title = loaded.first,
                entries = loaded.second,
                provider = backend,
                detailSource = { detailSource(it, source.id) },
                onBack = onBack,
                onRefresh = { refresh++; loader.retry() },
                hasMore = !endReached && loaded.second.size >= EmbyClient.PAGE_SIZE,
                loadingMore = loadingMore,
                onLoadMore = more@{
                    if (loadingMore) return@more
                    loadingMore = true
                    scope.launch {
                        try {
                            val page = backend.childrenPage(parentId, loaded.second.size / EmbyClient.PAGE_SIZE + 1)
                            val known = loaded.second.mapTo(HashSet()) { it.id }
                            val fresh = page.filter { known.add(it.id) }
                            // Drop the answer if a refresh replaced the list meanwhile.
                            if (loader.value === loaded) {
                                if (fresh.isEmpty()) endReached = true
                                else (loaded.first to loaded.second + fresh).let {
                                    loader.value = it
                                    LoadedLibraries[key] = it
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            endReached = true
                        }
                        loadingMore = false
                    }
                },
                onOpenDetail = { onOpenDetail(it.id) },
                onSearch = { searching = true },
                searchExpanded = searching,
            )
        }
        EmbySearchOverlay(searching, { searching = false }, backend, rememberLazyListState(), { detailSource(it, source.id) }) {
            onOpenDetail(it.id)
        }
    }
}

@Composable
fun IosEmbyDetailScreen(
    state: IosAppState,
    source: IosNetworkSource,
    itemId: String,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val backend = embyBackend(source)
    val scope = rememberCoroutineScope()
    val loader = rememberLoader(source to itemId) { backend.detail(itemId) ?: error("Emby detail unavailable") }
    var season by remember(loader.value) { mutableStateOf<EmbyDetail?>(null) }
    var switching by remember(loader.value) { mutableStateOf(false) }
    var seasonJob by remember { mutableStateOf<Job?>(null) }

    fun play(item: EmbyItem, queue: List<EmbyItem>) {
        scope.launch {
            try {
                val playable = queue.filter { it.isPlayable }.ifEmpty { listOf(item) }
                val markers = runCatching { embySkipMarkers(source, item.id) }.getOrNull()
                val tracks = playable.map { entry ->
                    val isVideo = entry.type != "Audio" && entry.mediaType != "Audio"
                    var track = remoteIosTrack(backend.playbackUrl(entry), entry.name, isVideo)
                        .copy(embySourceId = source.id, embyItemId = entry.id)
                    if (entry.id == item.id && markers != null) {
                        track = track.copy(
                            skipIntroStartMs = markers.introStartMs,
                            skipIntroEndMs = markers.introEndMs,
                            creditsStartMs = markers.creditsStartMs,
                        )
                    }
                    track
                }
                val index = playable.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                state.playQueue(tracks, index, startMs = if (item.played) 0L else item.resumeMs)
                onOpenPlayer()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loader.failure = e
            }
        }
    }

    val detail = season ?: loader.value
    Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
        if (detail == null || loader.failure != null) {
            Pending(loader.failure, loader::retry, onBack)
            if (loader.failure == null) TopButtons(onBack) {}
        } else {
            val cards = detail.episodes.ifEmpty { detail.children }
            EmbyDetailContent(
                detail = detail,
                provider = backend,
                detailSource = { detailSource(it, source.id) },
                cardSource = { if (it.type == "Season") librarySource(it, source.id) else detailSource(it, source.id) },
                onOpenFolder = { if (it.type == "Season") onOpenFolder(it.id) else onOpenDetail(it.id) },
                onPlay = { play(it, cards) },
                onPlayOrResolve = { item ->
                    if (item.isPlayable) {
                        play(item, listOf(item))
                    } else {
                        scope.launch {
                            val first = cards.firstOrNull { it.isPlayable }
                                ?: runCatching { backend.firstPlayable(item) }.getOrNull()
                            if (first != null) play(first, cards)
                        }
                    }
                },
                switching = switching,
                onSelectSeason = { picked ->
                    seasonJob?.cancel()
                    switching = true
                    seasonJob = scope.launch {
                        try {
                            season = detail.copy(episodes = backend.children(picked.id), selectedSeason = picked)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            loader.failure = e
                        }
                        switching = false
                    }
                },
            ) { listState, background, content ->
                EmbyHeroChrome(
                    backdrop = rememberLayerBackdrop(), listState = listState, background = background,
                    onBack = onBack, onRefresh = loader::retry,
                    favorited = IosEmbyFavorites.contains(source.id, detail.item.id),
                    onToggleFavorite = { IosEmbyFavorites.toggle(source.id, detail.item.id, detail.item.displayTitle) },
                    content = content,
                )
            }
        }
    }
}
