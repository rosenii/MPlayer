package com.rosenii.player.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.network.LazySong
import kotlin.concurrent.thread

/** mpv build: all video and music play on libmpv. */
object VideoBackend {
    const val musicOnMpv = true

    var mpvActive by mutableStateOf(false)
        internal set

    private var engine: ThreadedMpvEngine? = null

    // Kept because the service reads the settings before it creates the engine.
    private var effects = DspParams()
    private var replayGain = false
    private var sampleRate = 0
    private var outputDevice = -1
    private var audioFocus = true

    /** What this build's libmpv can do; the settings pages leave the rest out. */
    const val audioEffectsSupported = true
    const val usbExclusiveSupported = true
    /** mpv's outputs are given an audio session ([MpvCore.audioSession]). */
    const val systemEqualizerSupported = true

    /** The audio output settings Media3 handles in its own player. Main thread. */
    fun setAudioOutput(sampleRate: Int, outputDevice: Int, audioFocus: Boolean) {
        this.sampleRate = sampleRate
        this.outputDevice = outputDevice
        this.audioFocus = audioFocus
        engine?.setAudioOutput(sampleRate, outputDevice, audioFocus)
    }

    fun setAudioEffects(params: DspParams, replayGain: Boolean) {
        effects = params
        this.replayGain = replayGain
        engine?.setAudioEffects(params, replayGain)
    }

    private var usb: UsbExclusiveSettings? = null

    /** USB exclusive output; null = off. Main thread. */
    fun setUsbExclusive(settings: UsbExclusiveSettings?) {
        usb = settings
        engine?.setUsbExclusive(settings)
    }

    fun liftSubtitles(fraction: Float) {
        engine?.setSubtitleLift(fraction)
    }

    fun createEngine(context: Context, isVideo: () -> Boolean): PlayerEngine {
        val app = context.applicationContext
        MpvUserConfig.load(SharedPreferencesStore(app.getSharedPreferences("settings", Context.MODE_PRIVATE)))
        val backend = AndroidMpvBackend(app)
        val threaded = ThreadedMpvEngine(backend, isVideo)
        backend.expectsVideo = { threaded.video }
        engine = threaded
        threaded.setAudioEffects(effects, replayGain)
        threaded.setAudioOutput(sampleRate, outputDevice, audioFocus)
        threaded.setUsbExclusive(usb)
        // Loading the libraries and initialising mpv happen now, on its thread, not when the first file is opened.
        threaded.prepare()
        return MpvPlayback(app, threaded, isVideo)
    }

    /** "Listen only" needs nothing here: the page removes the surface and the controller keeps the state. */
    fun setVideoDisabled(@Suppress("UNUSED_PARAMETER") disabled: Boolean) = Unit

    /** [texture] follows the "video rendering" setting: a TextureView, otherwise a SurfaceView. */
    @Composable
    fun Surface(modifier: Modifier, texture: Boolean) {
        // The factory runs once per view, so another setting needs another view.
        key(texture) {
            AndroidView(
                modifier = modifier,
                factory = { context -> if (texture) mpvTextureView(context) else mpvSurfaceView(context) },
            )
        }
    }

    private fun mpvSurfaceView(context: Context) = SurfaceView(context).apply {
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = MpvCore.attach(holder.surface)

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                MpvCore.resize(width, height)

            // The system takes the surface back as soon as this returns, so mpv has to let go of it first.
            override fun surfaceDestroyed(holder: SurfaceHolder) = MpvCore.detachAndWait(holder.surface)
        })
    }

    // Its texture dies when the app says so: nothing has to wait for mpv on the main thread.
    private fun mpvTextureView(context: Context) = TextureView(context).apply {
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            private var surface: android.view.Surface? = null

            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                surface = android.view.Surface(texture).also(MpvCore::attach)
                MpvCore.resize(width, height)
            }

            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) =
                MpvCore.resize(width, height)

            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                val old = surface ?: return true
                surface = null
                MpvCore.detach(old) {
                    old.release()
                    texture.release()
                }
                return false // released above, once mpv is done with it
            }

            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
        }
    }
}

private const val SPINNER_DELAY_MS = 500L

/** [MpvEngineCore] as seen from the main thread: every call is queued, in order, on [MpvCore.thread]. */
private class ThreadedMpvEngine(
    private val backend: AndroidMpvBackend,
    private val isVideo: () -> Boolean,
) : PlayerEngine {
    private val core = backend.core
    // Main thread: whether playback is wanted, for taking audio focus when its switch is turned back on.
    private var playing = false

    fun setAudioOutput(sampleRate: Int, outputDevice: Int, audioFocus: Boolean) {
        backend.setAudioFocus(audioFocus, playing)
        onMpv {
            setAudioSampleRate(sampleRate)
            backend.setOutputDevice(outputDevice)
        }
    }
    /** Whether the item being loaded is a video, read on the main thread for the mpv thread. */
    @Volatile
    var video = true
        private set

    // Only touched on the main thread, where the core delivers its events.
    private val main = Handler(Looper.getMainLooper())
    private var spinner: Runnable? = null
    private var source: PlayerEngineListener? = null

    override var listener: PlayerEngineListener? = null
        set(value) {
            if (value === source) return
            cancelSpinner()
            source = value
            field = value?.let(::delayingBuffering)
            core.listener = field
        }

    private fun cancelSpinner() {
        spinner?.let(main::removeCallbacks)
        spinner = null
    }

    /** A quick seek or cache refill shows no loading indicator; only one that lasts does. */
    private fun delayingBuffering(target: PlayerEngineListener) = object : PlayerEngineListener by target {
        override fun onState(paused: Boolean, buffering: Boolean) {
            cancelSpinner()
            target.onState(paused, false)
            if (buffering) spinner = Runnable { target.onState(paused, true) }.also { main.postDelayed(it, SPINNER_DELAY_MS) }
        }
    }
    override val capabilities: PlayerCapabilities get() = core.capabilities

    private fun onMpv(block: MpvEngineCore.() -> Unit) {
        MpvCore.thread.post { core.block() }
    }

    override fun load(media: PlayerMedia) {
        cancelSpinner()
        video = isVideo()
        playing = !media.paused
        val ticket = core.invalidate()
        MpvCore.mark("load")
        onMpv { load(media, ticket) }
    }

    override fun stop() {
        cancelSpinner()
        playing = false
        core.invalidate()
        onMpv { stop() }
    }

    // A failure here is reported by the first load, which tries again.
    fun prepare() {
        onMpv { runCatching { prepare() } }
    }

    fun setUsbExclusive(settings: UsbExclusiveSettings?) = onMpv { backend.setUsbExclusive(settings) }
    fun setSubtitleLift(fraction: Float) = onMpv { setSubtitleLift(fraction) }
    fun setAudioEffects(params: DspParams, replayGain: Boolean) = onMpv { setAudioEffects(params, replayGain) }
    override fun setPaused(paused: Boolean) {
        playing = !paused
        onMpv { setPaused(paused) }
    }
    override fun seek(ms: Long) = onMpv { seek(ms) }
    override fun setSpeed(speed: Float) = onMpv { setSpeed(speed) }
    override fun setVolume(volume: Float) = onMpv { setVolume(volume) }
    override fun setAudioDelay(ms: Long) = onMpv { setAudioDelay(ms) }
    override fun setChannelMode(mode: Int) = onMpv { setChannelMode(mode) }
    override fun setDecoderMode(mode: Int) = onMpv { setDecoderMode(mode) }
    override fun setSubtitleDelay(ms: Long) = onMpv { setSubtitleDelay(ms) }
    override fun setVideoColor(color: VideoColor) = onMpv { setVideoColor(color) }
    override fun setSubtitleStyle(style: SubtitleStyle) = onMpv { setSubtitleStyle(style) }
    override fun selectTrack(trackId: Int, subtitle: Boolean) = onMpv { selectTrack(trackId, subtitle) }
    override fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int) =
        onMpv { selectSubtitles(primaryTrackId, secondaryTrackId) }
    override fun addExternalSubtitle(url: String, language: String?) = onMpv { addExternalSubtitle(url, language) }
}

/**
 * Everything plays on mpv. A placeholder song is resolved to its stream address first, and the CPU and Wi-Fi are kept
 * awake while music plays.
 */
private class MpvPlayback(
    private val context: Context,
    private val mpv: PlayerEngine,
    private val isVideo: () -> Boolean,
) : PlayerEngine {
    private val main = Handler(Looper.getMainLooper())
    /** An online song whose stream address is still being looked up. */
    private var pending: PlayerMedia? = null
    private var generation = 0
    private var playingMusic = false

    // mpv does not keep the CPU and Wi-Fi awake by itself.
    private val wakeLock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MPlayer:mpv").apply { setReferenceCounted(false) }
    @Suppress("DEPRECATION")
    private val wifiLock = (context.getSystemService(Context.WIFI_SERVICE) as WifiManager)
        .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MPlayer:mpv").apply { setReferenceCounted(false) }

    private fun keepAwake(on: Boolean) {
        if (on) {
            wakeLock.acquire()
            wifiLock.acquire()
        } else {
            if (wakeLock.isHeld) wakeLock.release()
            if (wifiLock.isHeld) wifiLock.release()
        }
    }

    private var forwarder: PlayerEngineListener? = null

    override var listener: PlayerEngineListener? = null
        set(value) {
            field = value
            // Released before the controller hears of the end, as it may load the next song at once.
            forwarder = value?.let { target ->
                object : PlayerEngineListener by target {
                    override fun onEnded() {
                        keepAwake(false)
                        target.onEnded()
                    }

                    override fun onError(error: PlayerError) {
                        keepAwake(false)
                        target.onError(error)
                    }
                }
            }
            if (pending == null) mpv.listener = forwarder
        }

    override val capabilities = PlayerCapabilities(
        audioDelay = true,
        audioChannels = true,
        videoColor = true,
        subtitleStyle = true,
        subtitleDelay = true,
        secondarySubtitles = true,
        externalSubtitles = true,
        decoderChoice = true,
    )

    override fun load(media: PlayerMedia) {
        generation++
        pending = null
        if (LazySong.isLazy(media.url)) resolveThenOpen(media) else open(media)
    }

    /** mpv needs the real address up front. */
    private fun resolveThenOpen(media: PlayerMedia) {
        mpv.listener = null
        mpv.stop()
        pending = media
        keepAwake(!media.paused)
        val ticket = generation
        thread(name = "mpv-resolve") {
            val result = runCatching { LazySong.resolveBlocking(context, media.url) }
            main.post {
                val wanted = pending
                if (ticket != generation || wanted == null) return@post
                pending = null
                result.onSuccess { open(wanted.copy(url = it)) }
                    .onFailure {
                        keepAwake(false)
                        listener?.onError(PlayerError(PlayerErrorKind.Source, it.message ?: "解析失败"))
                    }
            }
        }
    }

    private fun open(media: PlayerMedia) {
        VideoBackend.mpvActive = true
        playingMusic = !isVideo()
        keepAwake(playingMusic && !media.paused)
        mpv.listener = forwarder
        mpv.load(media)
    }

    override fun stop() {
        generation++
        pending = null
        keepAwake(false)
        mpv.stop()
    }

    override fun setPaused(paused: Boolean) {
        val waiting = pending
        if (waiting != null) {
            pending = waiting.copy(paused = paused)
            keepAwake(!paused)
            return
        }
        keepAwake(playingMusic && !paused)
        mpv.setPaused(paused)
    }

    override fun seek(ms: Long) {
        val waiting = pending
        if (waiting != null) pending = waiting.copy(startMs = ms) else mpv.seek(ms)
    }

    override fun setSpeed(speed: Float) = mpv.setSpeed(speed)
    override fun setVolume(volume: Float) = mpv.setVolume(volume)
    override fun setAudioDelay(ms: Long) = mpv.setAudioDelay(ms)
    override fun setChannelMode(mode: Int) = mpv.setChannelMode(mode)
    override fun setDecoderMode(mode: Int) = mpv.setDecoderMode(mode)
    override fun setSubtitleDelay(ms: Long) = mpv.setSubtitleDelay(ms)
    override fun setVideoColor(color: VideoColor) = mpv.setVideoColor(color)
    override fun setSubtitleStyle(style: SubtitleStyle) = mpv.setSubtitleStyle(style)
    override fun selectTrack(trackId: Int, subtitle: Boolean) = mpv.selectTrack(trackId, subtitle)
    override fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int) =
        mpv.selectSubtitles(primaryTrackId, secondaryTrackId)
    override fun addExternalSubtitle(url: String, language: String?) = mpv.addExternalSubtitle(url, language)
}
