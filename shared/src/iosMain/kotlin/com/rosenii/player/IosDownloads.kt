@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import androidx.compose.runtime.mutableStateListOf
import com.rosenii.player.network.CachedMusicSong
import com.rosenii.player.network.DownloadKind
import com.rosenii.player.network.MUSIC_CACHE_OPTIONS_MB
import com.rosenii.player.network.MusicCache
import com.rosenii.player.network.HlsPlaylistParser
import com.rosenii.player.network.HlsSegment
import com.rosenii.player.network.MusicCacheKeys
import com.rosenii.player.network.VideoDownloadNaming
import com.rosenii.player.network.PluginMedia
import com.rosenii.player.network.VideoDownloadState
import com.rosenii.player.network.VideoDownloadTask
import com.rosenii.player.network.VideoDownloads
import com.rosenii.player.SettingsKeys
import platform.Foundation.*
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.popoverPresentationController
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.coroutines.resume

private val iosFileManager get() = platform.Foundation.NSFileManager.defaultManager

/** "Name: value" lines as the plain header map iosHttp / NSMutableURLRequest take. */
private fun iosHeaderMap(lines: List<String>): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    for (line in lines) {
        val at = line.indexOf(':')
        if (at > 0) result[line.substring(0, at).trim()] = line.substring(at + 1).trim()
    }
    return result
}

private fun iosCachesDirectory(): String =
    platform.Foundation.NSSearchPathForDirectoriesInDomains(
        platform.Foundation.NSCachesDirectory,
        platform.Foundation.NSUserDomainMask,
        true,
    ).first() as String

private fun iosDocumentsDirectory(): String =
    platform.Foundation.NSSearchPathForDirectoriesInDomains(
        platform.Foundation.NSDocumentDirectory,
        platform.Foundation.NSUserDomainMask,
        true,
    ).first() as String

private fun iosFileSize(path: String): Long {
    val attrs = platform.Foundation.NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)
    return (attrs?.get(platform.Foundation.NSFileSize) as? platform.Foundation.NSNumber)?.longLongValue ?: 0L
}

/** Downloads videos into Documents/Downloads/MPlayer, so they also show up in the Files app. */
object IosVideoDownloads : VideoDownloads {
    private const val KEY = "ios_video_download_tasks_v1"
    private const val MAX_BYTES = 4L * 1024L * 1024L * 1024L

    private val store = UserDefaultsStore()
    private val scope = MainScope()
    private val jobs = mutableMapOf<String, Job>()
    private val list = mutableStateListOf<VideoDownloadTask>()
    private var loaded = false

    override val tasks: List<VideoDownloadTask> get() {
        ensureLoaded()
        return list
    }

    override fun taskFor(url: String): VideoDownloadTask? {
        ensureLoaded()
        return list.firstOrNull { it.url == url }
    }

    override fun start(url: String, title: String, headers: List<String>) {
        ensureLoaded()
        val id = "v" + url.hashCode().toUInt().toString(16)
        val existing = list.firstOrNull { it.id == id }
        if (existing?.state == VideoDownloadState.Downloading) return
        if (existing?.state == VideoDownloadState.Done && existing.uri?.let { fileExists(it) } == true) return
        val name = title.ifBlank { url.substringBefore('?').substringAfterLast('/').ifBlank { "video" } }
        val task = VideoDownloadTask(
            id = id,
            url = url,
            title = name,
            state = VideoDownloadState.Downloading,
            progress = -1f,
            bytes = 0L,
            totalBytes = 0L,
            uri = null,
            createdMs = nowMs(),
        )
        list.removeAll { it.id == id }
        list.add(0, task)
        persist()
        jobs[id] = scope.launch {
            try {
                val saved = if (VideoDownloadNaming.isHlsUrl(url)) {
                    runHls(id, url, name, headers)
                } else {
                    val direct = downloadDirect(id, url, name, headers)
                    if (direct.isHls) runHls(id, url, name, headers) else direct.path ?: error("Download failed")
                }
                val bytes = iosFileSize(saved)
                update(id) {
                    it.copy(
                        state = VideoDownloadState.Done,
                        progress = 1f,
                        bytes = bytes,
                        totalBytes = bytes,
                        uri = saved,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                update(id) { it.copy(state = VideoDownloadState.Failed) }
            } finally {
                jobs.remove(id)
                persist()
            }
        }
    }

    /** Set by the app: finds a network source again, for its login (also when a download is retried). */
    var sourceById: (Long) -> IosNetworkSource? = { null }

    /** Called by the remote browser before [startFile]; only the source id is stored, never its password. */
    fun rememberSource(url: String, sourceId: Long) {
        store.edit().putString("ios_download_source_" + fileId(url), sourceId.toString()).apply()
    }

    private fun fileId(url: String) = "f" + url.hashCode().toUInt().toString(16)

    fun record(url: String, title: String, path: String) {
        ensureLoaded()
        val id = "a" + url.hashCode().toUInt().toString(16)
        val size = iosFileSize(path)
        list.removeAll { it.id == id }
        list.add(0, VideoDownloadTask(id, url, title, VideoDownloadState.Done, 1f, size, size, fileUrl(path), nowMs(), DownloadKind.Audio))
        persist()
    }

    override fun startFile(url: String, name: String) {
        ensureLoaded()
        val id = fileId(url)
        if (list.firstOrNull { it.id == id }?.state == VideoDownloadState.Downloading) return
        list.removeAll { it.id == id }
        list.add(0, VideoDownloadTask(id, url, name, VideoDownloadState.Downloading, -1f, 0L, 0L, null, nowMs(), DownloadKind.File))
        persist()
        jobs[id] = scope.launch {
            try {
                val source = store.getString("ios_download_source_$id", null)?.toLongOrNull()?.let(sourceById)
                val saved = if (url.startsWith("mplayer-lan://")) {
                    downloadLan(id, checkNotNull(source), url, name)
                } else {
                    val headers = if (source != null && source.type == IosNetworkType.WebDav && source.username.isNotEmpty()) {
                        listOf("Authorization: " + basicAuth(source.username, source.password))
                    } else emptyList()
                    downloadDirect(id, url, name, headers, keepName = true).path ?: error("Download failed")
                }
                val size = iosFileSize(saved.let { NSURL.URLWithString(it)?.path ?: it })
                update(id) { it.copy(state = VideoDownloadState.Done, progress = 1f, bytes = size, totalBytes = size, uri = saved) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                update(id) { it.copy(state = VideoDownloadState.Failed) }
            } finally {
                jobs.remove(id)
                persist()
            }
        }
    }

    @OptIn(ExperimentalStdlibApi::class)
    private suspend fun downloadLan(id: String, source: IosNetworkSource, url: String, name: String): String {
        val remote = url.substringAfterLast('/').hexToByteArray().decodeToString()
        val parent = remote.substringBeforeLast('/', "")
        // The size bounds the ranged reads, so it is looked up again from the listing.
        val size = listLan(source, parent).firstOrNull { it.url == url }?.sizeBytes ?: error("File not found")
        val path = uniquePath(downloadsDir(), name.replace('/', '_'))
        val provider = checkNotNull(LanBridge.provider)
        val ok = suspendCancellableCoroutine<Boolean> { continuation ->
            provider.download(lanRequest(source, remote, size), path, object : LanDownloadResult {
                override fun progress(bytes: Long): Boolean {
                    if (!continuation.isActive) return false
                    update(id) { it.copy(progress = if (size > 0L) bytes.toFloat() / size else -1f, bytes = bytes, totalBytes = size) }
                    return true
                }

                override fun complete(ok: Boolean) {
                    if (continuation.isActive) continuation.resume(ok)
                }
            })
        }
        if (!ok) error("Download failed")
        return fileUrl(path)
    }

    override fun remove(id: String, deleteFile: Boolean) {
        ensureLoaded()
        jobs.remove(id)?.cancel()
        val task = list.firstOrNull { it.id == id } ?: return
        list.remove(task)
        persist()
        if (deleteFile) task.uri?.let { deleteFile(it) }
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val raw = store.getString(KEY, null) ?: return
        val parsed = runCatching {
            Json.parseToJsonElement(raw).let { it as? JsonArray ?: JsonArray(emptyList()) }.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                fun text(key: String): String = (obj[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val state = runCatching { VideoDownloadState.valueOf(text("state")) }
                    .getOrDefault(VideoDownloadState.Failed)
                VideoDownloadTask(
                    id = text("id"),
                    url = text("url"),
                    title = text("title"),
                    state = if (state == VideoDownloadState.Downloading) VideoDownloadState.Failed else state,
                    progress = ((obj["progress"] as? JsonPrimitive)?.contentOrNull ?: "-1").toFloatOrNull() ?: -1f,
                    bytes = ((obj["bytes"] as? JsonPrimitive)?.contentOrNull ?: "0").toLongOrNull() ?: 0L,
                    totalBytes = ((obj["total"] as? JsonPrimitive)?.contentOrNull ?: "0").toLongOrNull() ?: 0L,
                    uri = text("uri").takeIf { it.isNotBlank() },
                    createdMs = ((obj["created"] as? JsonPrimitive)?.contentOrNull ?: "0").toLongOrNull() ?: 0L,
                    kind = runCatching { DownloadKind.valueOf(text("kind")) }.getOrDefault(DownloadKind.Video),
                )
            }.filter { it.id.isNotBlank() && it.url.isNotBlank() }
        }.getOrDefault(emptyList())
        list.clear()
        list.addAll(parsed)
    }

    private fun persist() {
        val json = buildJsonArray {
            list.forEach { task ->
                add(
                    buildJsonObject {
                        put("id", task.id)
                        put("url", task.url)
                        put("title", task.title)
                        put("state", task.state.name)
                        put("progress", task.progress)
                        put("bytes", task.bytes)
                        put("total", task.totalBytes)
                        put("uri", task.uri.orEmpty())
                        put("created", task.createdMs)
                        put("kind", task.kind.name)
                    },
                )
            }
        }
        store.edit().putString(KEY, json.toString()).apply()
    }

    private fun update(id: String, change: (VideoDownloadTask) -> VideoDownloadTask) {
        val index = list.indexOfFirst { it.id == id }
        if (index >= 0) list[index] = change(list[index])
    }

    private fun downloadsDir(): String {
        val dir = iosDocumentsDirectory() + "/Downloads/MPlayer"
        iosFileManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        return dir
    }

    private fun uniquePath(dir: String, name: String): String {
        var candidate = name
        var n = 2
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        while (iosFileManager.fileExistsAtPath("$dir/$candidate")) {
            candidate = if (ext.isEmpty()) "$base $n" else "$base $n.$ext"
            n++
        }
        return "$dir/$candidate"
    }

    private fun fileUrl(path: String): String = NSURL.fileURLWithPath(path).absoluteString ?: path

    private fun fileExists(uri: String): Boolean {
        val path = NSURL.URLWithString(uri)?.path ?: return false
        return iosFileManager.fileExistsAtPath(path)
    }

    private fun deleteFile(uri: String) {
        val path = NSURL.URLWithString(uri)?.path ?: return
        iosFileManager.removeItemAtPath(path, error = null)
    }

    private class DirectDownload(val path: String?, val isHls: Boolean = false)

    private suspend fun downloadDirect(id: String, url: String, title: String, headers: List<String>, keepName: Boolean = false): DirectDownload {
        val nsUrl = iosUrl(com.rosenii.player.network.SynologySessions.signed(url)) ?: error("Invalid URL")
        val request = platform.Foundation.NSMutableURLRequest.requestWithURL(nsUrl)
        request.setHTTPMethod("GET")
        request.setTimeoutInterval(120.0)
        iosHeaderMap(headers).forEach { (name, value) -> request.setValue(value, name) }
        val session = PlayerEngineBridge.trust?.session ?: platform.Foundation.NSURLSession.sharedSession
        val saved = suspendCancellableCoroutine<DirectDownload> { continuation ->
            val task = session.downloadTaskWithRequest(request) { location, response, error ->
                var saved: String? = null
                var isHls = false
                if (error == null && location != null) {
                    val status = (response as? platform.Foundation.NSHTTPURLResponse)?.statusCode?.toInt() ?: 200
                    if (status in 200..299) {
                        val mime = response?.MIMEType
                        // An extensionless HLS link is often served as mpegurl only in the response header.
                        val mimeText = mime.orEmpty().lowercase()
                        if (!keepName && (mimeText.contains("mpegurl") || mimeText.contains("m3u8"))) {
                            isHls = true
                        } else {
                            val name = if (keepName) title.replace('/', '_') else VideoDownloadNaming.safeName(title) + "." + VideoDownloadNaming.extensionOf(
                                response?.URL?.absoluteString ?: url,
                                mime,
                            )
                            val dest = uniquePath(downloadsDir(), name)
                            val moved = iosFileManager.moveItemAtURL(
                                location,
                                toURL = NSURL.fileURLWithPath(dest),
                                error = null,
                            )
                            if (moved) {
                                saved = fileUrl(dest)
                            } else if (iosFileManager.copyItemAtURL(
                                    location,
                                    toURL = NSURL.fileURLWithPath(dest),
                                    error = null,
                                )
                            ) {
                                saved = fileUrl(dest)
                            }
                        }
                    }
                }
                if (continuation.isActive) continuation.resume(DirectDownload(saved, isHls))
            }
            continuation.invokeOnCancellation { task.cancel() }
            task.resume()
        }
        return saved
    }

    private suspend fun fetchText(url: String, headers: Map<String, String> = emptyMap()): String {
        val response = iosHttp(url, headers = headers, timeoutSeconds = 60.0)
        if (response.status !in 200..299) error("HTTP ${response.status}")
        return response.text
    }

    private fun resolveUrl(base: String, ref: String): String =
        NSURL(string = ref, relativeToURL = NSURL.URLWithString(base))?.absoluteString ?: ref

    private suspend fun runHls(id: String, url: String, title: String, headers: List<String>): String {
        val requestHeaders = iosHeaderMap(headers)
        var playlistUrl = url
        var text = fetchText(playlistUrl, requestHeaders)
        HlsPlaylistParser.bestVariant(text, playlistUrl, ::resolveUrl)?.let { variant ->
            playlistUrl = variant
            text = fetchText(playlistUrl, requestHeaders)
        }
        val playlist = HlsPlaylistParser.parseMedia(text, playlistUrl, ::resolveUrl)
        if (playlist.live) error("Live stream")
        val extension = if (playlist.initUrl != null) "mp4" else "ts"
        val path = uniquePath(downloadsDir(), VideoDownloadNaming.safeName(title) + "." + extension)
        iosFileManager.createFileAtPath(path, contents = null, attributes = null)
        val handle = platform.Foundation.NSFileHandle.fileHandleForWritingAtPath(path) ?: error("Cannot write file")
        val keys = HashMap<String, NSData>()
        suspend fun fetchBytes(segmentUrl: String): NSData {
            val response = iosHttp(segmentUrl, headers = requestHeaders, timeoutSeconds = 120.0, decodeText = false)
            val data = response.data
            if (response.status !in 200..299 || data == null) error("HTTP ${response.status}")
            return data
        }
        try {
            suspend fun append(segmentUrl: String, segment: HlsSegment?) {
                var data = fetchBytes(segmentUrl)
                val keyUrl = segment?.keyUrl
                if (keyUrl != null) {
                    val key = keys.getOrPut(keyUrl) {
                        val response = iosHttp(keyUrl, headers = requestHeaders, timeoutSeconds = 120.0, decodeText = false)
                        val bytes = response.data
                        if (response.status !in 200..299 || bytes == null || bytes.length.toLong() != 16L) {
                            error("Bad HLS key")
                        }
                        bytes
                    }
                    val iv = hlsIv(segment.ivHex, segment.sequence)
                    val bridge = HlsCrypto.bridge ?: error("HLS decryption unavailable")
                    data = bridge.decryptAes128Cbc(data, key, iv) ?: error("HLS decrypt failed")
                }
                handle.seekToEndOfFile()
                handle.writeData(data)
            }
            playlist.initUrl?.let { append(it, null) }
            playlist.segments.forEachIndexed { index, segment ->
                append(segment.url, segment)
                update(id) { it.copy(progress = (index + 1).toFloat() / playlist.segments.size) }
            }
            handle.synchronizeFile()
        } finally {
            handle.closeFile()
        }
        return fileUrl(path)
    }

    /** AES-128 CBC IV: the explicit playlist value, or the media sequence number as a 128-bit big-endian value. */
    private fun hlsIv(hex: String?, sequence: Long): NSData {
        val bytes = ByteArray(16)
        if (hex != null) {
            val clean = if (hex.length % 2 == 1) "0$hex" else hex
            val raw = ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            raw.copyInto(bytes, (16 - raw.size).coerceAtLeast(0), 0, minOf(raw.size, 16))
        } else {
            var s = sequence
            for (i in 15 downTo 8) {
                bytes[i] = (s and 0xff).toByte()
                s = s shr 8
            }
        }
        return bytes.toNSData()
    }
}

/**
 * Full-file cache for songs of music sources on iOS: a played song is downloaded in the background under its stable
 * identity (source/song/quality) and the next play uses the cached file, even offline. The limit is the shared
 * `net_music_cache_mb` setting; the least recently used songs are dropped first.
 */
object IosMusicCache : MusicCache {
    private const val INDEX_KEY = "ios_net_music_cache_index_v1"
    private const val MAX_BYTES = 256L * 1024L * 1024L

    private data class Entry(
        val key: String,
        val title: String,
        val artist: String,
        val file: String,
        val streamUrl: String?,
        val siteKey: String,
        val itemId: String,
        val quality: String,
        val extra: String,
        val coverUrl: String?,
    )

    private val store = UserDefaultsStore()
    private val scope = MainScope()
    private val entries = mutableListOf<Entry>()
    private val downloading = mutableSetOf<String>()
    private var loaded = false

    /** Stable cache identity of a music-source song at a quality level. */
    fun keyOf(siteKey: String, itemId: String, quality: String): String =
        MusicCacheKeys.songKey(siteKey, itemId, quality)

    private fun cacheDir(): String {
        val dir = iosCachesDirectory() + "/net_music_cache"
        iosFileManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        return dir
    }

    private fun fileNameOf(key: String): String = key.hashCode().toUInt().toString(16)

    private fun filePath(entry: Entry): String = cacheDir() + "/" + entry.file

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val raw = store.getString(INDEX_KEY, null) ?: return
        runCatching {
            val array = Json.parseToJsonElement(raw) as? JsonArray ?: return@runCatching
            entries.clear()
            array.forEach { element ->
                val obj = element as? JsonObject ?: return@forEach
                fun text(key: String): String = (obj[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
                entries += Entry(
                    key = text("key"),
                    title = text("title"),
                    artist = text("artist"),
                    file = text("file"),
                    streamUrl = text("streamUrl").takeIf { it.isNotBlank() },
                    siteKey = text("siteKey"),
                    itemId = text("itemId"),
                    quality = text("quality"),
                    extra = text("extra"),
                    coverUrl = text("coverUrl").takeIf { it.isNotBlank() },
                )
            }
        }
    }

    private fun saveIndex() {
        val json = buildJsonArray {
            entries.forEach { entry ->
                add(
                    buildJsonObject {
                        put("key", entry.key)
                        put("title", entry.title)
                        put("artist", entry.artist)
                        put("file", entry.file)
                        put("streamUrl", entry.streamUrl.orEmpty())
                        put("siteKey", entry.siteKey)
                        put("itemId", entry.itemId)
                        put("quality", entry.quality)
                        put("extra", entry.extra)
                        put("coverUrl", entry.coverUrl.orEmpty())
                    },
                )
            }
        }
        store.edit().putString(INDEX_KEY, json.toString()).apply()
    }

    private fun limitBytes(): Long = limitMb().toLong() * 1024L * 1024L

    override fun limitMb(): Int {
        val value = store.getInt(SettingsKeys.NET_MUSIC_CACHE_MB, 0)
        return value.takeIf { it in MUSIC_CACHE_OPTIONS_MB } ?: 0
    }

    /** Applies a changed limit from Settings at once (the shared settings page already wrote the key). */
    fun applyLimitMb(mb: Int) {
        scope.launch { setLimitMb(mb) }
    }

    override suspend fun setLimitMb(mb: Int) {
        ensureLoaded()
        store.edit().putInt(SettingsKeys.NET_MUSIC_CACHE_MB, mb.coerceIn(0, MUSIC_CACHE_OPTIONS_MB.last())).apply()
        if (mb <= 0) {
            clearAll()
        } else {
            trim()
            saveIndex()
        }
    }

    override suspend fun songCount(): Int {
        ensureLoaded()
        return entries.count { iosFileManager.fileExistsAtPath(filePath(it)) }
    }

    override suspend fun list(): List<CachedMusicSong> {
        ensureLoaded()
        return entries.mapNotNull { entry ->
            val path = filePath(entry)
            if (!iosFileManager.fileExistsAtPath(path)) return@mapNotNull null
            CachedMusicSong(
                key = entry.key,
                title = entry.title,
                artist = entry.artist,
                bytes = iosFileSize(path),
                fullyCached = true,
                streamUrl = NSURL.fileURLWithPath(path).absoluteString,
                siteKey = entry.siteKey,
                itemId = entry.itemId,
                quality = entry.quality,
                extra = entry.extra,
                coverUrl = entry.coverUrl,
            )
        }
    }

    override suspend fun remove(key: String) {
        ensureLoaded()
        val entry = entries.firstOrNull { it.key == key } ?: return
        iosFileManager.removeItemAtPath(filePath(entry), error = null)
        entries.remove(entry)
        saveIndex()
    }

    override suspend fun updateInfo(key: String, title: String, artist: String) {
        ensureLoaded()
        val index = entries.indexOfFirst { it.key == key }
        if (index < 0) return
        entries[index] = entries[index].copy(title = title, artist = artist)
        saveIndex()
    }

    override suspend fun clearAll() {
        ensureLoaded()
        val dir = cacheDir()
        val files = iosFileManager.contentsOfDirectoryAtPath(dir, error = null).orEmpty()
        files.forEach { name ->
            val text = name as? String ?: return@forEach
            iosFileManager.removeItemAtPath("$dir/$text", error = null)
        }
        entries.clear()
        saveIndex()
    }

    private fun trim() {
        val limit = limitBytes()
        var total = entries.sumOf { entry ->
            iosFileManager.attributesOfItemAtPath(filePath(entry), error = null)
                ?.let { (it[platform.Foundation.NSFileSize] as? platform.Foundation.NSNumber)?.longLongValue ?: 0L }
                ?: 0L
        }
        while (total > limit && entries.isNotEmpty()) {
            val entry = entries.removeAt(entries.lastIndex)
            val path = filePath(entry)
            val size = iosFileSize(path)
            iosFileManager.removeItemAtPath(path, error = null)
            total -= size
        }
    }

    /** Whether [url] is a song of this cache, so it was streamed from a music source and can still be downloaded. */
    fun isCachedSong(url: String?): Boolean = url != null && url.startsWith("file:") && "/net_music_cache/" in url

    /** The cached file of [key] as a file URL, or null when it is not (completely) cached. */
    fun cachedUrl(key: String): String? {
        ensureLoaded()
        val entry = entries.firstOrNull { it.key == key } ?: return null
        val path = filePath(entry)
        if (!iosFileManager.fileExistsAtPath(path)) {
            entries.remove(entry)
            saveIndex()
            return null
        }
        // Most recently used first.
        if (entries.first() !== entry) {
            entries.remove(entry)
            entries.add(0, entry)
        }
        return NSURL.fileURLWithPath(path).absoluteString
    }

    /**
     * Downloads the resolved stream of a song into the cache in the background. The current play keeps streaming from
     * [media]; the next play uses the cached file.
     */
    fun startCaching(
        key: String,
        title: String,
        artist: String?,
        media: PluginMedia,
        siteKey: String,
        itemId: String,
        quality: String,
        extra: String,
        coverUrl: String?,
    ) {
        ensureLoaded()
        if (limitMb() <= 0 || key in downloading || cachedUrl(key) != null) return
        if (!media.url.startsWith("http://") && !media.url.startsWith("https://")) return
        downloading += key
        scope.launch {
            try {
                val response = iosHttp(media.url, headers = media.headers, timeoutSeconds = 120.0, decodeText = false)
                val data = response.data
                if (response.status !in 200..299 || data == null || data.length.toLong() > MAX_BYTES) return@launch
                val extension = com.rosenii.player.network.AudioDownload.extensionOf(media.url, response.contentType)
                val file = fileNameOf(key) + "." + extension
                val dir = cacheDir()
                if (!data.writeToFile("$dir/$file", atomically = true)) return@launch
                val entry = Entry(
                    key = key,
                    title = title,
                    artist = artist.orEmpty(),
                    file = file,
                    streamUrl = media.url,
                    siteKey = siteKey,
                    itemId = itemId,
                    quality = quality,
                    extra = extra,
                    coverUrl = coverUrl,
                )
                // Old file of this song (e.g. another extension) goes first.
                entries.firstOrNull { it.key == key }?.let { old ->
                    if (old.file != file) iosFileManager.removeItemAtPath("$dir/${old.file}", error = null)
                }
                entries.removeAll { it.key == key }
                entries.add(0, entry)
                trim()
                saveIndex()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                downloading -= key
            }
        }
    }
}

/** The system share sheet for a downloaded file: preview, "Save to Files" or open in another app. */
internal fun shareDownloadedFile(uri: String) {
    val url = NSURL.URLWithString(uri) ?: return
    var presenter = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
    while (true) presenter = presenter.presentedViewController ?: break
    val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
    sheet.popoverPresentationController?.sourceView = presenter.view
    presenter.presentViewController(sheet, animated = true, completion = null)
}
