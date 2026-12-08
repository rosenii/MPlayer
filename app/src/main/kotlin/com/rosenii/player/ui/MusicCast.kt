package com.rosenii.player.ui

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.CastMediaServer
import com.rosenii.player.network.DlnaCast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 音乐流转: the song that is playing is handed to a DLNA renderer on the local network. While [device] is set the
 * phone's own player stays paused and the music screen shows / controls the renderer (play, pause, seek, next).
 * Reuses the video cast plumbing ([DlnaCast] for discovery + AVTransport, [CastMediaServer] for phone files).
 */
object MusicCast {
    /** The renderer that is playing right now; null = playing on this phone. */
    var device by mutableStateOf<CastDevice?>(null)
        private set

    /** Whether the renderer reports PLAYING. */
    var playing by mutableStateOf(false)

    /** The song last handed to the renderer, so a re-composition never pushes the same song twice. */
    @Volatile var lastUri: String? = null
        private set

    @Volatile private var lastPushAt = 0L

    /** True shortly after a push: renderers briefly report STOPPED while they switch songs, which is not "finished". */
    val justPushed: Boolean get() = SystemClock.elapsedRealtime() - lastPushAt < 5_000L

    /** Sends [uri] to [target] and starts it. Becomes the active device when the renderer accepts it. */
    suspend fun push(context: Context, target: CastDevice, uri: Uri, title: String): Boolean {
        val local = uri.scheme == "content" || uri.scheme == "file"
        lastPushAt = SystemClock.elapsedRealtime()
        val url = if (local) withContext(Dispatchers.IO) { CastMediaServer.publish(context, uri) } else uri.toString()
        val ok = url != null &&
            DlnaCast.play(target, url, title, if (local) CastMediaServer.mime else "audio/*", audio = true)
        lastPushAt = SystemClock.elapsedRealtime()
        if (ok) {
            device = target
            lastUri = uri.toString()
            playing = true
        }
        return ok
    }

    /** Pause / resume on the renderer. If it has already finished the song, resume cannot work, so the song is sent again. */
    suspend fun toggle(context: Context, uri: Uri?, title: String) {
        val target = device ?: return
        if (playing) {
            if (DlnaCast.pause(target)) playing = false
        } else if (DlnaCast.resume(target)) {
            playing = true
        } else if (uri != null) {
            push(context, target, uri, title)
        }
    }

    /** Hands playback back to this phone: stops the renderer and forgets it. */
    suspend fun stop() {
        val target = device ?: return
        device = null
        playing = false
        lastUri = null
        DlnaCast.stop(target)
        CastMediaServer.stop()
    }
}
