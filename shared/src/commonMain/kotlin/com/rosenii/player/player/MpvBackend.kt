package com.rosenii.player.player

/** Value type of an observed property. */
enum class MpvFormat { NONE, FLAG, NUMBER }

/** What differs between platforms as plain values. Everything else about mpv lives in [MpvEngineCore]. */
data class MpvPlatform(
    /** Video output, hardware decoding, certificate file... Applied after the common options, so these win. */
    val options: Map<String, String>,
    /** `hwdec` values for the player menu's decoder choice; only used with [PlayerCapabilities.decoderChoice]. */
    val hardwareDecoder: String,
    val softwareDecoder: String,
    /** User-Agent for media that brings none; null keeps mpv's own. */
    val userAgent: String?,
    val capabilities: PlayerCapabilities,
    /** Whether an added subtitle file is switched to at once. */
    val selectAddedSubtitle: Boolean,
    /** False seeks to the nearest keyframe: much quicker on large files, at the cost of a few seconds' accuracy. */
    val exactSeek: Boolean = true,
    /** The libavfilter audio filters this libmpv was built with, of those [mpvAudioFilter] can use. */
    val audioFilters: Set<String> = emptySet(),
)

/** What mpv is given to open. A null [url] means the media cannot be opened, for the reason in [error]. */
data class MpvSource(val url: String?, val headers: List<String>, val error: PlayerError?)

/**
 * The native side of one libmpv instance: the binding and the things only the operating system can do.
 * Implement this to bring mpv to a new platform. Called on the main thread unless noted.
 */
interface MpvBackend {
    /** Creates the handle (mpv_create). False if libmpv is unavailable. */
    fun create(): Boolean
    fun setOption(name: String, value: String)
    /** mpv_initialize, then start delivering events to [MpvEngineCore]. */
    fun launch(): Boolean
    fun observe(name: String, format: MpvFormat)

    /** May also be called on the event thread. */
    fun getProperty(name: String): String?
    fun setProperty(name: String, value: String)
    /** Negative on failure, see [errorText]. */
    fun command(args: List<String>): Int
    fun errorText(code: Int): String

    /** Platform handling of the address and headers (content URIs, SMB / FTP, tokens, relays). */
    fun resolve(media: PlayerMedia): MpvSource
    /** The address for `sub-add`, or null if it cannot be read. */
    fun resolveSubtitle(url: String): String?

    /** Runs [block] once the video output can take a file; at once on platforms that need no wait. */
    fun runWhenVideoReady(block: () -> Unit)
    fun cancelVideoReady()

    /** Stores a user shader and returns its path, or null if it could not be written. */
    fun writeShader(fileName: String, source: String): String?
    fun deleteShader(path: String)

    fun runOnMain(block: () -> Unit)
    /** Playback is about to start: take audio focus and the like. */
    fun onPlayRequested()
    /** Playback stopped: release what [resolve] and [onPlayRequested] took. */
    fun onStop()
}
