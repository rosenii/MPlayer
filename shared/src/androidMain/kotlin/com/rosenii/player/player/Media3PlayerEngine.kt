package com.rosenii.player.player

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks

/**
 * [PlayerEngine] over a Media3 [Player] that the caller creates and releases. Use it on the main thread.
 * Audio focus and "becoming noisy" are left to the Player, so the interruption callbacks are never sent.
 * [registerHeaders] hands per-item HTTP headers to the app's network stack.
 */
class Media3PlayerEngine(
    private val player: Player,
    private val registerHeaders: (url: String, headers: Map<String, String>) -> Unit,
) : PlayerEngine {
    override var listener: PlayerEngineListener? = null

    private val handler = Handler(Looper.getMainLooper())
    private var groups: List<Tracks.Group> = emptyList()
    private var loaded = false

    private val tick = object : Runnable {
        override fun run() {
            if (loaded) listener?.onPosition(player.currentPosition)
            handler.postDelayed(this, 250L)
        }
    }

    private val events = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                if (player.duration != C.TIME_UNSET) listener?.onDuration(player.duration)
                if (!loaded) {
                    loaded = true
                    listener?.onLoaded()
                }
            }
            sendState()
            if (playbackState == Player.STATE_ENDED) listener?.onEnded()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = sendState()

        override fun onTracksChanged(tracks: Tracks) = sendTracks(tracks)

        override fun onPlayerError(error: PlaybackException) {
            val kind = if (error.errorCode in 2000..2999) PlayerErrorKind.Network else PlayerErrorKind.Source
            listener?.onError(PlayerError(kind, error.message ?: error.errorCodeName))
        }
    }

    init {
        player.addListener(events)
        handler.post(tick)
    }

    private fun sendState() {
        listener?.onState(!player.playWhenReady, player.playbackState == Player.STATE_BUFFERING)
    }

    private fun sendTracks(tracks: Tracks) {
        groups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO || it.type == C.TRACK_TYPE_TEXT }
        listener?.onTracks(
            groups.mapIndexed { index, group ->
                val format = group.getTrackFormat(0)
                PlayerTrack(
                    trackId = index + 1,
                    label = listOfNotNull("#${index + 1}", format.label, format.language).joinToString(" · "),
                    kind = if (group.type == C.TRACK_TYPE_TEXT) TrackKind.Subtitle else TrackKind.Audio,
                    selected = group.isSelected,
                    language = format.language,
                    codec = format.codecs ?: format.sampleMimeType,
                )
            },
        )
    }

    override fun load(media: PlayerMedia) {
        loaded = false
        val headers = media.headers.associate { it.substringBefore(':').trim() to it.substringAfter(':').trim() }
        if (headers.isNotEmpty()) registerHeaders(media.url, headers)
        // Overrides and disabled types belong to the previous file.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        player.setMediaItem(MediaItem.fromUri(media.url), media.startMs)
        player.playWhenReady = !media.paused
        player.prepare()
    }

    override fun stop() {
        loaded = false
        player.stop()
        player.clearMediaItems()
    }

    override fun setPaused(paused: Boolean) { player.playWhenReady = !paused }

    override fun seek(ms: Long) = player.seekTo(ms)

    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)

    override fun setVolume(volume: Float) { player.volume = volume }

    override fun selectTrack(trackId: Int, subtitle: Boolean) {
        val type = if (subtitle) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_AUDIO
        val group = groups.getOrNull(trackId - 1)?.takeIf { it.type == type }
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, trackId <= 0)
        if (group != null) builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        player.trackSelectionParameters = builder.build()
    }

    /** Media3 has no subtitle delay; this does nothing. */
    override fun setSubtitleDelay(ms: Long) = Unit

    /** Detaches from the Player without releasing it. */
    fun release() {
        handler.removeCallbacks(tick)
        player.removeListener(events)
        listener = null
    }
}
