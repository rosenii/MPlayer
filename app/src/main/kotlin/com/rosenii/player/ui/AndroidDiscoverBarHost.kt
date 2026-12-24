package com.rosenii.player.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.network.SearchSongs

/** Android [DiscoverBarHost] over the shared [PlayerController], with the page's lyrics as the subtitle. */
@Composable
fun rememberAndroidDiscoverBarHost(
    controller: PlayerController?,
    onHome: () -> Unit,
    onOpenPlayer: () -> Unit,
): DiscoverBarHost {
    return remember(controller, onHome, onOpenPlayer) {
        DiscoverBarHost(
            track = { rememberAndroidDiscoverBarTrack(controller) },
            lyrics = { track -> rememberAndroidDiscoverBarLyrics(track) },
            onHome = onHome,
            onOpenPlayer = onOpenPlayer,
            onPlayPause = {
                controller?.toggle()
            },
        )
    }
}

@Composable
private fun rememberAndroidDiscoverBarTrack(controller: PlayerController?): DiscoverBarTrack? {
    val c = controller ?: return null
    val track = c.currentTrack ?: return null
    val status = c.status
    if (status == PlayStatus.Idle || status == PlayStatus.Ended || status == PlayStatus.Failed) return null
    return DiscoverBarTrack(
        title = track.title,
        artist = track.artist,
        coverUri = track.artworkUrl ?: track.localPath ?: track.url,
        playing = status == PlayStatus.Playing,
        positionMs = c.positionMs,
        mediaUri = track.url,
    )
}

@Composable
private fun rememberAndroidDiscoverBarLyrics(track: DiscoverBarTrack?): LyricsState? {
    val uri = track?.mediaUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
    val remote = uri?.toString()?.takeIf { it.startsWith("http") }?.let(SearchSongs::find)
    val local = uri?.takeIf { remote != null || it.scheme == "content" || it.scheme == "file" }
    return rememberLyrics(local, remote)
}
