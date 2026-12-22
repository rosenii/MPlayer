package com.rosenii.player.ui.pages

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.MoreResults
import com.rosenii.player.ui.MusicNetworkSearch
import com.rosenii.player.ui.NetworkSong
import com.rosenii.player.ui.audioArtwork
import com.rosenii.player.ui.networkArtwork
import com.rosenii.player.ui.siteSongs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    LocalSearchResults(query, state, layout, library, hasMediaPermission, bottomPadding, onPlay)
}

/** The Android side of the shared music search: the bound sites and the music sources of the 音源订阅. */
private class AndroidMusicSearchData(
    private val network: MusicNetworkSearch,
    private val sites: List<VodSiteEntry>?,
    private val audio: List<AudioSource>?,
) : MusicSearchData {
    override val siteSources = sites?.map { SearchSourceItem(it.bindKey, it.name) }
    override val audioSources = audio?.map { SearchSourceItem(it.key, it.name) }

    override suspend fun searchSite(source: SearchSourceItem, query: String, page: Int): SearchPageResult {
        val site = sites?.firstOrNull { it.bindKey == source.key } ?: return SearchPageResult.Failed()
        val songs = siteSongs(network, site, query, page)
        return SearchPageResult.Done(
            songs.map { SearchResultSong(it.entry, it.coverUrl, it) },
            if (songs.isEmpty()) MoreResults.End else MoreResults.Idle,
        )
    }

    override suspend fun searchAudio(source: SearchSourceItem, query: String, page: Int): SearchPageResult {
        val picked = audio?.firstOrNull { it.key == source.key } ?: return SearchPageResult.Failed()
        val result = MusicPluginEngine.search(picked, query, page)
        return SearchPageResult.Done(
            result.songs.map { SearchResultSong(it.entry, it.coverUrl, it) },
            if (result.isEnd) MoreResults.End else MoreResults.Idle,
        )
    }

    override fun playSite(song: SearchResultSong, siblings: List<SearchResultSong>) {
        val picked = song.payload as? NetworkSong ?: return
        network.play(picked, siblings.mapNotNull { it.payload as? NetworkSong })
    }

    override fun playAudio(song: SearchResultSong, siblings: List<SearchResultSong>) {
        val picked = song.payload as? AudioSong ?: return
        network.playAudio(picked, siblings.mapNotNull { it.payload as? AudioSong })
    }

    override fun playNextSite(song: SearchResultSong) {
        (song.payload as? NetworkSong)?.let(network.playNext)
    }

    override fun playNextAudio(song: SearchResultSong) {
        (song.payload as? AudioSong)?.let(network.playNextAudio)
    }

    @Composable
    override fun Artwork(source: SearchSourceItem, song: SearchResultSong, modifier: Modifier, cornerRadius: Dp, iconSize: Dp) {
        when (val payload = song.payload) {
            is NetworkSong -> networkArtwork(payload, network.providerFor(payload.site))(modifier, cornerRadius, iconSize)
            is AudioSong -> audioArtwork(payload)(modifier, cornerRadius, iconSize)
        }
    }
}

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
    // Looked up again whenever the search opens or the binding changes; null until known.
    val boundKeys = network.boundKeys
    val sites by produceState<List<VodSiteEntry>?>(null, network, boundKeys) {
        value = if (boundKeys.isEmpty()) emptyList() else network.resolveSites()
    }
    val audio by produceState<List<AudioSource>?>(null, network) {
        value = withContext(Dispatchers.IO) { AudioSources.list(SubscriptionStore(context).load()) }
    }
    val data = remember(network, sites, audio) { AndroidMusicSearchData(network, sites, audio) }
    SharedMusicSearchResults(
        query = query,
        state = state,
        layout = layout,
        library = library,
        hasMediaPermission = hasMediaPermission,
        data = data,
        bottomPadding = bottomPadding,
        onPlayLocal = onPlay,
    )
}
