package com.rosenii.player.player

/** What to open. [lanRequest] is set for items read through a platform range reader (SMB / FTP). */
data class PlayerMedia(
    val url: String,
    val headers: List<String>,
    val lanRequest: String?,
    val startMs: Long,
    val paused: Boolean,
    /** Metadata for the system now-playing surface; engines that cannot show it ignore it. */
    val title: String = "",
    val artist: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    /** Media3 custom cache key / MIME override, carried over from the [PlayerItem]. */
    val cacheKey: String? = null,
    val mimeType: String? = null,
)

/**
 * What the player can do on this platform. Shared player menus read these flags instead of checking the platform,
 * so a missing feature hides its control instead of showing one that does nothing.
 *
 * A feature may be provided by the engine or by the platform's UI layer (Android draws subtitles in Compose and
 * keeps the style out of Media3, for example); either way the flag is true when the control works.
 */
data class PlayerCapabilities(
    /** [PlayerEngine.setAudioDelay] works. */
    val audioDelay: Boolean = false,
    /** [PlayerEngine.setChannelMode] works. */
    val audioChannels: Boolean = false,
    /** [PlayerEngine.setVideoColor] works. */
    val videoColor: Boolean = false,
    /** Subtitles can be drawn with [SubtitleStyle] by the engine or the shared UI layer. */
    val subtitleStyle: Boolean = false,
    /** [PlayerEngine.setSubtitleDelay] works. */
    val subtitleDelay: Boolean = false,
    /** [PlayerEngine.selectSubtitles] can show two subtitle tracks at once. */
    val secondarySubtitles: Boolean = false,
    val secondaryStylable: Boolean = false,
    /** [PlayerEngine.addExternalSubtitle] loads a subtitle file or address. */
    val externalSubtitles: Boolean = false,
    /** [PlayerEngine.setDecoderMode] switches the video decoder. */
    val decoderChoice: Boolean = false,
)

/** Playback only. The video view is supplied separately by each platform. */
interface PlayerEngine {
    var listener: PlayerEngineListener?
    /** Features of this engine; read once by the controller. */
    val capabilities: PlayerCapabilities
    fun load(media: PlayerMedia)
    fun stop()
    fun setPaused(paused: Boolean)
    fun seek(ms: Long)
    fun setSpeed(speed: Float)
    fun setVolume(volume: Float)
    fun selectTrack(trackId: Int, subtitle: Boolean)
    fun setSubtitleDelay(ms: Long)
    /** Positive delay makes the sound later; 0 turns it off. */
    fun setAudioDelay(ms: Long)
    /** [ChannelMode.AUTO], [ChannelMode.STEREO] or [ChannelMode.MONO]. */
    fun setChannelMode(mode: Int)
    fun setVideoColor(color: VideoColor)
    fun setSubtitleStyle(style: SubtitleStyle)
    /** Selects the primary and secondary subtitle tracks by [PlayerTrack.trackId]; 0 means none. */
    fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int)
    /** 0 (hardware first) or 1 (software first), as stored under [DecoderChoice.PREF]. */
    fun setDecoderMode(mode: Int)
    /** Adds a sidecar subtitle; [language] is an ISO tag or null for the engine's default. */
    fun addExternalSubtitle(url: String, language: String?)
}
