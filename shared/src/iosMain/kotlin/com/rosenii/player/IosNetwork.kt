@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.network.OpenListBrowser
import com.rosenii.player.network.OpenListClient
import com.rosenii.player.network.OpenListHttp
import com.rosenii.player.network.OpenListHttpResponse
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.ConfigHeaders
import com.rosenii.player.network.HttpAuth
import com.rosenii.player.network.SourceCredentials
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.SkipMarkers
import com.rosenii.player.network.normalizeOpenListAddress
import com.rosenii.player.network.WebDavListing
import com.rosenii.player.network.WebDavBrowser
import com.rosenii.player.network.WebDavHttp
import com.rosenii.player.network.WebDavResponse
import com.rosenii.player.network.WebRules
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import com.rosenii.player.library.LocalMediaTypes
import platform.Foundation.*
import platform.Foundation.create

typealias IosNetworkType = com.rosenii.player.network.NetworkSourceType
typealias IosNetworkSource = com.rosenii.player.network.NetworkSource

/** A list entry of a network source. [path] is what the browser passes back for folders (URL, Emby item id, OpenList path). */
data class IosRemoteEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val sizeBytes: Long = 0L,
    val url: String = "",
    val isVideo: Boolean = true,
    val modifiedMs: Long = 0L,
    val mimeType: String? = null,
)

@Stable
class IosNetworkStore(private val store: KeyValueStore) {
    private val repository = com.rosenii.player.network.NetworkSourceRepository(store, KeychainCipher, "network_sources_v2")

    /** Shared HTTP text fetch for subscriptions and the shared VOD browser. */
    suspend fun fetchText(url: String): String {
        // Same limits / User-Agent as Android's VodConfigParser download, so sources that only serve TVBox clients
        // are read on iOS too.
        val response = iosHttp(
            url,
            headers = mapOf("User-Agent" to "okhttp/4.12.0", "Accept" to "*/*"),
        )
        require(response.status in 200..299 && response.text.length <= 8 * 1024 * 1024)
        return response.text
    }
    /** Raw bytes of a small remote file (online song covers); null on any non-2xx answer. */
    suspend fun fetchData(url: String): NSData? {
        val response = iosHttp(url)
        return response.data?.takeIf { response.status in 200..299 && it.length <= 8_388_608UL }
    }

    internal val musicClient = com.rosenii.player.network.MusicFreeClient(
        IosMusicFree,
        fetchScript = ::fetchMusicScript,
        fetch = ::fetchText,
    )
    val subscriptions = com.rosenii.player.ui.pages.SubscriptionController(store,
        fetch = ::fetchText,
        resolve = { base, relative ->
            NSURL(string = relative, relativeToURL = NSURL.URLWithString(base))?.absoluteString ?: relative
        },
        probeSite = { site ->
            com.rosenii.player.network.VodProvider(IosSourcePlatform, site, null, com.rosenii.player.network.VodLabels("", "", "", ""))
                .probe()
            true
        },
    )
    var sources by mutableStateOf(loadSources())
        private set

    /**
     * MusicFree plugin script with Android's cache policy: reuse a file for 24 h before downloading again, and fall
     * back to the cached copy when the plugin host is unreachable (so offline / host-down still works).
     */
    private suspend fun fetchMusicScript(url: String): String {
        val fm = NSFileManager.defaultManager
        val base = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
            .firstOrNull() as? String ?: ""
        val dir = "$base/musicfree_scripts"
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val file = "$dir/plugin-" + url.hashCode().toUInt().toString(16) + ".js"
        val cached = if (fm.fileExistsAtPath(file)) {
            NSString.create(contentsOfFile = file, encoding = NSUTF8StringEncoding, error = null)?.toString()
        } else {
            null
        }
        val modified = (fm.attributesOfItemAtPath(file, error = null)?.get(NSFileModificationDate) as? NSDate)
            ?.timeIntervalSince1970 ?: 0.0
        val fresh = cached != null && (NSDate().timeIntervalSince1970 - modified) < 24 * 60 * 60
        if (fresh) return cached!!
        return try {
            val response = iosHttp(
                url,
                headers = mapOf("User-Agent" to IosMusicFree.USER_AGENT, "Accept" to "*/*"),
                timeoutSeconds = 30.0,
            )
            if (response.status !in 200..299) error("Plugin download HTTP ${response.status}")
            val text = response.text
            if (text.isBlank() || text.length > 4_194_304) error("Invalid plugin script")
            if (text != cached) {
                runCatching {
                    (text as NSString).writeToFile(file, atomically = true, encoding = NSUTF8StringEncoding, error = null)
                }
            }
            text
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cached ?: throw e
        }
    }

    /** Bumped on every change of [sources], so the shared page state can pick up outside edits. */
    var revision by mutableIntStateOf(0)
        private set

    init {
        applyCertificatePins(sources)
    }

    /** The user accepted this certificate for the source. */
    fun trustCertificate(id: Long, sha256: String) {
        sources = sources.map { if (it.id == id) it.copy(trustedCertSha256 = sha256) else it }
        write()
    }

    fun save(draft: com.rosenii.player.network.NetworkSource, editingId: Long?) {
        val id = editingId ?: generateSequence(nowMs()) { it + 1 }.first { candidate -> sources.none { it.id == candidate } }
        val split = splitIosAddressCredentials(draft.address)
        val withCredentials = draft.copy(
            username = draft.username.ifBlank { split.username.orEmpty() },
            password = if (draft.username.isBlank() && split.username != null) split.password.orEmpty() else draft.password,
        )
        val source = withCredentials.copy(
            id = id,
            address = normalizeAddress(draft.type, split.address),
        )
        sources = if (editingId == null) listOf(source) + sources else sources.map { if (it.id == id) source else it }
        write()
    }

    fun remove(id: Long) = removeAll(setOf(id))

    fun removeAll(ids: Set<Long>) {
        val next = sources.filterNot { it.id in ids }
        if (next.size != sources.size) {
            sources = next
            write()
        }
    }

    /** Replaces the whole source list (the shared page state's add / edit / delete / multi-delete). */
    fun replaceSources(next: List<NetworkSource>) {
        sources = next
        write()
    }

    internal fun normalizeAddress(type: IosNetworkType, raw: String): String {
        var address = raw.trim().trimEnd('/')
        if (type == IosNetworkType.Ftp) return if ("://" in address) address else "ftp://$address"
        if (type == IosNetworkType.Smb) return if (address.startsWith("smb://", true)) address else "smb://$address"
        if (type == IosNetworkType.Synology) return com.rosenii.player.network.normalizeSynologyAddress(address)
        if (type == IosNetworkType.WebDav) return WebDavListing.normalizeAddress(address, "http")
        if (!address.startsWith("http://", ignoreCase = true) && !address.startsWith("https://", ignoreCase = true)) {
            address = "http://$address"
        }
        return address
    }

    private fun loadSources(): List<IosNetworkSource> {
        if (store.contains("network_sources_v2")) return repository.load().map(::sanitizeSource)
        val old = readOld()
        val sanitized = old.map(::sanitizeSource)
        if (sanitized.isNotEmpty()) {
            repository.save(sanitized)
            // The old list holds passwords in plain text.
            store.edit().remove(OLD_KEY).apply()
        }
        return sanitized
    }

    /** Moves `user:pass@` out of an old address into the credential fields (as Android's providers do). */
    private fun sanitizeSource(source: IosNetworkSource): IosNetworkSource {
        val split = splitIosAddressCredentials(source.address)
        if (split.username == null) return source
        return source.copy(
            address = normalizeAddress(source.type, split.address),
            username = source.username.ifBlank { split.username },
            password = if (source.username.isBlank()) split.password.orEmpty() else source.password,
        )
    }

    private fun write() {
        repository.save(sources)
        applyCertificatePins(sources)
        revision++
    }

    private fun readOld(): List<IosNetworkSource> =
        (store.getString(OLD_KEY, null) ?: "").lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 7) return@mapNotNull null
            val id = p[0].toLongOrNull() ?: return@mapNotNull null
            val type = IosNetworkType.entries.firstOrNull { it.name == p[1] } ?: return@mapNotNull null
            IosNetworkSource(
                id = id,
                type = type,
                name = netUnescape(p[2]),
                address = netUnescape(p[3]),
                username = netUnescape(p[4]),
                password = netUnescape(p[5]),
                rootPath = netUnescape(p[6]),
            )
        }

    private companion object {
        const val OLD_KEY = "ios_network_sources_v1"
    }
}

private fun netUnescape(value: String): String {
    val out = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        if (value[i] == '%' && i + 2 < value.length) {
            val code = value.substring(i + 1, i + 3).toIntOrNull(16)
            if (code != null) {
                out.append(code.toChar())
                i += 3
                continue
            }
        }
        out.append(value[i])
        i++
    }
    return out.toString()
}

private data class IosAddressCredentials(val address: String, val username: String?, val password: String?)

/** Splits `scheme://user:pass@host/path` into the address without user info and the decoded credentials. */
private fun splitIosAddressCredentials(raw: String): IosAddressCredentials {
    val schemeAt = raw.indexOf("://")
    if (schemeAt <= 0) return IosAddressCredentials(raw, null, null)
    val rest = raw.substring(schemeAt + 3)
    val authorityEnd = rest.indexOfAny(charArrayOf('/', '?', '#'))
    val authority = if (authorityEnd >= 0) rest.substring(0, authorityEnd) else rest
    val at = authority.lastIndexOf('@')
    if (at <= 0) return IosAddressCredentials(raw, null, null)
    val userInfo = authority.substring(0, at)
    val cleanAuthority = authority.substring(at + 1)
    if (cleanAuthority.isEmpty()) return IosAddressCredentials(raw, null, null)
    val tail = if (authorityEnd >= 0) rest.substring(authorityEnd) else ""
    val cleanAddress = raw.substring(0, schemeAt + 3) + cleanAuthority + tail
    val user = decodeUserInfo(userInfo.substringBefore(':'))
    val password = if (':' in userInfo) decodeUserInfo(userInfo.substringAfter(':')) else null
    return IosAddressCredentials(cleanAddress, user, password)
}

private fun decodeUserInfo(text: String): String {
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '%' && i + 2 < text.length) {
            val code = text.substring(i + 1, i + 3).toIntOrNull(16)
            if (code != null) {
                out.append(code.toChar())
                i += 3
                continue
            }
        }
        out.append(c)
        i++
    }
    return out.toString()
}

internal class IosHttpResponse(
    val status: Int,
    val data: NSData?,
    val text: String,
    val contentType: String = "",
    /** The address after redirects (short links of shared playlists). */
    val finalUrl: String = "",
    /** The `WWW-Authenticate` value of a refused request. */
    val authenticate: String = "",
)

/** [url] as an NSURL; spaces and non-ASCII characters (common in TVBox lists) are percent-encoded first. */
internal fun iosUrl(url: String): NSURL? {
    val encoded = if (url.none { it == ' ' || it.code > 127 }) {
        url
    } else {
        buildString {
            var i = 0
            while (i < url.length) {
                val c = url[i]
                if (c != ' ' && c.code <= 127) {
                    append(c)
                    i++
                } else {
                    // Surrogate pairs are encoded as one character.
                    val end = if (c.isHighSurrogate() && i + 1 < url.length) i + 2 else i + 1
                    append(percentEncode(url.substring(i, end)))
                    i = end
                }
            }
        }
    }
    return NSURL.URLWithString(encoded)
}

/**
 * One HTTP request. With [auth] (a configured source's account) the server's Basic or Digest challenge is answered;
 * a plain Basic header for a server already known to want Digest is upgraded the same way (downloads, images).
 */
internal suspend fun iosHttp(
    url: String,
    method: String = "GET",
    headers: Map<String, String> = emptyMap(),
    body: String? = null,
    timeoutSeconds: Double = 20.0,
    data: NSData? = null,
    /** False for binary downloads: skips decoding the whole body as text. */
    decodeText: Boolean = true,
    auth: SourceCredentials? = null,
): IosHttpResponse {
    // Reads of Synology files (artwork, downloads) need the session id.
    val address = com.rosenii.player.network.SynologySessions.signed(url)
    suspend fun send(all: Map<String, String>) =
        iosHttpOnce(address, method, all, body, timeoutSeconds, data, decodeText)

    val explicit = headers["Authorization"]?.let(HttpAuth::basicCredentials)
    val credentials = auth ?: explicit?.takeIf { IosHttpAuth.usesDigest(url, it) } ?: return send(headers)
    val base = headers - "Authorization"
    var sent = IosHttpAuth.preemptive(url, method, credentials).orEmpty()
    var response = send(if (sent.isEmpty()) base else base + ("Authorization" to sent))
    // Twice: the first challenge, and one more for a nonce that expired.
    repeat(2) {
        if (response.status != 401) return response
        sent = IosHttpAuth.answer(url, method, credentials, response.authenticate, sent) ?: return response
        response = send(base + ("Authorization" to sent))
    }
    return response
}

private suspend fun iosHttpOnce(
    url: String,
    method: String,
    headers: Map<String, String>,
    body: String?,
    timeoutSeconds: Double,
    data: NSData?,
    decodeText: Boolean,
): IosHttpResponse = suspendCancellableCoroutine { continuation ->
    val requestUrl = mirrorIosUrl(url)
    val nsUrl = iosUrl(requestUrl)
    if (nsUrl == null) {
        continuation.resumeWith(Result.failure(IllegalArgumentException("Invalid URL: $url")))
        return@suspendCancellableCoroutine
    }
    val request = NSMutableURLRequest.requestWithURL(nsUrl)
    request.setHTTPMethod(method)
    request.setTimeoutInterval(timeoutSeconds)
    // Configuration-wide headers first; the caller's own headers (site / source values) win.
    val mergedHeaders = LinkedHashMap<String, String>()
    mergedHeaders.putAll(ConfigHeaders.headersForUrl(url))
    mergedHeaders.putAll(headers)
    mergedHeaders.forEach { (key, value) -> request.setValue(value, key) }
    if (data != null) {
        request.setHTTPBody(data)
    } else if (body != null) {
        request.setHTTPBody(body.asNsString().dataUsingEncoding(NSUTF8StringEncoding))
    }
    val session = PlayerEngineBridge.trust?.session ?: NSURLSession.sharedSession
    val task = session.dataTaskWithRequest(request) { data, response, error ->
        if (error != null) {
            // -1201…-1204: the certificate is expired, untrusted, of an unknown root or not yet valid.
            val failure = if (error.domain == NSURLErrorDomain && error.code.toInt() in -1204..-1201) {
                RemoteException(RemoteException.Reason.Certificate, error.localizedDescription)
            } else {
                RuntimeException(error.localizedDescription)
            }
            continuation.resumeWith(Result.failure(failure))
        } else {
            val status = (response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
            // Some TVBox configurations are hidden as Base64 at the end of an image file; reading those bytes as
            // UTF-8 fails (NSString returns null). Latin-1 keeps every byte, so the ASCII marker / Base64 tail still
            // reaches SubscriptionContent.unwrap().
            val text = if (!decodeText) {
                ""
            } else {
                data?.let {
                    NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString()
                        ?: NSString.create(data = it, encoding = NSISOLatin1StringEncoding)?.toString()
                } ?: ""
            }
            continuation.resumeWith(
                Result.success(
                    IosHttpResponse(
                        status,
                        data,
                        text,
                        response?.MIMEType.orEmpty(),
                        response?.URL?.absoluteString ?: requestUrl,
                        (response as? NSHTTPURLResponse)?.allHeaderFields?.entries
                            ?.firstOrNull { it.key.toString().equals("WWW-Authenticate", ignoreCase = true) }
                            ?.value?.toString().orEmpty(),
                    ),
                ),
            )
        }
    }
    continuation.invokeOnCancellation { task.cancel() }
    task.resume()
}

/** Applies a `rules` host mirror to [url] (the Android PlayHeaders interceptor does the same). */
private fun mirrorIosUrl(url: String): String {
    val schemeAt = url.indexOf("://")
    if (schemeAt <= 0) return url
    val rest = url.substring(schemeAt + 3)
    val authorityEnd = rest.indexOfAny(charArrayOf('/', '?', '#'))
    val authority = if (authorityEnd >= 0) rest.substring(0, authorityEnd) else rest
    if (authority.startsWith("[")) return url
    val host = authority.substringBefore(':').lowercase()
    val mirror = WebRules.mirrorOf(host) ?: return url
    val port = authority.substringAfter(':', "")
    val newAuthority = if (port.isEmpty()) mirror else "$mirror:$port"
    val tail = if (authorityEnd >= 0) rest.substring(authorityEnd) else ""
    return url.substring(0, schemeAt + 3) + newAuthority + tail
}

internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }

/** Full WebDAV URL of [path] (relative to the source root); directories end with a slash. */
internal fun iosWebDavUrl(source: IosNetworkSource, path: String, directory: Boolean): String {
    val root = (listOf(source.address.trimEnd('/')) +
        source.rootPath.split('/').filter { it.isNotEmpty() }.map(::percentEncode))
        .joinToString("/")
    val suffix = if (path.isEmpty()) "" else "/${encodePath(path)}"
    return root + suffix + if (directory) "/" else ""
}

@Suppress("CAST_NEVER_SUCCEEDS")
private fun String.asNsString(): NSString = this as NSString

internal fun basicAuth(username: String, password: String): String = "Basic " + base64Encode("$username:$password")

private fun base64Encode(text: String): String {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val bytes = text.encodeToByteArray()
    val out = StringBuilder((bytes.size + 2) / 3 * 4)
    var i = 0
    while (i < bytes.size) {
        val b0 = bytes[i].toInt() and 0xFF
        val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else -1
        val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else -1
        out.append(alphabet[b0 shr 2])
        out.append(alphabet[((b0 and 0x03) shl 4) or (if (b1 >= 0) b1 shr 4 else 0)])
        out.append(if (b1 >= 0) alphabet[((b1 and 0x0F) shl 2) or (if (b2 >= 0) b2 shr 6 else 0)] else '=')
        out.append(if (b2 >= 0) alphabet[b2 and 0x3F] else '=')
        i += 3
    }
    return out.toString()
}

internal fun percentEncode(text: String): String = buildString(text.length) {
    val hex = "0123456789ABCDEF"
    for (byte in text.encodeToByteArray()) {
        val value = byte.toInt() and 0xFF
        val ch = value.toChar()
        if (ch.isLetterOrDigit() && value < 128 || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
            append(ch)
        } else {
            append('%')
            append(hex[value shr 4])
            append(hex[value and 0x0F])
        }
    }
}

private fun encodePath(path: String): String = path.split('/').joinToString("/") { percentEncode(it) }

private fun originOf(address: String): String = Regex("^(https?://[^/]+)", RegexOption.IGNORE_CASE).find(address)?.groupValues?.get(1) ?: address.trimEnd('/')

/** The account of a password protected source, or null. */
internal fun webDavCredentials(source: IosNetworkSource): SourceCredentials? =
    if (source.username.isNotEmpty() || source.password.isNotEmpty()) {
        SourceCredentials(source.username, source.password)
    } else {
        null
    }

/** WebDAV for [IosRemoteProvider]: the listing is shared, URLs and HTTP calls are made here. */
internal fun webDavBrowser(source: IosNetworkSource): WebDavBrowser {
    val auth = webDavCredentials(source)
    val root = (listOf(source.address.trimEnd('/')) + source.rootPath.split('/').filter { it.isNotEmpty() }.map(::percentEncode))
        .joinToString("/")
    val origin = originOf(source.address)
    return WebDavBrowser(object : WebDavHttp {
        override fun directoryUrl(path: String): String =
            if (path.isEmpty()) "$root/" else "$root/${encodePath(path)}/"

        // The server's own href, as before, so saved history and resume positions keep matching.
        override fun fileUrl(directoryUrl: String, path: String, href: String): String? {
            if (href.isEmpty()) return null
            val url = when {
                href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true) -> href
                href.startsWith("/") -> origin + href
                else -> directoryUrl + href
            }
            return url.takeIf { originOf(it).equals(origin, ignoreCase = true) }
        }

        override suspend fun propfind(url: String, depth: String): WebDavResponse {
            val response = iosHttp(
                url = url,
                method = "PROPFIND",
                headers = mapOf("Depth" to depth, "Content-Type" to "application/xml; charset=utf-8"),
                body = WebDavListing.PROPFIND_BODY,
                auth = auth,
            )
            return WebDavResponse(response.status, response.text)
        }
    })
}

private fun openListBase(source: IosNetworkSource) = normalizeOpenListAddress(source.address).trimEnd('/')

internal fun openListClient(source: IosNetworkSource): OpenListClient {
    val base = openListBase(source)
    return OpenListClient(
        base = base,
        username = source.username,
        password = source.password,
        sessionKey = "$base|${source.username}|${source.password.hashCode()}",
        rootPath = source.rootPath,
        http = object : OpenListHttp {
            override suspend fun post(url: String, json: String, token: String?): OpenListHttpResponse {
                val headers = mapOf("Content-Type" to "application/json") +
                    if (token != null) mapOf("Authorization" to token) else emptyMap()
                val response = try {
                    iosHttp(url, "POST", headers, json)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RemoteException) {
                    throw e
                } catch (e: Exception) {
                    throw RemoteException(RemoteException.Reason.Network, e.message, e)
                }
                return OpenListHttpResponse(response.status, response.text)
            }

            override suspend fun put(
                url: String,
                headers: Map<String, String>,
                mimeType: String?,
                data: ByteArray,
            ): OpenListHttpResponse {
                val all = headers + ("Content-Type" to (mimeType ?: "application/octet-stream"))
                val response = try {
                    iosHttp(url, "PUT", all, data = data.toNSData(), timeoutSeconds = 120.0)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RemoteException) {
                    throw e
                } catch (e: Exception) {
                    throw RemoteException(RemoteException.Reason.Network, e.message, e)
                }
                return OpenListHttpResponse(response.status, response.text)
            }
        },
    )
}

/** OpenList for [IosRemoteProvider]. One per page, so a folder password typed there is used by the retry. */
internal fun openListBrowser(source: IosNetworkSource): OpenListBrowser {
    val base = openListBase(source)
    return OpenListBrowser(openListClient(source)) { path, sign ->
        val query = if (sign.isNullOrEmpty()) "" else "?sign=${percentEncode(sign)}"
        "$base/d${encodePath(path)}$query"
    }
}

/** SMB and FTP listings. WebDAV and OpenList use the shared browsers, Emby the shared [com.rosenii.player.network.EmbyClient]. */
suspend fun listNetworkDirectory(source: IosNetworkSource, path: String): List<IosRemoteEntry> = when (source.type) {
    IosNetworkType.Smb, IosNetworkType.Ftp -> listLan(source, path)
    IosNetworkType.WebDav, IosNetworkType.OpenList, IosNetworkType.Emby, IosNetworkType.Synology -> error("Not a LAN source")
}

suspend fun embySkipMarkers(source: IosNetworkSource, itemId: String): SkipMarkers? =
    embyBackend(source).skipMarkers(itemId)

suspend fun reportEmbyPlaying(source: IosNetworkSource, itemId: String, positionMs: Long, playSessionId: String) =
    embyBackend(source).reportPlaying(itemId, positionMs, playSessionId)

suspend fun reportEmbyProgress(source: IosNetworkSource, itemId: String, positionMs: Long, paused: Boolean, playSessionId: String) =
    embyBackend(source).reportProgress(itemId, positionMs, paused, playSessionId)

suspend fun reportEmbyStopped(source: IosNetworkSource, itemId: String, positionMs: Long, playSessionId: String) =
    embyBackend(source).reportStopped(itemId, positionMs, playSessionId)
