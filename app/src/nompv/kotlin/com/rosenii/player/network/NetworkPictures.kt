package com.rosenii.player.network

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import java.io.ByteArrayOutputStream
import java.io.IOException

/** A network picture, read with the data sources of playback: source credentials, pinned certificate, smb://, ftp://. */
@OptIn(UnstableApi::class)
internal fun readNetworkPicture(context: Context, uri: Uri, maxBytes: Int): ByteArray {
    val dataSource = NetworkDataSourceFactory(
        DefaultDataSource.Factory(context, OkHttpDataSource.Factory(SourceCallFactory)),
    ).createDataSource()
    try {
        dataSource.open(DataSpec(uri))
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val n = dataSource.read(buffer, 0, buffer.size)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > maxBytes) throw IOException("Picture too large")
        }
        return out.toByteArray()
    } finally {
        runCatching { dataSource.close() }
    }
}
