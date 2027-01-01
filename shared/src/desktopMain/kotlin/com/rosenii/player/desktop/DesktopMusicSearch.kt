package com.rosenii.player.desktop

import com.rosenii.player.player.PlayStatus
import com.rosenii.player.DesktopStore
import com.rosenii.player.ui.pages.siteFavorite
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.audioSiteKeyOf
import com.rosenii.player.network.bindKey
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.remote_play_failed
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.NetworkSong
import com.rosenii.player.ui.audioArtwork
import com.rosenii.player.ui.networkArtwork
import com.rosenii.player.ui.pages.MusicSearchHits
import com.rosenii.player.ui.pages.PlatformMusicSearchData
import com.rosenii.player.ui.pages.SearchResultSong
import com.rosenii.player.ui.pages.SearchSourceItem
import com.rosenii.player.ui.pages.SharedMusicSearchResults
import com.rosenii.player.ui.siteSongs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

internal const val KEY_SEARCH_QUEUE = "search_queue_mode"
private const val SEARCH_QUEUE_LOADED = 1
private const val SEARCH_QUEUE_NEW_LIST = 2

internal fun searchQueueMode(): Int = DesktopStore.getInt(KEY_SEARCH_QUEUE, 0).coerceIn(0, 2)

/** Starting a searched song outlives the search page; the next pick replaces one still being resolved. */
internal class DesktopSearchPlayback(
    val scope: CoroutineScope,
    val player: PlayerController,
) {
    var job: Job? = null
}

/**
 * The Windows side of the music page's search: the bound sites and the music sources. Both are empty while M Pro is
 * locked, which leaves the search local.
 */
@Composable
internal fun DesktopMusicSearchResults(
    query: String,
    listState: LazyListState,
    layout: FileLayout,
    library: MediaLibrary,
    hasMediaPermission: Boolean,
    unlocked: Boolean,
    boundKeys: Set<String>,
    subscriptions: List<Subscription>,
    playback: DesktopSearchPlayback,
    play: (List<PlayerItem>, Int) -> Unit,
    onMessage: (String) -> Unit,
    onPlayLocal: (MediaEntry) -> Unit,
    bottomPadding: Dp = 24.dp,
) {
    val latestSubscriptions by rememberUpdatedState(subscriptions)
    val latestPlay by rememberUpdatedState(play)
    val latestMessage by rememberUpdatedState(onMessage)
    val sites by produceState<List<VodSiteEntry>?>(null, subscriptions, boundKeys, unlocked) {
        value = if (!unlocked) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) { VodAggregate.sites(subscriptions).filter { it.bindKey in boundKeys && siteFavorite(it).key !in HiddenSites.keys } }
        }
    }
    val sources by produceState<List<AudioSource>?>(null, subscriptions, unlocked) {
        value = if (!unlocked) emptyList() else withContext(Dispatchers.Default) { AudioSources.list(subscriptions) }
    }
    val data = remember(sites, sources, playback) {
        DesktopMusicSearchData(
            sites, sources, playback,
            subscriptions = { latestSubscriptions },
            play = { tracks, start -> latestPlay(tracks, start) },
            onMessage = { latestMessage(it) },
        )
    }
    SharedMusicSearchResults(
        query = query,
        state = listState,
        layout = layout,
        library = library,
        hasMediaPermission = hasMediaPermission,
        data = data,
        bottomPadding = bottomPadding,
        onPlayLocal = onPlayLocal,
    )
}

private class DesktopMusicSearchData(
    sites: List<VodSiteEntry>?,
    sources: List<AudioSource>?,
    private val playback: DesktopSearchPlayback,
    private val subscriptions: () -> List<Subscription>,
    private val play: (List<PlayerItem>, Int) -> Unit,
    private val onMessage: (String) -> Unit,
) : PlatformMusicSearchData<VodSiteEntry, AudioSource, NetworkSong, AudioSong>(
    sites = sites,
    sources = sources,
    siteItem = { SearchSourceItem(it.bindKey, it.name) },
    sourceItem = { SearchSourceItem(it.key, it.name) },
) {
    private val providers = HashMap<String, EmbyBackend>()

    private fun providerFor(site: VodSiteEntry): EmbyBackend = providers.getOrPut(site.bindKey) {
        VodProvider(DesktopSourcePlatform, site.site, site.spider, VodLabels("", "", "", ""))
    }

    override suspend fun searchSitePage(site: VodSiteEntry, query: String, page: Int): MusicSearchHits {
        val songs = siteSongs(providerFor(site), site, query, page)
        return MusicSearchHits(songs.map { SearchResultSong(it.entry, it.coverUrl, it) }, hasMore = true)
    }

    override suspend fun searchSourcePage(source: AudioSource, query: String, page: Int): MusicSearchHits {
        val result = MusicCatalog.search(source, query, page)
        return MusicSearchHits(result.songs.map { SearchResultSong(it.entry, it.coverUrl, it) }, hasMore = !result.isEnd)
    }

    override fun siteSong(payload: Any?) = payload as? NetworkSong
    override fun audioSong(payload: Any?) = payload as? AudioSong

    private fun audioTrack(song: AudioSong): PlayerItem = onlineTrack(
        FavoriteItem(
            kind = FavoriteKind.NetworkSong,
            name = song.title,
            target = song.id,
            thumbnailUri = song.coverUrl,
            siteKey = audioSiteKeyOf(song.source),
            artist = song.artist,
            extra = song.raw,
        ),
        subscriptions,
    )

    /** The stream of a site's result and the provider that gave it; null when the result has nothing to play. */
    private suspend fun siteStream(song: NetworkSong): Pair<EmbyBackend, String>? {
        val provider = providerFor(song.site)
        val playable = provider.firstPlayable(song.item) ?: return null
        return provider to provider.playbackUrl(playable)
    }

    private fun siteTrack(song: NetworkSong, url: String, isVideo: Boolean = false) = PlayerItem(
        id = song.entry.uri,
        url = url,
        title = song.entry.title,
        artist = song.entry.artist,
        isVideo = isVideo,
        remote = true,
        artworkUrl = song.coverUrl?.let { if (it.startsWith("//")) "https:$it" else it },
    )

    private fun lazySiteTrack(song: NetworkSong) = siteTrack(song, "lazy:${song.entry.uri}").copy(
        resolve = { siteStream(song)?.second ?: throw RemoteException(RemoteException.Reason.NotFound) },
    )

    /** Runs [block], telling the person when the source fails instead of letting it take the app down. */
    private fun launchReporting(block: suspend () -> Unit): Job = playback.scope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onMessage(getString(Res.string.remote_play_failed))
        }
    }

    /**
     * Starts a tapped song as 设置 → 点击搜索结果时的播放队列 says: it joins the current queue (0), brings the other
     * loaded results along (1), or they become a new list (2).
     */
    private fun start(list: List<PlayerItem>, at: Int) {
        val player = playback.player
        val track = list[at]
        val followers = list.drop(at + 1) + list.take(at)
        val mode = searchQueueMode()
        if (mode == SEARCH_QUEUE_NEW_LIST) {
            if (!player.continueIfLoaded(track)) play(list, at)
            return
        }
        val rest = if (mode == SEARCH_QUEUE_LOADED) followers else emptyList()
        val current = player.currentTrack
        val joinable = current != null && !current.isVideo && current.live == null &&
            player.status != PlayStatus.Idle && player.status != PlayStatus.Ended && player.status != PlayStatus.Failed
        if (!joinable) {
            play(listOf(track) + rest, 0)
            return
        }
        player.playJoined(track)
        val known = player.queue.mapTo(HashSet()) { it.id }
        player.append(rest.filter { known.add(it.id) })
    }

    override fun startSite(song: NetworkSong, siblings: List<NetworkSong>) {
        val at = siblings.indexOfFirst { it === song }.coerceAtLeast(0)
        val followers = siblings.drop(at + 1) + siblings.take(at)
        playback.job?.cancel()
        playback.job = launchReporting {
            val (provider, url) = siteStream(song) ?: return@launchReporting onMessage(getString(Res.string.remote_play_failed))
            if (provider.isAudioUrl(url)) {
                start(listOf(siteTrack(song, url)) + followers.map(::lazySiteTrack), 0)
            } else {
                // Not a music site after all: what it hands out plays like any other video.
                play(listOf(siteTrack(song, url, isVideo = true)), 0)
            }
        }
    }

    override fun startAudio(song: AudioSong, siblings: List<AudioSong>) {
        playback.job?.cancel()
        val list = siblings.ifEmpty { listOf(song) }
        start(list.map(::audioTrack), list.indexOfFirst { it === song }.coerceAtLeast(0))
    }

    override fun queueSite(song: NetworkSong) {
        launchReporting {
            val stream = siteStream(song)
            if (stream != null && stream.first.isAudioUrl(stream.second)) {
                playback.player.playNext(listOf(siteTrack(song, stream.second)))
            } else {
                onMessage(getString(Res.string.remote_play_failed))
            }
        }
    }

    override fun queueAudio(song: AudioSong) {
        playback.player.playNext(listOf(audioTrack(song)))
    }

    @Composable
    override fun Artwork(source: SearchSourceItem, song: SearchResultSong, modifier: Modifier, cornerRadius: Dp, iconSize: Dp) {
        when (val payload = song.payload) {
            is NetworkSong -> networkArtwork(payload, providerFor(payload.site))(modifier, cornerRadius, iconSize)
            is AudioSong -> audioArtwork(payload)(modifier, cornerRadius, iconSize)
        }
    }
}
