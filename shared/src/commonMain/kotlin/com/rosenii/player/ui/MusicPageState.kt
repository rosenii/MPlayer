package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.rosenii.player.player.CastSong
import com.rosenii.player.player.MusicCastSession
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.QueueMode
import com.rosenii.player.player.playFromQueue
import com.rosenii.player.store.KeyValueStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The music page's state and operations, shared by Android and iOS. Everything is read from the controller and the
 * cast session (both Compose state); while casting, the renderer is what plays.
 */
class MusicPageState(
    private val controller: PlayerController,
    private val cast: MusicCastSession,
    private val scope: CoroutineScope,
    private val store: () -> KeyValueStore,
    private val castSong: () -> CastSong?,
) {
    private val casting: Boolean get() = cast.device != null

    val isPlaying: Boolean get() = if (casting) cast.playing else controller.status == PlayStatus.Playing

    val loading: Boolean get() = !casting && controller.status != PlayStatus.Failed &&
        (controller.status == PlayStatus.Loading || controller.buffering)

    val positionMs: Long get() = if (casting) cast.positionMs else controller.positionMs

    /** 0 while unknown. */
    val durationMs: Long get() = cast.durationMs.takeIf { casting && it > 0L }
        ?: controller.durationMs.takeIf { it > 0L }
        ?: controller.currentTrack?.durationMs?.takeIf { it > 0L }
        ?: 0L

    val queueIndex: Int get() = controller.currentIndex.coerceAtLeast(0)

    val playMode: PlayMode get() = when (controller.playMode) {
        QueueMode.Shuffle -> PlayMode.Shuffle
        QueueMode.RepeatOne -> PlayMode.RepeatOne
        else -> PlayMode.Sequential
    }

    /** Shuffle and in-order both loop the whole queue. */
    fun selectPlayMode(mode: PlayMode) {
        controller.playMode = when (mode) {
            PlayMode.Shuffle -> QueueMode.Shuffle
            PlayMode.RepeatOne -> QueueMode.RepeatOne
            PlayMode.Sequential -> QueueMode.RepeatAll
        }
        controller.savePlayMode(store(), music = true)
    }

    fun togglePlay() {
        if (casting) scope.launch { cast.toggle(castSong()) } else controller.toggle()
    }

    fun seekTo(ms: Long) {
        val duration = durationMs
        val target = if (duration > 0L) ms.coerceIn(0L, duration) else ms.coerceAtLeast(0L)
        if (casting) scope.launch { cast.seek(target) } else controller.seekToMs(target)
    }

    /** The end of a seek-bar drag; [fraction] is null when nothing was dragged. */
    fun seekToFraction(fraction: Float?) {
        val duration = durationMs
        if (fraction != null && duration > 0L) seekTo((fraction * duration).toLong())
    }

    fun previous() = controller.previous()

    fun next() = controller.next()

    fun playAt(index: Int) = controller.playFromQueue(index)

    fun move(from: Int, to: Int) = controller.moveTrack(from, to)

    fun remove(indices: Collection<Int>) = controller.removeTracks(indices.toSet())
}

@Composable
fun rememberMusicPageState(
    controller: PlayerController,
    cast: MusicCastSession,
    store: () -> KeyValueStore,
    castSong: () -> CastSong?,
): MusicPageState {
    val scope = rememberCoroutineScope()
    return remember(controller, cast) { MusicPageState(controller, cast, scope, store, castSong) }
}
