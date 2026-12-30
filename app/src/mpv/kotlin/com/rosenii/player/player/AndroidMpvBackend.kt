package com.rosenii.player.player

import kotlinx.coroutines.runBlocking
import com.rosenii.player.network.SynologySessions
import android.util.Log
import android.os.SystemClock
import com.rosenii.player.network.MpvFileCache
import com.rosenii.player.network.MpvStreamProxy
import com.rosenii.player.network.NetworkMusicCache
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.Surface
import androidx.core.content.ContextCompat
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.PlayHeaders
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MPVLib.MpvEvent
import dev.jdtech.mpv.MPVLib.MpvFormat as NativeFormat
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Same as PlaybackService's: many VOD / CDN hosts refuse a player's own User-Agent.
private const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

private const val HWDEC = "mediacodec,mediacodec-copy"

private const val DETACH_TIMEOUT_MS = 2_000L

private const val AUDIO_OUTPUTS = "audiotrack,opensles"
// Only AAudio can be told which device to play on; the others stay as fallbacks if it cannot open.
private const val DEVICE_AUDIO_OUTPUTS = "aaudio,audiotrack,opensles"

/** The one mpv instance of the process. */
internal object MpvCore {
    /**
     * Every libmpv call runs here. They are synchronous and wait for mpv's core, which can be busy for seconds
     * (first load of the libraries, creating the GPU context, compiling shaders, opening a decoder), so on the
     * main thread they froze the page transition.
     */
    val thread: Handler by lazy { Handler(HandlerThread("mpv-control").apply { start() }.looper) }

    private var session = 0

    /**
     * The audio session of mpv's output, so a system equalizer can attach to it. One per process, like the mpv
     * instance that is told about it only once. 0 or less = the system could not give one.
     */
    @Synchronized
    fun audioSession(context: Context): Int {
        if (session <= 0) session = (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).generateAudioSessionId()
        return session
    }

    @Volatile
    private var openStartedAt = 0L

    /** Timing of one open, to see which step is slow: `adb logcat -s MpvOpen`. */
    fun mark(step: String) {
        if (step == "load") openStartedAt = SystemClock.elapsedRealtime()
        if (openStartedAt == 0L) return
        Log.i("MpvOpen", "$step +${SystemClock.elapsedRealtime() - openStartedAt} ms")
        if (step == "first frame") openStartedAt = 0L // later seeks are not part of the open
    }

    /** Set once the instance is initialised. */
    var lib: MPVLib? = null

    /**
     * libass has no system font lookup on Android, and pointing it at all of /system/fonts would load every file.
     * A folder with a link to the system's CJK font (which covers Latin too) is enough for Chinese subtitles.
     */
    fun fontsDir(context: Context): String? = runCatching {
        val font = File("/system/fonts").listFiles().orEmpty()
            .filter { it.name.startsWith("NotoSansCJK") || it.name.startsWith("NotoSansSC") }
            .minByOrNull { if ("Regular" in it.name) 0 else 1 } ?: return@runCatching null
        val dir = File(context.filesDir, "mpv-fonts").apply { mkdirs() }
        val link = File(dir, font.name)
        if (!link.exists()) {
            link.delete() // a link left dangling by a system update
            android.system.Os.symlink(font.absolutePath, link.absolutePath)
        }
        dir.absolutePath
    }.getOrNull()

    private var surface: Surface? = null
    val hasSurface: Boolean get() = surface != null
    var onSurface: (() -> Unit)? = null

    // The surface callbacks come from the main thread.
    fun attach(value: Surface) {
        thread.post { if (value.isValid) bind(value) }
    }

    fun resize(width: Int, height: Int) {
        thread.post { lib?.setPropertyString("android-surface-size", "${width}x$height") }
    }

    /** Returns at once; [released] runs after mpv has let go of [value]. */
    fun detach(value: Surface, released: () -> Unit) {
        thread.post {
            if (surface === value) unbind() // a newer surface may already have replaced it
            released()
        }
    }

    /**
     * For a SurfaceView, on the main thread: blocks until mpv has let go of [value]. The wait is capped, so a busy
     * mpv thread cannot turn into an "app not responding".
     */
    fun detachAndWait(value: Surface) {
        val done = CountDownLatch(1)
        detach(value) { done.countDown() }
        if (!done.await(DETACH_TIMEOUT_MS, TimeUnit.MILLISECONDS)) Log.w("MpvCore", "surface not released in time")
    }

    private fun bind(value: Surface) {
        if (surface != null && surface !== value) unbind()
        surface = value
        val mpv = lib ?: return
        mpv.attachSurface(value)
        mpv.setOptionString("force-window", "yes")
        mpv.setPropertyString("vo", "gpu")
        mark("surface ready")
        onSurface?.invoke()
    }

    private fun unbind() {
        surface = null
        val mpv = lib ?: return
        mpv.setPropertyString("vo", "null")
        mpv.setOptionString("force-window", "no")
        mpv.detachSurface()
    }

    /** The view can be created before the first load created mpv. */
    fun reattach() {
        surface?.let(::bind)
    }
}

/** Android's side of [MpvEngineCore]: the JNI binding, the surface, content URIs, auth headers and audio focus. */
class AndroidMpvBackend(private val context: Context) : MpvBackend, MPVLib.EventObserver {
    val core = MpvEngineCore(
        this,
        MpvPlatform(
            options = buildMap {
                // Cheaper scalers and a kept shader cache: the first frame appears sooner.
                put("profile", "fast")
                // Read at most 1 s of a stream to identify its tracks (FFmpeg's default is up to 5 s).
                put("demuxer-lavf-analyzeduration", "1")
                // The app has its own controls: none of mpv's scripts need to be loaded.
                put("load-scripts", "no")
                put("osc", "no")
                put("ytdl", "no")
                put("gpu-shader-cache-dir", context.cacheDir.absolutePath)
                put("config", "no")
                put("vo", "null")
                put("gpu-context", "android")
                put("opengl-es", "yes")
                put("hwdec", HWDEC)
                // Also covers the resume position ("start"): no decoding from the keyframe up to the exact time.
                put("hr-seek", "no")
                put("ao", AUDIO_OUTPUTS)
                // Each output has its own option; OpenSL ES, the last fallback, has none.
                MpvCore.audioSession(context).takeIf { it > 0 }?.let {
                    put("audiotrack-session-id", it.toString())
                    put("aaudio-session-id", it.toString())
                }
                put("force-window", "no")
                put("tls-ca-file", File(context.filesDir, "cacert.pem").absolutePath)
                put("demuxer-max-back-bytes", "32MiB")
                MpvCore.fontsDir(context)?.let {
                    put("sub-fonts-dir", it)
                    put("sub-font", "Noto Sans CJK SC")
                }
            },
            hardwareDecoder = HWDEC,
            softwareDecoder = "no",
            userAgent = USER_AGENT,
            capabilities = PlayerCapabilities(externalSubtitles = true, subtitleDelay = true),
            selectAddedSubtitle = true,
            exactSeek = false,
            // What scripts/publish-libmpv.sh enables.
            audioFilters = setOf("volume", "equalizer", "aecho", "acompressor"),
        ),
    )

    private val usb = MpvUsbOutput(context) {
        applyOutputDevice()
        setProperty("audiotrack-session-id", MpvCore.audioSession(context).coerceAtLeast(0).toString())
    }

    /** USB exclusive output; null = off. Called on [MpvCore.thread]. */
    fun setUsbExclusive(settings: UsbExclusiveSettings?) = usb.configure(settings)

    /** Only video waits for a surface before it is opened. */
    var expectsVideo: () -> Boolean = { true }

    private val main = Handler(Looper.getMainLooper())
    /** A new instance still waiting for its options; null when an earlier backend already set it up. */
    private var created: MPVLib? = null
    private var pendingOpen: Runnable? = null
    private var contentFd: ParcelFileDescriptor? = null
    @Volatile
    private var lastError: String? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var hasFocus = false
    private var useFocus = true
    /** AudioDeviceInfo id of the picked output; -1 = the system's choice. */
    private var outputDevice = -1
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build(),
        )
        .setOnAudioFocusChangeListener({ change ->
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> core.listener?.onInterruption(false, true)
                AudioManager.AUDIOFOCUS_LOSS -> {
                    core.listener?.onInterruption(true, false)
                    hasFocus = false // request again on the next play
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> core.listener?.onInterruption(true, false)
            }
        }, main)
        .build()
    private var noisyRegistered = false
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            core.listener?.onOutputLost()
        }
    }

    private fun focus(want: Boolean) {
        if (want && useFocus && !hasFocus) {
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

    /** The "audio focus" switch. Main thread; [playing] says whether to take focus right away. */
    fun setAudioFocus(enabled: Boolean, playing: Boolean) {
        if (enabled == useFocus) return
        useFocus = enabled
        if (!enabled && hasFocus) {
            audioManager.abandonAudioFocusRequest(focusRequest)
            hasFocus = false
        } else if (enabled && playing) {
            focus(true)
        }
    }

    /** The output device picked in the music player. Called on [MpvCore.thread]. */
    fun setOutputDevice(id: Int) {
        if (id == outputDevice) return
        outputDevice = id
        if (MpvCore.lib == null) return // applied by launch()
        applyOutputDevice()
        command(listOf("ao-reload"))
    }

    private fun applyOutputDevice() {
        setProperty("aaudio-device-id", if (outputDevice < 0) "auto" else outputDevice.toString())
        setProperty(
            "ao",
            when {
                usb.applied -> "audiotrack,opensles" // only AudioTrack can open the DAC's format
                outputDevice < 0 -> AUDIO_OUTPUTS
                else -> DEVICE_AUDIO_OUTPUTS
            },
        )
    }

    override fun create(): Boolean {
        if (MpvCore.lib != null) return true
        val mpv = MPVLib.create(context) ?: return false
        val ca = File(context.filesDir, "cacert.pem")
        context.assets.open("cacert.pem").use { input -> ca.outputStream().use { input.copyTo(it) } }
        created = mpv
        return true
    }

    override fun setOption(name: String, value: String) {
        created?.setOptionString(name, value)
    }

    override fun launch(): Boolean {
        created?.let {
            it.init()
            MpvCore.lib = it
            created = null
        }
        val mpv = MpvCore.lib ?: return false
        mpv.addObserver(this)
        mpv.addLogObserver(object : MPVLib.LogObserver {
            override fun logMessage(prefix: String, level: Int, text: String) {
                usb.onLog(prefix, text)
                if (level <= MPVLib.MpvLogLevel.MPV_LOG_LEVEL_ERROR) lastError = "$prefix: ${text.trim()}"
            }
        })
        MpvCore.reattach()
        applyOutputDevice() // an mpv instance from before may still be set to another device
        return true
    }

    override fun observe(name: String, format: MpvFormat) {
        val native = when (format) {
            MpvFormat.NONE -> NativeFormat.MPV_FORMAT_NONE
            MpvFormat.FLAG -> NativeFormat.MPV_FORMAT_FLAG
            MpvFormat.NUMBER -> NativeFormat.MPV_FORMAT_DOUBLE
        }
        MpvCore.lib?.observeProperty(name, native)
    }

    override fun getProperty(name: String): String? = MpvCore.lib?.getPropertyString(name)

    override fun setProperty(name: String, value: String) {
        MpvCore.lib?.setPropertyString(name, value)
    }

    override fun command(args: List<String>): Int {
        MpvCore.lib?.command(args.toTypedArray())
        return 0 // the binding reports no result
    }

    override fun errorText(code: Int): String = "mpv error $code"

    override fun resolve(media: PlayerMedia): MpvSource {
        closeFd()
        lastError = null
        if (media.url.startsWith("content://")) {
            val fd = runCatching { context.contentResolver.openFileDescriptor(Uri.parse(media.url), "r") }.getOrNull()
                ?: return MpvSource(null, emptyList(), PlayerError(PlayerErrorKind.Source, "无法打开文件"))
            contentFd = fd
            return MpvSource("fd://${fd.fd}", media.headers, null)
        }
        var url = media.url
        // A Synology file resumed from history needs a sign-in first (this is the mpv thread: it may wait).
        // If that fails, mpv fails to open the file and reports it like any other source error.
        SynologySessions.resolverFor(url)?.let { signIn -> runCatching { url = runBlocking { signIn() } } }
        val headers = ArrayList<String>()
        url.toHttpUrlOrNull()?.let { http ->
            // What OkHttp's interceptors add for Media3. The Emby token goes into the query, not a header,
            // so it is not forwarded if the server redirects to another host.
            NetworkAuthRegistry.embyTokenFor(http)?.let { token ->
                url = http.newBuilder().setQueryParameter("api_key", token).build().toString()
            }
            PlayHeaders.headersFor(http.host).forEach { (name, value) -> headers.add("$name: $value") }
        }
        // SMB, FTP, sources needing the app's login or pinned certificate, and cached songs are served locally.
        val cache = media.cacheKey?.takeIf { it.isNotEmpty() }
            ?.let { NetworkMusicCache.audioStore(context) as? MpvFileCache }
        MpvStreamProxy.urlFor(url, media.cacheKey, cache)?.let { url = it }
        return MpvSource(url, headers + media.headers, null)
    }

    override fun resolveSubtitle(url: String): String? {
        if (!url.startsWith("content://")) return MpvStreamProxy.urlFor(url) ?: url
        val fd = runCatching { context.contentResolver.openFileDescriptor(Uri.parse(url), "r") }.getOrNull()
        return fd?.let { "fdclose://${it.detachFd()}" } // mpv owns and closes it
    }

    override fun runWhenVideoReady(block: () -> Unit) {
        if (MpvCore.hasSurface || !expectsVideo()) {
            MpvCore.mark("loadfile")
            block()
            return
        }
        // Wait for the video page's surface; without one (background playback) open anyway.
        val open = Runnable {
            cancelVideoReady()
            MpvCore.mark("loadfile")
            block()
        }
        pendingOpen = open
        MpvCore.onSurface = { open.run() }
        MpvCore.thread.postDelayed(open, 700L)
    }

    override fun cancelVideoReady() {
        pendingOpen?.let(MpvCore.thread::removeCallbacks)
        pendingOpen = null
        MpvCore.onSurface = null
    }

    override fun writeShader(fileName: String, source: String): String? = runCatching {
        File(context.cacheDir, fileName).apply { writeText(source) }.absolutePath
    }.getOrNull()

    override fun deleteShader(path: String) {
        File(path).delete()
    }

    override fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    // Audio focus and its callbacks stay on the main thread.
    override fun onPlayRequested() {
        main.post { focus(true) }
    }

    override fun onStop() {
        main.post { focus(false) }
        usb.stop()
        closeFd()
    }

    private fun closeFd() {
        runCatching { contentFd?.close() }
        contentFd = null
    }

    // mpv calls these on its own thread; the core is driven from [MpvCore.thread].
    override fun eventProperty(property: String) {
        MpvCore.thread.post {
            core.onPropertyChanged(property)
            if (property == "audio-params") usb.update()
        }
    }

    override fun eventProperty(property: String, value: Long) = Unit

    override fun eventProperty(property: String, value: Double) {
        MpvCore.thread.post { core.onDoubleProperty(property, value) }
    }

    override fun eventProperty(property: String, value: Boolean) {
        MpvCore.thread.post { core.onFlagProperty(property, value) }
    }

    override fun eventProperty(property: String, value: String) = Unit

    override fun event(eventId: Int) {
        MpvCore.thread.post {
            when (eventId) {
                MpvEvent.MPV_EVENT_START_FILE -> core.onStartFile()
                MpvEvent.MPV_EVENT_FILE_LOADED -> {
                    MpvCore.mark("file loaded")
                    core.onFileLoaded()
                }
                MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> MpvCore.mark("first frame")
                MpvEvent.MPV_EVENT_END_FILE -> core.onEndFile(null, null, lastError)
            }
        }
    }
}
