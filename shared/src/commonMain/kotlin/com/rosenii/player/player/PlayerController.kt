package com.rosenii.player.player

import kotlin.jvm.JvmName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import com.rosenii.player.ui.movedPlaybackIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Picture and codecs of the open video. */
data class VideoInfo(val width: Int, val height: Int, val codec: String?, val dolbyVision: Boolean, val atmos: Boolean)

/**
 * Shared playback logic: one [PlayerEngine], the play queue, speed and queue modes.
 * Compose observes its state properties, which the engine events update.
 */
class PlayerController(
    private val engine: PlayerEngine,
    private val system: PlayerSystem,
    private val scope: CoroutineScope = MainScope(),
) {
    var settings: PlayerSettings = object : PlayerSettings {
        override val autoPlayNext = true
        override val loopVideo = false
    }

    var queue by mutableStateOf<List<PlayerItem>>(emptyList())
        private set

    var currentIndex by mutableIntStateOf(-1)
        private set

    var playMode by mutableStateOf(QueueMode.Sequential)

    @set:JvmName("assign_speed")
    var speed by mutableFloatStateOf(1f)
        private set

    /** Player volume (0..1); the shared player sliders write this. */
    @set:JvmName("assign_volume")
    var volume by mutableFloatStateOf(1f)
        private set

    var status by mutableStateOf(PlayStatus.Idle)
        private set

    var positionMs by mutableLongStateOf(0L)
        private set

    var durationMs by mutableLongStateOf(0L)
        private set

    /** Cached up to this position. */
    var bufferedMs by mutableLongStateOf(0L)
        private set

    /** What the engine reports about the open video; null until it does. */
    var videoInfo by mutableStateOf<VideoInfo?>(null)
        private set

    var failure by mutableStateOf<PlayerError?>(null)
        private set

    val error: String? get() = failure?.message

    val state: PlayerState
        get() = PlayerState(status, positionMs, durationMs, speed, volume, tracks, failure)

    /** Where the current track stopped; the app records this in its play history. */
    var onPosition: ((PlayerItem, Long, Long) -> Unit)? = null

    /** Called once per play once 60 % of the track has been heard. */
    var onListen: ((PlayerItem, Long) -> Unit)? = null

    val currentTrack: PlayerItem? get() = queue.getOrNull(currentIndex)

    /** The address last handed to the engine: a lazy item's own [PlayerItem.url] is only a placeholder. */
    var loadedAddress: String? = null
        private set

    /** Audio and subtitle tracks of the open file. */
    var tracks by mutableStateOf<List<PlayerTrack>>(emptyList())
        private set

    var subtitleDelayMs by mutableLongStateOf(0L)
        private set

    /** The engine holds a file (opening or open). */
    private var hasItem = false
    private var loaded = false
    private var pendingSeekMs: Long? = null
    private var resumeAfterInterruption = false
    private var autoplayOnLoad = false
    private var lastNowPlayingSecond = -1L
    private var loadedTrack: PlayerItem? = null
    private var lastReportedPositionMs = -1L
    private var listenReported = false
    private var resolveJob: Job? = null
    private var resolving = false

    /** Headers ("Name: value") an address needs, asked when it is opened: a lazy item's are only known by then. */
    var urlHeaders: (String) -> List<String> = { emptyList() }

    /** A queued song's stream address could not be fetched. */
    var onResolveFailed: ((String?) -> Unit)? = null

    init {
        system.activateSession()
    }

    fun playQueue(tracks: List<PlayerItem>, startIndex: Int = 0, startMs: Long = 0L, autoplay: Boolean = true) {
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
    fun playJoined(track: PlayerItem) {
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

    fun playTrack(track: PlayerItem, startMs: Long = 0L, autoplay: Boolean = true) {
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

    /** Puts [tracks] right after the current item, in order (or starts them when nothing is playing). */
    fun playNext(tracks: List<PlayerItem>) {
        val clean = tracks.filter { it.url.isNotBlank() }
        if (clean.isEmpty()) return
        if (currentIndex !in queue.indices || status == PlayStatus.Idle || status == PlayStatus.Ended) {
            playQueue(clean)
            return
        }
        // Last first: each one lands right after the playing item.
        clean.asReversed().forEach { track ->
            when (val step = QueueRules.playNext(queue.map { it.id }, currentIndex, track.id)) {
                PlayNextStep.Keep -> Unit
                is PlayNextStep.Move -> moveTrack(step.from, step.to)
                is PlayNextStep.Insert -> queue = queue.toMutableList().apply { add(step.at, track) }
            }
        }
    }

    /** Adds [tracks] to the end; those already queued are skipped. */
    fun append(tracks: List<PlayerItem>) {
        val clean = tracks.filter { it.url.isNotBlank() }
        if (clean.isEmpty()) return
        if (queue.isEmpty()) {
            playQueue(clean)
        } else {
            queue = queue + QueueRules.freshIndices(queue.map { it.id }, clean.map { it.id }).map { clean[it] }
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
            unload()
            resolving = true
            autoplayOnLoad = autoplay
            failure = null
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
                    failure = PlayerError(PlayerErrorKind.Source, e.message ?: "Playback failed")
                    onResolveFailed?.invoke(e.message)
                    return@launch
                }
                // The queue may have moved on without a new load (e.g. it was emptied).
                if (currentTrack?.id == track.id) loadCurrent(autoplayOnLoad, startMs, url)
            }
            return
        }
        autoplayOnLoad = autoplay
        failure = null
        status = PlayStatus.Loading
        positionMs = 0L
        durationMs = track.durationMs
        lastNowPlayingSecond = -1L
        tracks = emptyList()
        bufferedMs = 0L
        videoInfo = null
        subtitleDelayMs = 0L
        loaded = false
        pendingSeekMs = null
        hasItem = true
        engine.listener = events
        engine.setSpeed(speed)
        engine.setVolume(volume)
        val address = resolvedUrl ?: track.url
        loadedAddress = address
        engine.load(
            PlayerMedia(
                url = track.localPath ?: address,
                headers = if (track.localPath == null) track.headers + urlHeaders(address) else track.headers,
                lanRequest = track.lanRequest,
                startMs = startMs.coerceAtLeast(0L),
                paused = !autoplay,
            ),
        )
        updateNowPlaying(force = true)
    }

    private fun startPlaying() = engine.setPaused(false)

    private fun unload() {
        hasItem = false
        loaded = false
        tracks = emptyList()
        engine.stop()
    }

    fun play() {
        if (resolving) {
            autoplayOnLoad = true
            status = PlayStatus.Loading
            return
        }
        if (!hasItem) {
            if (queue.isNotEmpty()) {
                if (currentIndex < 0) currentIndex = 0
                loadCurrent(true)
            }
            return
        }
        system.activateSession()
        if (status == PlayStatus.Ended) seekToMs(0L)
        startPlaying()
        status = PlayStatus.Playing
        updateNowPlaying(force = true)
    }

    fun pause() {
        if (resolving) autoplayOnLoad = false
        engine.setPaused(true)
        status = PlayStatus.Paused
        reportPosition(force = true)
        updateNowPlaying(force = true)
    }

    fun toggle() {
        if (status == PlayStatus.Playing || status == PlayStatus.Loading) pause() else play()
    }

    fun seekToMs(ms: Long) {
        val target = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        positionMs = target
        if (hasItem) {
            if (loaded) engine.seek(target) else pendingSeekMs = target
            if (status == PlayStatus.Ended) status = PlayStatus.Paused
        }
        updateNowPlaying(force = true)
    }

    fun seekByMs(deltaMs: Long) = seekToMs(positionMs + deltaMs)

    fun setSpeed(value: Float) {
        speed = value.coerceIn(0.25f, 4f)
        engine.setSpeed(speed)
        updateNowPlaying(force = true)
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        engine.setVolume(volume)
    }

    fun selectTrack(trackId: Int, subtitle: Boolean) = engine.selectTrack(trackId, subtitle)

    fun setSubtitleDelay(ms: Long) {
        subtitleDelayMs = ms
        engine.setSubtitleDelay(ms)
    }

    fun cyclePlayMode() {
        playMode = when (playMode) {
            QueueMode.Sequential -> QueueMode.RepeatAll
            QueueMode.RepeatAll -> QueueMode.RepeatOne
            QueueMode.RepeatOne -> QueueMode.Shuffle
            QueueMode.Shuffle -> QueueMode.Sequential
            else -> QueueMode.Sequential
        }
    }

    fun next() = advance(fromEnd = false)

    fun previous() {
        if (queue.isEmpty()) return
        if (positionMs > 3_000L) {
            seekToMs(0L)
            return
        }
        val target = PlayerQueue.previousIndex(playMode, currentIndex, queue.size)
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
            if (playMode == QueueMode.RepeatOne || (loadedTrack?.isVideo == true && settings.loopVideo)) {
                seekToMs(0L)
                startPlaying()
                status = PlayStatus.Playing
            } else if (playMode == QueueMode.RepeatAll) {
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
        val target = PlayerQueue.nextIndex(playMode, currentIndex, queue.size, fromEnd)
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
        if (status == PlayStatus.Ended || status == PlayStatus.Idle) return
        if (playMode == QueueMode.RepeatOne || (queue.size == 1 && loadedTrack?.isVideo == true && settings.loopVideo)) {
            seekToMs(0L)
            startPlaying()
            status = PlayStatus.Playing
            return
        }
        if (!settings.autoPlayNext && queue.size > 1 && playMode != QueueMode.RepeatAll) {
            status = PlayStatus.Ended
            updateNowPlaying(force = true)
            return
        }
        advance(fromEnd = true)
    }

    fun moveTrack(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == to) return
        queue = queue.toMutableList().apply { add(to, removeAt(from)) }
        currentIndex = movedPlaybackIndex(currentIndex, from, to)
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
        unload()
        status = PlayStatus.Idle
        positionMs = 0L
        durationMs = 0L
        failure = null
        system.clearNowPlaying()
    }

    private val events = object : PlayerEngineListener {
        override fun onLoaded() {
            loaded = true
            pendingSeekMs?.let { engine.seek(it) }
            pendingSeekMs = null
        }

        override fun onPosition(ms: Long) {
            if (pendingSeekMs != null) return
            positionMs = ms
            if (durationMs > 0L && !listenReported && ms >= (durationMs * 0.6).toLong()) {
                listenReported = true
                loadedTrack?.let { onListen?.invoke(it, durationMs) }
            }
            reportPosition(force = false)
            updateNowPlaying(force = false)
        }

        override fun onDuration(ms: Long) {
            if (ms > 0L) durationMs = ms
        }

        override fun onBuffered(ms: Long) {
            bufferedMs = ms
        }

        override fun onVideoInfo(width: Int, height: Int, codec: String?, dolbyVision: Boolean, atmos: Boolean) {
            videoInfo = VideoInfo(width, height, codec, dolbyVision, atmos)
        }

        override fun onState(paused: Boolean, buffering: Boolean) {
            if (!loaded || status == PlayStatus.Failed || (status == PlayStatus.Ended && paused)) return
            val next = when {
                paused -> PlayStatus.Paused
                buffering -> PlayStatus.Loading
                else -> PlayStatus.Playing
            }
            if (next != status) {
                status = next
                updateNowPlaying(force = true)
            }
        }

        override fun onEnded() = handleEnded()

        override fun onError(error: PlayerError) {
            hasItem = false
            loaded = false
            status = PlayStatus.Failed
            failure = error
        }

        override fun onTracks(tracks: List<PlayerTrack>) {
            this@PlayerController.tracks = tracks
        }

        override fun onInterruption(began: Boolean, shouldResume: Boolean) {
            if (began) {
                resumeAfterInterruption = status == PlayStatus.Playing || status == PlayStatus.Loading
                if (resumeAfterInterruption) pause()
            } else {
                if (resumeAfterInterruption && shouldResume) {
                    system.reactivateSession()
                    play()
                }
                resumeAfterInterruption = false
            }
        }

        override fun onOutputLost() {
            if (status == PlayStatus.Playing || status == PlayStatus.Loading) pause()
        }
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
        system.publishNowPlaying(
            track.title, track.artist.orEmpty(), durationMs, positionMs,
            if (status == PlayStatus.Playing) speed else 0f,
        )
    }

    fun release() {
        unload()
        engine.listener = null
    }
}
