@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.interop.UIKitView
import com.rosenii.player.library.LocalMedia
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.random.Random
import platform.AVFAudio.*
import platform.AVFoundation.*
import platform.CoreGraphics.*
import platform.CoreMedia.*
import platform.Foundation.*
import platform.MediaPlayer.*
import platform.QuartzCore.*
import platform.UIKit.*

/** Playing / loading / stopped state shown by the player and the mini bar. */
enum class PlayStatus { Idle, Loading, Playing, Paused, Ended, Failed }

/** One playable item in the iOS queue. [id] is the local file name, or the stream URL for a remote item. */
data class IosTrack(
    val id: String,
    val url: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val isVideo: Boolean,
    val localFileName: String? = null,
    val localPath: String? = null,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val folder: String = "",
    val remote: Boolean = false,
    val live: com.rosenii.player.network.LiveSession? = null,
    val lanItem: (() -> AVPlayerItem?)? = null,
    /** Emby identity of this queue item, used to report playback progress back to the server. */
    val embySourceId: Long = 0L,
    val embyItemId: String? = null,
    /** Intro / credits markers read from the Emby server for this episode. */
    val skipIntroStartMs: Long? = null,
    val skipIntroEndMs: Long? = null,
    val creditsStartMs: Long? = null,
    /** Cover address of an online (plugin) song. */
    val artworkUrl: String? = null,
    /** Fetches the lyrics text of an online (plugin) song. */
    val pluginLyric: (suspend () -> String?)? = null,
    /** Set on a queued online song whose stream address is only asked for when it is played. */
    val resolve: (suspend () -> String)? = null,
)

fun LocalMedia.toIosTrack(): IosTrack = IosTrack(
    id = fileName,
    url = NSURL.fileURLWithPath(path).absoluteString ?: path,
    title = title,
    artist = artist,
    album = album,
    isVideo = isVideo,
    localFileName = fileName,
    localPath = path,
    durationMs = durationMs,
    sizeBytes = sizeBytes,
    folder = folder,
)

fun remoteIosTrack(url: String, title: String, isVideo: Boolean, artist: String? = null): IosTrack = IosTrack(
    id = url,
    url = url,
    title = title,
    artist = artist,
    isVideo = isVideo,
    remote = true,
)

/** Queue order. RepeatOne repeats the current item when it ends; a manual Next still moves on. */
enum class IosPlayMode { Sequential, RepeatAll, RepeatOne, Shuffle }

/**
 * The single iOS playback engine: one AVPlayer, the play queue, speed, queue modes and lock-screen controls.
 * Compose observes its state properties; [refresh] is called a few times a second by [rememberIosPlaybackManager].
 */
class IosPlaybackManager {
    var settings = IosPlaybackSettings()

    var queue by mutableStateOf<List<IosTrack>>(emptyList())
        private set

    var currentIndex by mutableIntStateOf(-1)
        private set

    var playMode by mutableStateOf(IosPlayMode.Sequential)

    var speed by mutableFloatStateOf(1f)
        private set

    /** Player volume (0..1); the shared player sliders write this. */
    var volume by mutableFloatStateOf(1f)
        private set

    var status by mutableStateOf(PlayStatus.Idle)
        private set

    var positionMs by mutableLongStateOf(0L)
        private set

    var durationMs by mutableLongStateOf(0L)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** Where the current track stopped; the app records this in its play history. */
    var onPosition: ((IosTrack, Long, Long) -> Unit)? = null

    /** Called once per play once 60 % of the track has been heard. */
    var onListen: ((IosTrack, Long) -> Unit)? = null

    val currentTrack: IosTrack? get() = queue.getOrNull(currentIndex)

    val player = AVPlayer()

    private var pendingSeekMs = 0L
    private var seekApplied = true
    private var autoplayOnLoad = false
    private var endObserver: Any? = null
    private var lastNowPlayingSecond = -1L
    private var audioSessionReady = false
    private var loadedTrack: IosTrack? = null
    private var lastReportedPositionMs = -1L
    private var listenReported = false
    private val scope = MainScope()
    private var resolveJob: Job? = null
    private var resolving = false

    /** A queued song's stream address could not be fetched. */
    var onResolveFailed: ((String?) -> Unit)? = null

    init {
        configureAudioSession()
        endObserver = NSNotificationCenter.defaultCenter.addObserverForName(
            AVPlayerItemDidPlayToEndTimeNotification,
            null,
            NSOperationQueue.mainQueue,
        ) { _ -> handleEnded() }
        configureRemoteCommands()
    }

    /** Playback category: sound stays audible with the silent switch on and, with the audio background mode, in background. */
    private fun configureAudioSession() {
        if (audioSessionReady) return
        AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, error = null)
        audioSessionReady = true
    }

    private fun configureRemoteCommands() {
        val center = MPRemoteCommandCenter.sharedCommandCenter()
        center.playCommand.addTargetWithHandler { _ ->
            play()
            MPRemoteCommandHandlerStatusSuccess
        }
        center.pauseCommand.addTargetWithHandler { _ ->
            pause()
            MPRemoteCommandHandlerStatusSuccess
        }
        center.togglePlayPauseCommand.addTargetWithHandler { _ ->
            toggle()
            MPRemoteCommandHandlerStatusSuccess
        }
        center.nextTrackCommand.addTargetWithHandler { _ ->
            next()
            MPRemoteCommandHandlerStatusSuccess
        }
        center.previousTrackCommand.addTargetWithHandler { _ ->
            previous()
            MPRemoteCommandHandlerStatusSuccess
        }
        center.changePlaybackPositionCommand.addTargetWithHandler { event ->
            val seek = event as? MPChangePlaybackPositionCommandEvent
            if (seek != null) seekToMs((seek.positionTime * 1000.0).toLong())
            MPRemoteCommandHandlerStatusSuccess
        }
    }

    fun playQueue(tracks: List<IosTrack>, startIndex: Int = 0, startMs: Long = 0L, autoplay: Boolean = true) {
        val clean = tracks.filter { it.url.isNotBlank() }
        if (clean.isEmpty()) return
        queue = clean
        currentIndex = startIndex.coerceIn(0, clean.lastIndex)
        loadCurrent(autoplay, startMs)
    }

    /**
     * A song tapped in the search results joins the music queue that is playing (right after the current one, or at
     * its own place when already queued) and is played; without such a queue it starts one.
     */
    fun playJoined(track: IosTrack) {
        val current = currentTrack
        val joinable = current != null && !current.isVideo && current.live == null &&
            status != PlayStatus.Idle && status != PlayStatus.Ended && status != PlayStatus.Failed
        if (!joinable) {
            playQueue(listOf(track))
            return
        }
        if (current?.id == track.id) {
            if (status != PlayStatus.Playing) play()
            return
        }
        val existing = queue.indexOfFirst { it.id == track.id }
        val target = if (existing >= 0) existing else currentIndex + 1
        queue = queue.toMutableList().apply { if (existing >= 0) this[target] = track else add(target, track) }
        currentIndex = target
        loadCurrent(autoplay = true)
    }

    /** Keep the rest of the queue intact, including manually appended tracks. */
    fun selectLive(index: Int, sourceIndex: Int = 0) {
        val session = currentTrack?.live ?: return
        val next = session.copy(index = index, sourceIndex = sourceIndex)
        val url = next.url ?: return
        val target = queue.indexOfFirst { it.live?.channels === session.channels && it.live.index == index }
        if (target < 0) return
        queue = queue.toMutableList().apply {
            this[target] = this[target].copy(id = url, url = url, live = next)
        }
        currentIndex = target
        loadCurrent(autoplay = true)
    }

    fun playTrack(track: IosTrack, startMs: Long = 0L, autoplay: Boolean = true) {
        playQueue(listOf(track), 0, startMs, autoplay)
    }

    /** Tapping a row of the shared play queue: starts it when another item is current, otherwise resumes. */
    fun playIndex(index: Int) {
        if (index !in queue.indices) return
        if (index == currentIndex) {
            if (status != PlayStatus.Playing) play()
        } else {
            currentIndex = index
            loadCurrent(autoplay = true)
        }
    }

    /** Inserts [tracks] right after the current item (or starts them when nothing is loaded). */
    fun playNext(tracks: List<IosTrack>) {
        val clean = tracks.filter { it.url.isNotBlank() }
        if (clean.isEmpty()) return
        if (currentIndex < 0 || queue.isEmpty()) {
            playQueue(clean)
            return
        }
        val insertAt = (currentIndex + 1).coerceAtMost(queue.size)
        queue = queue.toMutableList().apply { addAll(insertAt, clean) }
    }

    fun append(tracks: List<IosTrack>) {
        val clean = tracks.filter { it.url.isNotBlank() }
        if (clean.isEmpty()) return
        if (queue.isEmpty()) {
            playQueue(clean)
        } else {
            queue = queue + clean
        }
    }

    private fun loadCurrent(autoplay: Boolean, startMs: Long = 0L, resolvedUrl: String? = null) {
        val track = currentTrack ?: return
        resolveJob?.cancel()
        resolving = false
        reportPosition(force = true)
        loadedTrack = track
        listenReported = false
        lastReportedPositionMs = -1L
        val resolve = track.resolve
        if (resolve != null && resolvedUrl == null) {
            player.pause()
            player.replaceCurrentItemWithPlayerItem(null)
            resolving = true
            autoplayOnLoad = autoplay
            error = null
            status = PlayStatus.Loading
            positionMs = 0L
            durationMs = track.durationMs
            resolveJob = scope.launch {
                val url = try {
                    resolve()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    resolving = false
                    status = PlayStatus.Failed
                    error = e.message ?: "Playback failed"
                    onResolveFailed?.invoke(e.message)
                    return@launch
                }
                // The queue may have moved on without a new load (e.g. it was emptied).
                if (currentTrack?.id == track.id) loadCurrent(autoplayOnLoad, startMs, url)
            }
            return
        }
        val nsUrl = track.localPath?.let { NSURL.fileURLWithPath(it) } ?: NSURL.URLWithString(resolvedUrl ?: track.url)
        if (nsUrl == null) {
            status = PlayStatus.Failed
            error = "Invalid address"
            return
        }
        val item = if (track.lanItem == null) AVPlayerItem.playerItemWithURL(nsUrl) else track.lanItem.invoke()
        if (item == null) {
            player.replaceCurrentItemWithPlayerItem(null)
            status = PlayStatus.Failed
            error = "Network media unavailable"
            return
        }
        item.audioTimePitchAlgorithm = AVAudioTimePitchAlgorithmSpectral
        player.replaceCurrentItemWithPlayerItem(item)
        pendingSeekMs = startMs.coerceAtLeast(0L)
        seekApplied = pendingSeekMs <= 0L
        autoplayOnLoad = autoplay
        error = null
        status = PlayStatus.Loading
        positionMs = 0L
        durationMs = track.durationMs
        lastNowPlayingSecond = -1L
        if (autoplay) startPlaying()
        updateNowPlaying(force = true)
    }

    private fun startPlaying() {
        player.play()
        if (speed != 1f) player.rate = speed
    }

    fun play() {
        if (resolving) {
            autoplayOnLoad = true
            status = PlayStatus.Loading
            return
        }
        if (player.currentItem == null) {
            if (queue.isNotEmpty()) {
                if (currentIndex < 0) currentIndex = 0
                loadCurrent(true)
            }
            return
        }
        configureAudioSession()
        if (status == PlayStatus.Ended) seekToMs(0L)
        startPlaying()
        status = PlayStatus.Playing
        updateNowPlaying(force = true)
    }

    fun pause() {
        if (resolving) autoplayOnLoad = false
        player.pause()
        status = PlayStatus.Paused
        reportPosition(force = true)
        updateNowPlaying(force = true)
    }

    fun toggle() {
        if (status == PlayStatus.Playing || status == PlayStatus.Loading) pause() else play()
    }

    fun seekToMs(ms: Long) {
        val target = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        player.seekToTime(CMTimeMakeWithSeconds(target / 1000.0, 600))
        positionMs = target
        if (player.currentItem != null) seekApplied = true
        updateNowPlaying(force = true)
    }

    fun seekByMs(deltaMs: Long) = seekToMs(positionMs + deltaMs)

    fun setSpeed(value: Float) {
        speed = value.coerceIn(0.25f, 3f)
        if (status == PlayStatus.Playing) player.rate = speed
        updateNowPlaying(force = true)
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        player.volume = volume
    }

    fun cyclePlayMode() {
        playMode = when (playMode) {
            IosPlayMode.Sequential -> IosPlayMode.RepeatAll
            IosPlayMode.RepeatAll -> IosPlayMode.RepeatOne
            IosPlayMode.RepeatOne -> IosPlayMode.Shuffle
            IosPlayMode.Shuffle -> IosPlayMode.Sequential
            else -> IosPlayMode.Sequential
        }
    }

    fun next() = advance(fromEnd = false)

    fun previous() {
        if (queue.isEmpty()) return
        if (positionMs > 3_000L) {
            seekToMs(0L)
            return
        }
        val target = when (playMode) {
            IosPlayMode.Shuffle -> if (queue.size <= 1) currentIndex else Random.nextInt(queue.lastIndex).let {
                if (it >= currentIndex) it + 1 else it
            }
            IosPlayMode.RepeatAll -> (currentIndex - 1 + queue.size) % queue.size
            else -> (currentIndex - 1).coerceAtLeast(0)
        }
        if (target != currentIndex && target in queue.indices) {
            currentIndex = target
            loadCurrent(autoplay = true)
        } else {
            seekToMs(0L)
        }
    }

    private fun advance(fromEnd: Boolean) {
        if (queue.isEmpty()) return
        if (queue.size == 1) {
            if (!fromEnd) {
                seekToMs(0L)
                return
            }
            if (playMode == IosPlayMode.RepeatOne || (loadedTrack?.isVideo == true && settings.loopVideo)) {
                seekToMs(0L)
                startPlaying()
                status = PlayStatus.Playing
            } else if (playMode == IosPlayMode.RepeatAll) {
                seekToMs(0L)
                startPlaying()
                status = PlayStatus.Playing
            } else {
                status = PlayStatus.Ended
                reportPosition(force = true)
                updateNowPlaying(force = true)
            }
            return
        }
        val target = when (playMode) {
            IosPlayMode.Shuffle -> Random.nextInt(queue.lastIndex).let {
                if (it >= currentIndex) it + 1 else it
            }
            IosPlayMode.RepeatAll -> (currentIndex + 1) % queue.size
            IosPlayMode.RepeatOne -> if (fromEnd) currentIndex else (currentIndex + 1).takeIf { it < queue.size }
            IosPlayMode.Sequential -> (currentIndex + 1).takeIf { it < queue.size }
            else -> null
        }
        if (target == null || target !in queue.indices) {
            status = PlayStatus.Ended
            reportPosition(force = true)
            updateNowPlaying(force = true)
            return
        }
        currentIndex = target
        loadCurrent(autoplay = true)
    }

    private fun handleEnded() {
        val wasPlaying = status == PlayStatus.Playing || autoplayOnLoad
        if (!wasPlaying) return
        if (playMode == IosPlayMode.RepeatOne || (queue.size == 1 && loadedTrack?.isVideo == true && settings.loopVideo)) {
            seekToMs(0L)
            startPlaying()
            status = PlayStatus.Playing
            return
        }
        if (!settings.autoPlayNext && queue.size > 1 && playMode != IosPlayMode.RepeatAll) {
            status = PlayStatus.Ended
            updateNowPlaying(force = true)
            return
        }
        advance(fromEnd = true)
    }

    fun moveTrack(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == to) return
        queue = queue.toMutableList().apply { add(to, removeAt(from)) }
        currentIndex = com.rosenii.player.ui.movedPlaybackIndex(currentIndex, from, to)
    }

    fun removeTracks(indices: Set<Int>) {
        val old = currentIndex
        val keepPlaying = status == PlayStatus.Playing || status == PlayStatus.Loading
        val remaining = queue.filterIndexed { index, _ -> index !in indices }
        if (remaining.size == queue.size) return
        queue = remaining
        if (remaining.isEmpty()) {
            currentIndex = -1
            stop()
            return
        }
        currentIndex = (old - indices.count { it in 0 until old }).coerceIn(0, remaining.lastIndex)
        if (old in indices) loadCurrent(autoplay = keepPlaying)
    }

    fun removeAt(index: Int) {
        if (index !in queue.indices) return
        val wasCurrent = index == currentIndex
        val keepPlaying = status == PlayStatus.Playing
        queue = queue.filterIndexed { i, _ -> i != index }
        if (queue.isEmpty()) {
            currentIndex = -1
            stop()
            return
        }
        if (index < currentIndex) {
            currentIndex -= 1
        } else if (wasCurrent) {
            currentIndex = currentIndex.coerceAtMost(queue.lastIndex)
            loadCurrent(autoplay = keepPlaying)
        }
    }

    fun stop() {
        resolveJob?.cancel()
        resolving = false
        reportPosition(force = true)
        loadedTrack = null
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        status = PlayStatus.Idle
        positionMs = 0L
        durationMs = 0L
        error = null
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
    }

    /** Copies the position / status out of AVPlayer. Compose calls this every 250 ms. */
    fun refresh() {
        val item = player.currentItem
        if (item == null) {
            if (resolving) return
            if (status != PlayStatus.Idle && status != PlayStatus.Failed) status = PlayStatus.Idle
            return
        }
        val track = loadedTrack
        val positionSec = CMTimeGetSeconds(player.currentTime()).takeIf { it.isFinite() } ?: 0.0
        val durationSec = CMTimeGetSeconds(item.duration).takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        if (durationSec > 0.0) durationMs = (durationSec * 1000.0).toLong()
        positionMs = (positionSec * 1000.0).toLong().coerceAtLeast(0L)

        if (item.status == AVPlayerItemStatusReadyToPlay && !seekApplied && pendingSeekMs > 0L) {
            player.seekToTime(CMTimeMakeWithSeconds(pendingSeekMs / 1000.0, 600))
            positionMs = pendingSeekMs
            seekApplied = true
            pendingSeekMs = 0L
        }

        val nextStatus = when {
            item.status == AVPlayerItemStatusFailed -> PlayStatus.Failed
            player.timeControlStatus == AVPlayerTimeControlStatusPlaying -> PlayStatus.Playing
            player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate -> PlayStatus.Loading
            status == PlayStatus.Ended -> PlayStatus.Ended
            else -> PlayStatus.Paused
        }
        if (nextStatus != status) status = nextStatus
        if (nextStatus == PlayStatus.Failed) {
            error = item.error?.localizedDescription ?: "Playback failed"
        }
        if (durationMs > 0L && !listenReported && positionMs >= (durationMs * 0.6).toLong()) {
            listenReported = true
            val listenTrack = track ?: loadedTrack
            if (listenTrack != null) onListen?.invoke(listenTrack, durationMs)
        }
        reportPosition(force = false)
        updateNowPlaying(force = false)
    }

    private fun reportPosition(force: Boolean) {
        val track = loadedTrack ?: return
        if (!force && kotlin.math.abs(positionMs - lastReportedPositionMs) < 5_000L) return
        lastReportedPositionMs = positionMs
        onPosition?.invoke(track, positionMs, durationMs)
    }

    private fun updateNowPlaying(force: Boolean) {
        val track = currentTrack ?: return
        val second = positionMs / 1000L
        if (!force && second == lastNowPlayingSecond) return
        lastNowPlayingSecond = second
        val info = mutableMapOf<Any?, Any?>(
            MPMediaItemPropertyTitle to track.title,
            MPMediaItemPropertyArtist to (track.artist ?: ""),
            MPMediaItemPropertyPlaybackDuration to (durationMs / 1000.0),
            MPNowPlayingInfoPropertyElapsedPlaybackTime to (positionMs / 1000.0),
            MPNowPlayingInfoPropertyPlaybackRate to if (status == PlayStatus.Playing) speed.toDouble() else 0.0,
        )
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = info
    }

    fun release() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        endObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        endObserver = null
    }
}

@Composable
fun rememberIosPlaybackManager(): IosPlaybackManager {
    val manager = remember { IosPlaybackManager() }
    DisposableEffect(manager) { onDispose { manager.release() } }
    return manager
}

/** A UIView whose only content is an AVPlayerLayer kept the size of the view. */
private class IosPlayerContainerView(player: AVPlayer, gravity: String?) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val playerLayer = AVPlayerLayer.playerLayerWithPlayer(player)

    init {
        backgroundColor = UIColor.blackColor
        playerLayer.videoGravity = gravity
        layer.addSublayer(playerLayer)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        playerLayer.setFrame(bounds)
        CATransaction.commit()
    }
}

/** The video surface: 0 original aspect, 1 stretched fill, 2 cropped fill. */
@Composable
fun IosVideoSurface(player: AVPlayer, aspect: Int, modifier: Modifier) {
    val gravity = when (aspect) {
        1 -> AVLayerVideoGravityResize
        2 -> AVLayerVideoGravityResizeAspectFill
        else -> AVLayerVideoGravityResizeAspect
    }
    key(gravity) {
        UIKitView(
            factory = { IosPlayerContainerView(player, gravity) },
            modifier = modifier,
        )
    }
}

/** Embedded cover art. [data] is read from the media file once and passed in; null is handled by the caller. */
@Composable
fun IosArtworkView(data: NSData, modifier: Modifier) {
    val image = remember(data) { UIImage.imageWithData(data) }
    key(image) {
        UIKitView(
            factory = {
                UIImageView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)).apply {
                    contentMode = UIViewContentMode.UIViewContentModeScaleAspectFill
                    clipsToBounds = true
                    this.image = image
                }
            },
            modifier = modifier,
        )
    }
}
