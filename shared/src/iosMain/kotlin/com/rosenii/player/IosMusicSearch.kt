@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.network.CmsCatalog
import com.rosenii.player.network.CmsVideo
import com.rosenii.player.network.MusicFreeClient
import com.rosenii.player.network.MusicPlugin
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.SubscriptionContent
import com.rosenii.player.network.VodSite
import com.rosenii.player.network.pluginKey
import com.rosenii.player.network.toggleId
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.music_search_audio
import com.rosenii.player.resources.music_search_failed
import com.rosenii.player.resources.music_search_local
import com.rosenii.player.resources.music_search_searching
import com.rosenii.player.resources.music_search_sites
import com.rosenii.player.resources.search_empty
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.pages.BindSiteGroup
import com.rosenii.player.ui.pages.BindSiteItem
import com.rosenii.player.ui.pages.SearchResultsTopGap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle

/** One bound VOD site of the music page. */
data class IosBoundSite(
    val key: String,
    val site: VodSite,
    val subscriptionName: String,
) {
    val name: String get() = site.name.ifBlank { site.key }
}

/** All usable VOD sites for the bind sheet, grouped by subscription (after the shared parser has filled entries). */
fun IosAppState.musicBindGroups(): List<BindSiteGroup> {
    val groups = ArrayList<BindSiteGroup>()
    for (subscription in network.subscriptions.entries.filter { it.enabled }.sortedBy { it.id }) {
        val items = subscription.sites.filterNot { it.toggleId in subscription.disabledSites }.mapNotNull { site ->
            if (site.api.isBlank() || site.api.startsWith("csp_", true)) return@mapNotNull null
            val key = "${subscription.id}|${site.toggleId}"
            BindSiteItem(key = key, name = site.name.ifBlank { site.key })
        }
        if (items.isNotEmpty()) groups += BindSiteGroup(subscription.name, items)
    }
    return groups
}

/** The bound sites that still exist and are switched on. */
fun IosAppState.boundSites(): List<IosBoundSite> = buildList {
    for (subscription in network.subscriptions.entries.filter { it.enabled }.sortedBy { it.id }) {
        for (site in subscription.sites) {
            if (site.toggleId in subscription.disabledSites || site.api.isBlank()) continue
            val key = "${subscription.id}|${site.toggleId}"
            if (key in boundSiteKeys) add(IosBoundSite(key, site, subscription.name))
        }
    }
}

/** Enabled MusicFree plugins of enabled subscriptions, as the music search's 音源 results. */
fun IosAppState.audioPlugins(): List<Pair<Subscription, MusicPlugin>> = buildList {
    for (subscription in network.subscriptions.entries.filter { it.enabled }.sortedBy { it.id }) {
        for (plugin in subscription.plugins) {
            if (plugin.pluginKey !in subscription.disabledPlugins) add(subscription to plugin)
        }
    }
}

private sealed interface IosSiteResult {
    data object Loading : IosSiteResult
    data class Done(val videos: List<CmsVideo>) : IosSiteResult
    data object Failed : IosSiteResult
}

private sealed interface IosAudioResult {
    data object Loading : IosAudioResult
    data class Done(val source: MusicFreeClient.Source, val songs: List<MusicFreeClient.Song>) : IosAudioResult
    data class Failed(val message: String) : IosAudioResult
}

/**
 * Music search results: local library first, then every bound VOD site's search and every enabled MusicFree
 * plugin's search. Bound sites use the same shared [CmsCatalog] as VOD pages; plugins use [MusicFreeClient].
 * Tapping a result resolves its stream and starts the queue, then opens the shared player.
 */
@Composable
fun IosMusicSearchResults(
    state: IosAppState,
    query: String,
    listState: LazyListState,
    layout: FileLayout,
    library: MediaLibrary,
    onPlayLocal: (MediaEntry) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    if (query.isBlank()) return
    val results = remember(query, library) { library.search(query) }
    val sites = remember(state.boundSiteKeys, state.network.subscriptions.entries) { state.boundSites() }
    val plugins = remember(state.network.subscriptions.entries) { state.audioPlugins() }
    val siteStates = remember(query, sites) { mutableStateMapOf<String, IosSiteResult>() }
    val audioStates = remember(query, plugins) { mutableStateMapOf<String, IosAudioResult>() }
    LaunchedEffect(query, sites, plugins) {
        coroutineScope {
            sites.forEach { bound ->
                launch {
                    val result = runCatching {
                        val url = CmsCatalog.url(bound.site.api, 1, query = query)
                        val raw = state.network.fetchText(url)
                        val page = withContext(Dispatchers.Default) { CmsCatalog.parse(raw, 1) }
                        page.videos
                    }
                    siteStates[bound.key] = result.fold(
                        onSuccess = { IosSiteResult.Done(it) },
                        onFailure = { IosSiteResult.Failed },
                    )
                }
            }
            plugins.forEach { (subscription, plugin) ->
                launch {
                    val key = "${subscription.id}:${plugin.pluginKey}"
                    val result = runCatching<IosAudioResult> {
                        val source = state.network.musicClient.load(subscription, plugin)
                        val page = state.network.musicClient.search(source, query, 1)
                        IosAudioResult.Done(source, page.songs)
                    }
                    audioStates[key] = result.getOrElse { IosAudioResult.Failed(it.message ?: "") }
                }
            }
        }
    }

    val scope = rememberCoroutineScope()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val contentTop = topInset + SearchResultsTopGap + 12.dp
    val columns = com.rosenii.player.ui.windowGridColumns()
    val anyNetworkLoading = sites.any { siteStates[it.key] == null || siteStates[it.key] is IosSiteResult.Loading } ||
        plugins.any { (subscription, plugin) ->
            val key = "${subscription.id}:${plugin.pluginKey}"
            audioStates[key] == null || audioStates[key] is IosAudioResult.Loading
        }
    val noResults = results.isEmpty() && sites.all {
        val state = siteStates[it.key]
        state is IosSiteResult.Done && state.videos.isEmpty()
    } && plugins.all { (subscription, plugin) ->
        val state = audioStates["${subscription.id}:${plugin.pluginKey}"]
        state is IosAudioResult.Done && state.songs.isEmpty()
    } && !anyNetworkLoading
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = contentTop, bottom = 24.dp),
    ) {
        if (results.isNotEmpty()) {
            item(key = "music-search-local-title") { SmallTitle(text = stringResource(Res.string.music_search_local)) }
            mediaItems(columns = columns, entries = results, layout = layout, onClick = onPlayLocal)
        }
        if (sites.isNotEmpty()) {
            item(key = "music-search-sites-title") { SmallTitle(text = stringResource(Res.string.music_search_sites)) }
            sites.forEach { bound ->
                when (val current = siteStates[bound.key] ?: IosSiteResult.Loading) {
                    IosSiteResult.Loading -> item(key = "site-loading:${bound.key}") {
                        Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(bottom = 8.dp)) {
                            BasicComponent(title = "${bound.name} · ${stringResource(Res.string.music_search_searching)}", endActions = { InfiniteProgressIndicator() })
                        }
                    }

                    IosSiteResult.Failed -> item(key = "site-failed:${bound.key}") {
                        Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(bottom = 8.dp)) {
                            BasicComponent(title = bound.name, summary = stringResource(Res.string.music_search_failed))
                        }
                    }

                    is IosSiteResult.Done -> {
                        items(current.videos, key = { "site-song:${bound.key}:${it.id}" }) { video ->
                            Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(bottom = 8.dp)) {
                                BasicComponent(
                                    title = video.title,
                                    summary = listOfNotNull(bound.name, video.remarks.takeIf { it.isNotBlank() }).joinToString(" · "),
                                    onClick = {
                                        val line = video.sources.firstOrNull { source ->
                                            source.episodes.any { (_, url) -> SubscriptionContent.remote(url) }
                                        }
                                        val episodes = line?.episodes?.filter { (_, url) -> SubscriptionContent.remote(url) }.orEmpty()
                                        if (episodes.isNotEmpty()) {
                                            val tracks = episodes.map { (episode, url) ->
                                                remoteIosTrack(
                                                    url,
                                                    listOf(video.title, episode).filter { it.isNotBlank() }.joinToString(" · "),
                                                    false,
                                                )
                                            }
                                            state.playQueue(tracks, 0)
                                            onOpenPlayer()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (plugins.isNotEmpty()) {
            item(key = "music-search-audio-title") { SmallTitle(text = stringResource(Res.string.music_search_audio)) }
            plugins.forEach { (subscription, plugin) ->
                val key = "${subscription.id}:${plugin.pluginKey}"
                when (val current = audioStates[key] ?: IosAudioResult.Loading) {
                    IosAudioResult.Loading -> item(key = "audio-loading:$key") {
                        Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(bottom = 8.dp)) {
                            BasicComponent(title = "${plugin.name} · ${stringResource(Res.string.music_search_searching)}", endActions = { InfiniteProgressIndicator() })
                        }
                    }

                    is IosAudioResult.Failed -> item(key = "audio-failed:$key") {
                        Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(bottom = 8.dp)) {
                            BasicComponent(title = plugin.name, summary = current.message.ifBlank { stringResource(Res.string.music_search_failed) })
                        }
                    }

                    is IosAudioResult.Done -> {
                        items(current.songs, key = { "audio-song:$key:${it.id}" }) { song ->
                            Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(bottom = 8.dp)) {
                                BasicComponent(
                                    title = song.entry.title,
                                    summary = listOfNotNull(plugin.name, song.entry.artist).joinToString(" · "),
                                    onClick = {
                                        scope.launch {
                                            runCatching { state.network.musicClient.resolve(current.source, song) }
                                                .onSuccess { url ->
                                                    state.playQueue(
                                                        listOf(remoteIosTrack(url, song.entry.title, false, song.entry.artist)),
                                                        0,
                                                    )
                                                    onOpenPlayer()
                                                }
                                                .onFailure {
                                                    // A failed resolve leaves the result list on screen; the next tap retries.
                                                }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (noResults) {
            item(key = "music-search-empty") {
                Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(top = 12.dp)) {
                    BasicComponent(title = stringResource(Res.string.search_empty))
                }
            }
        } else if (results.isEmpty() && anyNetworkLoading) {
            item(key = "music-search-loading") {
                Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(top = 12.dp)) {
                    BasicComponent(title = stringResource(Res.string.music_search_searching), endActions = { InfiniteProgressIndicator() })
                }
            }
        }
    }
}
