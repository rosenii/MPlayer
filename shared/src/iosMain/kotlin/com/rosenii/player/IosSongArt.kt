package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.network.SongMetaKeys
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.ui.LyricLine
import com.rosenii.player.ui.LyricsState
import com.rosenii.player.ui.MAX_LYRICS_FILE_BYTES
import com.rosenii.player.ui.TimedText
import com.rosenii.player.ui.TrackInfo
import com.rosenii.player.ui.decodeArtwork
import com.rosenii.player.ui.firstLyrics
import com.rosenii.player.ui.parseLyrics
import com.rosenii.player.ui.rememberSongLyrics
import com.rosenii.player.ui.trackInfoOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData

/** The cover and colours of the current song; [loading] while the cover may still arrive. */
internal class IosTrackArt(val info: TrackInfo, val loading: Boolean)

/** Cover order: the file's own, then what was stored for the song, then its address (which is stored then). */
@Composable
internal fun rememberIosTrackArt(state: IosAppState, track: PlayerItem, metaKey: String?, artwork: NSData?): IosTrackArt {
    val localCover: ImageBitmap? = remember(track.id, artwork) {
        artwork?.let { runCatching { decodeArtwork(it.toByteArray()) }.getOrNull() }
    }
    var remoteCover by remember(track.id) { mutableStateOf<ImageBitmap?>(null) }
    var pickedCover by remember(track.id) { mutableStateOf<ImageBitmap?>(null) }
    var settled by remember(track.id) { mutableStateOf(false) }
    val metaVersion = state.songMetaVersion
    LaunchedEffect(track.id, metaKey, metaVersion) {
        pickedCover = metaKey?.let {
            withContext(Dispatchers.Default) {
                iosSongMeta.readPickedCover(it)?.let { bytes -> runCatching { decodeArtwork(bytes) }.getOrNull() }
            }
        }
        val cached = metaKey?.let {
            withContext(Dispatchers.Default) {
                iosSongMeta.readCover(it)?.let { bytes -> runCatching { decodeArtwork(bytes) }.getOrNull() }
            }
        }
        val url = track.artworkUrl
        if (cached != null) {
            remoteCover = cached
        } else if (url != null) {
            remoteCover = try {
                state.network.fetchData(url)?.toByteArray()?.let { bytes ->
                    decodeArtwork(bytes)?.also {
                        if (metaKey != null) withContext(Dispatchers.Default) { iosSongMeta.writeCover(metaKey, bytes) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        settled = true
    }
    val cover = pickedCover ?: localCover ?: remoteCover
    val info = remember(track.id, cover, track.artist, track.album) {
        val pixels = cover?.let { runCatching { it.toPixelMap() }.getOrNull() }
        trackInfoOf(track.artist, track.album, cover, pixels?.let { map -> { n: Int -> map.grid(n) } })
    }
    return IosTrackArt(info, loading = cover == null && !settled)
}

/** The library entry behind a queued song, when it is a file of this phone. */
@Composable
internal fun rememberIosLocalEntry(state: IosAppState, track: PlayerItem): MediaEntry? =
    remember(track.localFileName, state.library, state.privateMedia) {
        track.localFileName?.let { name -> (state.library + state.privateMedia).firstOrNull { it.fileName == name } }
    }

/** The key fetched lyrics / covers are stored under: a local file's or a VOD site's song, or the plugin's own. */
internal val PlayerItem.songMetaKey: String?
    get() = metaKey ?: localPath?.let { SongMetaKeys.local(url) }

/**
 * The lyrics of [track], for the player and the Discover floating bar. Same order and parser as Android: the .lrc
 * next to the file, the lyrics in its tags, what was stored for the song, then its plugin. .srt / .vtt sidecars
 * are subtitles and stand in when there is nothing else. Nothing is looked for unless [enabled].
 */
@Composable
internal fun rememberIosLyrics(state: IosAppState, track: PlayerItem, enabled: Boolean = true): LyricsState {
    val local = rememberIosLocalEntry(state, track).takeIf { enabled }
    val metaKey = track.songMetaKey.takeIf { enabled }
    val timedLines = remember(local?.lyricsPath, local?.sizeBytes) {
        local?.lyricsPath?.let { path -> MediaStorage.readText(path)?.let { TimedText.parse(it) } } ?: emptyList()
    }
    val plugin = track.pluginLyric.takeIf { enabled }
    val key = if (local == null && metaKey == null && plugin == null) {
        null
    } else {
        listOf(track.id, track.url, metaKey, local?.uri, local?.lyricsPath, local?.sizeBytes, state.songMetaVersion)
            .joinToString("|")
    }
    val loaded = rememberSongLyrics(key) {
        firstLyrics(
            { metaKey?.let { withContext(Dispatchers.Default) { iosSongMeta.readPickedLyrics(it) } } },
            {
                local?.lyricsPath?.takeIf { it.endsWith(".lrc", ignoreCase = true) }?.let {
                    withContext(Dispatchers.Default) { MediaStorage.readText(it, MAX_LYRICS_FILE_BYTES) }
                }
            },
            { local?.let { withContext(Dispatchers.Default) { readIosEmbeddedLyrics(it.uri) } } },
            { metaKey?.let { withContext(Dispatchers.Default) { iosSongMeta.readLyrics(it) } } },
            {
                val text = plugin?.invoke()
                // Only text that can be shown is kept, so a bad answer is asked for again.
                if (text != null && metaKey != null) {
                    withContext(Dispatchers.Default) {
                        if (parseLyrics(text) != null) iosSongMeta.writeLyrics(metaKey, text)
                    }
                }
                text
            },
        )
    }
    val subtitles = remember(timedLines) {
        if (timedLines.isEmpty()) {
            null
        } else {
            LyricsState.Ready(
                lines = timedLines.map { LyricLine(it.startMs, it.text, it.endMs) },
                synced = timedLines.any { it.startMs > 0L },
            )
        }
    }
    return when {
        loaded is LyricsState.Ready -> loaded
        subtitles != null -> subtitles
        loaded is LyricsState.None && state.playback.status == PlayStatus.Loading -> LyricsState.Loading
        else -> loaded
    }
}

/** An n x n grid of samples, standing in for scaling the bitmap down. */
private fun PixelMap.grid(n: Int): IntArray = IntArray(n * n) { i ->
    val x = ((i % n * 2 + 1) * width / (n * 2)).coerceIn(0, width - 1)
    val y = ((i / n * 2 + 1) * height / (n * 2)).coerceIn(0, height - 1)
    this[x, y].toArgb()
}
