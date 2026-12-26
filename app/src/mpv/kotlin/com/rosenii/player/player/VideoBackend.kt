package com.rosenii.player.player

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.rosenii.player.network.NetworkAuthRegistry
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.concurrent.thread

/** mpv build: video items go to libmpv, everything else stays on Media3. */
object VideoBackend {
    var mpvActive by mutableStateOf(false)
        internal set

    private var engine: MpvEngineCore? = null

    fun liftSubtitles(fraction: Float) {
        engine?.setSubtitleLift(fraction)
    }

    fun wrap(context: Context, base: PlayerEngine, isVideo: () -> Boolean): PlayerEngine =
        RoutingEngine(base, AndroidMpvBackend(context.applicationContext).core.also { engine = it }, isVideo).also {
            // Loading the native libraries is the slow part of the first video; do it off the main thread.
            thread(name = "mpv-preload") { runCatching { Class.forName("dev.jdtech.mpv.MPVLib") } }
        }

    @Composable
    fun Surface(modifier: Modifier) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                SurfaceView(context).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = MpvCore.attach(holder.surface)
                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                            MpvCore.resize(width, height)
                        override fun surfaceDestroyed(holder: SurfaceHolder) = MpvCore.detach()
                    })
                }
            },
        )
    }
}

/** Picks the engine per item. SMB / FTP need Media3's data sources, so they never reach mpv. */
private class RoutingEngine(
    private val base: PlayerEngine,
    private val mpv: PlayerEngine,
    private val isVideo: () -> Boolean,
) : PlayerEngine {
    private var active = base

    override var listener: PlayerEngineListener? = null
        set(value) {
            field = value
            active.listener = value
        }
    // Read through a getter: mpv can delay subtitles, Media3 cannot.
    override val capabilities: PlayerCapabilities
        get() = if (VideoBackend.mpvActive) base.capabilities.copy(subtitleDelay = true) else base.capabilities

    override fun load(media: PlayerMedia) {
        val scheme = media.url.substringBefore("://", "").lowercase()
        val supported = media.lanRequest == null &&
            (media.url.startsWith("/") || scheme in setOf("http", "https", "file", "content"))
        val needsOkHttp = media.url.toHttpUrlOrNull()?.let {
            NetworkAuthRegistry.credentialsFor(it) != null || NetworkAuthRegistry.trustedCertFor(it).isNotEmpty()
        } == true
        val next = if (isVideo() && supported && !needsOkHttp) mpv else base
        if (next !== active) {
            active.listener = null
            active.stop()
            active = next
        }
        VideoBackend.mpvActive = next === mpv
        active.listener = listener
        active.load(media)
    }

    override fun stop() = active.stop()
    override fun setPaused(paused: Boolean) = active.setPaused(paused)
    override fun seek(ms: Long) = active.seek(ms)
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
