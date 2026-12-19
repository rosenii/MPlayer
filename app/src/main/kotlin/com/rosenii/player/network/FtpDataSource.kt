package com.rosenii.player.network

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import org.apache.commons.net.ftp.FTPClient
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * Reads `ftp://`, `ftpes://` and `ftps://` URLs for ExoPlayer with random access, so seeking works: the
 * transfer starts at the requested offset with `REST` (or, for the rare server without it, from the start
 * with the leading bytes skipped).
 *
 * Like [SmbDataSource], the URL carries no credentials: they come from the configured source
 * ([NetworkAuthRegistry]), so passwords never end up in playback history.
 *
 * A transfer that is not read to its end can't be closed politely (the server only answers once it has
 * noticed the data connection is gone), so [close] drops the whole control connection. ExoPlayer opens a
 * new data source on every seek, which then starts from a pooled or fresh connection.
 */
@UnstableApi
class FtpDataSource : BaseDataSource(/* isNetwork = */ true) {
    private var uri: Uri? = null
    private var lease: FtpConnections.Lease? = null
    private var stream: InputStream? = null
    private var opened = false

    /** Bytes left to deliver; [C.LENGTH_UNSET] when the server did not tell the file size. */
    private var bytesRemaining = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        val target = dataSpec.uri
        uri = target
        transferInitializing(dataSpec)
        try {
            val endpoint = resolve(target)
            val path = endpoint.remotePath("")
            val leased = FtpConnections.acquire(endpoint)
            lease = leased
            val client = leased.client

            val size = fileSize(client, path)
            if (size >= 0 && dataSpec.position > size) {
                throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            }
            stream = openStream(client, path, dataSpec.position)

            val available = if (size >= 0) size - dataSpec.position else C.LENGTH_UNSET.toLong()
            bytesRemaining = when {
                dataSpec.length == C.LENGTH_UNSET.toLong() -> available
                available == C.LENGTH_UNSET.toLong() -> dataSpec.length
                else -> minOf(dataSpec.length, available)
            }
        } catch (e: DataSourceException) {
            closeQuietly()
            throw e
        } catch (e: RemoteException) {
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

    /** Size of [path] in bytes, or -1 when the server won't say (playback then runs without a known length). */
    private fun fileSize(client: FTPClient, path: String): Long {
        // SIZE is exact because the connection is in binary mode.
        client.getSize(path)?.trim()?.toLongOrNull()?.let { if (it >= 0) return it }
        val listed = try {
            if (client.hasFeature("MLST")) {
                client.mlistFile(path)?.size
            } else {
                client.listFiles(path).firstOrNull()?.size
            }
        } catch (e: IOException) {
            null
        }
        return listed?.takeIf { it >= 0 } ?: -1L
    }

    /** Starts `RETR` at [position]; throws a [RemoteException] when the server refuses. */
    private fun openStream(client: FTPClient, path: String, position: Long): InputStream {
        client.setRestartOffset(position)
        var input: InputStream? = client.retrieveFileStream(path)
        var toSkip = 0L
        if (input == null && position > 0) {
            // The server may not support REST: read from the start and discard what comes before the position.
            client.setRestartOffset(0L)
            input = client.retrieveFileStream(path)
            toSkip = position
        }
        if (input == null) throw client.failure()
        // From here on the stream owns the data connection, so it must be closed with the lease.
        stream = input
        while (toSkip > 0) {
            val skipped = input.skip(toSkip)
            if (skipped > 0) {
                toSkip -= skipped
            } else {
                if (input.read() < 0) throw EOFException()
                toSkip--
            }
        }
        return input
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val input = stream ?: throw IOException("FTP stream is not open")
        val unknownLength = bytesRemaining == C.LENGTH_UNSET.toLong()
        val wanted = if (unknownLength) length else minOf(bytesRemaining, length.toLong()).toInt()
        val read = try {
            input.read(buffer, offset, wanted)
        } catch (e: IOException) {
            // The connection is useless now; ExoPlayer retries IOExceptions with a new data source.
            lease?.let { FtpConnections.discard(it) }
            throw e
        }
        if (read < 0) {
            if (unknownLength) return C.RESULT_END_OF_INPUT
            throw EOFException()
        }
        if (!unknownLength) bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        bytesRemaining = C.LENGTH_UNSET.toLong()
        closeQuietly()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun closeQuietly() {
        // Closing the stream closes the data connection; then the control connection goes.
        runCatching { stream?.close() }
        stream = null
        lease?.let { FtpConnections.discard(it) }
        lease = null
    }

    /** `ftp[es|s]://host[:port]/path` → the configured source that owns it, with the file as the browsing root. */
    private fun resolve(target: Uri): FtpEndpoint {
        val scheme = target.scheme?.lowercase().orEmpty()
        val host = target.host?.trim('[', ']').orEmpty()
        val port = if (target.port > 0) target.port else FtpEndpoint.defaultPort(scheme)
        val path = target.pathSegments.joinToString("/")
        if (host.isEmpty() || path.isEmpty() || !FtpEndpoint.isFtpScheme(scheme)) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
        }
        val access = NetworkAuthRegistry.ftpAccessFor(scheme, host, port, path)
        return FtpEndpoint.forFile(
            scheme = scheme,
            host = host,
            port = port,
            path = path,
            credentials = access?.credentials ?: FtpCredentials("", ""),
            certSha256 = access?.certSha256.orEmpty(),
        )
    }

    private fun errorCodeOf(e: RemoteException): Int = when (e.reason) {
        RemoteException.Reason.NotFound -> PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
        RemoteException.Reason.Forbidden, RemoteException.Reason.Unauthorized ->
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION

        RemoteException.Reason.Network -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        else -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED
    }
}
