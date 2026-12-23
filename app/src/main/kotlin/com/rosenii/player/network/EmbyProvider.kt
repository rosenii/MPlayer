package com.rosenii.player.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

/**
 * A parsed Emby server address plus its sign-in credentials. The base may contain a reverse-proxy
 * path (for example `https://host/emby`); every API URL is appended below it.
 */
class EmbyEndpoint private constructor(
    val base: HttpUrl,
    val username: String,
    val password: String,
    /** SHA-256 fingerprint of the server certificate the user trusts; blank when none. */
    val certSha256: String,
) {
    /** Emby requires a stable device id per client installation/session. */
    val deviceId: String = "MPlayer-" + ("$base|$username".hashCode().toString(16))

    companion object {
        /** The address without credentials/query/fragment, for [NetworkAuthRegistry] certificate pinning. */
        fun baseUrl(address: String): HttpUrl = parseUrl(address)
            .newBuilder()
            .username("")
            .password("")
            .query(null)
            .fragment(null)
            .build()

        /** Accepts http(s)://, emby:// and embys:// addresses; a bare host:port means http. */
        fun parse(
            address: String,
            username: String,
            password: String,
            trustedCertSha256: String = "",
        ): EmbyEndpoint {
            val parsed = parseUrl(address)
            val user = username.ifBlank { parsed.username }
            val pass = if (username.isBlank()) parsed.password else password
            val base = parsed.newBuilder()
                .username("")
                .password("")
                .query(null)
                .fragment(null)
                .build()
            return EmbyEndpoint(base, user, pass, CertFingerprint.normalize(trustedCertSha256))
        }

        private fun parseUrl(address: String): HttpUrl {
            val normalized = normalizeEmbyAddress(address)
            return normalized.toHttpUrlOrNull()
                ?: throw RemoteException(RemoteException.Reason.InvalidAddress, address)
        }
    }
}

private suspend fun <T> OkHttpClient.executeEmby(request: Request, read: (Response) -> T): T =
    try {
        newCall(request).fetch(read)
    } catch (e: IOException) {
        if (e.isCertificateProblem()) {
            throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
        }
        throw RemoteException(RemoteException.Reason.Network, e.message, e)
    }

private fun embyHttp(client: OkHttpClient) = EmbyHttp { url, json, headers ->
    val request = Request.Builder().url(url).apply {
        headers.forEach { (name, value) -> header(name, value) }
        if (json != null) post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
    }.build()
    client.executeEmby(request) { EmbyHttpResponse(it.code, if (it.isSuccessful) it.body?.string() else null) }
}

/**
 * The Android side of [EmbyClient]: OkHttp with certificate pinning, and the plain-list view of a server.
 * The access token is never put into a URL: for playback it is added by
 * [NetworkAuthRegistry.embyTokenInterceptor]. Paths are opaque item-id chains ("view/series/…"),
 * so they survive restarts and can be stored in favorites; [title] resolves their display names.
 */
class EmbyProvider private constructor(
    private val endpoint: EmbyEndpoint,
    private val client: OkHttpClient,
) : EmbyClient(
    base = endpoint.base.toString(),
    username = endpoint.username,
    password = endpoint.password,
    cacheKey = "${endpoint.base}|${endpoint.username}",
    device = "Android",
    deviceId = endpoint.deviceId,
    http = embyHttp(client),
), RemoteProvider {
    constructor(endpoint: EmbyEndpoint) : this(endpoint, HttpClients.forPin(endpoint.certSha256))

    private val itemNames = ConcurrentHashMap<String, String>()

    // The playback path is plain HTTP(S): its OkHttp interceptor needs the token too. The registry can be
    // rebuilt when sources are edited, so it is set on every use.
    override fun onToken(token: String) = NetworkAuthRegistry.setEmbyToken(endpoint.base, token)

    override fun onItem(id: String, name: String) {
        itemNames[id] = name
    }

    override suspend fun inspectCertificate(): ServerCertificate? {
        if (!endpoint.base.isHttps) return null
        return fetchServerCertificate(endpoint.base.host, endpoint.base.port)
    }

    /** Signing in and reading the library list: verifies address, credentials and permissions. */
    override suspend fun checkConnection() {
        views()
    }

    override suspend fun title(path: String): String? {
        if (path.isBlank()) return null
        val id = path.substringAfterLast('/')
        itemNames[id]?.let { return it }
        return try {
            itemName(id)?.also { itemNames[id] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (ignored: Exception) {
            null
        }
    }

    override suspend fun list(path: String): List<RemoteEntry> {
        val parentId = path.substringAfterLast('/')
        if (parentId.isBlank()) {
            return views().map { RemoteEntry(name = it.name, path = it.id, isDirectory = true) }
        }
        return entries(parentId).mapNotNull { entry ->
            val item = entry.item
            val mime = when {
                item.isFolder -> null
                item.mediaType.equals("Audio", ignoreCase = true) || item.type in AUDIO_TYPES -> "audio/*"
                item.mediaType.equals("Video", ignoreCase = true) || item.type in VIDEO_TYPES -> "video/*"
                else -> return@mapNotNull null
            }
            RemoteEntry(
                name = if (item.isFolder) item.name else item.displayTitle,
                path = "$path/${item.id}",
                isDirectory = item.isFolder,
                sizeBytes = entry.sizeBytes,
                modifiedMs = entry.modifiedMs,
                mimeType = mime,
                url = null,
            )
        }
    }

    /** Raw image bytes through the source's pinned HTTP client (which adds the Emby token). */
    override suspend fun imageBytes(url: String): ByteArray? {
        val request = Request.Builder().url(url).build()
        return client.executeEmby(request) { reply ->
            if (!reply.isSuccessful) return@executeEmby null
            try {
                reply.body?.bytes()
            } catch (e: IOException) {
                null
            }
        }
    }

    override suspend fun playbackUrl(entry: RemoteEntry): String {
        // Make sure a login exists; the token itself is added as a header by the HTTP client.
        session()
        return streamUrl(entry)
    }

    /** The direct-play URL needs no API call; browsing already signed in and registered the token. */
    override fun immediatePlaybackUrl(entry: RemoteEntry): String? =
        if (signedInNow()) streamUrl(entry) else null

    private fun streamUrl(entry: RemoteEntry): String =
        streamUrl(entry.path.substringAfterLast('/'), entry.mimeType?.startsWith("audio") == true)

    private companion object {
        val VIDEO_TYPES = setOf("Movie", "Episode", "Video", "MusicVideo", "Trailer", "Recording")
        val AUDIO_TYPES = setOf("Audio", "AudioBook")
    }
}
