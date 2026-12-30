package com.rosenii.player.network

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sends one video / song to a DLNA renderer, choosing how the renderer gets the bytes:
 *  - a phone file (content://, file://): served by [CastMediaServer];
 *  - a network link the renderer can open by itself (plain http, no headers needed): handed over as it is, and checked
 *    a few seconds later: a renderer that accepted the commands but could not open the link makes the phone relay it;
 *  - any other network link (https, site headers, cookies, credentials, HLS, the local spider proxy …): relayed by the
 *    phone through the player's own HTTP client ([CastMediaServer.publishRemote]).
 */
object CastDispatch {
    suspend fun send(context: Context, device: CastDevice, uri: Uri, title: String, audio: Boolean = false): Boolean {
        // A queued song that is not resolved yet is a placeholder (see LazySong); the renderer needs its real stream.
        // Synology files are stored without their session id; the renderer needs it.
        val link = SynologySessions.signed(LazySong.streamOf(uri).toString())
        if (uri.scheme == "content" || uri.scheme == "file") {
            val url = withContext(Dispatchers.IO) { CastMediaServer.publish(context, uri) } ?: return false
            return DlnaCast.play(device, url, title, CastMediaServer.mime, audio)
        }
        if (!CastMediaServer.needsRelay(link)) {
            if (DlnaCast.play(device, link, title, DlnaCast.mimeFor(link, audio), audio) && DlnaCast.awaitStarted(device)) return true
        }
        val source = withContext(Dispatchers.IO) { CastMediaServer.publishRemote(context, link, audio) } ?: return false
        return DlnaCast.play(device, source.url, title, source.mime, audio)
    }
}
