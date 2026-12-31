package com.rosenii.player.desktop

import com.rosenii.player.AppLog
import com.rosenii.player.DesktopStore
import com.rosenii.player.SettingsKeys
import com.rosenii.player.network.MpvFileCache
import com.rosenii.player.network.MpvStreamProxy
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.PlayHeaders
import com.rosenii.player.player.AudioEffectSettings
import com.rosenii.player.player.MpvBackend
import com.rosenii.player.player.MpvEngineCore
import com.rosenii.player.player.MpvFormat
import com.rosenii.player.player.MpvPlatform
import com.rosenii.player.player.MpvSource
import com.rosenii.player.player.PlayerCapabilities
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerMedia
import com.rosenii.player.player.PlayerSystem
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.awt.Canvas
import java.awt.Color
import java.io.File
import java.net.URI
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

@Suppress("FunctionName")
internal interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(handle: Pointer): Int
    fun mpv_set_option_string(handle: Pointer, name: String, value: String): Int
    fun mpv_set_property_string(handle: Pointer, name: String, value: String): Int
    fun mpv_get_property_string(handle: Pointer, name: String): Pointer?
    fun mpv_observe_property(handle: Pointer, userData: Long, name: String, format: Int): Int
    fun mpv_command(handle: Pointer, args: StringArray): Int
    fun mpv_error_string(code: Int): String
    fun mpv_wait_event(handle: Pointer, timeout: Double): Pointer
    fun mpv_free(data: Pointer)
    fun mpv_terminate_destroy(handle: Pointer)
}

/**
 * mpv's built-in Lua scripts, all off: the app draws its own controls, and on Windows ARM64 a LuaJIT error
 * (exception 0xE24C4A02) takes the whole process down. An mpv that does not know a name ignores it.
 */
internal val mpvWithoutScripts = listOf(
    "load-scripts", "osc", "ytdl", "load-stats-overlay", "load-console", "load-osd-console", "load-auto-profiles",
    "load-select", "load-positioning", "load-commands", "load-context-menu",
).associateWith { "no" }

/** libmpv imports vulkan-1.dll; where Windows has none, the bundled loader is put in memory first. */
internal fun preloadVulkanLoader() {
    val windows = System.getenv("SystemRoot") ?: return
    if (File(windows, "System32/vulkan-1.dll").isFile) return
    val resources = System.getProperty("compose.application.resources.dir") ?: return
    val bundled = File(resources, "vulkan-1.dll")
    if (bundled.isFile) {
        runCatching { System.load(bundled.absolutePath) }
            .onFailure { AppLog.other("vulkan-1.dll", it) }
    }
}

/**
 * libmpv through JNA. mpv draws into [canvas] (its `wid` option), a native child of the main window; the controls are
 * the shared video page, laid over it by [PlayerOverlay].
 */
private class DesktopMpvBackend(private val canvas: Canvas) : MpvBackend {
    lateinit var core: MpvEngineCore
    private var library: LibMpv? = null
    private var handle: Pointer? = null

    override fun create(): Boolean {
        preloadVulkanLoader()
        val loaded = runCatching {
            Native.load("libmpv-2", LibMpv::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
        }.getOrNull() ?: return false
        library = loaded
        handle = loaded.mpv_create()
        return handle != null
    }

    override fun setOption(name: String, value: String) {
        val h = handle ?: return
        library?.mpv_set_option_string(h, name, value)
    }

    override fun launch(): Boolean {
        val mpv = library ?: return false
        val h = handle ?: return false
        // Without a native window there is nowhere to draw; failing here beats mpv opening a window of its own.
        if (!canvas.isDisplayable) return false
        mpv.mpv_set_option_string(h, "wid", Native.getComponentID(canvas).toString())
        // Windows' media panel (title, play/pause, progress). Off by default in libmpv; older builds ignore it.
        // Its previous/next stay greyed out: the queue is the app's, mpv only ever holds one file.
        mpv.mpv_set_option_string(h, "media-controls", "yes")
        if (mpv.mpv_initialize(h) < 0) return false
        thread(name = "mpv-events", isDaemon = true) { readEvents(mpv, h) }
        return true
    }

    /** Layout of mpv_event and its payloads on 64-bit Windows (mpv/client.h). */
    private fun readEvents(mpv: LibMpv, h: Pointer) {
        while (true) {
            val event = mpv.mpv_wait_event(h, -1.0)
            val data = event.getPointer(16)
            when (event.getInt(0)) {
                1 -> return // shutdown
                6 -> core.onStartFile(data.getLong(0))
                7 -> {
                    val reason = data.getInt(0)
                    val detail = if (reason == 4) mpv.mpv_error_string(data.getInt(4)) else null
                    core.onEndFile(data.getLong(8), reason == 4, detail)
                }
                8 -> core.onFileLoaded()
                22 -> {
                    val name = data.getPointer(0).getString(0, "UTF-8")
                    val format = data.getInt(8)
                    val value = data.getPointer(16)
                    when {
                        format == 3 -> core.onFlagProperty(name, value.getInt(0) != 0)
                        format == 5 -> core.onDoubleProperty(name, value.getDouble(0))
                        else -> core.onPropertyChanged(name)
                    }
                }
            }
        }
    }

    override fun observe(name: String, format: MpvFormat) {
        val h = handle ?: return
        val code = when (format) {
            MpvFormat.NONE -> 0
            MpvFormat.FLAG -> 3
            MpvFormat.NUMBER -> 5
        }
        library?.mpv_observe_property(h, 0L, name, code)
    }

    override fun getProperty(name: String): String? {
        val mpv = library ?: return null
        val h = handle ?: return null
        val text = mpv.mpv_get_property_string(h, name) ?: return null
        return text.getString(0, "UTF-8").also { mpv.mpv_free(text) }
    }

    override fun setProperty(name: String, value: String) {
        val h = handle ?: return
        library?.mpv_set_property_string(h, name, value)
    }

    override fun command(args: List<String>): Int {
        val h = handle ?: return -1
        return library?.mpv_command(h, StringArray(args.toTypedArray(), "UTF-8")) ?: -1
    }

    override fun errorText(code: Int): String = library?.mpv_error_string(code) ?: "libmpv-2.dll"

    override fun resolve(media: PlayerMedia): MpvSource {
        // Without this the media panel would show the address, which may carry a token.
        val title = listOfNotNull(media.title, media.artist).filter { it.isNotBlank() }.joinToString(" - ")
        setProperty("force-media-title", title.ifEmpty { "MPlayer" })
        val url = if (media.url.startsWith("file:")) File(URI(media.url)).absolutePath else media.url
        if (media.url.startsWith("file:")) return MpvSource(url, media.headers, null)
        var address = url
        val headers = ArrayList<String>()
        address.toHttpUrlOrNull()?.let { http ->
            // What OkHttp's interceptors add. The Emby token goes into the query, not a header, so it is not
            // forwarded if the server redirects to another host.
            NetworkAuthRegistry.embyTokenFor(http)?.let { token ->
                address = http.newBuilder().setQueryParameter("api_key", token).build().toString()
            }
            PlayHeaders.headersFor(http.host).forEach { (name, value) -> headers.add("$name: $value") }
        }
        // SMB, FTP, sources needing the app's login or pinned certificate, and cached songs are served locally.
        media.cacheKey?.takeIf { it.isNotEmpty() }?.let { rememberCachedSong(it, media.title, media.artist) }
        val cache = media.cacheKey?.takeIf { it.isNotEmpty() }?.let { desktopMusicCache }
        MpvStreamProxy.urlFor(address, media.cacheKey, cache)?.let { address = it }
        return MpvSource(address, headers + media.headers, null)
    }

    override fun resolveSubtitle(url: String): String = MpvStreamProxy.urlFor(url) ?: url

    override fun runWhenVideoReady(block: () -> Unit) = block()
    override fun cancelVideoReady() = Unit

    override fun writeShader(fileName: String, source: String): String? = runCatching {
        File(System.getProperty("java.io.tmpdir"), fileName).apply { writeText(source) }.absolutePath
    }.getOrNull()

    override fun deleteShader(path: String) {
        File(path).delete()
    }

    override fun runOnMain(block: () -> Unit) = SwingUtilities.invokeLater(block)

    override fun onPlayRequested() = Unit
    override fun onStop() = Unit
}

/** Windows cached 1 GB before the setting existed, so that stays the default. */
internal fun netMusicCacheMb(): Int = DesktopStore.getInt(SettingsKeys.NET_MUSIC_CACHE_MB, 1000).coerceIn(0, 1000)

/** One instance for the player and the settings page: creating it removes unfinished downloads. */
internal val desktopMusicCache by lazy {
    MpvFileCache(File(desktopCacheDir, "net_music"), { netMusicCacheMb() * (1L shl 20) }, ::forgetCachedSong)
}

/** Windows has no audio session to take; system media controls come later. */
private object DesktopPlayerSystem : PlayerSystem {
    override fun activateSession() = Unit
    override fun reactivateSession() = Unit
    override fun publishNowPlaying(
        title: String,
        artist: String,
        album: String?,
        artworkUrl: String?,
        localPath: String?,
        durationMs: Long,
        positionMs: Long,
        rate: Float,
    ) = Unit
    override fun clearNowPlaying() = Unit
}

/** The player and the native pieces the desktop video page needs around it. */
internal class DesktopPlayer(
    val controller: PlayerController,
    val core: MpvEngineCore,
    val canvas: Canvas,
    private val backend: MpvBackend,
) {
    /** A fixed display ratio such as 16:9; null goes back to the video's own. */
    fun setAspectRatio(ratio: Float?) = backend.setProperty("video-aspect-override", ratio?.toString() ?: "no")

    /** "Listen only": mpv stops decoding the picture, including that of the files that follow. */
    fun setListenOnly(on: Boolean) {
        backend.setProperty("vid", if (on) "no" else "auto")
        controller.updateVideoTrackDisabled(on)
    }
}

/** The shared player controller on the shared mpv core. Create on the UI thread. */
internal fun createDesktopPlayer(): DesktopPlayer {
    val canvas = Canvas().apply {
        background = Color.BLACK
        isVisible = false
    }
    val backend = DesktopMpvBackend(canvas)
    val platform = MpvPlatform(
        options = mapOf(
            "vo" to "gpu",
            "hwdec" to "auto-safe",
            // All input belongs to the shared page.
            "input-default-bindings" to "no",
            "input-vo-keyboard" to "no",
            "input-cursor" to "no",
            // Music is drawn by the shared page; keeps mpv from showing cover art in the video surface.
            "audio-display" to "no",
        ) + mpvWithoutScripts,
        hardwareDecoder = "auto-safe",
        softwareDecoder = "no",
        userAgent = null,
        capabilities = PlayerCapabilities(
            audioDelay = true,
            audioChannels = true,
            videoColor = true,
            subtitleStyle = true,
            subtitleDelay = true,
            secondarySubtitles = true,
        ),
        selectAddedSubtitle = true,
        // The full FFmpeg of the Windows libmpv builds has all of these.
        audioFilters = setOf("volume", "equalizer", "aecho", "acompressor"),
    )
    val core = MpvEngineCore(backend, platform)
    backend.core = core
    val effects = AudioEffectSettings.read(DesktopStore)
    core.setAudioEffects(effects.dsp(), effects.replayGain)
    return DesktopPlayer(PlayerController(core, DesktopPlayerSystem), core, canvas, backend)
}
