@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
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
    /** Emby overview / production year shown under the title, like Android's Emby cards. */
    val summary: String? = null,
    /** Emby Continue Watching row: the UI prefixes the localized "Continue watching" label. */
    val resume: Boolean = false,
    /** Emby playback position (ms) used to resume the item. */
    val resumePositionMs: Long = 0L,
)

@Stable
class IosNetworkStore(private val store: KeyValueStore) {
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
    )
    var sources by mutableStateOf(read())
        private set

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
        if (!address.startsWith("http://", ignoreCase = true) && !address.startsWith("https://", ignoreCase = true)) {
            address = if (type == IosNetworkType.Emby || type == IosNetworkType.OpenList) "http://$address" else "https://$address"
        }
        return address
    }

    private fun read(): List<IosNetworkSource> =
        (store.getString(KEY, null) ?: "").lines().mapNotNull { line ->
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

    private fun write() {
        val text = sources.joinToString("\n") { source ->
            listOf(
                source.id.toString(),
                source.type.name,
                netEscape(source.name),
                netEscape(source.address),
                netEscape(source.username),
                netEscape(source.password),
                netEscape(source.rootPath),
            ).joinToString("\t")
        }
        store.edit().putString(KEY, text).apply()
    }

    private companion object {
        const val KEY = "ios_network_sources_v1"
    }
}

private fun netEscape(value: String): String = buildString(value.length) {
    for (ch in value) {
        when (ch) {
            '%' -> append("%25")
            '\t' -> append("%09")
            '\n' -> append("%0A")
            '\r' -> append("%0D")
            else -> append(ch)
        }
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

internal class IosHttpResponse(val status: Int, val data: NSData?, val text: String)

internal suspend fun iosHttp(
    url: String,
    method: String = "GET",
    headers: Map<String, String> = emptyMap(),
    body: String? = null,
): IosHttpResponse = suspendCancellableCoroutine { continuation ->
    val nsUrl = NSURL.URLWithString(url)
    if (nsUrl == null) {
        continuation.resumeWith(Result.failure(IllegalArgumentException("Invalid URL: $url")))
        return@suspendCancellableCoroutine
    }
    val request = NSMutableURLRequest.requestWithURL(nsUrl)
    request.setHTTPMethod(method)
    request.setTimeoutInterval(20.0)
    headers.forEach { (key, value) -> request.setValue(value, key) }
    if (body != null) {
        request.setHTTPBody(body.asNsString().dataUsingEncoding(NSUTF8StringEncoding))
    }
    val task = NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, error ->
        if (error != null) {
            continuation.resumeWith(Result.failure(RuntimeException(error.localizedDescription)))
        } else {
            val status = (response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
            // Some TVBox configurations are hidden as Base64 at the end of an image file; reading those bytes as
            // UTF-8 fails (NSString returns null). Latin-1 keeps every byte, so the ASCII marker / Base64 tail still
            // reaches SubscriptionContent.unwrap().
            val text = data?.let {
                NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString()
                    ?: NSString.create(data = it, encoding = NSISOLatin1StringEncoding)?.toString()
            } ?: ""
            continuation.resumeWith(Result.success(IosHttpResponse(status, data, text)))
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

private fun percentDecode(text: String): String {
    val bytes = ArrayList<Byte>()
    var i = 0
    while (i < text.length) {
        if (text[i] == '%' && i + 2 < text.length) {
            val value = text.substring(i + 1, i + 3).toIntOrNull(16)
            if (value != null) {
                bytes.add(value.toByte())
                i += 3
                continue
            }
        }
        val piece = text[i].toString().encodeToByteArray()
        for (b in piece) bytes.add(b)
        i++
    }
    return bytes.toByteArray().decodeToString()
}

private fun encodePath(path: String): String = path.split('/').joinToString("/") { percentEncode(it) }

private fun originOf(address: String): String = Regex("^(https?://[^/]+)", RegexOption.IGNORE_CASE).find(address)?.groupValues?.get(1) ?: address.trimEnd('/')

private fun xmlField(block: String, name: String): String? {
    val regex = Regex("<(?:[A-Za-z0-9]+:)?$name(?:\\s[^>]*)?>(.*?)</(?:[A-Za-z0-9]+:)?$name>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    return regex.find(block)?.groupValues?.get(1)?.trim()
}

private suspend fun listWebDav(source: IosNetworkSource, url: String): List<IosRemoteEntry> {
    val auth = if (source.username.isNotEmpty() || source.password.isNotEmpty()) mapOf("Authorization" to basicAuth(source.username, source.password)) else emptyMap()
    val body = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:displayname/><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>"""
    val response = iosHttp(
        url = url,
        method = "PROPFIND",
        headers = auth + mapOf("Depth" to "1", "Content-Type" to "application/xml; charset=utf-8"),
        body = body,
    )
    if (response.status !in 200..299) throw RuntimeException("WebDAV ${response.status}")
    require(response.text.contains("multistatus", ignoreCase = true)) { "Invalid WebDAV response" }
    val origin = originOf(source.address)
    val requestUrl = url.trimEnd('/')
    val blocks = Regex("<(?:[A-Za-z0-9]+:)?response(?:\\s[^>]*)?>(.*?)</(?:[A-Za-z0-9]+:)?response>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        .findAll(response.text).map { it.groupValues[1] }.toList()
    return blocks.mapNotNull { block ->
        val href = xmlField(block, "href")?.trim() ?: return@mapNotNull null
        val fullUrl = if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) {
            href
        } else if (href.startsWith("/")) {
            origin + href
        } else {
            "$requestUrl/$href"
        }
        if (!originOf(fullUrl).equals(origin, ignoreCase = true)) return@mapNotNull null
        if (fullUrl.trimEnd('/') == requestUrl.trimEnd('/')) return@mapNotNull null
        val rawName = xmlField(block, "displayname")?.takeIf { it.isNotEmpty() }
            ?: percentDecode(href.trimEnd('/').substringAfterLast('/'))
        val isDir = xmlField(block, "resourcetype")?.contains("collection", ignoreCase = true) == true || href.endsWith("/")
        val size = xmlField(block, "getcontentlength")?.toLongOrNull() ?: 0L
        IosRemoteEntry(
            name = rawName,
            path = fullUrl,
            isDir = isDir,
            sizeBytes = size,
            url = if (isDir) "" else fullUrl,
            isVideo = LocalMediaTypes.isVideo(rawName) != false,
        )
    }.sortedWith(compareBy<IosRemoteEntry> { if (it.isDir) 0 else 1 }.thenBy { it.name.lowercase() })
}

internal class EmbySession(val token: String, val userId: String)

internal suspend fun embyLogin(source: IosNetworkSource): EmbySession {
    val header = "MediaBrowser Client=\"MPlayer\", Device=\"iOS\", DeviceId=\"mplayer-ios\", Version=\"0.1.0\""
    val response = iosHttp(
        url = source.address.trimEnd('/') + "/Users/AuthenticateByName",
        method = "POST",
        headers = mapOf("Content-Type" to "application/json", "X-Emby-Authorization" to header),
        body = """{"Username":${jsonString(source.username)},"Pw":${jsonString(source.password)}}""",
    )
    if (response.status !in 200..299) throw RuntimeException("Emby ${response.status}")
    val root = parseJson(response.data) as? Map<*, *> ?: throw RuntimeException("Emby: empty response")
    val token = root["AccessToken"] as? String ?: throw RuntimeException("Emby: no token")
    val user = root["User"] as? Map<*, *>
    val userId = user?.get("Id") as? String ?: throw RuntimeException("Emby: no user")
    return EmbySession(token, userId)
}

data class IosEmbyDetail(
    val id: String,
    val name: String,
    val type: String,
    val typeLabel: String?,
    val overview: String?,
    val year: Int?,
    val runtimeMs: Long,
    val genres: List<String>,
    val positionMs: Long,
    val playedPercentage: Double,
    val playUrl: String,
    val playable: Boolean,
    val isAudio: Boolean,
    val seriesName: String?,
    val seasonName: String?,
    val episodeLabel: String?,
)

/** Reads one Emby item's detail page data (metadata, overview, progress and direct-play URL). */
suspend fun embyDetail(source: IosNetworkSource, itemId: String): IosEmbyDetail? {
    val session = embyLogin(source)
    val base = source.address.trimEnd('/')
    val url = "$base/Users/${percentEncode(session.userId)}/Items/${percentEncode(itemId)}" +
        "?Fields=Overview,ProductionYear,Genres,RunTimeTicks,UserData,SeriesName,SeasonName,IndexNumber,ParentIndexNumber" +
        "&api_key=${percentEncode(session.token)}"
    val response = iosHttp(url)
    if (response.status !in 200..299) return null
    val item = parseJson(response.data) as? Map<*, *> ?: return null
    val id = item["Id"] as? String ?: itemId
    val type = item["Type"] as? String ?: ""
    val isAudio = type == "Audio"
    val playable = type in setOf("Movie", "Episode", "Video", "Audio", "MusicVideo", "Trailer")
    val overview = (item["Overview"] as? String)?.takeIf { it.isNotBlank() }
    val year = (item["ProductionYear"] as? NSNumber)?.intValue?.takeIf { it > 0 }
    val runtimeMs = ((item["RunTimeTicks"] as? NSNumber)?.longLongValue ?: 0L).let { (it / 10_000L).coerceAtLeast(0L) }
    val genres = (item["Genres"] as? List<*>)?.filterIsInstance<String>().orEmpty()
    val userData = item["UserData"] as? Map<*, *>
    val positionMs = ((userData?.get("PlaybackPositionTicks") as? NSNumber)?.longLongValue ?: 0L).let {
        (it / 10_000L).coerceAtLeast(0L)
    }
    val playedPercentage = (userData?.get("PlayedPercentage") as? NSNumber)?.doubleValue ?: 0.0
    val seriesName = (item["SeriesName"] as? String)?.takeIf { it.isNotBlank() }
    val seasonName = (item["SeasonName"] as? String)?.takeIf { it.isNotBlank() }
    val seasonNumber = (item["ParentIndexNumber"] as? NSNumber)?.intValue
    val episodeNumber = (item["IndexNumber"] as? NSNumber)?.intValue
    val episodeLabel = if (type == "Episode" && episodeNumber != null) {
        (seasonNumber?.let { "S$it" } ?: "") + "E$episodeNumber"
    } else {
        null
    }
    val typeLabel = when (type) {
        "Series" -> "剧集"
        "Season" -> "季"
        "Episode" -> "单集"
        "Movie" -> "电影"
        "MusicAlbum" -> "专辑"
        "Audio" -> "歌曲"
        "CollectionFolder" -> "媒体库"
        "Folder" -> "文件夹"
        else -> null
    }
    val playUrl = if (!playable) {
        ""
    } else if (isAudio) {
        "$base/Audio/${percentEncode(id)}/stream?static=true&api_key=${percentEncode(session.token)}"
    } else {
        "$base/Videos/${percentEncode(id)}/stream?static=true&api_key=${percentEncode(session.token)}"
    }
    return IosEmbyDetail(
        id = id,
        name = item["Name"] as? String ?: id,
        type = type,
        typeLabel = typeLabel,
        overview = overview,
        year = year,
        runtimeMs = runtimeMs,
        genres = genres,
        positionMs = positionMs,
        playedPercentage = playedPercentage,
        playUrl = playUrl,
        playable = playable,
        isAudio = isAudio,
        seriesName = seriesName,
        seasonName = seasonName,
        episodeLabel = episodeLabel,
    )
}

private suspend fun listEmby(source: IosNetworkSource, path: String, search: String? = null): List<IosRemoteEntry> {
    val session = embyLogin(source)
    val base = source.address.trimEnd('/')
    fun parse(items: List<Map<*, *>>, resume: Boolean = false): List<IosRemoteEntry> = items.mapNotNull { item ->
        val id = item["Id"] as? String ?: return@mapNotNull null
        val name = item["Name"] as? String ?: id
        val type = item["Type"] as? String ?: ""
        val isAudio = type == "Audio"
        val playable = type in setOf("Movie", "Episode", "Video", "Audio", "MusicVideo", "Trailer")
        val overview = (item["Overview"] as? String)?.takeIf { it.isNotBlank() }
        val year = (item["ProductionYear"] as? NSNumber)?.intValue?.takeIf { it > 0 }
        val typeLabel = when (type) {
            "Series" -> "剧集"
            "Season" -> "季"
            "Episode" -> "单集"
            "Movie" -> "电影"
            "MusicAlbum" -> "专辑"
            "Audio" -> "歌曲"
            "CollectionFolder" -> "媒体库"
            "Folder" -> "文件夹"
            else -> null
        }
        val userData = item["UserData"] as? Map<*, *>
        val positionTicks = (userData?.get("PlaybackPositionTicks") as? NSNumber)?.longLongValue ?: 0L
        val resumePositionMs = (positionTicks / 10_000L).coerceAtLeast(0L)
        val played = (userData?.get("PlayedPercentage") as? NSNumber)?.doubleValue ?: 0.0
        val progressLabel = when {
            played > 0.0 && played < 100.0 -> "${played.toInt()}%"
            positionTicks > 0L && !playable -> null
            else -> null
        }
        val summary = listOfNotNull(
            progressLabel,
            typeLabel,
            year?.toString(),
            overview?.take(120),
        )
            .joinToString(" · ").takeIf { it.isNotBlank() }
        val url = if (!playable) "" else if (isAudio) {
            "$base/Audio/${percentEncode(id)}/stream?static=true&api_key=${percentEncode(session.token)}"
        } else {
            "$base/Videos/${percentEncode(id)}/stream?static=true&api_key=${percentEncode(session.token)}"
        }
        IosRemoteEntry(
            name = name,
            path = if (playable) id else id,
            isDir = !playable,
            url = url,
            isVideo = !isAudio,
            summary = summary,
            resume = resume,
            resumePositionMs = resumePositionMs,
        )
    }
    if (search != null) {
        val queryUrl = "$base/Users/${percentEncode(session.userId)}/Items" +
            "?SearchTerm=${percentEncode(search)}&Recursive=true" +
            "&IncludeItemTypes=Movie,Series,Episode,Video,Audio,MusicAlbum,MusicVideo&" +
            "Fields=Overview,ProductionYear,UserData,Path,MediaSources&ImageTypeLimit=0" +
            "&api_key=${percentEncode(session.token)}"
        val response = iosHttp(queryUrl)
        if (response.status !in 200..299) throw RuntimeException("Emby ${response.status}")
        val root = parseJson(response.data) as? Map<*, *> ?: error("Invalid Emby response")
        val items = (root["Items"] as? List<*>)?.filterIsInstance<Map<*, *>>() ?: emptyList()
        return parse(items)
    }
    if (path.isEmpty()) {
        // The Emby home: Continue Watching first (directly playable), then the user's libraries.
        val viewsUrl = "$base/Users/${percentEncode(session.userId)}/Views?api_key=${percentEncode(session.token)}"
        suspend fun load(url: String): List<Map<*, *>> {
            val response = iosHttp(url)
            if (response.status !in 200..299) throw RuntimeException("Emby ${response.status}")
            val root = parseJson(response.data) as? Map<*, *> ?: error("Invalid Emby response")
            return (root["Items"] as? List<*>)?.filterIsInstance<Map<*, *>>() ?: emptyList()
        }
        val resumeItems = runCatching {
            load("$base/Users/${percentEncode(session.userId)}/Items/Resume?MediaTypes=Video&Limit=12&Fields=Overview,ProductionYear,UserData&ImageTypeLimit=0&api_key=${percentEncode(session.token)}")
        }.getOrDefault(emptyList())
        val viewItems = load(viewsUrl)
        return (parse(resumeItems, resume = true) + parse(viewItems)).distinctBy { it.path }
    }
    val queryUrl = "$base/Users/${percentEncode(session.userId)}/Items?ParentId=${percentEncode(path)}" +
        "&Fields=Overview,ProductionYear,UserData,Path,MediaSources&ImageTypeLimit=0&api_key=${percentEncode(session.token)}"
    val response = iosHttp(queryUrl)
    if (response.status !in 200..299) throw RuntimeException("Emby ${response.status}")
    val root = parseJson(response.data) as? Map<*, *> ?: error("Invalid Emby response")
    val items = (root["Items"] as? List<*>)?.filterIsInstance<Map<*, *>>() ?: error("Missing Emby items")
    return parse(items)
}

private suspend fun openListToken(source: IosNetworkSource): String? {
    if (source.username.isEmpty() && source.password.isEmpty()) return null
    val response = iosHttp(
        url = source.address.trimEnd('/') + "/api/auth/login",
        method = "POST",
        headers = mapOf("Content-Type" to "application/json"),
        body = """{"username":${jsonString(source.username)},"password":${jsonString(source.password)}}""",
    )
    if (response.status !in 200..299) throw RuntimeException("OpenList ${response.status}")
    val root = parseJson(response.data) as? Map<*, *> ?: error("Invalid OpenList response")
    return ((root["data"] as? Map<*, *>)?.get("token") as? String)?.takeIf { it.isNotBlank() } ?: error("OpenList login failed")
}

private suspend fun listOpenList(source: IosNetworkSource, path: String): List<IosRemoteEntry> {
    val token = openListToken(source)
    val base = source.address.trimEnd('/')
    val cleanPath = if (path.isEmpty()) source.rootPath else path
    val headers = if (token != null) mapOf("Authorization" to token, "Content-Type" to "application/json") else mapOf("Content-Type" to "application/json")
    val response = iosHttp(
        url = "$base/api/fs/list",
        method = "POST",
        headers = headers,
        body = """{"path":${jsonString(cleanPath)},"password":"","page":1,"per_page":200,"refresh":false}""",
    )
    if (response.status !in 200..299) throw RuntimeException("OpenList ${response.status}")
    val root = parseJson(response.data) as? Map<*, *> ?: error("Invalid OpenList response")
    val data = root["data"] as? Map<*, *> ?: error("OpenList list failed")
    val content = (data["content"] as? List<*>)?.filterIsInstance<Map<*, *>>() ?: emptyList()
    return content.mapNotNull { item ->
        val name = item["name"] as? String ?: return@mapNotNull null
        val isDir = (item["is_dir"] as? NSNumber)?.boolValue ?: false
        val size = (item["size"] as? NSNumber)?.longLongValue ?: 0L
        val sign = item["sign"] as? String ?: ""
        val childPath = if (cleanPath.trimEnd('/').isEmpty()) "/$name" else cleanPath.trimEnd('/') + "/$name"
        val encoded = encodePath(childPath)
        val url = if (isDir) "" else "$base/d$encoded" + (if (sign.isNotEmpty()) "?sign=${percentEncode(sign)}" else "")
        IosRemoteEntry(
            name = name,
            path = childPath,
            isDir = isDir,
            sizeBytes = size,
            url = url,
            isVideo = LocalMediaTypes.isVideo(name) != false,
        )
    }.sortedWith(compareBy<IosRemoteEntry> { if (it.isDir) 0 else 1 }.thenBy { it.name.lowercase() })
}

internal fun parseJson(data: NSData?): Any? {
    if (data == null) return null
    return NSJSONSerialization.JSONObjectWithData(data, options = NSJSONReadingMutableContainers, error = null)
}

private fun jsonString(value: String): String = buildString(value.length + 2) {
    append('"')
    for (ch in value) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u").append(ch.code.toString(16).padStart(4, '0')) else append(ch)
        }
    }
    append('"')
}

/** Lists the folder addressed by [path]: empty for the source root, a URL for WebDAV, an item id for Emby, a path for OpenList. */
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
    IosNetworkType.OpenList -> listOpenList(source, path)
}

/** Searches an Emby source (the only network source with server-side search); other types return an empty list. */
suspend fun searchNetworkDirectory(source: IosNetworkSource, query: String): List<IosRemoteEntry> =
    if (source.type == IosNetworkType.Emby && query.isNotBlank()) listEmby(source, "", query) else emptyList()

/** Intro / credits chapter markers an Emby server exposes for a video, in milliseconds. */
data class IosSkipMarkers(
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    val creditsStartMs: Long? = null,
)

suspend fun embySkipMarkers(source: IosNetworkSource, itemId: String): IosSkipMarkers? {
    val session = embyLogin(source)
    val base = source.address.trimEnd('/')
    val url = "$base/Users/${percentEncode(session.userId)}/Items?Ids=${percentEncode(itemId)}&Fields=Chapters&api_key=${percentEncode(session.token)}"
    val response = iosHttp(url)
    if (response.status !in 200..299) return null
    val root = parseJson(response.data) as? Map<*, *> ?: return null
    val item = (root["Items"] as? List<*>)?.filterIsInstance<Map<*, *>>()?.firstOrNull() ?: return null
    val chapters = item["Chapters"] as? List<*> ?: return null
    var introStart: Long? = null
    var introEnd: Long? = null
    var credits: Long? = null
    for (chapter in chapters.filterIsInstance<Map<*, *>>()) {
        val ticks = (chapter["StartPositionTicks"] as? NSNumber)?.longLongValue ?: continue
        val ms = (ticks / 10_000L).coerceAtLeast(0L)
        when (chapter["MarkerType"] as? String) {
            "IntroStart" -> introStart = ms
            "IntroEnd" -> introEnd = ms
            "CreditsStart" -> credits = ms
        }
    }
    return IosSkipMarkers(introStart, introEnd, credits).takeIf {
        it.introEndMs != null || it.creditsStartMs != null
    }
}

private suspend fun embyReport(
    source: IosNetworkSource,
    endpoint: String,
    itemId: String,
    positionMs: Long,
    paused: Boolean,
    playSessionId: String,
) {
    val session = embyLogin(source)
    val base = source.address.trimEnd('/')
    val body = """{"ItemId":${jsonString(itemId)},"MediaSourceId":${jsonString(itemId)},"PositionTicks":${positionMs.coerceAtLeast(0L) * 10_000L},"IsPaused":$paused,"CanSeek":true,"PlayMethod":"DirectPlay","PlaySessionId":${jsonString(playSessionId)}}"""
    iosHttp(
        "$base/Sessions/Playing$endpoint?api_key=${percentEncode(session.token)}",
        method = "POST",
        headers = mapOf("Content-Type" to "application/json", "X-Emby-Token" to session.token),
        body = body,
    )
}

suspend fun reportEmbyPlaying(source: IosNetworkSource, itemId: String, positionMs: Long, playSessionId: String) =
    embyReport(source, "", itemId, positionMs, paused = false, playSessionId = playSessionId)

suspend fun reportEmbyProgress(source: IosNetworkSource, itemId: String, positionMs: Long, paused: Boolean, playSessionId: String) =
    embyReport(source, "/Progress", itemId, positionMs, paused, playSessionId)

suspend fun reportEmbyStopped(source: IosNetworkSource, itemId: String, positionMs: Long, playSessionId: String) =
    embyReport(source, "/Stopped", itemId, positionMs, paused = false, playSessionId = playSessionId)
