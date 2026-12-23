package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Status and body of one PROPFIND answer; [body] may be null when the request did not succeed. */
class WebDavResponse(val status: Int, val body: String?)

/** What a platform supplies to [WebDavBrowser]: its URL building and HTTP stack. */
interface WebDavHttp {
    /** Full URL of the directory [path] (relative to the source root, decoded). */
    fun directoryUrl(path: String): String

    /**
     * URL of the file [path], listed as [href] in the answer for [directoryUrl]. Null leaves the entry out
     * (for example a link to another server, which must not receive the credentials).
     */
    fun fileUrl(directoryUrl: String, path: String, href: String): String?

    /** Throws [RemoteException] (Network / Certificate) when there is no answer. */
    suspend fun propfind(url: String, depth: String): WebDavResponse
}

/** WebDAV browsing shared by all platforms: one PROPFIND (Depth: 1) per directory. */
class WebDavBrowser(private val http: WebDavHttp) : RemoteBrowser {
    /** PROPFIND on the root only (Depth: 0), without reading the listing. */
    override suspend fun checkConnection() {
        val response = http.propfind(http.directoryUrl(""), "0")
        WebDavListing.propfindError(response.status)?.let { throw it }
    }

    override suspend fun list(path: String): List<RemoteEntry> {
        val url = http.directoryUrl(path)
        val response = http.propfind(url, "1")
        WebDavListing.propfindError(response.status)?.let { throw it }
        val body = response.body ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
        // Large folders make large answers: parse them off the caller's (main) thread.
        return withContext(Dispatchers.Default) {
            val selfPath = WebDavResource(url, "", 0L, 0L, null, true).path
            WebDavListing.children(body, selfPath).mapNotNull { (name, item) ->
                val childPath = if (path.isEmpty()) name else "$path/$name"
                val fileUrl = if (item.isCollection) null else http.fileUrl(url, childPath, item.href) ?: return@mapNotNull null
                RemoteEntry(
                    name = name,
                    path = childPath,
                    isDirectory = item.isCollection,
                    sizeBytes = item.sizeBytes,
                    modifiedMs = item.modifiedMs,
                    mimeType = item.contentType?.substringBefore(';')?.trim(),
                    url = fileUrl,
                )
            }
        }
    }
}
