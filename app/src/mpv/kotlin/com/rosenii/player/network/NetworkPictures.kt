package com.rosenii.player.network

import android.content.Context
import android.net.Uri
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException

/** A network picture, read as mpv reads media: SMB, FTP and protected sources go through [MpvStreamProxy]. */
internal fun readNetworkPicture(@Suppress("UNUSED_PARAMETER") context: Context, uri: Uri, maxBytes: Int): ByteArray {
    val address = uri.toString()
    val request = Request.Builder().url(MpvStreamProxy.urlFor(address) ?: address).build()
    SourceCallFactory.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        val body = response.body ?: throw IOException("Empty response")
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        body.byteStream().use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > maxBytes) throw IOException("Picture too large")
            }
        }
        return out.toByteArray()
    }
}
