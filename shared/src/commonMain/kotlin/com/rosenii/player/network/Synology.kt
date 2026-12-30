@file:OptIn(ExperimentalAtomicApi::class)

package com.rosenii.player.network

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The HTTP stack of a platform. Both calls throw [RemoteException] (Network / Certificate / Server) on failure. */
interface SynologyHttp {
    suspend fun get(url: String): String

    /** POSTs `application/x-www-form-urlencoded` [form], so passwords and session ids stay out of the URL. */
    suspend fun post(url: String, form: String): String
}

/** A client that also accepts the certificate with fingerprint [certSha256] (blank: the system's trust only). */
expect fun synologyHttp(certSha256: String): SynologyHttp

/** `scheme://host[:port][/prefix]` without a trailing slash; a bare host means DSM's http port. */
fun normalizeSynologyAddress(raw: String): String {
    var text = raw.trim().trimEnd('/')
    if ("://" !in text) {
        val authority = text.substringBefore('/')
        val hasPort = authority.substringAfterLast(']').contains(':')
        text = "http://" + authority + (if (hasPort) "" else ":5000") + text.substring(authority.length)
    }
    val scheme = text.substringBefore("://").lowercase()
    val rest = text.substringAfter("://")
    var authority = rest.substringBefore('/').substringAfterLast('@').lowercase()
    // Written the way OkHttp writes it, so stored URLs match the source again.
    authority = authority.removeSuffix(if (scheme == "https") ":443" else ":80")
    val path = rest.substring(rest.substringBefore('/').length)
    return "$scheme://$authority$path"
}

private const val DOWNLOAD_QUERY = "/webapi/entry.cgi?api=SYNO.FileStation.Download&version=2&method=download&mode=download"

internal fun synologyEncode(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val value = byte.toInt() and 0xFF
        val char = value.toChar()
        if (value < 128 && (char.isLetterOrDigit() || char in "-_.~")) {
            append(char)
        } else {
            append('%').append("0123456789ABCDEF"[value shr 4]).append("0123456789ABCDEF"[value and 15])
        }
    }
}

/**
 * The address of a file as it is stored (history, favorites, resume positions). It carries no session id, so it
 * stays the same from one login to the next; [SynologySessions] adds the id when the file is actually read.
 */
fun synologyFileUrl(base: String, username: String, absolutePath: String): String =
    "$base$DOWNLOAD_QUERY&mp_user=${synologyEncode(username)}" +
        "&path=${synologyEncode("[" + JsonPrimitive(absolutePath).toString() + "]")}"

internal class SharedMap {
    private val map = AtomicReference(emptyMap<String, String>())

    operator fun get(key: String): String? = map.load()[key]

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

/** The configured Synology sources and their logins, process-wide. */
object SynologySessions {
    private val sources = AtomicReference(emptyList<NetworkSource>())
    internal val sids = SharedMap()
    internal val needsOtp = SharedMap()
    internal val otpCodes = SharedMap()
    private val checkedAt = SharedMap()
    private val started = TimeSource.Monotonic.markNow()
    private const val CHECK_INTERVAL_MS = 60_000L

    private fun now() = started.elapsedNow().inWholeMilliseconds

    /** Called whenever the stored sources are read or written. */
    fun update(all: List<NetworkSource>) {
        sources.store(all.filter { it.type == NetworkSourceType.Synology })
    }

    private fun sourceFor(url: String): NetworkSource? {
        if (DOWNLOAD_QUERY !in url) return null
        val user = url.substringAfter("&mp_user=", "").substringBefore('&')
        return sources.load().firstOrNull {
            url.startsWith(normalizeSynologyAddress(it.address) + DOWNLOAD_QUERY) && synologyEncode(it.username) == user
        }
    }

    internal fun sessionKey(base: String, username: String, password: String) = "$base|$username|${password.hashCode()}"

    /** [url] with the current session id when it is a file of a logged in source; otherwise [url] itself. */
    fun signed(url: String): String {
        if ("&_sid=" in url) return url
        val source = sourceFor(url) ?: return url
        val key = sessionKey(normalizeSynologyAddress(source.address), source.username, source.password)
        val sid = sids[key] ?: return url
        return "$url&_sid=${synologyEncode(sid)}"
    }

    /**
     * For the player: null unless [url] is a file of a configured source, otherwise a function that logs in (again,
     * if the session ran out) and returns the address that can be read now.
     */
    fun resolverFor(url: String): (suspend () -> String)? {
        val source = sourceFor(url) ?: return null
        return {
            val client = client(source)
            // A player opens a file again on every seek: do not ask the server each time.
            val key = sessionKey(normalizeSynologyAddress(source.address), source.username, source.password)
            val checked = checkedAt[key]?.toLongOrNull()
            if (checked == null || sids[key] == null || now() - checked > CHECK_INTERVAL_MS) {
                client.ensureSession()
                checkedAt[key] = now().toString()
            }
            signed(url)
        }
    }

    private fun client(source: NetworkSource) = SynologyClient(
        normalizeSynologyAddress(source.address),
        source.username,
        source.password,
        synologyHttp(source.trustedCertSha256),
    )
}

class SynologyItem(val name: String, val path: String, val isDirectory: Boolean, val sizeBytes: Long, val modifiedMs: Long)

/** DSM's Web API: `SYNO.API.Auth` for the session, `SYNO.FileStation.List` for folders. */
class SynologyClient(
    private val base: String,
    private val username: String,
    private val password: String,
    private val http: SynologyHttp,
) {
    private val key = SynologySessions.sessionKey(base, username, password)

    fun submitOtp(code: String) {
        SynologySessions.otpCodes[key] = code.trim()
    }

    /** Logs in if needed and makes sure the server still knows the session. */
    suspend fun ensureSession() {
        // Any File Station call does: an expired session is detected and replaced by [call].
        call("SYNO.FileStation.Info", 2, "get", emptyMap())
    }

    /** The shared folders for "/", else the folder's content. */
    suspend fun list(path: String): List<SynologyItem> {
        val shares = path == "/"
        val params = buildMap {
            if (!shares) put("folder_path", path)
            put("additional", "[\"size\",\"time\"]")
        }
        val data = call("SYNO.FileStation.List", 2, if (shares) "list_share" else "list", params)
        val entries = data?.get(if (shares) "shares" else "files") as? JsonArray ?: return emptyList()
        return entries.filterIsInstance<JsonObject>().mapNotNull { item ->
            val name = item.text("name")
            // "@eaDir" and "#recycle" are DSM's own folders.
            if (name.isBlank() || name.startsWith(".") || name.startsWith("@") || name == "#recycle") return@mapNotNull null
            val extra = item["additional"] as? JsonObject
            val time = extra?.get("time") as? JsonObject
            SynologyItem(
                name = name,
                path = item.text("path"),
                isDirectory = item.text("isdir") == "true",
                sizeBytes = extra?.text("size")?.toLongOrNull() ?: 0L,
                modifiedMs = (time?.text("mtime")?.toLongOrNull() ?: 0L) * 1000,
            )
        }
    }

    private suspend fun login(): String {
        SynologySessions.sids[key]?.let { return it }
        if (username.isEmpty()) throw RemoteException(RemoteException.Reason.Unauthorized)
        // Failed sign-ins count towards DSM's auto block: once a code was asked for, wait until there is one.
        if (SynologySessions.needsOtp[key] != null && SynologySessions.otpCodes[key] == null) {
            throw RemoteException(RemoteException.Reason.OtpRequired)
        }
        val code = SynologySessions.otpCodes.remove(key)
        val params = buildMap {
            put("account", username)
            put("passwd", password)
            put("session", "FileStation")
            put("format", "sid")
            if (code != null) put("otp_code", code)
        }
        // DSM 6 serves Auth version 6 from entry.cgi as well.
        val reply = request("SYNO.API.Auth", 6, "login", params)
        if (!reply.success) {
            val reason = when (reply.error) {
                403, 404 -> {
                    SynologySessions.needsOtp[key] = "1"
                    RemoteException.Reason.OtpRequired
                }
                // 402 no permission, 406 two-factor sign-in must be set up first, 407 address blocked.
                402, 406, 407 -> RemoteException.Reason.Forbidden
                400, 401, 408, 409, 410 -> RemoteException.Reason.Unauthorized
                else -> RemoteException.Reason.Server
            }
            throw RemoteException(reason, "DSM ${reply.error}")
        }
        val sid = reply.data?.text("sid").orEmpty()
        if (sid.isEmpty()) throw RemoteException(RemoteException.Reason.InvalidResponse, "No sid")
        SynologySessions.sids[key] = sid
        SynologySessions.needsOtp.remove(key)
        return sid
    }

    private suspend fun call(api: String, version: Int, method: String, params: Map<String, String>): JsonObject? {
        var retried = false
        while (true) {
            val sid = login()
            val reply = request(api, version, method, params + ("_sid" to sid))
            if (reply.success) return reply.data
            // 106 timed out, 107 replaced by another login, 119 unknown session.
            if (reply.error in listOf(106, 107, 119) && !retried) {
                SynologySessions.sids.remove(key)
                retried = true
                continue
            }
            val reason = when (reply.error) {
                105, 402, 407 -> RemoteException.Reason.Forbidden
                408 -> RemoteException.Reason.NotFound
                106, 107, 119 -> RemoteException.Reason.Unauthorized
                else -> RemoteException.Reason.Server
            }
            throw RemoteException(reason, "DSM ${reply.error}")
        }
    }

    private class Reply(val success: Boolean, val error: Int, val data: JsonObject?)

    private suspend fun request(api: String, version: Int, method: String, params: Map<String, String>): Reply {
        val all = mapOf("api" to api, "version" to version.toString(), "method" to method) + params
        val body = http.post(
            "$base/webapi/entry.cgi",
            all.entries.joinToString("&") { "${it.key}=${synologyEncode(it.value)}" },
        )
        val json = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            null
        } ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
        return Reply(
            success = json.text("success") == "true",
            error = (json["error"] as? JsonObject)?.text("code")?.toIntOrNull() ?: 0,
            data = json["data"] as? JsonObject,
        )
    }

    private fun JsonObject.text(name: String): String = (get(name) as? JsonPrimitive)?.content.orEmpty()
}

/** A Synology source for the shared remote browser. Read only. */
class SynologyBrowser(source: NetworkSource) : RemoteBrowser {
    private val base = normalizeSynologyAddress(source.address)
    private val username = source.username
    private val root = source.rootPath
    private val client = SynologyClient(base, source.username, source.password, synologyHttp(source.trustedCertSha256))

    private fun absolute(relative: String): String =
        "/" + (root.split('/') + relative.split('/')).filter { it.isNotEmpty() }.joinToString("/")

    override suspend fun list(path: String): List<RemoteEntry> = client.list(absolute(path)).map { item ->
        RemoteEntry(
            name = item.name,
            path = if (path.isEmpty()) item.name else "$path/${item.name}",
            isDirectory = item.isDirectory,
            sizeBytes = item.sizeBytes,
            modifiedMs = item.modifiedMs,
            url = if (item.isDirectory) null else synologyFileUrl(base, username, item.path),
        )
    }

    override suspend fun checkConnection() {
        try {
            client.ensureSession()
        } catch (e: RemoteException) {
            // The code is asked for when the source is opened: not a failed connection.
            if (e.reason != RemoteException.Reason.OtpRequired) throw e
        }
    }

    override fun immediatePlaybackUrl(entry: RemoteEntry): String? = entry.url

    override fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) {
        if (reason == RemoteException.Reason.OtpRequired) client.submitOtp(secret)
    }
}
