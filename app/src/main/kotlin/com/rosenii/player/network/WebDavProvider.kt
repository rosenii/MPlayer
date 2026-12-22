package com.rosenii.player.network

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * A parsed WebDAV address plus its credentials. Shared by the browser ([WebDavProvider])
 * and by playback ([NetworkAuthRegistry]) so both talk to the server the same way.
 */
class WebDavEndpoint private constructor(
    val base: HttpUrl,
    val username: String,
    val password: String,
    /** SHA-256 fingerprint of the server certificate the user trusts; blank when none. */
    val certSha256: String,
) {
    /** Full URL of [path] (relative to the root, decoded); directories get a trailing slash. */
    fun urlFor(path: String, directory: Boolean): HttpUrl {
        val builder = base.newBuilder().encodedPath("/")
        (base.pathSegments + path.split('/')).filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
        if (directory) builder.addPathSegment("")
        return builder.build()
    }

    companion object {
        /** Accepts http(s):// and dav(s):// / webdav(s):// addresses; a bare host:port means http. */
        fun parse(
            address: String,
            username: String,
            password: String,
            trustedCertSha256: String = "",
            rootPath: String = "/",
        ): WebDavEndpoint {
            val text = address.trim()
            val normalized = when {
                text.startsWith("webdavs://", ignoreCase = true) -> "https://" + text.substring(10)
                text.startsWith("webdav://", ignoreCase = true) -> "http://" + text.substring(9)
                text.startsWith("davs://", ignoreCase = true) -> "https://" + text.substring(7)
                text.startsWith("dav://", ignoreCase = true) -> "http://" + text.substring(6)
                "://" !in text -> "http://$text"
                else -> text
            }
            val parsed = normalized.toHttpUrlOrNull()
                ?: throw RemoteException(RemoteException.Reason.InvalidAddress, address)
            val user = username.ifBlank { parsed.username }
            val pass = if (username.isBlank()) parsed.password else password
            val addressBase = parsed.newBuilder().username("").password("").query(null).fragment(null).build()
            // The root directory is appended to whatever path the address already has.
            val rootSegments = rootPath.split('/').map { it.trim() }.filter { it.isNotEmpty() }
            val base = if (rootSegments.isEmpty()) {
                addressBase
            } else {
                addressBase.newBuilder().apply { rootSegments.forEach { addPathSegment(it) } }.build()
            }
            return WebDavEndpoint(base, user, pass, CertFingerprint.normalize(trustedCertSha256))
        }
    }
}

/** WebDAV over HTTP(S) with Basic or Digest authentication (see [SourceAuth]); lists one directory per PROPFIND (Depth: 1). */
class WebDavProvider(private val endpoint: WebDavEndpoint) : RemoteProvider {
    private val client = HttpClients.forPin(endpoint.certSha256)

    override suspend fun inspectCertificate(): ServerCertificate? {
        if (!endpoint.base.isHttps) return null
        return fetchServerCertificate(endpoint.base.host, endpoint.base.port)
    }

    /** PROPFIND on the root only (Depth: 0), without reading the listing. */
    override suspend fun checkConnection() {
        propfind(endpoint.urlFor("", directory = true), depth = "0") { r -> requireSuccess(r.code) }
    }

    override val supportsUpload: Boolean get() = true

    private val uploadClient by lazy { client.forUpload() }

    /** `PUT` of the file into [directory]; WebDAV servers replace an existing file. */
    override suspend fun upload(directory: String, name: String, mimeType: String?, sizeBytes: Long, open: () -> InputStream) {
        val childPath = if (directory.isEmpty()) name else "$directory/$name"
        val request = Request.Builder()
            .url(endpoint.urlFor(childPath, directory = false))
            .put(streamingBody(mimeType, sizeBytes, open))
            .build()
        try {
            uploadClient.newCall(request).fetch { r ->
                when (r.code) {
                    200, 201, 204 -> Unit
                    401 -> throw RemoteException(RemoteException.Reason.Unauthorized)
                    // 405: the server does not accept PUT here (read-only share).
                    403, 405 -> throw RemoteException(RemoteException.Reason.Forbidden)
                    // 409: the parent directory does not exist.
                    404, 409 -> throw RemoteException(RemoteException.Reason.NotFound)
                    else -> throw RemoteException(RemoteException.Reason.Server, "HTTP ${r.code}")
                }
            }
        } catch (e: IOException) {
            if (e.isCertificateProblem()) throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
    }

    /** `MKCOL`; 201 on success, 405 when something of that name already exists. */
    override suspend fun createFolder(directory: String, name: String) {
        val childPath = if (directory.isEmpty()) name else "$directory/$name"
        val request = Request.Builder()
            .url(endpoint.urlFor(childPath, directory = true))
            .method("MKCOL", null)
            .build()
        try {
            client.newCall(request).fetch { r ->
                when (r.code) {
                    200, 201, 204 -> Unit
                    401 -> throw RemoteException(RemoteException.Reason.Unauthorized)
                    403 -> throw RemoteException(RemoteException.Reason.Forbidden)
                    405 -> throw RemoteException(RemoteException.Reason.Server, "HTTP 405")
                    404, 409 -> throw RemoteException(RemoteException.Reason.NotFound)
                    else -> throw RemoteException(RemoteException.Reason.Server, "HTTP ${r.code}")
                }
            }
        } catch (e: IOException) {
            if (e.isCertificateProblem()) throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
    }

    private suspend fun <T> propfind(url: HttpUrl, depth: String, read: (Response) -> T): T {
        val request = Request.Builder()
            .url(url)
            .method("PROPFIND", WebDavListing.PROPFIND_BODY.toRequestBody(XML))
            .header("Depth", depth)
            .build()
        return try {
            client.newCall(request).fetch(read)
        } catch (e: IOException) {
            if (e.isCertificateProblem()) throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
    }

    private fun requireSuccess(code: Int) {
        when (code) {
            200, 207 -> Unit
            401 -> throw RemoteException(RemoteException.Reason.Unauthorized)
            403 -> throw RemoteException(RemoteException.Reason.Forbidden)
            404 -> throw RemoteException(RemoteException.Reason.NotFound)
            else -> throw RemoteException(RemoteException.Reason.Server, "HTTP $code")
        }
    }

    override suspend fun list(path: String): List<RemoteEntry> {
        val url = endpoint.urlFor(path, directory = true)
        return propfind(url, depth = "1") { r ->
            requireSuccess(r.code)
            val body = r.body?.string()
                ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
            parseMultiStatus(body, url, path)
        }
    }

    private fun parseMultiStatus(body: String, requestUrl: HttpUrl, parentPath: String): List<RemoteEntry> {
        val selfPath = Uri.decode(requestUrl.encodedPath).trim('/')
        val result = ArrayList<RemoteEntry>()
        WebDavListing.parse(body).forEachIndexed { index, item ->
            val entryPath = item.path
            val name = entryPath.substringAfterLast('/').ifBlank { item.displayName }
            val isSelf = entryPath == selfPath ||
                (index == 0 && item.isCollection && entryPath.substringAfterLast('/') == selfPath.substringAfterLast('/'))
            // Hidden entries (".recycle", ".DS_Store") are never media.
            if (!isSelf && name.isNotBlank() && !name.startsWith(".")) {
                val childPath = if (parentPath.isEmpty()) name else "$parentPath/$name"
                result += RemoteEntry(
                    name = name,
                    path = childPath,
                    isDirectory = item.isCollection,
                    sizeBytes = item.sizeBytes,
                    modifiedMs = item.modifiedMs,
                    mimeType = item.contentType?.substringBefore(';')?.trim(),
                    url = if (item.isCollection) null else endpoint.urlFor(childPath, directory = false).toString(),
                )
            }
        }
        return result
    }

    private companion object {
        val XML = "application/xml; charset=utf-8".toMediaType()
    }
}
