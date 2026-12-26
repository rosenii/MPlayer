package com.rosenii.player.player

/**
 * Android's system side of [PlayerController]. Playback lives in the foreground service, the audio session is
 * ExoPlayer's, and the MediaSession notification reads the controller state through ControllerPlayer; there is no
 * separate now-playing registry to update here.
 */
class AndroidPlayerSystem : PlayerSystem {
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
