@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player.spike

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.interop.UIKitView
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectMake
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.*
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIView

/** [MediaPlayerController] over the system AVPlayer: HTTP(S) progressive files and HLS, nothing else. */
class AvPlayerController : MediaPlayerController {
    internal val player = AVPlayer()

    override var state by mutableStateOf(PlayerUiState())
        private set

    private var audioSessionReady = false

    override fun load(url: String, autoplay: Boolean) {
        val nsUrl = NSURL.URLWithString(url)
        if (nsUrl == null) {
            state = PlayerUiState(status = PlayStatus.Failed, error = "Invalid URL")
            return
        }
        prepareAudioSession()
        player.replaceCurrentItemWithPlayerItem(AVPlayerItem.playerItemWithURL(nsUrl))
        state = PlayerUiState(status = PlayStatus.Loading)
        if (autoplay) player.play()
    }

    /** Playback category: sound keeps playing with the silent switch on and, with the audio background mode, when the app is left. */
    private fun prepareAudioSession() {
        if (audioSessionReady) return
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayback, error = null)
        // No setActive(): AVPlayer activates the session itself when playback starts.
        audioSessionReady = true
    }

    override fun play() {
        val s = state
        if (s.status == PlayStatus.Ended) player.seekToTime(CMTimeMakeWithSeconds(0.0, 600))
        player.play()
    }

    override fun pause() = player.pause()

    override fun seekTo(seconds: Double) {
        player.seekToTime(CMTimeMakeWithSeconds(seconds.coerceAtLeast(0.0), 600))
        state = state.copy(positionSec = seconds)
    }

    override fun refresh() {
        val item = player.currentItem
        if (item == null) {
            if (state.status != PlayStatus.Failed) state = PlayerUiState()
            return
        }
        val position = CMTimeGetSeconds(player.currentTime()).takeIf { it.isFinite() } ?: 0.0
        val duration = CMTimeGetSeconds(item.duration).takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val control = player.timeControlStatus
        val status = when {
            item.status == AVPlayerItemStatusFailed -> PlayStatus.Failed
            control == AVPlayerTimeControlStatusPlaying -> PlayStatus.Playing
            control == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate -> PlayStatus.Loading
            duration > 0.0 && position >= duration - 0.3 -> PlayStatus.Ended
            else -> PlayStatus.Paused
        }
        val error = if (status == PlayStatus.Failed) item.error?.localizedDescription ?: "Playback failed" else null
        val next = PlayerUiState(status, position, duration, error)
        if (next != state) state = next
    }

    override fun release() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
    }
}

@Composable
actual fun rememberPlayerController(): MediaPlayerController {
    val controller = remember { AvPlayerController() }
    LaunchedEffect(controller) {
        while (true) {
            controller.refresh()
            delay(250)
        }
    }
    DisposableEffect(controller) { onDispose { controller.release() } }
    return controller
}

/** A UIView whose only content is an AVPlayerLayer kept the size of the view. */
private class PlayerContainerView(player: AVPlayer) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val playerLayer = AVPlayerLayer.playerLayerWithPlayer(player)

    init {
        backgroundColor = UIColor.blackColor
        playerLayer.videoGravity = AVLayerVideoGravityResizeAspect
        layer.addSublayer(playerLayer)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        // No implicit animation when the size changes (rotation, layout).
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        playerLayer.setFrame(bounds)
        CATransaction.commit()
    }
}

@Composable
actual fun VideoSurface(controller: MediaPlayerController, modifier: Modifier) {
    val avPlayer = (controller as AvPlayerController).player
    UIKitView(factory = { PlayerContainerView(avPlayer) }, modifier = modifier)
}
