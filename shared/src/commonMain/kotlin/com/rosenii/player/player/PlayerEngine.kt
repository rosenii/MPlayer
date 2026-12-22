package com.rosenii.player.player

/** What to open. [lanRequest] is set for items read through a platform range reader (SMB / FTP). */
data class PlayerMedia(
    val url: String,
    val headers: List<String>,
    val lanRequest: String?,
    val startMs: Long,
    val paused: Boolean,
)

/** Playback only. The video view is supplied separately by each platform. */
interface PlayerEngine {
    var listener: PlayerEngineListener?
    fun load(media: PlayerMedia)
    fun stop()
    fun setPaused(paused: Boolean)
    fun seek(ms: Long)
    fun setSpeed(speed: Float)
    fun setVolume(volume: Float)
    fun selectTrack(trackId: Int, subtitle: Boolean)
    fun setSubtitleDelay(ms: Long)
}
