package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle

/**
 * One search result of a bound music site, dressed as a local music entry so that it goes through the very same
 * cards ([MediaRowCard] / [MediaGridCard]). [entry] only carries what a card shows; its uri is a unique list key
 * (the real stream is resolved when the song is played), [item] is the site's own result.
 */
@Immutable
data class NetworkSong(
    val site: VodSiteEntry,
    val item: EmbyItem,
    val entry: MediaEntry,
    val coverUrl: String?,
)

/** The state of one bound site while the music page is searched. */
sealed interface SiteSearch {
    data object Loading : SiteSearch
    data class Done(val songs: List<NetworkSong>) : SiteSearch
    data object Failed : SiteSearch
}

/** The state of the picked music source (MusicFree plugin) while the music page is searched. */
sealed interface AudioSearch {
    data object Loading : AudioSearch
    data class Done(val songs: List<AudioSong>) : AudioSearch
    data class Failed(val message: String) : AudioSearch
}

/**
 * Music page ↔ bound music sites. Provided once at the app root ([LocalMusicNetworkSearch]); the bind sheet
 * reads / writes the bound keys, the music search lists the bound sites' results and plays them.
 */
@Stable
class MusicNetworkSearch(
    /** [bindKey]s of the bound sites; empty = nothing bound (or M Pro locked): the search stays local. */
    val boundKeys: Set<String>,
    val setBound: (Set<String>) -> Unit,
    /** The bound sites that still exist and are on (reads storage, suspends off the main thread). */
    val resolveSites: suspend () -> List<VodSiteEntry>,
    val providerFor: (VodSiteEntry) -> EmbyBackend,
    /** Plays [song]; [siblings] are the results shown with it, the ones of its site after it are queued behind. */
    val play: (song: NetworkSong, siblings: List<NetworkSong>) -> Unit,
    /** Queues [song] right after the playing one. */
    val playNext: (NetworkSong) -> Unit,
    /** Resolves the stream of a music source's [AudioSong] through its plugin and plays it. */
    val playAudio: (song: AudioSong, siblings: List<AudioSong>) -> Unit = { _, _ -> },
    /** Queues a music source's [AudioSong] right after the playing one (or starts it when nothing is queued). */
    val playNextAudio: (AudioSong) -> Unit = {},
)

val LocalMusicNetworkSearch = compositionLocalOf<MusicNetworkSearch?> { null }

private const val MAX_RESULTS_PER_SITE = 50
private const val SITE_TIMEOUT_MS = 25_000L

/** Searches one site; never throws (except cancellation): a site that fails or is too slow is [SiteSearch.Failed]. */
internal suspend fun searchSite(network: MusicNetworkSearch, site: VodSiteEntry, query: String): SiteSearch =
    try {
        val provider = network.providerFor(site)
        val items = withTimeoutOrNull(SITE_TIMEOUT_MS) {
            withContext(Dispatchers.IO) { provider.search(query) }
        }
        if (items == null) {
            SiteSearch.Failed
        } else {
            SiteSearch.Done(items.take(MAX_RESULTS_PER_SITE).map { songOf(site, provider, it) })
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        SiteSearch.Failed
    }

private fun songOf(site: VodSiteEntry, provider: EmbyBackend, item: EmbyItem): NetworkSong {
    val artist = item.officialRating?.takeIf { it.isNotBlank() } ?: item.genres.firstOrNull()?.takeIf { it.isNotBlank() }
    return NetworkSong(
        site = site,
        item = item,
        entry = MediaEntry(
            id = item.id.hashCode().toLong(),
            uri = "netsearch:${site.bindKey}:${item.id}",
            fileName = item.name,
            title = item.name,
            artist = artist,
            album = null,
            durationMs = item.runtimeMs,
            dateAddedMs = 0L,
            sizeBytes = 0L,
            mimeType = null,
            folderPath = site.name,
            folderName = site.name,
            isVideo = false,
        ),
        coverUrl = provider.imageUrl(item, EmbyImageType.Primary),
    )
}

/** The cover of a network song, drawn like a local one (same placeholder) but loaded through its site. */
private fun networkArtwork(song: NetworkSong, provider: EmbyBackend): @Composable (Modifier, Dp, Dp) -> Unit =
    { modifier, cornerRadius, iconSize ->
        if (song.coverUrl == null) {
            MediaArtwork(uri = null, isVideo = false, modifier = modifier, cornerRadius = cornerRadius, iconSize = iconSize)
        } else {
            EmbyImage(provider = provider, url = song.coverUrl, modifier = modifier, cornerRadius = cornerRadius, iconSize = iconSize)
        }
    }

/** Network songs in the layout chosen for the page: the same rows / two-column cards as local music. */
private fun LazyListScope.networkSongItems(
    songs: List<NetworkSong>,
    layout: FileLayout,
    network: MusicNetworkSearch,
    onClick: (NetworkSong) -> Unit,
) {
    when (layout) {
        FileLayout.List -> items(songs, key = { it.entry.uri }) { song ->
            MediaRowCard(
                entry = song.entry,
                onClick = { onClick(song) },
                artwork = networkArtwork(song, network.providerFor(song.site)),
                onPlayNext = { network.playNext(song) },
                showQualityBadge = false,
            )
        }

        FileLayout.Grid -> items(
            items = songs.chunked(2),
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
                        onClick = { onClick(song) },
                        artwork = networkArtwork(song, network.providerFor(song.site)),
                        onPlayNext = { network.playNext(song) },
                        showQualityBadge = false,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (chunk.size < 2) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun NetworkInfoCard(text: String, loading: Boolean = false) {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        if (loading) {
            BasicComponent(title = text, endActions = { InfiniteProgressIndicator() })
        } else {
            BasicComponent(title = text)
        }
    }
}

/** The result rows of one site, without a title: its songs, or a note while it is searching / found nothing / failed. */
fun LazyListScope.networkSiteResults(
    site: VodSiteEntry,
    state: SiteSearch,
    layout: FileLayout,
    network: MusicNetworkSearch,
    onClick: (song: NetworkSong, siblings: List<NetworkSong>) -> Unit,
) {
    when (state) {
        SiteSearch.Loading -> item(key = "net-loading-${site.bindKey}") {
            NetworkInfoCard(stringResource(R.string.music_search_searching), loading = true)
        }

        SiteSearch.Failed -> item(key = "net-failed-${site.bindKey}") {
            NetworkInfoCard(stringResource(R.string.music_search_failed))
        }

        is SiteSearch.Done -> if (state.songs.isEmpty()) {
            item(key = "net-empty-${site.bindKey}") { NetworkInfoCard(stringResource(R.string.search_empty)) }
        } else {
            networkSongItems(state.songs, layout, network) { song -> onClick(song, state.songs) }
        }
    }
}

/** One titled section per bound site: its songs, or a note while it is searching / when it found nothing / failed. */
fun LazyListScope.networkSearchSections(
    sites: List<VodSiteEntry>,
    states: Map<String, SiteSearch>,
    layout: FileLayout,
    network: MusicNetworkSearch,
    onClick: (song: NetworkSong, siblings: List<NetworkSong>) -> Unit,
) {
    sites.forEach { site ->
        val state = states[site.bindKey] ?: SiteSearch.Loading
        item(key = "net-title-${site.bindKey}") {
            SmallTitle(text = if (state is SiteSearch.Done) "${site.name} · ${state.songs.size}" else site.name)
        }
        networkSiteResults(site, state, layout, network, onClick)
    }
}

private const val AUDIO_TIMEOUT_MS = 40_000L

/** Searches one music source (plugin); never throws (except cancellation): a failing plugin is [AudioSearch.Failed] with its reason. */
internal suspend fun searchAudio(source: AudioSource, query: String): AudioSearch =
    try {
        val songs = withTimeoutOrNull(AUDIO_TIMEOUT_MS) { MusicPluginEngine.search(source, query) }
        if (songs == null) AudioSearch.Failed("") else AudioSearch.Done(songs)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AudioSearch.Failed(e.message.orEmpty())
    }

/** Covers of music-source songs are not loaded yet: the same placeholder as a local song without artwork. */
private fun audioArtwork(): @Composable (Modifier, Dp, Dp) -> Unit =
    { modifier, cornerRadius, iconSize ->
        MediaArtwork(uri = null, isVideo = false, modifier = modifier, cornerRadius = cornerRadius, iconSize = iconSize)
    }

/** The result rows of one music source, without a title: its songs, or a note while it is searching / found nothing / failed. */
fun LazyListScope.audioSourceResults(
    source: AudioSource,
    state: AudioSearch,
    layout: FileLayout,
    network: MusicNetworkSearch,
    onClick: (song: AudioSong, siblings: List<AudioSong>) -> Unit,
) {
    when (state) {
        AudioSearch.Loading -> item(key = "audio-loading-${source.key}") {
            NetworkInfoCard(stringResource(R.string.music_search_searching), loading = true)
        }

        is AudioSearch.Failed -> item(key = "audio-failed-${source.key}") {
            val reason = state.message.takeIf { it.isNotBlank() }
            NetworkInfoCard(stringResource(R.string.music_search_failed) + (if (reason != null) "\n$reason" else ""))
        }

        is AudioSearch.Done -> if (state.songs.isEmpty()) {
            item(key = "audio-empty-${source.key}") { NetworkInfoCard(stringResource(R.string.search_empty)) }
        } else when (layout) {
            FileLayout.List -> items(state.songs, key = { it.entry.uri }) { song ->
                MediaRowCard(
                    entry = song.entry,
                    onClick = { onClick(song, state.songs) },
                    artwork = audioArtwork(),
                    onPlayNext = { network.playNextAudio(song) },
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
                            onClick = { onClick(song, state.songs) },
                            artwork = audioArtwork(),
                            onPlayNext = { network.playNextAudio(song) },
                            showQualityBadge = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (chunk.size < 2) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
