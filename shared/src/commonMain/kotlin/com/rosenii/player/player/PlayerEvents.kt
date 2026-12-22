package com.rosenii.player.player

/** Events of the media last passed to [PlayerEngine.load], delivered on the UI thread. */
interface PlayerEngineListener {
    fun onLoaded()
    fun onPosition(ms: Long)
    fun onDuration(ms: Long)
    fun onState(paused: Boolean, buffering: Boolean)
    fun onEnded()
    fun onError(error: PlayerError)
    fun onTracks(tracks: List<PlayerTrack>)
    fun onInterruption(began: Boolean, shouldResume: Boolean)
    fun onOutputLost()
}
