package com.rosenii.player.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.rosenii.player.network.LazySong
import com.rosenii.player.network.NetworkAuthRegistry
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.concurrent.thread

/** mpv build: video and music go to libmpv; [RoutingEngine] says what still needs Media3. */
object VideoBackend {
    const val musicOnMpv = true

    var mpvActive by mutableStateOf(false)
        internal set

    private var engine: ThreadedMpvEngine? = null

    fun liftSubtitles(fraction: Float) {
        engine?.setSubtitleLift(fraction)
    }

    fun wrap(
        context: Context,
        base: PlayerEngine,
        isVideo: () -> Boolean,
        musicNeedsMedia3: (PlayerMedia) -> Boolean,
    ): PlayerEngine {
        val app = context.applicationContext
        val backend = AndroidMpvBackend(app)
        val threaded = ThreadedMpvEngine(backend.core, isVideo)
        backend.expectsVideo = { threaded.video }
        engine = threaded
        // Loading the libraries and initialising mpv happen now, on its thread, not when the first file is opened.
        threaded.prepare()
        return RoutingEngine(app, base, threaded, isVideo, musicNeedsMedia3)
    }

    @Composable
    fun Surface(modifier: Modifier) {
        // A TextureView, not a SurfaceView: the app decides when its texture dies, so nothing has to wait for
        // mpv on the main thread, and the picture follows the page transition.
        AndroidView(
            modifier = modifier,
            factory = { context ->
                TextureView(context).apply {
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
            },
        )
    }
}

/** [MpvEngineCore] as seen from the main thread: every call is queued, in order, on [MpvCore.thread]. */
private class ThreadedMpvEngine(
    private val core: MpvEngineCore,
    private val isVideo: () -> Boolean,
) : PlayerEngine {
    /** Whether the item being loaded is a video, read on the main thread for the mpv thread. */
    @Volatile
    var video = true
        private set

    override var listener: PlayerEngineListener?
        get() = core.listener
        set(value) {
            core.listener = value
        }
    override val capabilities: PlayerCapabilities get() = core.capabilities

    private fun onMpv(block: MpvEngineCore.() -> Unit) {
        MpvCore.thread.post { core.block() }
    }

    override fun load(media: PlayerMedia) {
        video = isVideo()
        val ticket = core.invalidate()
        onMpv { load(media, ticket) }
    }

    override fun stop() {
        core.invalidate()
        onMpv { stop() }
    }

    // A failure here is reported by the first load, which tries again.
    fun prepare() {
        onMpv { runCatching { prepare() } }
    }

    fun setSubtitleLift(fraction: Float) = onMpv { setSubtitleLift(fraction) }
    override fun setPaused(paused: Boolean) = onMpv { setPaused(paused) }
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

/** Picks the engine per item. SMB / FTP need Media3's data sources, so they never reach mpv. */
private class RoutingEngine(
    private val context: Context,
    private val base: PlayerEngine,
    private val mpv: PlayerEngine,
    private val isVideo: () -> Boolean,
    private val musicNeedsMedia3: (PlayerMedia) -> Boolean,
) : PlayerEngine {
    private var active = base
    private val main = Handler(Looper.getMainLooper())
    /** An online song whose stream address is still being looked up for mpv. */
    private var pending: PlayerMedia? = null
    private var generation = 0
    private var musicOnMpv = false

    // ExoPlayer keeps the CPU and Wi-Fi awake by itself; for music on mpv that is done here.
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
            if (pending == null) active.listener = forwarder
        }

    // Read through a getter: mpv can delay subtitles, Media3 cannot.
    override val capabilities: PlayerCapabilities
        get() = if (VideoBackend.mpvActive) base.capabilities.copy(subtitleDelay = true) else base.capabilities

    override fun load(media: PlayerMedia) {
        generation++
        pending = null
        if (!isVideo() && LazySong.isLazy(media.url) && !musicNeedsMedia3(media)) resolveThenOpen(media) else open(media)
    }

    /** Media3 resolves placeholders in its data source; mpv needs the real address up front. */
    private fun resolveThenOpen(media: PlayerMedia) {
        active.listener = null
        active.stop()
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
        val video = isVideo()
        val scheme = media.url.substringBefore("://", "").lowercase()
        val supported = media.lanRequest == null &&
            (media.url.startsWith("/") || scheme in setOf("http", "https", "file", "content"))
        val needsOkHttp = media.url.toHttpUrlOrNull()?.let {
            NetworkAuthRegistry.credentialsFor(it) != null || NetworkAuthRegistry.trustedCertFor(it).isNotEmpty()
        } == true
        val next = if (supported && !needsOkHttp && (video || !musicNeedsMedia3(media))) mpv else base
        if (next !== active) {
            active.listener = null
            active.stop()
            active = next
        }
        VideoBackend.mpvActive = next === mpv
        musicOnMpv = next === mpv && !video
        keepAwake(musicOnMpv && !media.paused)
        active.listener = forwarder
        active.load(media)
    }

    override fun stop() {
        generation++
        pending = null
        keepAwake(false)
        active.stop()
    }

    override fun setPaused(paused: Boolean) {
        val waiting = pending
        if (waiting != null) {
            pending = waiting.copy(paused = paused)
            keepAwake(!paused)
            return
        }
        keepAwake(musicOnMpv && !paused)
        active.setPaused(paused)
    }

    override fun seek(ms: Long) {
        val waiting = pending
        if (waiting != null) pending = waiting.copy(startMs = ms) else active.seek(ms)
    }

    // Settings go to both, so they survive a switch of engine.
    private fun both(block: PlayerEngine.() -> Unit) {
        base.block()
        mpv.block()
    }
    override fun setSpeed(speed: Float) = both { setSpeed(speed) }
    override fun setVolume(volume: Float) = both { setVolume(volume) }
    override fun setAudioDelay(ms: Long) = both { setAudioDelay(ms) }
    override fun setChannelMode(mode: Int) = both { setChannelMode(mode) }
    override fun setDecoderMode(mode: Int) = both { setDecoderMode(mode) }
    override fun setSubtitleDelay(ms: Long) = both { setSubtitleDelay(ms) }
    override fun setVideoColor(color: VideoColor) = both { setVideoColor(color) }
    override fun setSubtitleStyle(style: SubtitleStyle) = both { setSubtitleStyle(style) }
    override fun selectTrack(trackId: Int, subtitle: Boolean) = active.selectTrack(trackId, subtitle)
    override fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int) =
        active.selectSubtitles(primaryTrackId, secondaryTrackId)
    override fun addExternalSubtitle(url: String, language: String?) = active.addExternalSubtitle(url, language)
}
