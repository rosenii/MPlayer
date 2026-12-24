@file:OptIn(ExperimentalAtomicApi::class)

package com.rosenii.player.network

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Status and body of one HTTP answer; [body] may be null when the status is not 2xx. */
class OpenListHttpResponse(val status: Int, val body: String?)

/** The HTTP stack of a platform. Throws [RemoteException] (Network / Certificate) when there is no answer. */
interface OpenListHttp {
    suspend fun post(url: String, json: String, token: String?): OpenListHttpResponse

    /** Upload body to [url] with [headers]; default unsupported for stacks that only serve JSON calls. */
    suspend fun put(
        url: String,
        headers: Map<String, String>,
        mimeType: String?,
        data: ByteArray,
    ): OpenListHttpResponse = throw RemoteException(RemoteException.Reason.Unsupported)
}

/** One entry of a directory. [sign] authorizes its download link. */
class OpenListItem(val name: String, val isDirectory: Boolean, val sizeBytes: Long, val modifiedMs: Long, val sign: String)

/** Turns the address forms users type (openlist://, alist://, bare host:port) into an http(s) URL. */
fun normalizeOpenListAddress(address: String): String {
    val text = address.trim()
    val schemes = listOf("openlist://" to "http://", "openlists://" to "https://", "alist://" to "http://", "alists://" to "https://")
    schemes.firstOrNull { text.startsWith(it.first, ignoreCase = true) }
        ?.let { return it.second + text.substring(it.first.length) }
    return if ("://" in text) text else "http://$text"
}

private class AtomicMap {
    private val map = AtomicReference(emptyMap<String, String>())

    operator fun get(key: String): String? = map.load()[key]
    val entries get() = map.load().entries

    private inline fun update(change: (Map<String, String>) -> Map<String, String>) {
        while (true) {
            val old = map.load()
            if (map.compareAndSet(old, change(old))) return
        }
    }

    operator fun set(key: String, value: String) = update { it + (key to value) }
    fun remove(key: String): String? {
        val value = get(key)
        update { it - key }
        return value
    }
}

/**
 * Login state by session, process-wide, so the many short-lived clients of one source log in only once.
 * A failed login of a two-factor account counts against the server's lock-out of failed sign-ins, so once the
 * server has asked for a code no further login is tried until the user has supplied one.
 */
private object OpenListSessions {
    val tokens = AtomicMap()
    val needsOtp = AtomicMap()
    val otpCodes = AtomicMap()
}

/**
 * The OpenList / AList v3 REST protocol (`/api/auth/login`, `/api/fs/...`), shared by all platforms.
 * Without a username the server is browsed as a guest.
 */
class OpenListClient(
    /** Site address without a trailing slash. */
    private val base: String,
    private val username: String,
    private val password: String,
    /** Identifies the logged-in session, so a token is reused until the credentials or address change. */
    private val sessionKey: String,
    /** Directory browsing starts in; "" or "/" is the server root. */
    private val rootPath: String,
    private val http: OpenListHttp,
) {
    /** Passwords of protected directories, by absolute path; a password also covers the directories below it. */
    private val folderPasswords = AtomicMap()

    /** Absolute OpenList path of [relative] (a path relative to the browsing root, decoded). */
    fun absolutePath(relative: String): String =
        "/" + (rootPath.split('/') + relative.split('/')).filter { it.isNotEmpty() }.joinToString("/")

    fun passwordFor(absolutePath: String): String = folderPasswords.entries
        .filter { (dir, _) -> dir == "/" || absolutePath == dir || absolutePath.startsWith("$dir/") }
        .maxByOrNull { it.key.length }?.value.orEmpty()

    fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) {
        when (reason) {
            RemoteException.Reason.OtpRequired -> OpenListSessions.otpCodes[sessionKey] = secret.trim()
            RemoteException.Reason.PasswordRequired -> folderPasswords[absolutePath(path)] = secret
            else -> Unit
        }
    }

    /** One `fs/get` on the root: checks the address, the login and the permission without listing. */
    suspend fun checkConnection() {
        try {
            get(absolutePath(""))
        } catch (e: RemoteException) {
            // A missing code or folder password is supplied when the source is opened: not a failed connection.
            if (e.reason != RemoteException.Reason.OtpRequired && e.reason != RemoteException.Reason.PasswordRequired) throw e
        }
    }

    /** The whole directory at [absolutePath]; hidden entries (".recycle", ".DS_Store") are left out. */
    suspend fun list(absolutePath: String): List<OpenListItem> {
        val data = call("list", buildJsonObject {
            put("path", absolutePath)
            put("password", passwordFor(absolutePath))
            put("page", 1)
            // 0 = no paging.
            put("per_page", 0)
            put("refresh", false)
        })
        val content = data?.get("content") as? JsonArray ?: return emptyList()
        return content.filterIsInstance<JsonObject>().mapNotNull { item ->
            val name = item.text("name")
            if (name.isBlank() || name.startsWith(".")) return@mapNotNull null
            OpenListItem(
                name = name,
                isDirectory = item.text("is_dir") == "true",
                sizeBytes = item.text("size").toLongOrNull() ?: 0L,
                modifiedMs = parseOpenListTime(item.text("modified")),
                sign = item.text("sign"),
            )
        }
    }

    /** A fresh download signature of the file at [absolutePath]. */
    suspend fun sign(absolutePath: String): String = get(absolutePath)?.text("sign").orEmpty()

    suspend fun createFolder(absolutePath: String) {
        call("mkdir", buildJsonObject { put("path", absolutePath) })
    }

    /** `PUT /api/fs/put` with the target relative path in the encoded `File-Path` header and the bytes as body. */
    suspend fun upload(relativePath: String, mimeType: String?, data: ByteArray) {
        val target = absolutePath(relativePath)
        val parent = target.substringBeforeLast('/', "")
        var retried = false
        while (true) {
            val token = token()
            val headers = buildMap {
                put("File-Path", formEncode(target).replace("+", "%20"))
                if (token != null) put("Authorization", token)
                passwordFor(parent).takeIf { it.isNotEmpty() }?.let { put("Password", it) }
            }
            val reply = parse(http.put(base + "/api/fs/put", headers, mimeType, data))
            if (reply.code == 401 && token != null && !retried) {
                forgetToken()
                retried = true
                continue
            }
            reply.requireOk()
            return
        }
    }

    /** The token to send, logging in first if needed; null for a guest. */
    suspend fun token(): String? {
        if (username.isEmpty()) return null
        OpenListSessions.tokens[sessionKey]?.let { return it }
        if (OpenListSessions.needsOtp[sessionKey] != null && OpenListSessions.otpCodes[sessionKey] == null) {
            throw RemoteException(RemoteException.Reason.OtpRequired)
        }
        // A code is valid only once.
        val code = OpenListSessions.otpCodes.remove(sessionKey)
        val reply = post("/api/auth/login", buildJsonObject {
            put("username", username)
            put("password", password)
            if (code != null) put("otp_code", code)
        }, token = null)
        // A rejected login is an ordinary reply with a non-200 code: wrong credentials, not a server fault.
        if (reply.code != 200) {
            val message = reply.message.ifBlank { null }
            val reason = when {
                // 402: the account has two-factor authentication and the code is missing or wrong.
                reply.code == 402 -> {
                    OpenListSessions.needsOtp[sessionKey] = "1"
                    RemoteException.Reason.OtpRequired
                }
                reply.code == 429 || reply.message.contains("too many", ignoreCase = true) -> RemoteException.Reason.Server
                else -> RemoteException.Reason.Unauthorized
            }
            throw RemoteException(reason, message)
        }
        val token = reply.data?.text("token").orEmpty()
        if (token.isEmpty()) throw RemoteException(RemoteException.Reason.InvalidResponse, "No token")
        OpenListSessions.tokens[sessionKey] = token
        OpenListSessions.needsOtp.remove(sessionKey)
        return token
    }

    fun forgetToken() {
        OpenListSessions.tokens.remove(sessionKey)
    }

    /** Throws the matching [RemoteException] unless [response] reports success; for requests the platform sends itself. */
    fun requireOk(response: OpenListHttpResponse) {
        parse(response).requireOk()
    }

    fun isExpiredToken(response: OpenListHttpResponse): Boolean = parse(response).code == 401

    private suspend fun get(absolutePath: String): JsonObject? = call("get", buildJsonObject {
        put("path", absolutePath)
        put("password", passwordFor(absolutePath))
    })

    /** POST to `/api/fs/<action>` and return `data`; logs in again once if the token expired. */
    private suspend fun call(action: String, body: JsonObject): JsonObject? {
        var retried = false
        while (true) {
            val token = token()
            val reply = post("/api/fs/$action", body, token)
            if (reply.code == 401 && token != null && !retried) {
                forgetToken()
                retried = true
                continue
            }
            return reply.requireOk()
        }
    }

    private suspend fun post(path: String, body: JsonObject, token: String?): Reply =
        parse(http.post(base + path, body.toString(), token))

    private class Reply(val code: Int, val message: String, val data: JsonObject?) {
        fun requireOk(): JsonObject? {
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

    private fun parse(response: OpenListHttpResponse): Reply {
        // A proxy in front of the server may answer 401/403 itself, before OpenList sees the request.
        if (response.status == 401 || response.status == 403 || response.status == 404) return Reply(response.status, "", null)
        if (response.status !in 200..299) throw RemoteException(RemoteException.Reason.Server, "HTTP ${response.status}")
        // Not a JSON object: the address most likely points at something other than OpenList.
        val json = try {
            Json.parseToJsonElement(response.body.orEmpty()) as? JsonObject
        } catch (e: IllegalArgumentException) {
            throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
        } ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
        return Reply(json.text("code").toIntOrNull() ?: -1, json.text("message"), json["data"] as? JsonObject)
    }

    private fun JsonObject.text(key: String): String {
        val value: JsonElement? = get(key)
        return if (value is JsonPrimitive && value !is JsonNull) value.content else ""
    }
}

/** ISO 8601 as OpenList writes it ("2024-05-01T10:22:33.123456+08:00", or with "Z"); 0 when unreadable. */
fun parseOpenListTime(text: String): Long {
    val match = TIME.find(text) ?: return 0L
    val (year, month, day, hour, minute, second) = match.destructured
    // Days since 1970-01-01 in the proleptic Gregorian calendar, counting years from March.
    val m = month.toInt()
    val y = year.toInt() - if (m <= 2) 1 else 0
    val era = y / 400
    val yearOfEra = y - era * 400
    val dayOfYear = (153 * ((m + 9) % 12) + 2) / 5 + day.toInt() - 1
    val days = era * 146097L + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719468
    val seconds = days * 86_400 + hour.toInt() * 3600 + minute.toInt() * 60 + second.toInt()
    val millis = match.groupValues[7].take(3).padEnd(3, '0').toLong()
    val offset = match.groupValues[9].let { if (it.isEmpty()) 0L else it.toLong() * 60 + (match.groupValues[10].toLongOrNull() ?: 0L) }
    val sign = if (match.groupValues[8] == "-") -1 else 1
    return seconds * 1000 + millis - sign * offset * 60_000
}

private val TIME = Regex("""^(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d):(\d\d)(?:\.(\d+))?(?:([+-])(\d\d):?(\d\d)?)?""")
