package com.rosenii.player.network

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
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
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * A parsed WebDAV address plus the HTTP Basic header for it. Shared by the browser ([WebDavProvider])
 * and by playback ([NetworkAuthRegistry]) so both talk to the server the same way.
 */
class WebDavEndpoint private constructor(
    val base: HttpUrl,
    val authorization: String?,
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
        fun parse(address: String, username: String, password: String): WebDavEndpoint {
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
            val base = parsed.newBuilder().username("").password("").query(null).fragment(null).build()
            val header = if (user.isNotEmpty()) Credentials.basic(user, pass, Charsets.UTF_8) else null
            return WebDavEndpoint(base, header)
        }
    }
}

/** WebDAV over HTTP(S) with Basic authentication; lists one directory per PROPFIND (Depth: 1). */
class WebDavProvider(private val endpoint: WebDavEndpoint) : RemoteProvider {

    override suspend fun list(path: String): List<RemoteEntry> {
        val url = endpoint.urlFor(path, directory = true)
        val request = Request.Builder()
            .url(url)
            .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML))
            .header("Depth", "1")
            .apply { endpoint.authorization?.let { header("Authorization", it) } }
            .build()
        val response = try {
            client.newCall(request).await()
        } catch (e: IOException) {
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
        return response.use { r ->
            when (r.code) {
                200, 207 -> Unit
                401 -> throw RemoteException(RemoteException.Reason.Unauthorized)
                403 -> throw RemoteException(RemoteException.Reason.Forbidden)
                404 -> throw RemoteException(RemoteException.Reason.NotFound)
                else -> throw RemoteException(RemoteException.Reason.Server, "HTTP ${r.code}")
            }
            val stream = r.body?.byteStream()
                ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
            withContext(Dispatchers.IO) {
                try {
                    parseMultiStatus(stream, url, path)
                } catch (e: org.xmlpull.v1.XmlPullParserException) {
                    throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
                } catch (e: IOException) {
                    throw RemoteException(RemoteException.Reason.Network, e.message, e)
                }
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
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}

/** Cancellable OkHttp call: cancelling the coroutine cancels the request. */
private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isCancelled) response.close() else cont.resume(response)
            }
        },
    )
}
