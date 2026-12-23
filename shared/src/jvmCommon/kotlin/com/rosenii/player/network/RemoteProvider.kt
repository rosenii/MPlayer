package com.rosenii.player.network

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * A remote source on Android: what the shared browser page needs, plus uploading and a cheap connection check.
 * Returned from [createRemoteProvider].
 */
interface RemoteProvider : RemoteBrowser {
    /** Throws a [RemoteException] when the source can't be reached or rejects the credentials. Cheap: no listing. */
    suspend fun checkConnection() {
        list("")
    }

    /**
     * Uploads one file into the directory [directory] (relative to the source root, "" for the root) under
     * [name], replacing a file of the same name. [sizeBytes] is the exact length. [open] may be called more than
     * once (authentication or a redirect can make the request be sent again), each call returning a fresh stream.
     */
    suspend fun upload(directory: String, name: String, mimeType: String?, sizeBytes: Long, open: () -> InputStream) {
        throw RemoteException(RemoteException.Reason.Unsupported)
    }
}

/** A request body that streams [open] (re-openable, never buffered in memory). */
internal fun streamingBody(mimeType: String?, sizeBytes: Long, open: () -> InputStream): RequestBody =
    object : RequestBody() {
        override fun contentType(): MediaType? =
            (mimeType ?: "application/octet-stream").toMediaTypeOrNull() ?: "application/octet-stream".toMediaTypeOrNull()

        override fun contentLength(): Long = sizeBytes

        override fun writeTo(sink: BufferedSink) {
            open().use { sink.writeAll(it.source()) }
        }
    }

/** [client] with timeouts that suit a large upload: the server may take minutes to answer after the last byte. */
internal fun OkHttpClient.forUpload(): OkHttpClient = newBuilder()
    .writeTimeout(2, TimeUnit.MINUTES)
    .readTimeout(10, TimeUnit.MINUTES)
    .build()

/** Returns the provider for [source], or null when its type is not supported yet. */
fun createRemoteProvider(source: NetworkSource): RemoteProvider? = when (source.type) {
    NetworkSourceType.WebDav -> try {
        WebDavProvider(
            WebDavEndpoint.parse(
                source.address,
                source.username,
                source.password,
                source.trustedCertSha256,
                source.rootPath,
            ),
        )
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    NetworkSourceType.OpenList -> try {
        OpenListProvider(
            OpenListEndpoint.parse(
                source.address,
                source.username,
                source.password,
                source.trustedCertSha256,
                source.rootPath,
            ),
        )
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    NetworkSourceType.Smb -> try {
        SmbProvider(SmbEndpoint.parse(source.address, source.username, source.password, source.rootPath))
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    NetworkSourceType.Ftp -> try {
        FtpProvider(
            FtpEndpoint.parse(
                source.address,
                source.username,
                source.password,
                source.trustedCertSha256,
                source.rootPath,
            ),
        )
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    NetworkSourceType.Emby -> try {
        EmbyProvider(
            EmbyEndpoint.parse(
                source.address,
                source.username,
                source.password,
                source.trustedCertSha256,
            ),
        )
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    else -> null
}

/** Shows a configuration error (for example an invalid address) through the normal error UI. */
private class FailedProvider(private val error: RemoteException) : RemoteProvider {
    override suspend fun list(path: String): List<RemoteEntry> = throw error
}
