package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.CatalogPage
import com.rosenii.player.network.VodSiteEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator

/** The state of the picked music source (MusicFree plugin) while the music page is searched. */
sealed interface AudioSearch {
    data object Loading : AudioSearch
    data class Done(val songs: List<AudioSong>, val more: MoreResults, val page: Int = 1) : AudioSearch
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
    /** A playlist's "Play" / shuffle buttons: replaces the queue with [songs], whatever the search queue setting is. */
    val playAllAudio: (songs: List<AudioSong>, shuffle: Boolean) -> Unit = { _, _ -> },
    /**
     * A playlist's "+" button: replaces the queue with a new one made of [songs] and starts it, staying on the
     * current page (the player does not open), with a toast saying how many songs the new list holds.
     */
    val queueAllAudio: (songs: List<AudioSong>) -> Unit = { _ -> },
    /**
     * The pages of [sheet] after [loadedPage] (the playlist page only loads a page at a time): fetched in the background
     * and queued behind [played], the songs that were just handed to [playAllAudio] / [queueAllAudio], so that Play and
     * "+" take the whole playlist. Queued unresolved, like every queued song; stops when another queue starts.
     */
    val queueRemainingPages: (sheet: PluginSheet, loadedPage: Int, played: List<AudioSong>) -> Unit = { _, _, _ -> },
)

val LocalMusicNetworkSearch = compositionLocalOf<MusicNetworkSearch?> { null }

/** The cover of a network song, drawn like a local one (same placeholder) but loaded through its site. */
fun networkArtwork(song: NetworkSong, provider: EmbyBackend): @Composable (Modifier, Dp, Dp) -> Unit =
    { modifier, cornerRadius, iconSize ->
        val cover = song.coverUrl
        if (cover == null) {
            MediaArtwork(uri = null, isVideo = false, modifier = modifier, cornerRadius = cornerRadius, iconSize = iconSize)
        } else {
            EmbyImage(provider = provider, url = cover, modifier = modifier, cornerRadius = cornerRadius, iconSize = iconSize)
        }
    }

private const val AUDIO_TIMEOUT_MS = 40_000L

/** Searches one music source (plugin); never throws (except cancellation): a failing plugin is [AudioSearch.Failed] with its reason. */
suspend fun searchAudio(source: AudioSource, query: String): AudioSearch =
    try {
        val result = withTimeoutOrNull(AUDIO_TIMEOUT_MS) { MusicCatalog.search(source, query, 1) }
        if (result == null) {
            AudioSearch.Failed("")
        } else {
            val more = if (result.isEnd || result.songs.isEmpty()) MoreResults.End else MoreResults.Idle
            AudioSearch.Done(result.songs, more)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AudioSearch.Failed(e.message.orEmpty())
    }

/** The results with the plugin's next page appended; ends on `isEnd` or a page with nothing new. */
suspend fun searchAudioMore(source: AudioSource, query: String, shown: AudioSearch.Done): AudioSearch.Done =
    try {
        val result = withTimeoutOrNull(AUDIO_TIMEOUT_MS) { MusicCatalog.search(source, query, shown.page + 1) }
        if (result == null) {
            shown.copy(more = MoreResults.Failed)
        } else {
            val known = shown.songs.mapTo(HashSet()) { it.entry.uri }
            val fresh = result.songs.filter { it.entry.uri !in known }
            if (fresh.isEmpty()) {
                shown.copy(more = MoreResults.End)
            } else {
                val more = if (result.isEnd) MoreResults.End else MoreResults.Idle
                shown.copy(songs = shown.songs + fresh, page = shown.page + 1, more = more)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        shown.copy(more = MoreResults.Failed)
    }

/** Below the results: a spinner while the next page is wanted, or a tap-to-retry note when it failed. */
private fun LazyListScope.moreResultsFooter(key: String, more: MoreResults, onRetry: () -> Unit) {
    if (more == MoreResults.End) return
    item(key = "more-$key") {
        if (more == MoreResults.Failed) {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                BasicComponent(title = stringResource(Res.string.music_search_more_failed), onClick = onRetry)
            }
        } else {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                InfiniteProgressIndicator()
            }
        }
    }
}

/** The cover its plugin gave a music-source song; the placeholder of a local song without artwork when it gave none. */
fun audioArtwork(song: AudioSong): @Composable (Modifier, Dp, Dp) -> Unit {
    val url = song.coverUrl?.trim()?.let { if (it.startsWith("//")) "https:$it" else it }
        ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    return { modifier, cornerRadius, iconSize ->
        if (url == null) {
            MediaArtwork(uri = null, isVideo = false, modifier = modifier, cornerRadius = cornerRadius, iconSize = iconSize)
        } else {
            RemoteImage(url = url, modifier = modifier, cornerRadius = cornerRadius)
        }
    }
}

/** The result rows of one music source, without a title: its songs, or a note while it is searching / found nothing / failed. */
fun LazyListScope.audioSourceResults(
    source: AudioSource,
    state: AudioSearch,
    layout: FileLayout,
    network: MusicNetworkSearch,
    onRetryMore: () -> Unit = {},
    onClick: (song: AudioSong, siblings: List<AudioSong>) -> Unit,
) {
    when (state) {
        AudioSearch.Loading -> item(key = "audio-loading-${source.key}") {
            NetworkInfoCard(stringResource(Res.string.music_search_searching), loading = true)
        }

        is AudioSearch.Failed -> item(key = "audio-failed-${source.key}") {
            val reason = state.message.takeIf { it.isNotBlank() }
            NetworkInfoCard(stringResource(Res.string.music_search_failed) + (if (reason != null) "\n$reason" else ""))
        }

        is AudioSearch.Done -> if (state.songs.isEmpty()) {
            item(key = "audio-empty-${source.key}") { NetworkInfoCard(stringResource(Res.string.search_empty)) }
        } else when (layout) {
            FileLayout.List -> items(state.songs, key = { it.entry.uri }) { song ->
                MediaRowCard(
                    entry = song.entry,
                    onClick = { onClick(song, state.songs) },
                    artwork = audioArtwork(song),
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
                            artwork = audioArtwork(song),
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
    if (state is AudioSearch.Done && state.songs.isNotEmpty()) {
        moreResultsFooter(source.key, state.more, onRetryMore)
    }
}
