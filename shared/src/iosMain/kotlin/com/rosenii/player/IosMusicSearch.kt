@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import com.rosenii.player.player.PlayerItem
import kotlinx.coroutines.coroutineScope
import com.rosenii.player.resources.Res
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import com.rosenii.player.resources.remote_play_failed
import com.rosenii.player.network.SongNameMatch
import com.rosenii.player.ui.pages.MusicSearchData
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.rosenii.player.ui.ArtworkMemoryCache
import com.rosenii.player.ui.MediaArtwork
import com.rosenii.player.ui.decodeCardArtwork
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.MoreResults
import com.rosenii.player.ui.pages.BindSiteGroup
import com.rosenii.player.ui.pages.BindSiteItem
import com.rosenii.player.ui.pages.SearchPageResult
import com.rosenii.player.ui.pages.SearchResultSong
import com.rosenii.player.ui.pages.SearchSourceItem
import com.rosenii.player.ui.pages.SharedMusicSearchResults
import kotlinx.coroutines.launch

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
    val scope = rememberCoroutineScope()
    val failed = stringResource(Res.string.remote_play_failed)
    // Lyrics of a site song come from the music sources (as Android's "get cover & lyrics automatically").
    val lyricPlugins = if (state.misc.autoFetchSongMeta) plugins.take(LYRIC_MAX_SOURCES) else emptyList()
    fun report(message: String? = null) {
        state.toast = IosToast(message?.takeIf { it.isNotBlank() } ?: failed)
    }
    // As on Android, one result is one song: the first playable episode.
    fun siteTrack(video: CmsVideo): PlayerItem? {
        val url = video.sources.firstNotNullOfOrNull { line ->
            line.episodes.firstOrNull { (_, url) -> SubscriptionContent.remote(url) }?.second
        } ?: return null
        return remoteIosTrack(url, video.title, false, siteArtist(video)).copy(
            artworkUrl = coverAddress(video.poster),
            pluginLyric = if (lyricPlugins.isEmpty()) {
                null
            } else {
                // The matcher wants a singer; the listed artist line is often only a remark.
                { findSiteLyric(state, lyricPlugins, video.title, video.actor.ifBlank { null }) }
            },
        )
    }
    // A plugin song; its stream address is asked for when it is played.
    fun audioTrack(payload: IosAudioPayload): PlayerItem {
        val entry = payload.song.entry
        return remoteIosTrack(entry.uri, entry.title, false, entry.artist).copy(
            album = entry.album,
            durationMs = entry.durationMs,
            artworkUrl = coverAddress(entry.artwork),
            pluginLyric = { state.network.musicClient.lyric(payload.source, payload.song) },
            resolve = { state.network.musicClient.resolve(payload.source, payload.song) },
        )
    }
    // Resolves the tapped one first, so a failure leaves the queue as it was.
    suspend fun resolved(track: PlayerItem): PlayerItem? = try {
        val address = track.resolve?.invoke()
        if (address == null) track else track.copy(url = address, resolve = null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        report(e.message)
        null
    }
    // The other loaded results: the ones after the tapped one first, then those before it.
    fun others(song: SearchResultSong, siblings: List<SearchResultSong>): List<SearchResultSong> {
        val at = siblings.indexOfFirst { it.entry.uri == song.entry.uri }.coerceAtLeast(0)
        return siblings.drop(at + 1) + siblings.take(at)
    }
    val data = remember(sites, plugins, scope, failed, lyricPlugins.size) {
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
                                        artist = siteArtist(video),
                                        album = null,
                                        durationMs = 0L,
                                        dateAddedMs = 0L,
                                        sizeBytes = 0L,
                                        mimeType = null,
                                        folderPath = source.name,
                                        folderName = source.name,
                                        isVideo = false,
                                    ),
                                    coverUrl = coverAddress(video.poster),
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
                                SearchResultSong(song.entry, coverAddress(song.entry.artwork), IosAudioPayload(loaded, song))
                            }
                            SearchPageResult.Done(
                                songs,
                                if (result.end || songs.isEmpty()) MoreResults.End else MoreResults.Idle,
                            )
                        }.getOrElse { if (it is CancellationException) throw it; SearchPageResult.Failed(it.message.orEmpty()) }
                    }
            }

            override fun playSite(song: SearchResultSong, siblings: List<SearchResultSong>) {
                state.searchPlayJob?.cancel()
                val track = (song.payload as? CmsVideo)?.let(::siteTrack) ?: return report()
                state.playSearchResult(track, others(song, siblings).mapNotNull { (it.payload as? CmsVideo)?.let(::siteTrack) })
                onOpenPlayer()
            }

            override fun playAudio(song: SearchResultSong, siblings: List<SearchResultSong>) {
                val payload = song.payload as? IosAudioPayload ?: return
                val followers = others(song, siblings).mapNotNull { (it.payload as? IosAudioPayload)?.let(::audioTrack) }
                state.searchPlayJob?.cancel()
                state.searchPlayJob = scope.launch {
                    val track = resolved(audioTrack(payload)) ?: return@launch
                    state.playSearchResult(track, followers)
                    onOpenPlayer()
                }
            }

            override fun playNextSite(song: SearchResultSong) {
                val track = (song.payload as? CmsVideo)?.let(::siteTrack) ?: return report()
                state.playback.playNext(listOf(track))
            }

            override fun playNextAudio(song: SearchResultSong) {
                val payload = song.payload as? IosAudioPayload ?: return
                scope.launch { resolved(audioTrack(payload))?.let { state.playback.playNext(listOf(it)) } }
            }

            @Composable
            override fun Artwork(source: SearchSourceItem, song: SearchResultSong, modifier: Modifier, cornerRadius: Dp, iconSize: Dp) {
                IosCoverImage(state, song.coverUrl, modifier, cornerRadius, iconSize)
            }
        }
    }
    SharedMusicSearchResults(
        query = query,
        state = listState,
        layout = layout,
        library = library,
        hasMediaPermission = true,
        data = data,
        onPlayLocal = onPlayLocal,
    )
}

private fun siteArtist(video: CmsVideo): String? = video.remarks.ifBlank { video.genre }.ifBlank { null }

private const val LYRIC_MAX_SOURCES = 6
private const val LYRIC_MAX_CANDIDATES = 6
private const val LYRIC_SEARCH_TIMEOUT_MS = 20_000L
private const val LYRIC_STEP_TIMEOUT_MS = 25_000L
private const val LYRIC_MIN_SCORE = 0.7

/** The lyrics of the best matching song of the music sources; null when none matches. */
private suspend fun findSiteLyric(
    state: IosAppState,
    plugins: List<Pair<Subscription, MusicPlugin>>,
    title: String,
    artist: String?,
): String? {
    suspend fun <T> attempt(timeoutMs: Long, block: suspend () -> T): T? = try {
        withTimeoutOrNull(timeoutMs) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
    val client = state.network.musicClient
    val guesses = SongNameMatch.parse(title, artist)
    for (query in SongNameMatch.queries(guesses)) {
        val candidates = coroutineScope {
            plugins.map { (subscription, plugin) ->
                async {
                    attempt(LYRIC_SEARCH_TIMEOUT_MS) {
                        val source = client.load(subscription, plugin)
                        client.search(source, query, 1).songs.map { song ->
                            val score = SongNameMatch.score(guesses, song.entry.title, song.entry.artist, song.entry.durationMs, 0L)
                            Triple(score, source, song)
                        }
                    }.orEmpty()
                }
            }.awaitAll().flatten().filter { it.first >= LYRIC_MIN_SCORE }.sortedByDescending { it.first }
        }
        for ((_, source, song) in candidates.take(LYRIC_MAX_CANDIDATES)) {
            val text = attempt(LYRIC_STEP_TIMEOUT_MS) { client.lyric(source, song) }
            if (text != null && text.trim().length >= 10) return text
        }
        if (candidates.isNotEmpty()) break
    }
    return null
}

private fun coverAddress(raw: String?): String? = raw?.trim()
    ?.let { if (it.startsWith("//")) "https:$it" else it }
    ?.takeIf { SubscriptionContent.remote(it) }

/** A cover from a plain address, sharing the in-memory cache of the other cards. */
@Composable
private fun IosCoverImage(state: IosAppState, url: String?, modifier: Modifier, cornerRadius: Dp, iconSize: Dp) {
    var image by remember(url) { mutableStateOf(url?.let { ArtworkMemoryCache.get(it) }) }
    LaunchedEffect(url) {
        if (url == null || image != null) return@LaunchedEffect
        val loaded = runCatching {
            state.network.fetchData(url)?.let { decodeCardArtwork(it.toByteArray()) }
        }.getOrElse { if (it is CancellationException) throw it; null } ?: return@LaunchedEffect
        ArtworkMemoryCache.put(url, loaded)
        image = loaded
    }
    val bitmap = image
    if (bitmap == null) {
        MediaArtwork(uri = null, isVideo = false, modifier = modifier, cornerRadius = cornerRadius, iconSize = iconSize)
    } else {
        Image(bitmap, null, modifier.clip(RoundedCornerShape(cornerRadius)), contentScale = ContentScale.Crop)
    }
}
