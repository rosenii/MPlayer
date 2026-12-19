package com.rosenii.player.network

import okhttp3.Response
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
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
            val text = address.trim()
            val normalized = when {
                text.startsWith("openlist://", ignoreCase = true) -> "http://" + text.substring(11)
                text.startsWith("openlists://", ignoreCase = true) -> "https://" + text.substring(12)
                text.startsWith("alist://", ignoreCase = true) -> "http://" + text.substring(8)
                text.startsWith("alists://", ignoreCase = true) -> "https://" + text.substring(9)
                "://" !in text -> "http://$text"
                else -> text
            }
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
 * Login state by session, process-wide, so the many short-lived providers of one source log in only once.
 * A failed login of a two-factor account counts against the server's lock-out of failed sign-ins, so once the
 * server has asked for a code no further login is tried until the user has supplied one.
 */
private object OpenListSessions {
    private val tokens = ConcurrentHashMap<String, String>()
    private val needsOtp = ConcurrentHashMap.newKeySet<String>()
    private val otpCodes = ConcurrentHashMap<String, String>()

    fun token(key: String): String? = tokens[key]
    fun setToken(key: String, token: String) {
        tokens[key] = token
        needsOtp.remove(key)
    }

    fun removeToken(key: String) {
        tokens.remove(key)
    }

    fun isWaitingForOtp(key: String): Boolean = key in needsOtp && !otpCodes.containsKey(key)
    fun markNeedsOtp(key: String) {
        needsOtp.add(key)
    }

    fun setOtp(key: String, code: String) {
        otpCodes[key] = code
    }

    /** The code the user typed, consumed by the next login (a code is valid only once). */
    fun takeOtp(key: String): String? = otpCodes.remove(key)
}

/**
 * OpenList / AList v3 through its REST API: `POST /api/auth/login`, `/api/fs/list` and `/api/fs/get`.
 * Without a username the server is browsed as a guest. Files are played through `/d/<path>?sign=…`,
 * which the server answers with a redirect (or proxies, depending on the storage) and which needs
 * no Authorization header, so ExoPlayer can use it as it is and no credentials end up in playback history.
 */
class OpenListProvider(private val endpoint: OpenListEndpoint) : RemoteProvider {
    private val client = HttpClients.forPin(endpoint.certSha256)

    override suspend fun inspectCertificate(): ServerCertificate? {
        if (!endpoint.base.isHttps) return null
        return fetchServerCertificate(endpoint.base.host, endpoint.base.port)
    }

    /** One `fs/get` on the root: checks the address, the login and the permission without listing. */
    override suspend fun checkConnection() {
        val root = endpoint.absolutePath("")
        try {
            call("fs", "get", body = JSONObject().put("path", root).put("password", passwordFor(root)))
        } catch (e: RemoteException) {
            // The server is reachable and (for a code) the account password was accepted: what is missing is
            // something the user supplies when opening the source, so this is not a failed connection.
            if (e.reason != RemoteException.Reason.OtpRequired && e.reason != RemoteException.Reason.PasswordRequired) throw e
        }
    }

    override fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) {
        when (reason) {
            RemoteException.Reason.OtpRequired -> OpenListSessions.setOtp(endpoint.sessionKey, secret.trim())
            RemoteException.Reason.PasswordRequired -> synchronized(folderPasswords) {
                folderPasswords[endpoint.absolutePath(path)] = secret
            }

            else -> Unit
        }
    }

    /** Passwords of protected directories, by absolute path; a password also covers the directories below it. */
    private val folderPasswords = HashMap<String, String>()

    private fun passwordFor(absolutePath: String): String = synchronized(folderPasswords) {
        folderPasswords.entries
            .filter { (dir, _) -> dir == "/" || absolutePath == dir || absolutePath.startsWith("$dir/") }
            .maxByOrNull { it.key.length }?.value.orEmpty()
    }

    override suspend fun list(path: String): List<RemoteEntry> {
        val absolute = endpoint.absolutePath(path)
        val data = call(
            "fs", "list",
            body = JSONObject()
                .put("path", absolute)
                .put("password", passwordFor(absolute))
                .put("page", 1)
                // 0 = no paging: the whole directory in one response.
                .put("per_page", 0)
                .put("refresh", false),
        )
        val content = data?.optJSONArray("content") ?: return emptyList()
        val result = ArrayList<RemoteEntry>(content.length())
        for (i in 0 until content.length()) {
            val item = content.optJSONObject(i) ?: continue
            val name = item.optString("name")
            // Hidden entries (".recycle", ".DS_Store") are never media.
            if (name.isBlank() || name.startsWith(".")) continue
            val isDir = item.optBoolean("is_dir")
            val childPath = if (path.isEmpty()) name else "$path/$name"
            result += RemoteEntry(
                name = name,
                path = childPath,
                isDirectory = isDir,
                sizeBytes = item.optLong("size"),
                modifiedMs = parseIso8601(item.optString("modified")),
                url = if (isDir) null else endpoint.downloadUrl(endpoint.absolutePath(childPath), item.optString("sign")).toString(),
            )
        }
        return result
    }

    /**
     * Asks the server for a fresh signature, because the one from the (possibly cached) listing may have
     * expired. Falls back to the listing's URL when the lookup fails.
     */
    override suspend fun playbackUrl(entry: RemoteEntry): String {
        val absolute = endpoint.absolutePath(entry.path)
        val fresh = try {
            val data = call("fs", "get", body = JSONObject().put("path", absolute).put("password", passwordFor(absolute)))
            endpoint.downloadUrl(absolute, data?.optString("sign")).toString()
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
            val token = if (endpoint.username.isNotEmpty()) tokenOrLogin() else null
            val request = Request.Builder()
                .url(endpoint.apiUrl("api", "fs", "put"))
                .put(streamingBody(mimeType, sizeBytes, open))
                .header("File-Path", URLEncoder.encode(target, "UTF-8").replace("+", "%20"))
                .apply {
                    if (token != null) header("Authorization", token)
                    passwordFor(parent).takeIf { it.isNotEmpty() }?.let { header("Password", it) }
                }
                .build()
            val answer = try {
                uploadClient.newCall(request).fetch(::reply)
            } catch (e: IOException) {
                if (e.isCertificateProblem()) throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
                throw RemoteException(RemoteException.Reason.Network, e.message, e)
            }
            if (answer.code == 401 && token != null && !retriedLogin) {
                OpenListSessions.removeToken(endpoint.sessionKey)
                retriedLogin = true
                continue
            }
            answer.requireOk()
            return
        }
    }

    /** `POST /api/fs/mkdir`. */
    override suspend fun createFolder(directory: String, name: String) {
        val target = endpoint.absolutePath(if (directory.isEmpty()) name else "$directory/$name")
        call("fs", "mkdir", body = JSONObject().put("path", target))
    }

    /** POST to `/api/<segments>` and returns `data`. Logs in first when there is a username and re-logs in once if the token expired. */
    private suspend fun call(vararg segments: String, body: JSONObject): JSONObject? {
        var retriedLogin = false
        while (true) {
            val token = if (endpoint.username.isNotEmpty()) tokenOrLogin() else null
            val reply = post(endpoint.apiUrl("api", *segments), body, token)
            if (reply.code == 401 && token != null && !retriedLogin) {
                OpenListSessions.removeToken(endpoint.sessionKey)
                retriedLogin = true
                continue
            }
            return reply.requireOk()
        }
    }

    private suspend fun tokenOrLogin(): String {
        val key = endpoint.sessionKey
        OpenListSessions.token(key)?.let { return it }
        if (OpenListSessions.isWaitingForOtp(key)) throw RemoteException(RemoteException.Reason.OtpRequired)
        val login = JSONObject().put("username", endpoint.username).put("password", endpoint.password)
        OpenListSessions.takeOtp(key)?.let { login.put("otp_code", it) }
        val reply = post(endpoint.apiUrl("api", "auth", "login"), login, token = null)
        // A rejected login comes back as an ordinary reply with a non-200 code: wrong credentials, not a server fault.
        if (reply.code != 200) {
            when {
                // 402: the account has two-factor authentication and the code is missing or wrong.
                reply.code == 402 -> {
                    OpenListSessions.markNeedsOtp(key)
                    throw RemoteException(RemoteException.Reason.OtpRequired, reply.message.ifBlank { null })
                }

                reply.code == 429 || reply.message.contains("too many", ignoreCase = true) ->
                    throw RemoteException(RemoteException.Reason.Server, reply.message.ifBlank { null })

                else -> throw RemoteException(RemoteException.Reason.Unauthorized, reply.message.ifBlank { null })
            }
        }
        val token = reply.data?.optString("token").orEmpty()
        if (token.isEmpty()) throw RemoteException(RemoteException.Reason.InvalidResponse, "No token")
        OpenListSessions.setToken(key, token)
        return token
    }

    private class Reply(val code: Int, val message: String, val data: JSONObject?) {
        fun requireOk(): JSONObject? {
            if (code == 200) return data
            val lower = message.lowercase()
            val reason = when {
                code == 401 -> RemoteException.Reason.Unauthorized
                // "password is incorrect or you have no permission": the directory has its own password.
                code == 403 && lower.startsWith("password is incorrect") -> RemoteException.Reason.PasswordRequired
                code == 403 -> RemoteException.Reason.Forbidden
                code == 404 || "not found" in lower -> RemoteException.Reason.NotFound
                else -> RemoteException.Reason.Server
            }
            throw RemoteException(reason, message.ifBlank { "Code $code" })
        }
    }

    private suspend fun post(url: HttpUrl, body: JSONObject, token: String?): Reply {
        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON))
            .apply { if (token != null) header("Authorization", token) }
            .build()
        return try {
            client.newCall(request).fetch(::reply)
        } catch (e: IOException) {
            if (e.isCertificateProblem()) throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
    }

    private fun reply(r: Response): Reply {
        // A proxy in front of the server may answer 401/403 itself, before OpenList sees the request.
        when (r.code) {
            401 -> return Reply(401, "", null)
            403 -> return Reply(403, "", null)
            404 -> return Reply(404, "", null)
        }
        if (!r.isSuccessful) throw RemoteException(RemoteException.Reason.Server, "HTTP ${r.code}")
        val text = r.body?.string() ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
        try {
            val json = JSONObject(text)
            return Reply(json.optInt("code", -1), json.optString("message"), json.optJSONObject("data"))
        } catch (e: JSONException) {
            // Not JSON at all: the address most likely points at something other than OpenList.
            throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
        }
    }

    /** ISO 8601 as OpenList writes it ("2024-05-01T10:22:33.123456+08:00", or with "Z"); 0 when unreadable. */
    private fun parseIso8601(text: String): Long {
        if (text.length < 19) return 0L
        return runCatching {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            val seconds = format.parse(text.substring(0, 19))?.time ?: return 0L
            var i = 19
            var millis = 0L
            if (i < text.length && text[i] == '.') {
                val start = ++i
                while (i < text.length && text[i].isDigit()) i++
                millis = text.substring(start, i).take(3).padEnd(3, '0').toLong()
            }
            var offsetMs = 0L
            if (i < text.length && (text[i] == '+' || text[i] == '-')) {
                val sign = if (text[i] == '-') -1L else 1L
                val digits = text.substring(i + 1).filter { it.isDigit() }
                if (digits.length >= 2) {
                    val hours = digits.substring(0, 2).toLong()
                    val minutes = if (digits.length >= 4) digits.substring(2, 4).toLong() else 0L
                    offsetMs = sign * (hours * 3_600_000L + minutes * 60_000L)
                }
            }
            seconds + millis - offsetMs
        }.getOrDefault(0L)
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
