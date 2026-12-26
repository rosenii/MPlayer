package com.rosenii.player.player

/** Events of the media last passed to [PlayerEngine.load], delivered on the UI thread. */
interface PlayerEngineListener {
    fun onLoaded()
    fun onPosition(ms: Long)
    fun onDuration(ms: Long)
    /** How far the current item is cached, as a position in it. */
    fun onBuffered(ms: Long)
    /** The playing video's picture and codecs, for the quality badges; [codec] is the engine's own codec name. */
    fun onVideoInfo(width: Int, height: Int, codec: String?, dolbyVision: Boolean, atmos: Boolean)
    fun onState(paused: Boolean, buffering: Boolean)
    fun onEnded()
    fun onError(error: PlayerError)
    fun onTracks(tracks: List<PlayerTrack>)
    /** The tags the engine parsed from the media; may arrive more than once. */
    fun onSongTags(tags: SongTags) {}
    fun onInterruption(began: Boolean, shouldResume: Boolean)
    fun onOutputLost()
}
