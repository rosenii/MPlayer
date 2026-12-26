package com.rosenii.player.player

/** Audio session and "now playing" surface of the operating system. */
interface PlayerSystem {
    fun activateSession()
    fun reactivateSession()
    fun publishNowPlaying(
        title: String,
        artist: String,
        album: String?,
        artworkUrl: String?,
        localPath: String?,
        durationMs: Long,
        positionMs: Long,
        rate: Float,
    )
    fun clearNowPlaying()
}
