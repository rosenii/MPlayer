package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.ui.VideoGestureHost
import com.rosenii.player.ui.VideoGestureState
import com.rosenii.player.ui.VideoSwitchTarget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import platform.UIKit.UIScreen

private const val SEEK_STEP_MS = 10_000L

/**
 * The screen brightness while the video page is open. iOS only has the system brightness, so the value found before
 * the first swipe is put back when the page closes.
 */
internal class IosBrightness {
    private var original: Double? = null

    var level: Float
        get() = UIScreen.mainScreen.brightness.toFloat()
        set(value) {
            if (original == null) original = UIScreen.mainScreen.brightness
            UIScreen.mainScreen.brightness = value.toDouble()
        }

    fun restore() {
        original?.let { UIScreen.mainScreen.brightness = it }
        original = null
    }
}

@Composable
internal fun rememberIosBrightness(): IosBrightness {
    val brightness = remember { IosBrightness() }
    DisposableEffect(brightness) { onDispose { brightness.restore() } }
    return brightness
}

/** The shared video gestures driving the iOS [PlayerController]. The volume is the player's, like the volume button. */
internal class IosGestureHost(
    private val playback: PlayerController,
    private val screen: IosBrightness,
    private val onToggleControls: () -> Unit,
    private val interaction: () -> Unit,
) : VideoGestureHost {
    private val track get() = playback.currentTrack
    private val live get() = track?.live

    override val isPlaying: Boolean get() = playback.status == PlayStatus.Playing
    override val isLive: Boolean get() = live != null
    override val positionMs: Long get() = playback.positionMs
    override val durationMs: Long get() = playback.durationMs
    override var speed: Float
        get() = playback.speed
        set(value) = playback.setSpeed(value)
    override var brightness: Float
        get() = screen.level
        set(value) {
            screen.level = value
        }
    override var volume: Float
        get() = playback.volume
        set(value) = playback.setVolume(value)

    override fun seekTo(ms: Long) = playback.seekToMs(ms)
    override fun seekStep(forward: Boolean) {
        if (!isLive) playback.seekByMs(if (forward) SEEK_STEP_MS else -SEEK_STEP_MS)
    }

    override fun togglePlayPause() {
        interaction()
        playback.toggle()
    }

    override fun toggleControls() = onToggleControls()
    override fun onInteraction() = interaction()

    override val canSwitchChannel: Boolean get() = (live?.channels?.size ?: 0) > 1

    override fun switchTarget(up: Boolean): VideoSwitchTarget? {
        val index = playback.currentIndex + if (up) 1 else -1
        val item = playback.queue.getOrNull(index) ?: return null
        return VideoSwitchTarget(item.title, index + 1, playback.queue.size)
    }

    override val place: Pair<Int, Int> get() = playback.currentIndex + 1 to playback.queue.size

    override suspend fun switchAndAwait(up: Boolean) {
        val session = live
        if (session != null) {
            val count = session.channels.size
            playback.selectLive(((session.index + if (up) 1 else -1) % count + count) % count)
        } else {
            playback.playIndex(playback.currentIndex + if (up) 1 else -1)
        }
        withTimeoutOrNull(1_100) { snapshotFlow { playback.status }.first { it != PlayStatus.Loading } }
    }
}

/** Sends the gesture zoom, move and page offset to the native picture, which Compose transforms don't reach. */
@Composable
internal fun IosPictureTransform(gestures: VideoGestureState) {
    val video = PlayerEngineBridge.video ?: return
    val density = LocalDensity.current.density
    LaunchedEffect(gestures, video, density) {
        snapshotFlow { Triple(gestures.zoom, gestures.panX, gestures.panY + gestures.switchY) }
            .collect { (zoom, x, y) -> video.setTransform(zoom, x / density, y / density) }
    }
    // The video view outlives this page.
    DisposableEffect(video) { onDispose { video.setTransform(1f, 0f, 0f) } }
}
