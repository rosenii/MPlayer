package com.rosenii.player.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState

/** What the system's media controls show. */
data class NowPlaying(
    val title: String,
    val artist: String?,
    val album: String?,
    /** 0 while unknown. */
    val durationMs: Long,
    val positionMs: Long,
    val speed: Float,
    /** Playback should be running (also while it is still buffering). */
    val playing: Boolean,
    val buffering: Boolean,
    val hasNext: Boolean,
)

/** What the notification, lock screen and headset keys can ask for. */
interface MediaTransport {
    fun play()
    fun pause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun stop()
}

/**
 * The mpv build's media session and media notification, on the framework classes only. The owning service calls
 * [update] on every change, shows the returned notification, and passes its start intents to [handle].
 */
class SystemMediaControls(
    private val service: Service,
    private val transport: MediaTransport,
    contentIntent: PendingIntent,
    private val smallIcon: Int,
    channelName: String,
) {
    private val session = MediaSession(service, "MPlayer")

    init {
        val channel = NotificationChannel(CHANNEL_ID, channelName, NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        (service.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        session.setSessionActivity(contentIntent)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = transport.play()
            override fun onPause() = transport.pause()
            override fun onSkipToNext() = transport.next()
            override fun onSkipToPrevious() = transport.previous()
            override fun onSeekTo(pos: Long) = transport.seekTo(pos)
            override fun onStop() = transport.stop()
        })
        session.isActive = true
    }

    fun update(now: NowPlaying, artwork: Bitmap?): Notification {
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, now.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, now.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, now.album)
            // -1 hides the seek bar for streams of unknown length.
            .putLong(MediaMetadata.METADATA_KEY_DURATION, if (now.durationMs > 0L) now.durationMs else -1L)
        if (artwork != null) metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
        session.setMetadata(metadata.build())

        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP
        if (now.hasNext) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        if (now.durationMs > 0L) actions = actions or PlaybackState.ACTION_SEEK_TO
        val state = when {
            now.playing && now.buffering -> PlaybackState.STATE_BUFFERING
            now.playing -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                // The system extrapolates the position from the speed; it stands still unless really playing.
                .setState(state, now.positionMs, if (state == PlaybackState.STATE_PLAYING) now.speed else 0f)
                .build(),
        )
        return notification(now, artwork)
    }

    private fun notification(now: NowPlaying, artwork: Bitmap?): Notification {
        val builder = Notification.Builder(service, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(now.title)
            .setContentText(now.artist)
            .setLargeIcon(artwork)
            .setContentIntent(session.controller.sessionActivity)
            .setDeleteIntent(command(ACTION_STOP))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(now.playing)
        val compact = mutableListOf(0, 1)
        builder.addAction(action(android.R.drawable.ic_media_previous, "Previous", ACTION_PREVIOUS))
        builder.addAction(
            if (now.playing) {
                action(android.R.drawable.ic_media_pause, "Pause", ACTION_PAUSE)
            } else {
                action(android.R.drawable.ic_media_play, "Play", ACTION_PLAY)
            },
        )
        if (now.hasNext) {
            builder.addAction(action(android.R.drawable.ic_media_next, "Next", ACTION_NEXT))
            compact += 2
        }
        builder.setStyle(
            Notification.MediaStyle()
                .setMediaSession(session.sessionToken)
                .setShowActionsInCompactView(*compact.toIntArray()),
        )
        return builder.build()
    }

    private fun action(icon: Int, label: String, command: String): Notification.Action =
        Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(service, icon), label, command(command))
            .build()

    private fun command(action: String): PendingIntent = PendingIntent.getService(
        service,
        0,
        Intent(service, service.javaClass).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Runs a notification button's command; false when [intent] is not one. */
    fun handle(intent: Intent?): Boolean {
        when (intent?.action) {
            ACTION_PLAY -> transport.play()
            ACTION_PAUSE -> transport.pause()
            ACTION_NEXT -> transport.next()
            ACTION_PREVIOUS -> transport.previous()
            ACTION_STOP -> transport.stop()
            else -> return false
        }
        return true
    }

    fun release() {
        session.isActive = false
        session.release()
    }

    companion object {
        const val NOTIFICATION_ID = 0x4d50
        private const val CHANNEL_ID = "mpv_playback"
        private const val ACTION_PLAY = "com.rosenii.player.mpv.PLAY"
        private const val ACTION_PAUSE = "com.rosenii.player.mpv.PAUSE"
        private const val ACTION_NEXT = "com.rosenii.player.mpv.NEXT"
        private const val ACTION_PREVIOUS = "com.rosenii.player.mpv.PREVIOUS"
        private const val ACTION_STOP = "com.rosenii.player.mpv.STOP"
    }
}
