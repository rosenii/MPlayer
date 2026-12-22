@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import com.rosenii.player.ui.pages.MusicSearchData
import kotlinx.coroutines.CancellationException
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
import com.rosenii.player.ui.MoreResults
import com.rosenii.player.ui.mediaItems
import com.rosenii.player.ui.pages.BindSiteGroup
import com.rosenii.player.ui.pages.BindSiteItem
import com.rosenii.player.ui.pages.SearchPageResult
import com.rosenii.player.ui.pages.SearchResultSong
import com.rosenii.player.ui.pages.SearchSourceItem
import com.rosenii.player.ui.pages.SharedMusicSearchResults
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

private data class IosAudioPayload(val source: MusicFreeClient.Source, val song: MusicFreeClient.Song)

/** The music page search bound to the shared Android search UI and logic (本地 / 音源 / 站点 tabs). */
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
    val sites = remember(state.boundSiteKeys, state.network.subscriptions.entries) { state.boundSites() }
    val plugins = remember(state.network.subscriptions.entries) { state.audioPlugins() }
    val siteSources = remember(sites) { sites.map { SearchSourceItem(it.key, it.name) } }
    val audioSources = remember(plugins) {
        plugins.map { (subscription, plugin) -> SearchSourceItem("${subscription.id}:${plugin.pluginKey}", plugin.name) }
    }
    val data = remember(sites, plugins) {
        val siteList = siteSources
        val audioList = audioSources
        object : MusicSearchData {
            override val siteSources = siteList
            override val audioSources = audioList
            override suspend fun searchSite(source: SearchSourceItem, keyword: String, page: Int): SearchPageResult = run {
                    val bound = sites.firstOrNull { it.key == source.key }
                    if (bound == null) {
                        SearchPageResult.Failed()
                    } else {
                        runCatching<SearchPageResult> {
                            val url = CmsCatalog.url(bound.site.api, page, query = keyword)
                            val raw = state.network.fetchText(url)
                            val parsed = CmsCatalog.parse(raw, page)
                            val songs = parsed.videos.map { video ->
                                SearchResultSong(
                                    entry = MediaEntry(
                                        id = video.id.hashCode().toLong(),
                                        uri = "netsearch:${source.key}:${video.id}",
                                        fileName = video.title,
                                        title = video.title,
                                        artist = null,
                                        album = null,
                                        durationMs = 0L,
                                        dateAddedMs = 0L,
                                        sizeBytes = 0L,
                                        mimeType = null,
                                        folderPath = source.name,
                                        folderName = source.name,
                                        isVideo = false,
                                    ),
                                    payload = video,
                                )
                            }
                            SearchPageResult.Done(
                                songs,
                                if (parsed.more && songs.isNotEmpty()) MoreResults.Idle else MoreResults.End,
                            )
                        }.getOrElse { if (it is CancellationException) throw it; SearchPageResult.Failed(it.message.orEmpty()) }
                    }
            }
            override suspend fun searchAudio(source: SearchSourceItem, keyword: String, page: Int): SearchPageResult = run {
                    val pair = plugins.firstOrNull { (subscription, plugin) ->
                        "${subscription.id}:${plugin.pluginKey}" == source.key
                    }
                    if (pair == null) {
                        SearchPageResult.Failed()
                    } else {
                        runCatching<SearchPageResult> {
                            val loaded = state.network.musicClient.load(pair.first, pair.second)
                            val result = state.network.musicClient.search(loaded, keyword, page)
                            val songs = result.songs.map { song ->
                                SearchResultSong(song.entry, payload = IosAudioPayload(loaded, song))
                            }
                            SearchPageResult.Done(
                                songs,
                                if (result.end || songs.isEmpty()) MoreResults.End else MoreResults.Idle,
                            )
                        }.getOrElse { if (it is CancellationException) throw it; SearchPageResult.Failed(it.message.orEmpty()) }
                    }
            }
        }
    }
    val scope = rememberCoroutineScope()
    SharedMusicSearchResults(
        query = query,
        state = listState,
        layout = layout,
        library = library,
        hasMediaPermission = true,
        data = data,
        onPlayLocal = onPlayLocal,
        onPlaySite = { _, song, _ ->
            val video = song.payload as? CmsVideo
            if (video != null) {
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
            }
        },
        onPlayAudio = { _, song, _ ->
            val payload = song.payload as? IosAudioPayload
            if (payload != null) {
                scope.launch {
                    runCatching { state.network.musicClient.resolve(payload.source, payload.song) }
                        .onSuccess { url ->
                            state.playQueue(
                                listOf(
                                    remoteIosTrack(url, payload.song.entry.title, false, payload.song.entry.artist).copy(
                                        album = payload.song.entry.album,
                                        durationMs = payload.song.entry.durationMs,
                                        artworkUrl = payload.song.entry.artwork,
                                        pluginLyric = { state.network.musicClient.lyric(payload.source, payload.song) },
                                    ),
                                ),
                                0,
                            )
                            onOpenPlayer()
                        }
                }
            }
        },
    )
}
