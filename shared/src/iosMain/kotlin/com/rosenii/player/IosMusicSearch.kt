@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import com.rosenii.player.network.SONG_MATCH_STEP_TIMEOUT_MS
import com.rosenii.player.network.SONG_MATCH_MAX_CANDIDATES
import com.rosenii.player.network.SONG_MATCH_MAX_SOURCES
import com.rosenii.player.network.attemptWithin
import com.rosenii.player.network.searchMatchingSongs
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.resources.Res
import org.jetbrains.compose.resources.stringResource
import com.rosenii.player.resources.remote_play_failed
import com.rosenii.player.network.SongNameMatch
import com.rosenii.player.ui.pages.MusicSearchHits
import com.rosenii.player.ui.pages.PlatformMusicSearchData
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
import com.rosenii.player.network.pluginKey
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.pages.BindSiteGroup
import com.rosenii.player.ui.pages.toBindGroups
import com.rosenii.player.ui.pages.toBindRow
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import com.rosenii.player.ui.pages.SearchResultSong
import com.rosenii.player.ui.pages.SearchSourceItem
import com.rosenii.player.ui.pages.SharedMusicSearchResults
import kotlinx.coroutines.launch

/** Spider (`csp_`) sites run only on Android, so they can be neither bound nor searched here. */
private val VodSiteEntry.searchableOnIos: Boolean
    get() = site.api.isNotBlank() && !site.api.startsWith("csp_", true)

/** All usable VOD sites for the bind sheet, grouped by subscription. */
fun IosAppState.musicBindGroups(): List<BindSiteGroup> =
    VodAggregate.sites(network.subscriptions.entries).filter { it.searchableOnIos }.map { it.toBindRow() }.toBindGroups()

/** The bound sites that still exist and are switched on. */
fun IosAppState.boundSites(): List<VodSiteEntry> =
    VodAggregate.bound(network.subscriptions.entries, boundSiteKeys).filter { it.searchableOnIos }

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
    val scope = rememberCoroutineScope()
    val failed = stringResource(Res.string.remote_play_failed)
    // Lyrics of a site song come from the music sources (as Android's "get cover & lyrics automatically").
    val lyricPlugins = if (state.misc.autoFetchSongMeta) plugins.take(SONG_MATCH_MAX_SOURCES) else emptyList()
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
            metaKey = "net:site:${video.id}:${video.title}",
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
            metaKey = "net:${entry.uri}",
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
    fun <T : Any> others(song: T, siblings: List<T>): List<T> {
        val at = siblings.indexOfFirst { it === song }.coerceAtLeast(0)
        return siblings.drop(at + 1) + siblings.take(at)
    }
    val data = remember(sites, plugins, scope, failed, lyricPlugins.size) {
        object : PlatformMusicSearchData<VodSiteEntry, Pair<Subscription, MusicPlugin>, CmsVideo, IosAudioPayload>(
            sites = sites,
            sources = plugins,
            siteItem = { SearchSourceItem(it.bindKey, it.name) },
            sourceItem = { (subscription, plugin) ->
                SearchSourceItem("${subscription.id}:${plugin.pluginKey}", plugin.name)
            },
        ) {
            override suspend fun searchSitePage(site: VodSiteEntry, query: String, page: Int): MusicSearchHits {
                val url = CmsCatalog.url(site.site.api, page, query = query)
                val parsed = CmsCatalog.parse(state.network.fetchText(url), page)
                val songs = parsed.videos.map { video ->
                    SearchResultSong(
                        entry = MediaEntry(
                            id = video.id.hashCode().toLong(),
                            uri = "netsearch:${site.bindKey}:${video.id}",
                            fileName = video.title,
                            title = video.title,
                            artist = siteArtist(video),
                            album = null,
                            durationMs = 0L,
                            dateAddedMs = 0L,
                            sizeBytes = 0L,
                            mimeType = null,
                            folderPath = site.name,
                            folderName = site.name,
                            isVideo = false,
                        ),
                        coverUrl = coverAddress(video.poster),
                        payload = video,
                    )
                }
                return MusicSearchHits(songs, hasMore = parsed.more)
            }

            override suspend fun searchSourcePage(
                source: Pair<Subscription, MusicPlugin>,
                query: String,
                page: Int,
            ): MusicSearchHits {
                val loaded = state.network.musicClient.load(source.first, source.second)
                val result = state.network.musicClient.search(loaded, query, page)
                val songs = result.songs.map { song ->
                    SearchResultSong(song.entry, coverAddress(song.entry.artwork), IosAudioPayload(loaded, song))
                }
                return MusicSearchHits(songs, hasMore = !result.end)
            }

            override fun siteSong(payload: Any?) = payload as? CmsVideo
            override fun audioSong(payload: Any?) = payload as? IosAudioPayload

            override fun startSite(song: CmsVideo, siblings: List<CmsVideo>) {
                state.searchPlayJob?.cancel()
                val track = siteTrack(song) ?: return report()
                state.playSearchResult(track, others(song, siblings).mapNotNull(::siteTrack))
                onOpenPlayer()
            }

            override fun startAudio(song: IosAudioPayload, siblings: List<IosAudioPayload>) {
                val followers = others(song, siblings).map(::audioTrack)
                state.searchPlayJob?.cancel()
                state.searchPlayJob = scope.launch {
                    val track = resolved(audioTrack(song)) ?: return@launch
                    state.playSearchResult(track, followers)
                    onOpenPlayer()
                }
            }

            override fun queueSite(song: CmsVideo) {
                val track = siteTrack(song) ?: return report()
                state.playback.playNext(listOf(track))
            }

            override fun queueAudio(song: IosAudioPayload) {
                scope.launch { resolved(audioTrack(song))?.let { state.playback.playNext(listOf(it)) } }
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

/** The lyrics of the best matching song of the music sources; null when none matches. */
private suspend fun findSiteLyric(
    state: IosAppState,
    plugins: List<Pair<Subscription, MusicPlugin>>,
    title: String,
    artist: String?,
): String? {
    val client = state.network.musicClient
    val candidates = searchMatchingSongs(
        plugins,
        title,
        artist,
        search = { (subscription, plugin), query ->
            val source = client.load(subscription, plugin)
            client.search(source, query, 1).songs.map { source to it }
        },
        score = { guesses, (_, song) ->
            SongNameMatch.score(guesses, song.entry.title, song.entry.artist, song.entry.durationMs, 0L)
        },
    )
    for ((source, song) in candidates.take(SONG_MATCH_MAX_CANDIDATES)) {
        val text = attemptWithin(SONG_MATCH_STEP_TIMEOUT_MS) { client.lyric(source, song) }
        if (text != null && text.trim().length >= 10) return text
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
