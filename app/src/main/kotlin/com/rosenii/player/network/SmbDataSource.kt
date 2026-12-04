package com.rosenii.player.network

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.share.File
import java.io.IOException
import java.util.EnumSet

/**
 * Reads `smb://host[:port]/share/path` for ExoPlayer with random access, so seeking works.
 *
 * The URL carries no credentials: they come from the configured source ([NetworkAuthRegistry]), like
 * Basic/Digest for WebDAV, so passwords never end up in playback history. Reads are done in large
 * blocks (up to what the server allows in one request) and served from memory, because ExoPlayer asks
 * for a few KB at a time and one network round trip per call would be far too slow.
 */
@UnstableApi
class SmbDataSource : BaseDataSource(/* isNetwork = */ true) {
    private var uri: Uri? = null
    private var endpoint: SmbEndpoint? = null
    private var lease: SmbConnections.Lease? = null
    private var file: File? = null
    private var opened = false

    /** Next file offset to fetch from the server. */
    private var filePosition = 0L
    private var bytesRemaining = 0L
    private var block = ByteArray(0)
    private var blockStart = 0
    private var blockEnd = 0

    override fun open(dataSpec: DataSpec): Long {
        val target = dataSpec.uri
        uri = target
        transferInitializing(dataSpec)
        try {
            val resolved = resolve(target)
            endpoint = resolved
            val sharePath = resolved.sharePath("").replace('/', '\\')

            val size = openFile(resolved, sharePath)
            if (dataSpec.position > size) {
                throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            }
            filePosition = dataSpec.position
            bytesRemaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                size - dataSpec.position
            } else {
                minOf(dataSpec.length, size - dataSpec.position)
            }
        } catch (e: DataSourceException) {
            closeQuietly()
            throw e
        } catch (e: SMBApiException) {
            closeQuietly()
            throw DataSourceException(e, errorCodeOf(e))
        } catch (e: Exception) {
            closeQuietly()
            throw if (e is IOException) e else IOException(e)
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    /** Opens the file on a pooled connection, retrying once on a new connection if the pooled one had died. */
    private fun openFile(resolved: SmbEndpoint, sharePath: String): Long {
        var attempt = 0
        while (true) {
            val leased = SmbConnections.acquire(resolved)
            try {
                val handle = leased.share.openFile(
                    sharePath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null,
                )
                val size = try {
                    handle.fileInformation.standardInformation.endOfFile
                } catch (e: Exception) {
                    runCatching { handle.close() }
                    throw e
                }
                // Only now is the lease owned by this data source (and released by close()).
                lease = leased
                file = handle
                block = ByteArray(leased.maxReadSize)
                blockStart = 0
                blockEnd = 0
                return size
            } catch (e: SMBApiException) {
                SmbConnections.release(leased)
                throw e
            } catch (e: Exception) {
                SmbConnections.discard(leased)
                SmbConnections.release(leased)
                if (attempt++ >= 1) throw e
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        if (blockStart == blockEnd && !fillBlock()) return C.RESULT_END_OF_INPUT

        val count = minOf(length, blockEnd - blockStart, bytesRemaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        System.arraycopy(block, blockStart, buffer, offset, count)
        blockStart += count
        bytesRemaining -= count
        bytesTransferred(count)
        return count
    }

    /** Fetches the next block from the server; false at the end of the file. */
    private fun fillBlock(): Boolean {
        val current = file ?: throw IOException("SMB file is not open")
        val wanted = minOf(block.size.toLong(), bytesRemaining).toInt()
        val read = try {
            current.read(block, filePosition, 0, wanted)
        } catch (e: SMBApiException) {
            throw IOException(e)
        } catch (e: RuntimeException) {
            // A dropped connection surfaces as SMBJ's runtime exceptions; ExoPlayer retries IOExceptions.
            lease?.let { SmbConnections.discard(it) }
            throw IOException(e)
        }
        if (read <= 0) return false
        filePosition += read
        blockStart = 0
        blockEnd = read
        return true
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        endpoint = null
        blockStart = 0
        blockEnd = 0
        block = ByteArray(0)
        closeQuietly()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun closeQuietly() {
        runCatching { file?.close() }
        file = null
        lease?.let { SmbConnections.release(it) }
        lease = null
    }

    /** `smb://host[:port]/share/path` → the configured source that owns it, with the file as the browsing root. */
    private fun resolve(target: Uri): SmbEndpoint {
        val host = target.host?.trim('[', ']').orEmpty()
        val port = if (target.port > 0) target.port else SmbEndpoint.DEFAULT_PORT
        val segments = target.pathSegments
        if (host.isEmpty() || segments.size < 2) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
        }
        val share = segments.first()
        val path = segments.drop(1).joinToString("/")
        val credentials = NetworkAuthRegistry.smbCredentialsFor(host, port, share, path)
            ?: SmbCredentials("", "", "")
        return SmbEndpoint.forFile(host, port, share, path, credentials)
    }

    private fun errorCodeOf(e: SMBApiException): Int = when (e.toRemoteException().reason) {
        RemoteException.Reason.NotFound -> PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
        RemoteException.Reason.Forbidden, RemoteException.Reason.Unauthorized ->
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION

        else -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED
    }
}

/**
 * Sends `smb://` to [SmbDataSource] and everything else to [fallback] (ExoPlayer's [DataSource] for
 * file, content, http(s) and so on). The scheme is only known at [open], so the right source is chosen then.
 */
@UnstableApi
class SmbAwareDataSourceFactory(private val fallback: DataSource.Factory) : DataSource.Factory {
    override fun createDataSource(): DataSource = SchemeRoutingDataSource(fallback.createDataSource())
}

@UnstableApi
private class SchemeRoutingDataSource(private val fallback: DataSource) : DataSource {
    private val listeners = ArrayList<TransferListener>()
    private var smb: SmbDataSource? = null
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        fallback.addTransferListener(transferListener)
        smb?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        check(active == null) { "Already open" }
        val source = if (dataSpec.uri.scheme.equals("smb", ignoreCase = true)) {
            smb ?: SmbDataSource().also { created ->
                listeners.forEach(created::addTransferListener)
                smb = created
            }
        } else {
            fallback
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
