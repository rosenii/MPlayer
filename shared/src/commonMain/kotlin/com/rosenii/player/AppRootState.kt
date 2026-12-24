package com.rosenii.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.library.AppCollectionsState
import com.rosenii.player.library.AppHistoryState
import com.rosenii.player.library.MediaLibraryController
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.ui.AppRouteStack
import com.rosenii.player.ui.NowPlaying

/**
 * The global playback state shared by Android and iOS: the controller that owns the play queue, its observable
 * queue/current item snapshot, and the history recording hooked to the controller's position and listen callbacks.
 * Android attaches the service's controller (the same one the MediaController adapter exposes); iOS attaches the
 * app's controller. Both roots therefore read and record the same global queue through one holder.
 */
@Stable
class AppPlaybackState(
    val history: AppHistoryState,
    private val nowMs: () -> Long,
) {
    var controller by mutableStateOf<PlayerController?>(null)
        private set

    private val positionHandler: (PlayerItem, Long, Long) -> Unit = { track, positionMs, durationMs ->
        history.recordPosition(track, positionMs, durationMs, nowMs())
    }

    private val listenHandler: (PlayerItem, Long) -> Unit = { track, _ ->
        history.recordListen(track, nowMs())
    }

    /** Attaches the platform's controller and installs the shared history callbacks. Idempotent. */
    fun attach(next: PlayerController?) {
        val previous = controller
        if (previous === next) return
        if (previous != null) {
            if (previous.onPosition === positionHandler) previous.onPosition = null
            if (previous.onListen === listenHandler) previous.onListen = null
        }
        controller = next
        if (next != null) {
            next.onPosition = positionHandler
            next.onListen = listenHandler
        }
    }

    fun detach() = attach(null)

    val queue: List<PlayerItem> get() = controller?.queue.orEmpty()

    val currentIndex: Int get() = controller?.currentIndex ?: -1

    val currentTrack: PlayerItem? get() = controller?.currentTrack

    val status: PlayStatus get() = controller?.status ?: PlayStatus.Idle

    val positionMs: Long get() = controller?.positionMs ?: 0L

    val durationMs: Long get() = controller?.durationMs ?: 0L

    val isPlaying: Boolean get() = status == PlayStatus.Playing

    /** The audio playing right now for the bottom bar; null while a video plays normally. */
    fun nowPlaying(audioOnly: Boolean = false): NowPlaying? {
        val track = controller?.currentTrack ?: return null
        val current = status
        if (current == PlayStatus.Idle || current == PlayStatus.Ended || current == PlayStatus.Failed) return null
        if (track.isVideo && !audioOnly) return null
        return NowPlaying(
            uri = track.localPath ?: track.url,
            artwork = track.artworkUrl,
            isVideo = track.isVideo,
            spinning = current == PlayStatus.Playing,
        )
    }

    // Queue operations: the controller stays the single owner, these are the app-level conveniences shared by the roots.

    fun playQueue(tracks: List<PlayerItem>, startIndex: Int = 0, startMs: Long = 0L) =
        controller?.playQueue(tracks, startIndex, startMs)

    fun playTrack(track: PlayerItem, startMs: Long = 0L) = controller?.playTrack(track, startMs)

    fun playJoined(track: PlayerItem) = controller?.playJoined(track)

    fun playNext(tracks: List<PlayerItem>) = controller?.playNext(tracks)

    fun append(tracks: List<PlayerItem>) = controller?.append(tracks)

    fun select(index: Int) = controller?.playIndex(index)

    fun next() = controller?.next()

    fun previous() = controller?.previous()

    fun play() = controller?.play()

    fun pause() = controller?.pause()

    fun toggle() = controller?.toggle()

    fun seekToMs(positionMs: Long) = controller?.seekToMs(positionMs)

    fun removeAt(index: Int) = controller?.removeAt(index)

    fun moveTrack(from: Int, to: Int) = controller?.moveTrack(from, to)

    fun clearQueue() = controller?.clearQueue()
}

/**
 * The root state both apps hold: global preferences, navigation stack, media library, collections, playback history
 * and the playback state. Platform pages and capabilities are still assembled by each platform's root; the shared
 * state lives here.
 */
@Stable
class AppRootState(
    val preferences: AppPreferences,
    val routes: AppRouteStack,
    val mediaLibrary: MediaLibraryController,
    val collections: AppCollectionsState,
    val history: AppHistoryState,
    nowMs: () -> Long,
) {
    val playback = AppPlaybackState(history, nowMs)

    val themeMode: Int get() = preferences.themeMode

    val homePages get() = preferences.homePages
}
