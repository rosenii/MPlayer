package com.rosenii.player.player

import com.rosenii.player.network.SynologySessions
import com.rosenii.player.AppLog
import kotlin.jvm.JvmName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import com.rosenii.player.KeyValueStore
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.ui.movedPlaybackIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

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
    /** What the engine can do; menus hide controls whose flag is false. */
    val capabilities: PlayerCapabilities get() = engine.capabilities

    var settings: PlayerSettings = object : PlayerSettings {
        override val autoPlayNext = true
        override val loopVideo = false
    }

    var queue by mutableStateOf<List<PlayerItem>>(emptyList())
        private set

    var currentIndex by mutableIntStateOf(-1)
        private set

    private var playModeState by mutableStateOf(QueueMode.Sequential)

    /** Queue mode; switching to shuffle starts a fresh random order from the current item. */
    var playMode: QueueMode
        get() = playModeState
        set(value) {
            if (playModeState == value) return
            playModeState = value
            if (value == QueueMode.Shuffle && currentIndex in queue.indices) {
                shuffleOrder.reset(queue.size, currentIndex)
            }
            prefetchNext()
        }

    private val shuffleOrder = ShuffleOrder()

    /** Whether a next item can be reached in the current play mode (repeat-all and shuffle wrap at the end). */
    val hasNext: Boolean
        get() = currentIndex >= 0 && (
            currentIndex < queue.lastIndex ||
                playMode == QueueMode.RepeatAll || playMode == QueueMode.Shuffle
            )

    @set:JvmName("assign_speed")
    var speed by mutableFloatStateOf(1f)
        private set

    /** Player volume (0..1); the shared player sliders write this. */
    @set:JvmName("assign_volume")
    var volume by mutableFloatStateOf(1f)
        private set

    var status by mutableStateOf(PlayStatus.Idle)
        private set

    /** Whether playback should run once the source is ready (Media3's playWhenReady). */
    var playWhenReady by mutableStateOf(false)
        private set

    var positionMs by mutableLongStateOf(0L)
        private set

    var durationMs by mutableLongStateOf(0L)
        private set

    /** Cached up to this position. */
    var bufferedMs by mutableLongStateOf(0L)
        private set

    /** The engine is waiting for data; cleared for a new item and while paused. */
    var buffering by mutableStateOf(false)
        private set

    /** What the engine reports about the open video; null until it does. */
    var videoInfo by mutableStateOf<VideoInfo?>(null)
        private set

    var failure by mutableStateOf<PlayerError?>(null)
        private set

    val error: String? get() = failure?.message

    val state: PlayerState
        get() = PlayerState(status, positionMs, durationMs, speed, volume, tracks, failure, bufferedMs, buffering)

    /** Where the current track stopped; the app records this in its play history. */
    var onPosition: ((PlayerItem, Long, Long) -> Unit)? = null

    /** Called once per play once 60 % of the track has been heard. */
    var onListen: ((PlayerItem, Long) -> Unit)? = null

    val currentTrack: PlayerItem? get() = queue.getOrNull(currentIndex)

    /** The address last handed to the engine: a lazy item's own [PlayerItem.url] is only a placeholder. */
    var loadedAddress by mutableStateOf<String?>(null)
        private set

    /** Audio and subtitle tracks of the open file. */
    var tracks by mutableStateOf<List<PlayerTrack>>(emptyList())
        private set

    var subtitleDelayMs by mutableLongStateOf(0L)
        private set

    /** Audio delay in ms; positive makes the sound later. Per item, like Android's player page. */
    var audioDelayMs by mutableLongStateOf(0L)
        private set

    /** [ChannelMode.AUTO], [ChannelMode.STEREO] or [ChannelMode.MONO]. */
    @set:JvmName("assign_channelMode")
    var channelMode by mutableIntStateOf(ChannelMode.AUTO)
        private set

    @set:JvmName("assign_videoColor")
    var videoColor by mutableStateOf(VideoColor())
        private set

    @set:JvmName("assign_subtitleStyle")
    var subtitleStyle by mutableStateOf(SubtitleStyle())
        private set

    /** Decoder choice last asked for (see [DecoderChoice]); kept across items. */
    @set:JvmName("assign_decoderMode")
    var decoderMode by mutableIntStateOf(DecoderChoice.HARDWARE)
        private set

    /** True while the current video has its picture turned off ("listen only", Android track selection). */
    var videoTrackDisabled by mutableStateOf(false)
        private set

    /** Ramp the volume on play / pause (Settings → Advanced → Audio output → fade, as on Android). */
    @set:JvmName("assign_fadeEnabled")
    var fadeEnabled by mutableStateOf(false)
        private set
    private var fadeLevel = 1f
    private var fadeJob: Job? = null
    private var fadingOut = false

    /** The "Skip intro & outro" switch of the video player's more menu. */
    @set:JvmName("assign_skipIntroOutro")
    var skipIntroOutro by mutableStateOf(false)
        private set

    @set:JvmName("assign_skipSettings")
    var skipSettings by mutableStateOf(SkipSettings())
        private set
    private var introHandled = false
    private var outroHandled = false

    /** Length of the running sleep timer in minutes; 0 while none runs. */
    var sleepTimerMinutes by mutableIntStateOf(0)
        private set

    /** Time left on the sleep timer, updated every second while it runs. */
    var sleepRemainingMs by mutableLongStateOf(0L)
        private set

    private var sleepJob: Job? = null

    /** Minutes left, rounded up, for the timer buttons. */
    val sleepRemainingMinutes: Int
        get() = if (sleepRemainingMs <= 0L) 0 else ((sleepRemainingMs + 59_999L) / 60_000L).toInt()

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
    private var heardMs = 0L
    private var listenClockJob: Job? = null
    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var prefetchId: String? = null
    private var prefetchedUrl: String? = null
    private var resolving = false

    /** Headers ("Name: value") an address needs, asked when it is opened: a lazy item's are only known by then. */
    var urlHeaders: (String) -> List<String> = { emptyList() }

    /** Remembered start position of a queued item when switching to it manually or advancing (0 = start). */
    var startPositionFor: ((PlayerItem) -> Long)? = null

    /** A queued song's stream address could not be fetched. */
    var onResolveFailed: ((String?) -> Unit)? = null

    /** The current item failed; a platform may skip a dead queued song or report it. */
    var onPlaybackFailed: ((PlayerItem?, PlayerError) -> Unit)? = null

    /** The observable state changed; the Android session adapter refreshes its Media3 snapshot. */
    var onChange: (() -> Unit)? = null

    /**
     * Told the song that will play next when it has no [PlayerItem.resolve] of its own, so the host can look up
     * its stream early (Android's queue placeholders are otherwise resolved only when the player opens them).
     */
    var onPrefetchNext: ((PlayerItem) -> Unit)? = null

    init {
        system.activateSession()
        // A listen is counted by wall-clock playing time, as on Android: seeking ahead does not earn one.
        listenClockJob = scope.launch {
            var last = TimeSource.Monotonic.markNow()
            while (isActive) {
                delay(LISTEN_TICK_MS)
                val now = TimeSource.Monotonic.markNow()
                val elapsed = (now - last).inWholeMilliseconds.coerceIn(0L, 2 * LISTEN_TICK_MS)
                last = now
                val track = loadedTrack
                if (track == null || status != PlayStatus.Playing || buffering ||
                    track.isVideo || track.live != null || durationMs <= 0L
                ) {
                    continue
                }
                heardMs += elapsed
                if (!listenReported && heardMs > durationMs * PlaybackHistory.VALID_FRACTION) {
                    listenReported = true
                    onListen?.invoke(track, durationMs)
                }
            }
        }
    }

    fun playQueue(tracks: List<PlayerItem>, startIndex: Int = 0, startMs: Long = 0L, autoplay: Boolean = true) {
        val clean = tracks.filter { it.url.isNotBlank() }
        if (clean.isEmpty()) return
        queue = clean
        currentIndex = startIndex.coerceIn(0, clean.lastIndex)
        if (playMode == QueueMode.Shuffle) shuffleOrder.reset(queue.size, currentIndex)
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
        if (playMode == QueueMode.Shuffle) shuffleOrder.reset(queue.size, currentIndex)
        loadCurrent(autoplay = true)
    }

    /**
     * A tap on the song that is already loaded (as on Android): it carries on where it is, resuming when paused, and
     * true is returned. False when [track] is another song, a video, or nothing is loaded; the caller then opens it.
     */
    fun continueIfLoaded(track: PlayerItem): Boolean {
        val current = currentTrack ?: return false
        if (current.isVideo || track.isVideo || current.live != null || track.live != null) return false
        if (status == PlayStatus.Idle || status == PlayStatus.Ended || status == PlayStatus.Failed) return false
        if (!sameSong(current, track)) return false
        if (!playWhenReady) play()
        return true
    }

    private fun sameSong(a: PlayerItem, b: PlayerItem): Boolean {
        // A file is told by its path: two folders may hold files of the same name.
        if (a.localPath != null || b.localPath != null) return a.localPath == b.localPath
        if (a.id == b.id) return true
        // A network address may come back with a new signature or token in its query.
        val web = a.url.startsWith("http://") || a.url.startsWith("https://")
        return web && a.title == b.title && a.url.substringBefore('?') == b.url.substringBefore('?')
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
        if (playMode == QueueMode.Shuffle) shuffleOrder.reset(queue.size, currentIndex)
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
            loadCurrent(autoplay = true, startMs = startMsFor(queue.getOrNull(index)))
        }
    }

    private fun startMsFor(item: PlayerItem?): Long =
        item?.let { startPositionFor?.invoke(it) }?.coerceAtLeast(0L) ?: 0L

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
        resetShuffleIfNeeded()
        prefetchNext()
    }

    /** Adds [tracks] to the end; those already queued are skipped. */
    fun append(tracks: List<PlayerItem>) {
        val clean = tracks.filter { it.url.isNotBlank() }
        if (clean.isEmpty()) return
        if (queue.isEmpty()) {
            playQueue(clean)
        } else {
            queue = queue + QueueRules.freshIndices(queue.map { it.id }, clean.map { it.id }).map { clean[it] }
            resetShuffleIfNeeded()
            prefetchNext()
        }
    }

    /** The item's own lookup, or the sign-in a Synology file needs before it can be read. */
    private fun PlayerItem.resolverForLoad(): (suspend () -> String)? =
        resolve ?: if (localPath == null) SynologySessions.resolverFor(url) else null

    private fun loadCurrent(autoplay: Boolean, startMs: Long = 0L, resolvedUrl: String? = null) {
        val track = currentTrack ?: return
        resolveJob?.cancel()
        // A prefetch of another song is stale as soon as this one is opened; the prefetch of this song is kept so it
        // can be awaited below instead of asking the plugin / site twice.
        if (prefetchId != track.id) {
            prefetchJob?.cancel()
            prefetchJob = null
            prefetchId = null
            prefetchedUrl = null
        }
        resolving = false
        reportPosition(force = true)
        loadedTrack = track
        listenReported = false
        heardMs = 0L
        lastReportedPositionMs = -1L
        introHandled = false
        outroHandled = false
        cancelFade()
        fadeLevel = 1f
        val resolve = track.resolverForLoad()
        if (resolve != null && resolvedUrl == null) {
            val alreadyResolved = prefetchedUrl?.takeIf { prefetchId == track.id }
            if (alreadyResolved != null) {
                prefetchedUrl = null
                prefetchId = null
                prefetchJob = null
                loadCurrent(autoplay, startMs, alreadyResolved)
                return
            }
            unload()
            resolving = true
            autoplayOnLoad = autoplay
            playWhenReady = autoplay
            failure = null
            status = PlayStatus.Loading
            positionMs = 0L
            durationMs = track.durationMs
            val runningPrefetch = prefetchJob?.takeIf { prefetchId == track.id && it.isActive }
            resolveJob = scope.launch {
                val url = try {
                    if (runningPrefetch != null) {
                        runningPrefetch.join()
                        prefetchJob = null
                        val ready = prefetchedUrl?.takeIf { prefetchId == track.id }
                        prefetchedUrl = null
                        prefetchId = null
                        ready ?: resolve()
                    } else {
                        resolve()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    resolving = false
                    playWhenReady = false
                    status = PlayStatus.Failed
                    failure = PlayerError(PlayerErrorKind.Source, e.message ?: "Playback failed")
                    AppLog.playbackError("无法解析播放地址：${track.title}", e)
                    onResolveFailed?.invoke(e.message)
                    return@launch
                }
                // The queue may have moved on without a new load (e.g. it was emptied).
                if (currentTrack?.id == track.id) loadCurrent(autoplayOnLoad, startMs, url)
            }
            return
        }
        autoplayOnLoad = autoplay
        playWhenReady = autoplay
        failure = null
        status = PlayStatus.Loading
        positionMs = 0L
        durationMs = track.durationMs
        lastNowPlayingSecond = -1L
        tracks = emptyList()
        bufferedMs = 0L
        buffering = false
        videoInfo = null
        subtitleDelayMs = 0L
        audioDelayMs = 0L
        loaded = false
        pendingSeekMs = null
        hasItem = true
        engine.listener = events
        engine.setSpeed(speed)
        engine.setVolume((volume * fadeLevel).coerceIn(0f, 1f))
        applyAudioOutput()
        applyPictureSettings()
        val address = resolvedUrl ?: track.url
        loadedAddress = address
        engine.load(
            PlayerMedia(
                url = track.localPath ?: address,
                headers = if (track.localPath == null) track.headers + urlHeaders(address) else track.headers,
                lanRequest = track.lanRequest,
                startMs = startMs.coerceAtLeast(0L),
                paused = !autoplay,
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                cacheKey = track.cacheKey,
                mimeType = track.mimeType,
            ),
        )
        // A fresh file may reset engine-side selections (tracks, effects); restore the settings the user has.
        applyAudioOutput()
        applyPictureSettings()
        updateNowPlaying(force = true)
        prefetchNext()
    }

    /**
     * Resolves the stream of the song that will play next while the current one is still playing. Online songs
     * (especially on iOS, where the app may be suspended as soon as the audio stops) then start without first
     * waiting for their network lookup in the background.
     */
    private fun prefetchNext() {
        val track = loadedTrack ?: currentTrack ?: return
        if (track.isVideo || track.live != null || queue.size <= 1) return
        if (playMode == QueueMode.RepeatOne) return
        if (!settings.autoPlayNext && playMode != QueueMode.RepeatAll) return
        val shuffle = if (track.isVideo) null else shuffleOrder
        val targetIndex = PlayerQueue.nextIndex(
            playMode, currentIndex, queue.size, fromEnd = true, shuffle = shuffle,
        ) ?: return
        if (targetIndex == currentIndex || targetIndex !in queue.indices) return
        val next = queue[targetIndex]
        val resolve = next.resolverForLoad()
        if (resolve == null) {
            onPrefetchNext?.invoke(next)
            return
        }
        // The same song is already prefetched or being prefetched: keep that result instead of asking again.
        if (prefetchId == next.id && (prefetchedUrl != null || prefetchJob?.isActive == true)) return
        prefetchJob?.cancel()
        prefetchedUrl = null
        prefetchId = next.id
        prefetchJob = scope.launch {
            val url = try {
                resolve()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (prefetchId == next.id) {
                prefetchedUrl = url
                prefetchJob = null
            }
        }
    }

    private fun applyAudioOutput() {
        if (capabilities.audioChannels) engine.setChannelMode(channelMode)
        if (capabilities.audioDelay) engine.setAudioDelay(audioDelayMs)
        if (capabilities.subtitleDelay) engine.setSubtitleDelay(subtitleDelayMs)
    }

    private fun applyPictureSettings() {
        if (capabilities.videoColor) engine.setVideoColor(videoColor)
        if (capabilities.subtitleStyle) engine.setSubtitleStyle(subtitleStyle)
    }

    private fun cancelFade() {
        fadeJob?.cancel()
        fadeJob = null
        fadingOut = false
    }

    private fun rampFade(target: Float) {
        fadeJob?.cancel()
        val start = fadeLevel
        fadeJob = scope.launch {
            for (step in 1..FADE_STEPS) {
                delay(FADE_STEP_MS)
                fadeLevel = start + (target - start) * step / FADE_STEPS
                engine.setVolume((volume * fadeLevel).coerceIn(0f, 1f))
            }
            fadeLevel = target
            fadeJob = null
        }
    }

    private fun fadeOutThenPause() {
        fadeJob?.cancel()
        fadingOut = true
        val start = fadeLevel
        fadeJob = scope.launch {
            for (step in 1..FADE_STEPS) {
                delay(FADE_STEP_MS)
                fadeLevel = start * (1f - step.toFloat() / FADE_STEPS)
                engine.setVolume((volume * fadeLevel).coerceIn(0f, 1f))
            }
            if (fadingOut) {
                engine.setPaused(true)
                fadingOut = false
                fadeLevel = 1f
                engine.setVolume(volume)
            }
            fadeJob = null
        }
    }

    private fun startPlaying() {
        cancelFade()
        if (fadeEnabled) {
            fadeLevel = 0f
            engine.setVolume(0f)
            engine.setPaused(false)
            rampFade(1f)
        } else {
            fadeLevel = 1f
            engine.setVolume(volume)
            engine.setPaused(false)
        }
    }

    private fun unload() {
        cancelFade()
        fadeLevel = 1f
        hasItem = false
        loaded = false
        tracks = emptyList()
        engine.stop()
    }

    fun play() {
        if (resolving) {
            autoplayOnLoad = true
            playWhenReady = true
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
        playWhenReady = true
        status = PlayStatus.Playing
        updateNowPlaying(force = true)
    }

    /** Opens the current item without starting playback (Media3's prepare). */
    fun prepare() {
        if (resolving) {
            autoplayOnLoad = false
            playWhenReady = false
            return
        }
        if (!hasItem && queue.isNotEmpty()) {
            if (currentIndex < 0) currentIndex = 0
            loadCurrent(autoplay = false)
        }
    }

    fun pause() {
        if (resolving) autoplayOnLoad = false
        val wasPlaying = status == PlayStatus.Playing || status == PlayStatus.Loading
        if (fadeEnabled && hasItem && loaded && !resolving && wasPlaying) {
            playWhenReady = false
            status = PlayStatus.Paused
            reportPosition(force = true)
            updateNowPlaying(force = true)
            fadeOutThenPause()
            return
        }
        cancelFade()
        fadeLevel = 1f
        engine.setVolume(volume)
        engine.setPaused(true)
        playWhenReady = false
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
        engine.setVolume((volume * fadeLevel).coerceIn(0f, 1f))
    }

    fun setFadeEnabled(enabled: Boolean) {
        if (fadeEnabled == enabled) return
        fadeEnabled = enabled
        if (!enabled) {
            cancelFade()
            fadeLevel = 1f
            engine.setVolume(volume)
        }
    }

    /** Starts (or restarts) the sleep timer; playback pauses when it runs out. */
    fun startSleepTimer(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        sleepTimerMinutes = minutes
        sleepRemainingMs = minutes * 60_000L
        sleepJob = scope.launch {
            val start = TimeSource.Monotonic.markNow()
            while (isActive) {
                val left = minutes * 60_000L - start.elapsedNow().inWholeMilliseconds
                if (left <= 0L) {
                    sleepRemainingMs = 0L
                    sleepTimerMinutes = 0
                    sleepJob = null
                    pause()
                    break
                }
                sleepRemainingMs = left
                delay(minOf(left, 1_000L))
            }
        }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        sleepTimerMinutes = 0
        sleepRemainingMs = 0L
    }

    fun setSkipIntroOutro(enabled: Boolean) {
        skipIntroOutro = enabled
        introHandled = false
        outroHandled = false
    }

    fun setSkipSettings(settings: SkipSettings) {
        skipSettings = settings
        introHandled = false
        outroHandled = false
    }

    /** Intro / outro windows of the current video for the skip chips; null for music, live streams or no item. */
    fun skipWindows(): SkipWindows? {
        val track = currentTrack ?: return null
        if (!track.isVideo || track.live != null) return null
        return SkipRules.windows(track, skipSettings, durationMs)
    }

    fun selectTrack(trackId: Int, subtitle: Boolean) = engine.selectTrack(trackId, subtitle)

    fun setSubtitleDelay(ms: Long) {
        subtitleDelayMs = ms
        if (capabilities.subtitleDelay) engine.setSubtitleDelay(ms)
    }

    fun setAudioDelay(ms: Long) {
        audioDelayMs = ms
        if (capabilities.audioDelay) engine.setAudioDelay(ms)
    }

    fun setChannelMode(mode: Int) {
        channelMode = mode.coerceIn(ChannelMode.AUTO, ChannelMode.MONO)
        if (capabilities.audioChannels) engine.setChannelMode(channelMode)
    }

    fun setVideoColor(color: VideoColor) {
        videoColor = color
        if (capabilities.videoColor) engine.setVideoColor(color)
    }

    fun setSubtitleStyle(style: SubtitleStyle) {
        subtitleStyle = style
        if (capabilities.subtitleStyle) engine.setSubtitleStyle(style)
    }

    /** Selects the primary and secondary subtitle tracks by [PlayerTrack.trackId]; 0 means none. */
    fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int) {
        engine.selectSubtitles(primaryTrackId, secondaryTrackId)
    }

    fun setDecoderMode(mode: Int) {
        decoderMode = mode.coerceIn(DecoderChoice.HARDWARE, DecoderChoice.SOFTWARE)
        if (capabilities.decoderChoice) engine.setDecoderMode(decoderMode)
    }

    /** Updates the "listen only" flag from the engine's track selection (Android sets the video track type disabled). */
    fun updateVideoTrackDisabled(disabled: Boolean) {
        if (videoTrackDisabled == disabled) return
        videoTrackDisabled = disabled
        onChange?.invoke()
    }

    /** Keeps the current queue item's cover in step with metadata the engine filled in after it started. */
    fun updateCurrentArtwork(artworkUrl: String?) {
        if (artworkUrl.isNullOrBlank()) return
        val track = currentTrack ?: return
        if (track.artworkUrl == artworkUrl) return
        val updated = track.copy(artworkUrl = artworkUrl)
        queue = queue.toMutableList().apply { set(currentIndex, updated) }
        if (loadedTrack?.id == updated.id) loadedTrack = updated
        onChange?.invoke()
    }

    /** Fills the current item's missing tags from ones read after it was queued. */
    fun updateCurrentTags(tags: SongTags) {
        val track = currentTrack ?: return
        val updated = track.withSongTags(track.songTags.orElse(tags))
        if (updated == track) return
        queue = queue.toMutableList().apply { set(currentIndex, updated) }
        if (loadedTrack?.id == updated.id) loadedTrack = updated
        onChange?.invoke()
    }

    fun addExternalSubtitle(url: String, language: String? = null) {
        if (capabilities.externalSubtitles) engine.addExternalSubtitle(url, language)
    }

    /** Loads the saved music or video play mode into [playMode]. */
    fun loadPlayMode(store: KeyValueStore, music: Boolean) {
        playMode = if (music) {
            PlaybackModes.readMusic(store).queueMode
        } else {
            PlaybackModes.queueMode(PlaybackModes.readVideo(store))
        }
    }

    /** Saves the current [playMode] under the music or video preference (Android's key names). */
    fun savePlayMode(store: KeyValueStore, music: Boolean) {
        if (music) {
            PlaybackModes.writeMusic(store, MusicPlayMode.fromQueueMode(playMode))
        } else {
            PlaybackModes.writeVideo(store, PlaybackModes.videoPlayMode(playMode))
        }
    }

    /**
     * Replaces the playing item, e.g. the same network song resolved at another quality. Position, play state,
     * and the rest of the queue stay as they are.
     */
    fun replaceCurrent(
        track: PlayerItem,
        positionMs: Long = this.positionMs,
        autoplay: Boolean = status == PlayStatus.Playing || status == PlayStatus.Loading,
    ) {
        if (currentIndex !in queue.indices) return
        queue = queue.toMutableList().apply { set(currentIndex, track) }
        loadCurrent(autoplay, positionMs.coerceAtLeast(0L))
    }

    /** Inserts tracks at [index] (Media3's addMediaItems); the playing item is not interrupted. */
    fun insertTracks(index: Int, tracks: List<PlayerItem>) {
        val clean = tracks.filter { it.url.isNotBlank() }
        if (clean.isEmpty()) return
        if (queue.isEmpty()) {
            queue = clean
            currentIndex = 0
            if (playMode == QueueMode.Shuffle) shuffleOrder.reset(queue.size, currentIndex)
            return
        }
        val at = index.coerceIn(0, queue.size)
        queue = queue.toMutableList().apply { addAll(at, clean) }
        if (currentIndex >= at) currentIndex += clean.size
        resetShuffleIfNeeded()
        prefetchNext()
    }

    /** Replaces one queue entry (Media3's replaceMediaItem) without touching the rest of the queue. */
    fun replaceTrackAt(index: Int, track: PlayerItem) {
        if (index !in queue.indices) return
        if (index == currentIndex) {
            replaceCurrent(track, positionMs = positionMs, autoplay = playWhenReady)
        } else {
            queue = queue.toMutableList().apply { set(index, track) }
            prefetchNext()
        }
    }

    /** Moves the range [from] until [to] to [newIndex] (Media3's moveMediaItems), keeping the playing item. */
    fun moveTracks(from: Int, to: Int, newIndex: Int) {
        if (from !in queue.indices || to <= from || to > queue.size) return
        val count = to - from
        if (newIndex !in 0..(queue.size - count) || newIndex == from) return
        val list = queue.toMutableList()
        val moved = list.subList(from, to).toList()
        list.subList(from, to).clear()
        list.addAll(newIndex, moved)
        queue = list
        val old = currentIndex
        currentIndex = when {
            old in from until to -> newIndex + (old - from)
            else -> {
                val afterRemoval = if (old < from) old else old - count
                if (afterRemoval >= newIndex) afterRemoval + count else afterRemoval
            }
        }
        resetShuffleIfNeeded()
    }

    /** Loads (or seeks within) the queue entry at [index]; Media3's seekTo(index, position). */
    fun seekToQueueIndex(index: Int, positionMs: Long = 0L, autoplay: Boolean = playWhenReady) {
        if (index !in queue.indices) return
        if (index == currentIndex) {
            if (positionMs > 0L) seekToMs(positionMs) else if (positionMs == 0L) seekToMs(0L)
            if (autoplay && status != PlayStatus.Playing) play()
            if (!autoplay && status == PlayStatus.Playing) pause()
            return
        }
        currentIndex = index
        if (playMode == QueueMode.Shuffle) shuffleOrder.reset(queue.size, currentIndex)
        loadCurrent(autoplay, positionMs.coerceAtLeast(0L))
    }

    /** Refines whether the current item is a video once the engine has read its tracks. */
    fun setCurrentTrackIsVideo(isVideo: Boolean) {
        if (currentIndex !in queue.indices) return
        val item = queue[currentIndex]
        if (item.isVideo == isVideo) return
        val updated = item.copy(isVideo = isVideo)
        queue = queue.toMutableList().apply { set(currentIndex, updated) }
        if (loadedTrack?.id == updated.id) loadedTrack = updated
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
        // Music shuffle keeps a permutation (every song once); a video playlist picks a random other video, as on Android.
        val shuffle = if (loadedTrack?.isVideo == true) null else shuffleOrder
        val target = PlayerQueue.previousIndex(playMode, currentIndex, queue.size, shuffle)
        if (target != currentIndex && target in queue.indices) {
            currentIndex = target
            loadCurrent(autoplay = true, startMs = startMsFor(queue.getOrNull(target)))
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
                playWhenReady = true
                status = PlayStatus.Playing
            } else if (playMode == QueueMode.RepeatAll) {
                seekToMs(0L)
                startPlaying()
                playWhenReady = true
                status = PlayStatus.Playing
            } else {
                playWhenReady = false
                status = PlayStatus.Ended
                reportPosition(force = true)
                updateNowPlaying(force = true)
            }
            return
        }
        // A video in "stop after playing" mode ends after the current item; the next item is still reachable by hand.
        if (fromEnd && playMode == QueueMode.Sequential && loadedTrack?.isVideo == true) {
            playWhenReady = false
            status = PlayStatus.Ended
            reportPosition(force = true)
            updateNowPlaying(force = true)
            return
        }
        val shuffle = if (loadedTrack?.isVideo == true) null else shuffleOrder
        val target = PlayerQueue.nextIndex(playMode, currentIndex, queue.size, fromEnd, shuffle)
        if (target == null || target !in queue.indices) {
            playWhenReady = false
            status = PlayStatus.Ended
            reportPosition(force = true)
            updateNowPlaying(force = true)
            return
        }
        currentIndex = target
        loadCurrent(autoplay = true, startMs = startMsFor(queue.getOrNull(target)))
    }

    private fun handleEnded() {
        if (status == PlayStatus.Ended || status == PlayStatus.Idle) return
        // A repeating track starts a fresh listen round.
        listenReported = false
        heardMs = 0L
        if (playMode == QueueMode.RepeatOne || (queue.size == 1 && loadedTrack?.isVideo == true && settings.loopVideo)) {
            seekToMs(0L)
            startPlaying()
            playWhenReady = true
            status = PlayStatus.Playing
            return
        }
        if (!settings.autoPlayNext && queue.size > 1 && playMode != QueueMode.RepeatAll) {
            playWhenReady = false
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
        resetShuffleIfNeeded()
        prefetchNext()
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
        resetShuffleIfNeeded()
        if (old in indices) loadCurrent(autoplay = keepPlaying)
        prefetchNext()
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
        resetShuffleIfNeeded()
        prefetchNext()
    }

    fun stop() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchId = null
        prefetchedUrl = null
        resolving = false
        reportPosition(force = true)
        loadedTrack = null
        unload()
        playWhenReady = false
        status = PlayStatus.Idle
        positionMs = 0L
        durationMs = 0L
        failure = null
        buffering = false
        bufferedMs = 0L
        system.clearNowPlaying()
    }

    /** Empties the queue as well as stopping (Media3's setMediaItems(empty)). */
    fun clearQueue() {
        stop()
        queue = emptyList()
        currentIndex = -1
        loadedTrack = null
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
            reportPosition(force = false)
            updateNowPlaying(force = false)
            applyAutoSkip(ms)
        }

        override fun onDuration(ms: Long) {
            if (ms > 0L) durationMs = ms
        }

        override fun onBuffered(ms: Long) {
            bufferedMs = ms
            onChange?.invoke()
        }

        override fun onVideoInfo(width: Int, height: Int, codec: String?, dolbyVision: Boolean, atmos: Boolean) {
            videoInfo = VideoInfo(width, height, codec, dolbyVision, atmos)
        }

        override fun onState(paused: Boolean, buffering: Boolean) {
            this@PlayerController.buffering = buffering && !paused &&
                status != PlayStatus.Idle && status != PlayStatus.Ended && status != PlayStatus.Failed
            if (fadingOut) return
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
            onChange?.invoke()
        }

        override fun onEnded() = handleEnded()

        override fun onError(error: PlayerError) {
            hasItem = false
            loaded = false
            buffering = false
            playWhenReady = false
            status = PlayStatus.Failed
            failure = error
            val failed = loadedTrack ?: currentTrack
            AppLog.playback(
                "播放失败：${failed?.title ?: "未知曲目"}",
                "类型：${error.kind}，${error.message}" + (failed?.url?.let { "\n地址：$it" } ?: ""),
            )
            onChange?.invoke()
            onPlaybackFailed?.invoke(loadedTrack ?: currentTrack, error)
        }

        override fun onTracks(tracks: List<PlayerTrack>) {
            this@PlayerController.tracks = tracks
            onChange?.invoke()
        }

        override fun onSongTags(tags: SongTags) {
            // Not while another song is being resolved: the tags would be those of the one before.
            if (resolving || loadedTrack?.id != currentTrack?.id) return
            updateCurrentTags(tags)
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
            track.title, track.artist.orEmpty(), track.album, track.artworkUrl, track.localPath, durationMs, positionMs,
            if (status == PlayStatus.Playing) speed else 0f,
        )
        onChange?.invoke()
    }

    fun release() {
        cancelSleepTimer()
        cancelFade()
        listenClockJob?.cancel()
        listenClockJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchId = null
        prefetchedUrl = null
        unload()
        engine.listener = null
    }

    private fun resetShuffleIfNeeded() {
        if (playMode == QueueMode.Shuffle && currentIndex in queue.indices) {
            shuffleOrder.reset(queue.size, currentIndex)
        }
    }

    /** Automatic intro / outro skipping, once per item, with the same rules as Android's video player. */
    private fun applyAutoSkip(ms: Long) {
        if (!skipIntroOutro) return
        val track = loadedTrack ?: return
        if (!track.isVideo || track.live != null) return
        if (durationMs <= 0L || status == PlayStatus.Idle || status == PlayStatus.Ended || status == PlayStatus.Failed) {
            return
        }
        val windows = SkipRules.windows(track, skipSettings, durationMs)
        if (!introHandled) {
            if (windows.introEndMs > 0L) {
                if (ms >= windows.introEndMs) {
                    introHandled = true
                } else if (ms >= windows.introStartMs) {
                    introHandled = true
                    seekToMs(windows.introEndMs)
                    return
                }
            } else {
                introHandled = true
            }
        }
        val outroAt = windows.outroAtMs
        if (!outroHandled && outroAt != null && ms >= outroAt) {
            outroHandled = true
            advance(fromEnd = true)
        }
    }

    private companion object {
        const val FADE_STEPS = 15
        const val FADE_STEP_MS = 20L
        private const val LISTEN_TICK_MS = 500L
    }
}
