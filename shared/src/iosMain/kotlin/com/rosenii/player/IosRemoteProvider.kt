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

    override fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) {
        shared?.submitSecret(reason, secret, path)
    }
}
