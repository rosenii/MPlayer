package com.rosenii.player.network

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Sends `smb://` to [SmbDataSource], `ftp://`, `ftpes://` and `ftps://` to [FtpDataSource] and everything else
 * to [fallback] (ExoPlayer's [DataSource] for file, content, http(s) and so on). The scheme is only known at
 * [open], so the right source is chosen then.
 */
@UnstableApi
class NetworkDataSourceFactory(private val fallback: DataSource.Factory) : DataSource.Factory {
    override fun createDataSource(): DataSource = SchemeRoutingDataSource(fallback.createDataSource())
}

@UnstableApi
private class SchemeRoutingDataSource(private val fallback: DataSource) : DataSource {
    private val listeners = ArrayList<TransferListener>()
    private val custom = HashMap<String, DataSource>()
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        fallback.addTransferListener(transferListener)
        custom.values.forEach { it.addTransferListener(transferListener) }
    }

    private fun customSource(key: String, create: () -> DataSource): DataSource =
        custom.getOrPut(key) {
            create().also { created -> listeners.forEach(created::addTransferListener) }
        }

    override fun open(dataSpec: DataSpec): Long {
        check(active == null) { "Already open" }
        val scheme = dataSpec.uri.scheme?.lowercase()
        val source = when {
            scheme == "smb" -> customSource("smb") { SmbDataSource() }
            FtpEndpoint.isFtpScheme(scheme) -> customSource("ftp") { FtpDataSource() }
            else -> fallback
        }
        active = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active?.read(buffer, offset, length) ?: throw IOException("Data source is not open")

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            active?.close()
        } finally {
            active = null
        }
    }
}
