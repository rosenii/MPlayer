package com.rosenii.player

import com.rosenii.player.network.RemoteBrowser
import com.rosenii.player.network.RemoteEntry
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.WebDavResource
import kotlin.coroutines.cancellation.CancellationException

/**
 * WebDAV, OpenList, SMB and FTP sources for the shared remote browser. Emby has its own pages. Uploading and new
 * folders are not available on iOS, so those capabilities keep their defaults.
 */
internal class IosRemoteProvider(private val source: IosNetworkSource) : RemoteBrowser {
    // One client per page, so a folder password typed here is used by the retry.
    private val openList = if (source.type == IosNetworkType.OpenList) openListClient(source) else null

    override suspend fun list(path: String): List<RemoteEntry> {
        val entries = try {
            if (openList != null) listOpenList(source, openList, path) else listNetworkDirectory(source, path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            throw e
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
        return entries.map {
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
    }

    override suspend fun inspectCertificate() = inspectIosCertificate(source.address)

    override fun immediatePlaybackUrl(entry: RemoteEntry): String? = entry.url

    /** WebDAV paths are URLs: the title is the decoded last segment. */
    override suspend fun title(path: String): String? =
        if (source.type == IosNetworkType.WebDav) {
            WebDavResource(path, "", 0L, 0L, null, true).path.substringAfterLast('/')
        } else {
            null
        }

    override fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) {
        openList?.submitSecret(reason, secret, path)
    }
}
