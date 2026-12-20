package com.rosenii.player.spike

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

enum class PlayStatus { Idle, Loading, Playing, Paused, Ended, Failed }

data class PlayerUiState(
    val status: PlayStatus = PlayStatus.Idle,
    val positionSec: Double = 0.0,
    /** 0 while unknown (live streams, or before the item is ready). */
    val durationSec: Double = 0.0,
    val error: String? = null,
)

/**
 * The player as the shared UI sees it. The iOS implementation is a thin wrapper over the system AVPlayer, no other
 * playback engine. [state] is Compose state: reading it in a composable subscribes to changes.
 */
interface MediaPlayerController {
    val state: PlayerUiState

    fun load(url: String, autoplay: Boolean = true)
    fun play()
    fun pause()
    fun seekTo(seconds: Double)

    /** Re-reads the position / status from the engine; [rememberPlayerController] calls it a few times a second. */
    fun refresh()
    fun release()
}

@Composable
expect fun rememberPlayerController(): MediaPlayerController

/** The picture of [controller]. Audio-only items just show black. */
@Composable
expect fun VideoSurface(controller: MediaPlayerController, modifier: Modifier = Modifier)
