package com.rosenii.player

import com.rosenii.player.network.RemoteBrowser
import com.rosenii.player.network.RemoteEntry
import com.rosenii.player.network.RemoteException
import kotlin.coroutines.cancellation.CancellationException

/**
 * WebDAV, OpenList, SMB and FTP sources for the shared remote browser. Emby has its own pages (only its
 * connection check comes through here). Uploading and new
 * folders are not available on iOS, so those capabilities keep their defaults.
 */
internal class IosRemoteProvider(private val source: IosNetworkSource) : RemoteBrowser {
    /** WebDAV and OpenList share their browsing with Android; null for SMB and FTP (and Emby). */
    private val shared: RemoteBrowser? = when (source.type) {
        IosNetworkType.WebDav -> webDavBrowser(source)
        IosNetworkType.OpenList -> openListBrowser(source)
        else -> null
    }

    override suspend fun list(path: String): List<RemoteEntry> = try {
        shared?.list(path) ?: listNetworkDirectory(source, path).map {
            RemoteEntry(
                name = it.name,
                path = it.path,
                isDirectory = it.isDir,
                sizeBytes = it.sizeBytes,
                modifiedMs = it.modifiedMs,
                mimeType = it.mimeType,
                url = it.url.ifEmpty { null },
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: RemoteException) {
        throw e
    } catch (e: Exception) {
        throw RemoteException(RemoteException.Reason.Network, e.message, e)
    }

    override suspend fun checkConnection() {
        when {
            shared != null -> shared.checkConnection()
            // Reading the library list verifies address, credentials and permissions, as on Android.
            source.type == IosNetworkType.Emby -> embyBackend(source).views()
            else -> list("")
        }
    }

    override suspend fun playbackUrl(entry: RemoteEntry): String =
        shared?.playbackUrl(entry) ?: super.playbackUrl(entry)

    override suspend fun inspectCertificate() = inspectIosCertificate(source.address)

    override fun immediatePlaybackUrl(entry: RemoteEntry): String? = entry.url

    override val supportsUpload: Boolean get() = shared != null

    override suspend fun createFolder(directory: String, name: String) {
        val path = if (directory.isEmpty()) name else "$directory/$name"
        when (source.type) {
            IosNetworkType.WebDav ->
                webDavRequest("MKCOL", iosWebDavUrl(source, path, directory = true), emptyMap(), null)

            IosNetworkType.OpenList -> {
                val client = openListClient(source)
                client.createFolder(client.absolutePath(path))
            }

            else -> throw RemoteException(RemoteException.Reason.Unsupported)
        }
    }

    override suspend fun upload(directory: String, name: String, mimeType: String?, data: ByteArray) {
        val path = if (directory.isEmpty()) name else "$directory/$name"
        when (source.type) {
            IosNetworkType.WebDav -> webDavRequest(
                "PUT",
                iosWebDavUrl(source, path, directory = false),
                mapOf("Content-Type" to (mimeType ?: "application/octet-stream")),
                data,
            )

            IosNetworkType.OpenList -> openListClient(source).upload(path, mimeType, data)
            else -> throw RemoteException(RemoteException.Reason.Unsupported)
        }
    }

    private fun webDavAuth(): Map<String, String> =
        if (source.username.isNotEmpty() || source.password.isNotEmpty()) {
            mapOf("Authorization" to basicAuth(source.username, source.password))
        } else {
            emptyMap()
        }

    private suspend fun webDavRequest(
        method: String,
        url: String,
        headers: Map<String, String>,
        data: ByteArray?,
    ) {
        val response = try {
            iosHttp(
                url = url,
                method = method,
                headers = webDavAuth() + headers,
                timeoutSeconds = 120.0,
                data = data?.toNSData(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            throw e
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
        when (response.status) {
            200, 201, 204 -> Unit
            401 -> throw RemoteException(RemoteException.Reason.Unauthorized)
            403, 405 -> throw RemoteException(RemoteException.Reason.Forbidden)
            404, 409 -> throw RemoteException(RemoteException.Reason.NotFound)
            else -> throw RemoteException(RemoteException.Reason.Server, "HTTP ${response.status}")
        }
    }

    override fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) {
        shared?.submitSecret(reason, secret, path)
    }
}
