package com.rosenii.player.ui

import android.content.Context
import android.net.Uri
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.CastDispatch
import com.rosenii.player.network.CastMediaServer
import com.rosenii.player.network.DlnaCast
import com.rosenii.player.player.CastSong
import com.rosenii.player.player.MusicCastSession
import com.rosenii.player.player.MusicRenderer

/**
 * Android's side of the shared [MusicCastSession]. Reuses the video cast plumbing ([DlnaCast] for discovery +
 * AVTransport, [CastMediaServer] for phone files).
 */
object MusicCast {
    private lateinit var app: Context

    private val shared = MusicCastSession(
        object : MusicRenderer {
            override suspend fun send(target: CastDevice, song: CastSong) =
                DlnaCast.canCast(song.address) &&
                    CastDispatch.send(app, target, Uri.parse(song.address), song.title, audio = true)

            override suspend fun pause(target: CastDevice) = DlnaCast.pause(target)
            override suspend fun resume(target: CastDevice) = DlnaCast.resume(target)
            override suspend fun seek(target: CastDevice, positionMs: Long) = DlnaCast.seek(target, positionMs)
            override suspend fun status(target: CastDevice) = DlnaCast.status(target)
            override suspend fun stop(target: CastDevice) {
                DlnaCast.stop(target)
                CastMediaServer.stop()
            }
        },
    )

    /** The one session of the app; it outlives the player page. */
    fun session(context: Context): MusicCastSession {
        app = context.applicationContext
        return shared
    }
}
