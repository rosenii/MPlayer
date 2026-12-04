package com.rosenii.player

import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.rosenii.player.network.NetworkDataSourceFactory
import com.rosenii.player.network.SourceCallFactory

/**
 * Owns the ExoPlayer instance and exposes it through a [MediaSession], so playback survives the
 * activity and gets the system media notification, lock-screen and Bluetooth controls.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocale.wrap(base))
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // OkHttp (not HttpURLConnection): its client trusts a source's pinned self-signed certificate and
        // answers Basic/Digest challenges for configured network sources (WebDAV, ...), exactly like the
        // file browser does. It follows redirects across http/https by default.
        val http = OkHttpDataSource.Factory(SourceCallFactory)
        // smb:// goes to the SMB data source, ftp(es|s):// to the FTP one; every other scheme to ExoPlayer's default one.
        val dataSources = NetworkDataSourceFactory(DefaultDataSource.Factory(this, http))
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSources))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        session = MediaSession.Builder(this, player).setCallback(ResolveUriCallback()).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing in the background; otherwise shut the service down with the task.
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    /** Controllers send items with only `requestMetadata.mediaUri`; turn them into playable items. */
    private class ResolveUriCallback : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map { item ->
                val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
                if (uri != null) item.buildUpon().setUri(uri).build() else item
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }
    }
}
