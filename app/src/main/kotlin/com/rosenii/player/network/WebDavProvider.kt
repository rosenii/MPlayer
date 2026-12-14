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
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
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
            .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML))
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
            val stream = r.body?.byteStream()
                ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
            try {
                parseMultiStatus(stream, url, path)
            } catch (e: org.xmlpull.v1.XmlPullParserException) {
                throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
            }
        }
    }

    private fun parseMultiStatus(stream: InputStream, requestUrl: HttpUrl, parentPath: String): List<RemoteEntry> {
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(stream, null)

        val selfPath = Uri.decode(requestUrl.encodedPath).trim('/')
        val result = ArrayList<RemoteEntry>()

        var responseIndex = 0
        var href = ""
        var displayName = ""
        var length = 0L
        var modified = 0L
        var contentType: String? = null
        var collection = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.lowercase()) {
                    "response" -> {
                        href = ""
                        displayName = ""
                        length = 0L
                        modified = 0L
                        contentType = null
                        collection = false
                    }

                    "href" -> if (href.isEmpty()) href = parser.nextText().trim()
                    "displayname" -> displayName = parser.nextText().trim()
                    "getcontentlength" -> length = parser.nextText().trim().toLongOrNull() ?: 0L
                    "getlastmodified" -> modified = parseHttpDate(parser.nextText().trim())
                    "getcontenttype" -> contentType = parser.nextText().trim().ifEmpty { null }
                    "collection" -> collection = true
                }
            } else if (event == XmlPullParser.END_TAG && parser.name.equals("response", ignoreCase = true)) {
                val first = responseIndex++ == 0
                // Uri.path is already percent-decoded; only fall back to decoding by hand when parsing fails.
                val entryPath = (Uri.parse(href).path ?: Uri.decode(href)).trim('/')
                val name = entryPath.substringAfterLast('/').ifBlank { displayName }
                val isSelf = entryPath == selfPath ||
                    (first && collection && entryPath.substringAfterLast('/') == selfPath.substringAfterLast('/'))
                // Hidden entries (".recycle", ".DS_Store") are never media.
                if (!isSelf && name.isNotBlank() && !name.startsWith(".")) {
                    val childPath = if (parentPath.isEmpty()) name else "$parentPath/$name"
                    result += RemoteEntry(
                        name = name,
                        path = childPath,
                        isDirectory = collection,
                        sizeBytes = length,
                        modifiedMs = modified,
                        mimeType = contentType?.substringBefore(';')?.trim(),
                        url = if (collection) null else endpoint.urlFor(childPath, directory = false).toString(),
                    )
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseHttpDate(text: String): Long {
        if (text.isEmpty()) return 0L
        return HTTP_DATE_PATTERNS.firstNotNullOfOrNull { pattern ->
            runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }.parse(text)?.time
            }.getOrNull()
        } ?: 0L
    }

    private companion object {
        val XML = "application/xml; charset=utf-8".toMediaType()
        const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:displayname/><d:getcontentlength/><d:getlastmodified/><d:getcontenttype/><d:resourcetype/></d:prop></d:propfind>"""
        val HTTP_DATE_PATTERNS = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
        )
    }
}
