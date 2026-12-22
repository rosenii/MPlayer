package com.rosenii.player.network

import okhttp3.Response
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import kotlin.coroutines.cancellation.CancellationException

/**
 * A parsed OpenList (AList-compatible) address plus its credentials. Shared by the browser
 * ([OpenListProvider]) and by [NetworkAuthRegistry], which needs the base URL to pin certificates for playback.
 *
 * Unlike WebDAV, [rootPath] is a path inside OpenList's own virtual file system, not a URL path:
 * the address is only the site (for example `http://nas:5244`, or `https://host/openlist` behind a reverse proxy).
 */
class OpenListEndpoint private constructor(
    val base: HttpUrl,
    val username: String,
    val password: String,
    /** SHA-256 fingerprint of the server certificate the user trusts; blank when none. */
    val certSha256: String,
    /** Directory browsing starts in, absolute inside OpenList, without a trailing slash ("" is "/"). */
    val rootPath: String,
) {
    /** Absolute OpenList path of [relative] (a path relative to the browsing root, decoded). */
    fun absolutePath(relative: String): String {
        val segments = (rootPath.split('/') + relative.split('/')).filter { it.isNotEmpty() }
        return "/" + segments.joinToString("/")
    }

    fun apiUrl(vararg segments: String): HttpUrl =
        base.newBuilder().apply { segments.forEach { addPathSegment(it) } }.build()

    /** `/d/<path>?sign=…`: OpenList's download endpoint, which redirects to or proxies the real file. */
    fun downloadUrl(absolutePath: String, sign: String?): HttpUrl =
        base.newBuilder().apply {
            addPathSegment("d")
            absolutePath.split('/').filter { it.isNotEmpty() }.forEach { addPathSegment(it) }
            if (!sign.isNullOrEmpty()) addQueryParameter("sign", sign)
        }.build()

    /** Identifies the logged-in session, so a token is reused until the credentials or address change. */
    val sessionKey: String get() = "$base|$username|${password.hashCode()}"

    companion object {
        /** Accepts http(s):// addresses; a bare host:port means http. */
        fun parse(
            address: String,
            username: String,
            password: String,
            trustedCertSha256: String = "",
            rootPath: String = "/",
        ): OpenListEndpoint {
            val normalized = normalizeOpenListAddress(address)
            val parsed = normalized.toHttpUrlOrNull()
                ?: throw RemoteException(RemoteException.Reason.InvalidAddress, address)
            val user = username.ifBlank { parsed.username }
            val pass = if (username.isBlank()) parsed.password else password
            val base = parsed.newBuilder().username("").password("").query(null).fragment(null).build()
            val root = rootPath.split('/').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("/")
            return OpenListEndpoint(
                base = base,
                username = user,
                password = pass,
                certSha256 = CertFingerprint.normalize(trustedCertSha256),
                rootPath = if (root.isEmpty()) "" else "/$root",
            )
        }
    }
}

/**
 * OpenList / AList v3 through its REST API: `POST /api/auth/login`, `/api/fs/list` and `/api/fs/get`.
 * Without a username the server is browsed as a guest. Files are played through `/d/<path>?sign=…`,
 * which the server answers with a redirect (or proxies, depending on the storage) and which needs
 * no Authorization header, so ExoPlayer can use it as it is and no credentials end up in playback history.
 */
class OpenListProvider(private val endpoint: OpenListEndpoint) : RemoteProvider {
    private val client = HttpClients.forPin(endpoint.certSha256)

    /** The protocol is shared with iOS; only the HTTP calls are made here. */
    private val api = OpenListClient(
        base = endpoint.base.toString().trimEnd('/'),
        username = endpoint.username,
        password = endpoint.password,
        sessionKey = endpoint.sessionKey,
        rootPath = endpoint.rootPath,
        http = OpenListHttp(::post),
    )

    override suspend fun inspectCertificate(): ServerCertificate? {
        if (!endpoint.base.isHttps) return null
        return fetchServerCertificate(endpoint.base.host, endpoint.base.port)
    }

    override suspend fun checkConnection() = api.checkConnection()

    override fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) =
        api.submitSecret(reason, secret, path)

    override suspend fun list(path: String): List<RemoteEntry> = api.list(endpoint.absolutePath(path)).map { item ->
        val childPath = if (path.isEmpty()) item.name else "$path/${item.name}"
        RemoteEntry(
            name = item.name,
            path = childPath,
            isDirectory = item.isDirectory,
            sizeBytes = item.sizeBytes,
            modifiedMs = item.modifiedMs,
            url = if (item.isDirectory) null else endpoint.downloadUrl(endpoint.absolutePath(childPath), item.sign).toString(),
        )
    }

    /**
     * Asks the server for a fresh signature, because the one from the (possibly cached) listing may have
     * expired. Falls back to the listing's URL when the lookup fails.
     */
    override suspend fun playbackUrl(entry: RemoteEntry): String {
        val absolute = endpoint.absolutePath(entry.path)
        val fresh = try {
            endpoint.downloadUrl(absolute, api.sign(absolute)).toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return fresh ?: entry.url ?: endpoint.downloadUrl(absolute, null).toString()
    }

    override val supportsUpload: Boolean get() = true

    private val uploadClient by lazy { client.forUpload() }

    /**
     * `PUT /api/fs/put` with the target path in the `File-Path` header (percent-encoded) and the file as the body.
     * Re-logs in once when the token expired. An existing file of the same name is replaced.
     */
    override suspend fun upload(directory: String, name: String, mimeType: String?, sizeBytes: Long, open: () -> InputStream) {
        val parent = endpoint.absolutePath(directory)
        val target = endpoint.absolutePath(if (directory.isEmpty()) name else "$directory/$name")
        var retriedLogin = false
        while (true) {
            val token = api.token()
            val request = Request.Builder()
                .url(endpoint.apiUrl("api", "fs", "put"))
                .put(streamingBody(mimeType, sizeBytes, open))
                .header("File-Path", URLEncoder.encode(target, "UTF-8").replace("+", "%20"))
                .apply {
                    if (token != null) header("Authorization", token)
                    api.passwordFor(parent).takeIf { it.isNotEmpty() }?.let { header("Password", it) }
                }
                .build()
            val answer = try {
                uploadClient.newCall(request).fetch(::response)
            } catch (e: IOException) {
                if (e.isCertificateProblem()) throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
                throw RemoteException(RemoteException.Reason.Network, e.message, e)
            }
            if (api.isExpiredToken(answer) && token != null && !retriedLogin) {
                api.forgetToken()
                retriedLogin = true
                continue
            }
            api.requireOk(answer)
            return
        }
    }

    /** `POST /api/fs/mkdir`. */
    override suspend fun createFolder(directory: String, name: String) {
        api.createFolder(endpoint.absolutePath(if (directory.isEmpty()) name else "$directory/$name"))
    }

    private suspend fun post(url: String, json: String, token: String?): OpenListHttpResponse {
        val request = Request.Builder()
            .url(url)
            .post(json.toRequestBody(JSON))
            .apply { if (token != null) header("Authorization", token) }
            .build()
        return try {
            client.newCall(request).fetch(::response)
        } catch (e: IOException) {
            if (e.isCertificateProblem()) throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
    }

    private fun response(r: Response) = OpenListHttpResponse(r.code, if (r.isSuccessful) r.body?.string() else null)

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
