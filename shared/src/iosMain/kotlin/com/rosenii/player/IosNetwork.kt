@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.resources.Res
import com.rosenii.player.resources.item_type_series
import com.rosenii.player.resources.item_type_season
import com.rosenii.player.resources.item_type_episode
import com.rosenii.player.resources.item_type_movie
import com.rosenii.player.resources.item_type_album
import com.rosenii.player.resources.item_type_song
import com.rosenii.player.resources.item_type_library
import com.rosenii.player.resources.item_type_folder
import org.jetbrains.compose.resources.getString
import com.rosenii.player.network.OpenListClient
import com.rosenii.player.network.OpenListHttp
import com.rosenii.player.network.OpenListHttpResponse
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.SkipMarkers
import com.rosenii.player.network.normalizeOpenListAddress
import com.rosenii.player.network.WebDavListing
import com.rosenii.player.network.WebDavResource
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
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
    /** Emby overview / production year shown under the title, like Android's Emby cards. */
    val summary: String? = null,
    /** Emby Continue Watching row: the UI prefixes the localized "Continue watching" label. */
    val resume: Boolean = false,
    /** Emby playback position (ms) used to resume the item. */
    val resumePositionMs: Long = 0L,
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

    internal val musicClient = com.rosenii.player.network.MusicFreeClient(IosMusicFree, ::fetchText)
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
        val source = draft.copy(id = id, address = normalizeAddress(draft.type, draft.address))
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

    private fun normalizeAddress(type: IosNetworkType, raw: String): String {
        var address = raw.trim().trimEnd('/')
        if (type == IosNetworkType.Ftp) return if ("://" in address) address else "ftp://$address"
        if (type == IosNetworkType.Smb) return if (address.startsWith("smb://", true)) address else "smb://$address"
        if (type == IosNetworkType.WebDav) return WebDavListing.normalizeAddress(address, "https")
        if (!address.startsWith("http://", ignoreCase = true) && !address.startsWith("https://", ignoreCase = true)) {
            address = "http://$address"
        }
        return address
    }

    private fun loadSources(): List<IosNetworkSource> {
        if (store.contains("network_sources_v2")) return repository.load()
        val old = readOld()
        if (old.isNotEmpty()) {
            repository.save(old)
            // The old list holds passwords in plain text.
            store.edit().remove(OLD_KEY).apply()
        }
        return old
    }

    private fun write() {
        repository.save(sources)
        applyCertificatePins(sources)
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

internal class IosHttpResponse(val status: Int, val data: NSData?, val text: String, val contentType: String = "")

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

internal suspend fun iosHttp(
    url: String,
    method: String = "GET",
    headers: Map<String, String> = emptyMap(),
    body: String? = null,
    timeoutSeconds: Double = 20.0,
): IosHttpResponse = suspendCancellableCoroutine { continuation ->
    val nsUrl = iosUrl(url)
    if (nsUrl == null) {
        continuation.resumeWith(Result.failure(IllegalArgumentException("Invalid URL: $url")))
        return@suspendCancellableCoroutine
    }
    val request = NSMutableURLRequest.requestWithURL(nsUrl)
    request.setHTTPMethod(method)
    request.setTimeoutInterval(timeoutSeconds)
    headers.forEach { (key, value) -> request.setValue(value, key) }
    if (body != null) {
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
            val text = data?.let {
                NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString()
                    ?: NSString.create(data = it, encoding = NSISOLatin1StringEncoding)?.toString()
            } ?: ""
            continuation.resumeWith(Result.success(IosHttpResponse(status, data, text, response?.MIMEType.orEmpty())))
        }
    }
    continuation.invokeOnCancellation { task.cancel() }
    task.resume()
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

private suspend fun listWebDav(source: IosNetworkSource, url: String): List<IosRemoteEntry> {
    val auth = if (source.username.isNotEmpty() || source.password.isNotEmpty()) mapOf("Authorization" to basicAuth(source.username, source.password)) else emptyMap()
    val response = iosHttp(
        url = url,
        method = "PROPFIND",
        headers = auth + mapOf("Depth" to "1", "Content-Type" to "application/xml; charset=utf-8"),
        body = WebDavListing.PROPFIND_BODY,
    )
    WebDavListing.propfindError(response.status)?.let { throw it }
    val origin = originOf(source.address)
    val requestUrl = url.trimEnd('/')
    val selfPath = WebDavResource(requestUrl, "", 0L, 0L, null, true).path
    return WebDavListing.children(response.text, selfPath).mapNotNull { (segment, item) ->
        val href = item.href.ifEmpty { return@mapNotNull null }
        val fullUrl = if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) {
            href
        } else if (href.startsWith("/")) {
            origin + href
        } else {
            "$requestUrl/$href"
        }
        if (!originOf(fullUrl).equals(origin, ignoreCase = true)) return@mapNotNull null
        val rawName = item.displayName.ifEmpty { segment }
        val isDir = item.isCollection || href.endsWith("/")
        val size = item.sizeBytes
        IosRemoteEntry(
            name = rawName,
            path = fullUrl,
            isDir = isDir,
            sizeBytes = size,
            url = if (isDir) "" else fullUrl,
            isVideo = LocalMediaTypes.isVideo(rawName) != false,
            modifiedMs = item.modifiedMs,
            mimeType = item.contentType,
        )
    }.sortedWith(compareBy<IosRemoteEntry> { if (it.isDir) 0 else 1 }.thenBy { it.name.lowercase() })
}

private suspend fun listEmby(source: IosNetworkSource, path: String): List<IosRemoteEntry> {
    val backend = embyBackend(source)
    val resume = if (path.isEmpty()) {
        try {
            backend.resume()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    } else {
        emptyList()
    }
    val items = when {
        // The Emby home: Continue Watching first (directly playable), then the user's libraries.
        path.isEmpty() -> (resume + backend.views()).distinctBy { it.id }
        else -> backend.children(path)
    }
    val session = backend.session()
    val resumeIds = resume.mapTo(HashSet()) { it.id }
    return items.map { item ->
        val isAudio = item.type == "Audio" || item.type == "AudioBook"
        val playable = item.isPlayable
        val typeLabel = when (item.type) {
            "Series" -> Res.string.item_type_series
            "Season" -> Res.string.item_type_season
            "Episode" -> Res.string.item_type_episode
            "Movie" -> Res.string.item_type_movie
            "MusicAlbum" -> Res.string.item_type_album
            "Audio" -> Res.string.item_type_song
            "CollectionFolder" -> Res.string.item_type_library
            "Folder" -> Res.string.item_type_folder
            else -> null
        }?.let { getString(it) }
        val summary = listOfNotNull(
            item.playedPercentage.takeIf { it > 0f && it < 100f }?.let { "${it.toInt()}%" },
            typeLabel,
            item.productionYear.takeIf { it > 0 }?.toString(),
            item.overview?.take(120),
        ).joinToString(" · ").takeIf { it.isNotBlank() }
        IosRemoteEntry(
            name = item.name,
            path = item.id,
            isDir = !playable,
            url = if (playable) backend.authorizedStreamUrl(item.id, isAudio, session) else "",
            isVideo = !isAudio,
            summary = summary,
            resume = item.id in resumeIds,
            resumePositionMs = item.resumeMs,
        )
    }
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
        http = OpenListHttp { url, json, token ->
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
            OpenListHttpResponse(response.status, response.text)
        },
    )
}

/** [path] is relative to the source root, as on Android. [client] keeps the folder passwords the user typed. */
internal suspend fun listOpenList(source: IosNetworkSource, client: OpenListClient, path: String): List<IosRemoteEntry> {
    val base = openListBase(source)
    val folder = client.absolutePath(path)
    return client.list(folder).map { item ->
        val childPath = folder.trimEnd('/') + "/" + item.name
        val sign = if (item.sign.isEmpty()) "" else "?sign=${percentEncode(item.sign)}"
        IosRemoteEntry(
            name = item.name,
            path = if (path.isEmpty()) item.name else "$path/${item.name}",
            isDir = item.isDirectory,
            sizeBytes = item.sizeBytes,
            url = if (item.isDirectory) "" else "$base/d${encodePath(childPath)}$sign",
            isVideo = LocalMediaTypes.isVideo(item.name) != false,
            modifiedMs = item.modifiedMs,
        )
    }.sortedWith(compareBy<IosRemoteEntry> { if (it.isDir) 0 else 1 }.thenBy { it.name.lowercase() })
}

/** Lists the folder addressed by [path]: empty for the source root, a URL for WebDAV, an item id for Emby, a relative path for OpenList. */
suspend fun listNetworkDirectory(source: IosNetworkSource, path: String): List<IosRemoteEntry> = when (source.type) {
    IosNetworkType.WebDav -> listWebDav(
        source,
        if (path.isEmpty()) {
            val rootPart = if (source.rootPath == "/") "" else encodePath(source.rootPath).let { if (it.startsWith('/')) it else "/$it" }
            source.address.trimEnd('/') + rootPart
        } else {
            path
        },
    )
    IosNetworkType.Smb, IosNetworkType.Ftp -> listLan(source, path)
    IosNetworkType.Emby -> listEmby(source, path)
    IosNetworkType.OpenList -> listOpenList(source, openListClient(source), path)
}

suspend fun embySkipMarkers(source: IosNetworkSource, itemId: String): SkipMarkers? =
    embyBackend(source).skipMarkers(itemId)

suspend fun reportEmbyPlaying(source: IosNetworkSource, itemId: String, positionMs: Long, playSessionId: String) =
    embyBackend(source).reportPlaying(itemId, positionMs, playSessionId)

suspend fun reportEmbyProgress(source: IosNetworkSource, itemId: String, positionMs: Long, paused: Boolean, playSessionId: String) =
    embyBackend(source).reportProgress(itemId, positionMs, paused, playSessionId)

suspend fun reportEmbyStopped(source: IosNetworkSource, itemId: String, positionMs: Long, playSessionId: String) =
    embyBackend(source).reportStopped(itemId, positionMs, playSessionId)
