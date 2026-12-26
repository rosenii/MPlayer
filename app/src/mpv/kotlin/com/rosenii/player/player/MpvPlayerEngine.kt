package com.rosenii.player.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.core.content.ContextCompat
import com.rosenii.player.AppLog
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.PlayHeaders
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MPVLib.MpvEvent
import dev.jdtech.mpv.MPVLib.MpvFormat
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File

// Same as PlaybackService's: many VOD / CDN hosts refuse a player's own User-Agent.
private const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

/** The one mpv instance of the process. */
internal object MpvCore {
    var lib: MPVLib? = null
        private set

    fun get(context: Context): MPVLib? {
        lib?.let { return it }
        val mpv = MPVLib.create(context) ?: return null
        val ca = File(context.filesDir, "cacert.pem")
        context.assets.open("cacert.pem").use { input -> ca.outputStream().use { input.copyTo(it) } }
        mapOf(
            "config" to "no",
            // Cheaper scalers and a kept shader cache: the first frame appears sooner.
            "profile" to "fast",
            "gpu-shader-cache-dir" to context.cacheDir.absolutePath,
            "vo" to "null",
            "gpu-context" to "android",
            "opengl-es" to "yes",
            "hwdec" to "mediacodec,mediacodec-copy",
            "ao" to "audiotrack,opensles",
            "idle" to "yes",
            "keep-open" to "yes",
            "force-window" to "no",
            "tls-verify" to "yes",
            "tls-ca-file" to ca.absolutePath,
            "demuxer-max-bytes" to "64MiB",
            "demuxer-max-back-bytes" to "32MiB",
        ).forEach { (name, value) -> mpv.setOptionString(name, value) }
        mpv.init()
        lib = mpv
        return mpv
    }

    private var surface: Surface? = null
    val hasSurface: Boolean get() = surface != null
    var onSurface: (() -> Unit)? = null

    fun attach(value: Surface) {
        surface = value
        val mpv = lib ?: return
        mpv.attachSurface(value)
        mpv.setOptionString("force-window", "yes")
        mpv.setPropertyString("vo", "gpu")
        onSurface?.invoke()
    }

    fun resize(width: Int, height: Int) {
        lib?.setPropertyString("android-surface-size", "${width}x$height")
    }

    fun detach() {
        surface = null
        val mpv = lib ?: return
        mpv.setPropertyString("vo", "null")
        mpv.setOptionString("force-window", "no")
        mpv.detachSurface()
    }

    /** The view can be created before the first load created mpv. */
    fun reattach() {
        surface?.let(::attach)
    }
}

class MpvPlayerEngine(private val context: Context) : PlayerEngine, MPVLib.EventObserver {
    override var listener: PlayerEngineListener? = null
    override val capabilities = PlayerCapabilities(externalSubtitles = true, subtitleDelay = true)

    private val main = Handler(Looper.getMainLooper())
    private var observing = false
    private var pendingOpen: Runnable? = null
    @Volatile
    private var lastError: String? = null
    private var opening = false
    private var paused = false
    private var buffering = false
    private var speed = 1f
    private var volume = 1f
    private var audioDelayMs = 0L
    private var decoderMode = 0
    private var contentFd: android.os.ParcelFileDescriptor? = null
    /** Index + 1 is the shared trackId; the pair is mpv's (type, id). */
    private var tracks: List<Pair<String, Int>> = emptyList()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var hasFocus = false
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build(),
        )
        .setOnAudioFocusChangeListener({ change ->
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> listener?.onInterruption(false, true)
                AudioManager.AUDIOFOCUS_LOSS -> {
                    listener?.onInterruption(true, false)
                    hasFocus = false // request again on the next play
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> listener?.onInterruption(true, false)
            }
        }, main)
        .build()
    private var noisyRegistered = false
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            listener?.onOutputLost()
        }
    }

    private fun focus(want: Boolean) {
        if (want && !hasFocus) {
            hasFocus = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else if (!want && hasFocus) {
            audioManager.abandonAudioFocusRequest(focusRequest)
            hasFocus = false
        }
        if (want && !noisyRegistered) {
            ContextCompat.registerReceiver(
                context, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyRegistered = true
        } else if (!want && noisyRegistered) {
            context.unregisterReceiver(noisy)
            noisyRegistered = false
        }
    }

    private fun core(): MPVLib? {
        val mpv = MpvCore.get(context) ?: return null
        if (!observing) {
            observing = true
            mpv.addObserver(this)
            mpv.addLogObserver(object : MPVLib.LogObserver {
                override fun logMessage(prefix: String, level: Int, text: String) {
                    if (level <= MPVLib.MpvLogLevel.MPV_LOG_LEVEL_ERROR) {
                        // Never keep the token in a message that is shown or logged.
                        lastError = "$prefix: ${text.trim()}".replace(Regex("api_key=[^&\\s]+"), "api_key=***")
                    }
                }
            })
            listOf("time-pos", "duration", "demuxer-cache-time").forEach {
                mpv.observeProperty(it, MpvFormat.MPV_FORMAT_DOUBLE)
            }
            listOf("pause", "paused-for-cache", "eof-reached").forEach {
                mpv.observeProperty(it, MpvFormat.MPV_FORMAT_FLAG)
            }
            mpv.observeProperty("dwidth", MpvFormat.MPV_FORMAT_INT64)
            mpv.observeProperty("track-list", MpvFormat.MPV_FORMAT_NONE)
            MpvCore.reattach()
        }
        return mpv
    }

    override fun load(media: PlayerMedia) {
        val mpv = core()
        if (mpv == null) {
            listener?.onError(PlayerError(PlayerErrorKind.EngineUnavailable, "mpv init failed"))
            return
        }
        cancelPendingOpen()
        closeFd()
        var source = media.url
        val headers = LinkedHashMap<String, String>()
        var userAgent = USER_AGENT
        source.toHttpUrlOrNull()?.let { http ->
            // What OkHttp's interceptors add for Media3. The Emby token goes into the query, not a header,
            // so it is not forwarded if the server redirects to another host.
            NetworkAuthRegistry.embyTokenFor(http)?.let { token ->
                source = http.newBuilder().setQueryParameter("api_key", token).build().toString()
            }
            headers.putAll(PlayHeaders.headersFor(http.host))
        }
        media.headers.forEach { headers[it.substringBefore(':').trim()] = it.substringAfter(':').trim() }
        headers.keys.firstOrNull { it.equals("User-Agent", true) }?.let { userAgent = headers.remove(it)!! }
        val url = if (media.url.startsWith("content://")) {
            val fd = runCatching { context.contentResolver.openFileDescriptor(Uri.parse(media.url), "r") }.getOrNull()
            if (fd == null) {
                listener?.onError(PlayerError(PlayerErrorKind.Source, "无法打开文件"))
                return
            }
            contentFd = fd
            "fd://${fd.fd}"
        } else {
            source
        }
        mpv.setPropertyString("user-agent", userAgent)
        mpv.command(arrayOf("change-list", "http-header-fields", "clr", ""))
        headers.forEach { (name, value) ->
            mpv.command(arrayOf("change-list", "http-header-fields", "append", "$name: $value"))
        }
        mpv.setPropertyString("start", if (media.startMs > 0) (media.startMs / 1000.0).toString() else "none")
        mpv.setPropertyString("aid", "auto")
        mpv.setPropertyString("sid", "auto")
        mpv.setPropertyString("secondary-sid", "no")
        setSpeed(speed)
        setVolume(volume)
        setAudioDelay(audioDelayMs)
        setDecoderMode(decoderMode)
        setPaused(media.paused)
        lastError = null
        val open = Runnable {
            cancelPendingOpen()
            mpv.command(arrayOf("loadfile", url, "replace"))
        }
        if (MpvCore.hasSurface) {
            open.run()
        } else {
            // Wait for the video page's surface; without one (background playback) open anyway.
            pendingOpen = open
            MpvCore.onSurface = { open.run() }
            main.postDelayed(open, 700L)
        }
    }

    private fun cancelPendingOpen() {
        pendingOpen?.let(main::removeCallbacks)
        pendingOpen = null
        MpvCore.onSurface = null
    }

    override fun stop() {
        cancelPendingOpen()
        MpvCore.lib?.command(arrayOf("stop"))
        focus(false)
        closeFd()
    }

    private fun closeFd() {
        runCatching { contentFd?.close() }
        contentFd = null
    }

    override fun setPaused(paused: Boolean) {
        this.paused = paused
        if (!paused) focus(true)
        MpvCore.lib?.setPropertyBoolean("pause", paused)
    }

    override fun seek(ms: Long) {
        MpvCore.lib?.command(arrayOf("seek", (ms / 1000.0).toString(), "absolute"))
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        MpvCore.lib?.setPropertyDouble("speed", speed.toDouble())
    }

    override fun setVolume(volume: Float) {
        this.volume = volume
        MpvCore.lib?.setPropertyDouble("volume", volume * 100.0)
    }

    override fun setAudioDelay(ms: Long) {
        audioDelayMs = ms
        MpvCore.lib?.setPropertyDouble("audio-delay", ms / 1000.0)
    }

    override fun setSubtitleDelay(ms: Long) {
        MpvCore.lib?.setPropertyDouble("sub-delay", ms / 1000.0)
    }

    override fun setChannelMode(mode: Int) {
        MpvCore.lib?.setPropertyString(
            "audio-channels",
            when (mode) {
                ChannelMode.STEREO -> "stereo"
                ChannelMode.MONO -> "mono"
                else -> "auto-safe"
            },
        )
    }

    override fun setDecoderMode(mode: Int) {
        decoderMode = mode
        MpvCore.lib?.setPropertyString("hwdec", if (mode == DecoderChoice.HARDWARE) "mediacodec,mediacodec-copy" else "no")
    }

    override fun selectTrack(trackId: Int, subtitle: Boolean) {
        val id = tracks.getOrNull(trackId - 1)?.second?.toString() ?: "no"
        MpvCore.lib?.setPropertyString(if (subtitle) "sid" else "aid", id)
    }

    override fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int) {
        val mpv = MpvCore.lib ?: return
        mpv.setPropertyString("sid", tracks.getOrNull(primaryTrackId - 1)?.second?.toString() ?: "no")
        mpv.setPropertyString("secondary-sid", tracks.getOrNull(secondaryTrackId - 1)?.second?.toString() ?: "no")
    }

    override fun addExternalSubtitle(url: String, language: String?) {
        // TODO: content:// subtitle files need the same fd handling as the video.
        MpvCore.lib?.command(arrayOf("sub-add", url, "select", "", language ?: ""))
    }

    override fun setVideoColor(color: VideoColor) = Unit
    override fun setSubtitleStyle(style: SubtitleStyle) = Unit

    private fun sendTracks(mpv: MPVLib) {
        val count = mpv.getPropertyInt("track-list/count") ?: return
        val ids = ArrayList<Pair<String, Int>>()
        val list = ArrayList<PlayerTrack>()
        for (i in 0 until count) {
            val type = mpv.getPropertyString("track-list/$i/type") ?: continue
            if (type != "audio" && type != "sub") continue
            val id = mpv.getPropertyInt("track-list/$i/id") ?: continue
            val lang = mpv.getPropertyString("track-list/$i/lang")
            val title = mpv.getPropertyString("track-list/$i/title")
            ids += type to id
            list += PlayerTrack(
                trackId = ids.size,
                label = listOfNotNull("#${ids.size}", title, lang).joinToString(" · "),
                kind = if (type == "sub") TrackKind.Subtitle else TrackKind.Audio,
                selected = mpv.getPropertyBoolean("track-list/$i/selected") == true,
                language = lang,
                codec = mpv.getPropertyString("track-list/$i/codec"),
            )
        }
        tracks = ids
        listener?.onTracks(list)
    }

    private fun sendVideoInfo(mpv: MPVLib) {
        val width = mpv.getPropertyInt("dwidth") ?: return
        val height = mpv.getPropertyInt("dheight") ?: return
        listener?.onVideoInfo(width, height, mpv.getPropertyString("video-format"), false, false)
    }

    // mpv calls these on its own thread.
    override fun eventProperty(property: String) {
        main.post { if (property == "track-list") MpvCore.lib?.let(::sendTracks) }
    }

    override fun eventProperty(property: String, value: Long) {
        main.post { if (property == "dwidth") MpvCore.lib?.let(::sendVideoInfo) }
    }

    override fun eventProperty(property: String, value: Double) {
        main.post {
            val ms = (value * 1000).toLong()
            when (property) {
                "time-pos" -> listener?.onPosition(ms)
                "duration" -> listener?.onDuration(ms)
                "demuxer-cache-time" -> listener?.onBuffered(ms)
            }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        main.post {
            when (property) {
                "pause" -> paused = value
                "paused-for-cache" -> buffering = value
                "eof-reached" -> {
                    if (value) listener?.onEnded()
                    return@post
                }
            }
            listener?.onState(paused, buffering)
        }
    }

    override fun eventProperty(property: String, value: String) = Unit

    override fun event(eventId: Int) {
        main.post {
            when (eventId) {
                MpvEvent.MPV_EVENT_START_FILE -> opening = true
                MpvEvent.MPV_EVENT_FILE_LOADED -> {
                    opening = false
                    listener?.onLoaded()
                    listener?.onState(paused, buffering)
                }
                // Ending before it ever loaded means the open failed.
                MpvEvent.MPV_EVENT_END_FILE -> if (opening) {
                    opening = false
                    val message = "mpv 无法播放该文件" + lastError?.let { "（$it）" }.orEmpty()
                    AppLog.playbackError(message, IllegalStateException(message))
                    listener?.onError(PlayerError(PlayerErrorKind.Source, message))
                }
            }
        }
    }
}
