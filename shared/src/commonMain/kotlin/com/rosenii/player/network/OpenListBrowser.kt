package com.rosenii.player.network

import kotlin.coroutines.cancellation.CancellationException

/** OpenList browsing shared by all platforms; [downloadUrl] builds `/d/<path>?sign=…` with the platform's encoding. */
class OpenListBrowser(
    private val client: OpenListClient,
    private val downloadUrl: (absolutePath: String, sign: String?) -> String,
) : RemoteBrowser {
    override suspend fun checkConnection() = client.checkConnection()

    override fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) =
        client.submitSecret(reason, secret, path)

    override suspend fun list(path: String): List<RemoteEntry> = client.list(client.absolutePath(path)).map { item ->
        val childPath = if (path.isEmpty()) item.name else "$path/${item.name}"
        RemoteEntry(
            name = item.name,
            path = childPath,
            isDirectory = item.isDirectory,
            sizeBytes = item.sizeBytes,
            modifiedMs = item.modifiedMs,
            url = if (item.isDirectory) null else downloadUrl(client.absolutePath(childPath), item.sign),
        )
    }

    /**
     * Asks the server for a fresh signature, because the one from the (possibly cached) listing may have
     * expired. Falls back to the listing's URL when the lookup fails.
     */
    override suspend fun playbackUrl(entry: RemoteEntry): String {
        val absolute = client.absolutePath(entry.path)
        val fresh = try {
            downloadUrl(absolute, client.sign(absolute))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return fresh ?: entry.url ?: downloadUrl(absolute, null)
    }
}
