package com.rosenii.player.desktop

import androidx.compose.runtime.mutableStateListOf
import com.rosenii.player.AppLog
import com.rosenii.player.network.MpvStreamProxy
import com.rosenii.player.network.DownloadKind
import com.rosenii.player.network.HlsPlaylistParser
import com.rosenii.player.network.HlsSegment
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.PlayHeaders
import com.rosenii.player.network.SourceCallFactory
import com.rosenii.player.network.VideoDownloadNaming
import com.rosenii.player.network.VideoDownloadState
import com.rosenii.player.network.VideoDownloadTask
import com.rosenii.player.network.VideoDownloads
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response

private const val PLAYLIST_LIMIT = 8L * 1024 * 1024

/**
 * Network videos saved into "Videos\MPlayer". The list is kept in %APPDATA%\MPlayer\downloads.json; request headers
 * are only held in memory, as they may carry a login. All task changes happen on the UI thread.
 */
internal object DesktopVideoDownloads : VideoDownloads {
    private val folder = File(System.getProperty("user.home"), "Videos/MPlayer")
    private val index = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MPlayer/downloads.json")
    private val jobs = HashMap<String, Job>()
    private val list = mutableStateListOf<VideoDownloadTask>().apply { addAll(load()) }

    override val tasks: List<VideoDownloadTask> get() = list

    override fun taskFor(url: String): VideoDownloadTask? = list.firstOrNull { it.url == url }

    override fun start(url: String, title: String, headers: List<String>) {
        val old = taskFor(url)
        if (old?.state == VideoDownloadState.Downloading) return
        old?.let { list.remove(it) }
        val task = VideoDownloadTask(
            id = UUID.randomUUID().toString(), url = url, title = title, state = VideoDownloadState.Downloading,
            progress = -1f, bytes = 0L, totalBytes = -1L, uri = null, createdMs = System.currentTimeMillis(),
            kind = DownloadKind.Video,
        )
        list.add(0, task)
        save()
        jobs[task.id] = desktopDownloadScope.launch {
            try {
                val file = runInterruptible(Dispatchers.IO) {
                    Download(headers) { bytes, total, progress ->
                        desktopDownloadScope.launch {
                            update(task.id) {
                                if (it.state != VideoDownloadState.Downloading) it
                                else it.copy(bytes = bytes, totalBytes = total, progress = progress)
                            }
                        }
                    }.run(url, title)
                }
                update(task.id) {
                    it.copy(
                        state = VideoDownloadState.Done, progress = 1f, bytes = file.length(),
                        totalBytes = file.length(), uri = file.toURI().toString(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The address is left out: it may carry a token.
                AppLog.other("video download", e.javaClass.simpleName)
                update(task.id) { it.copy(state = VideoDownloadState.Failed, progress = -1f) }
            } finally {
                jobs.remove(task.id)
                save()
            }
        }
    }

    override fun remove(id: String, deleteFile: Boolean) {
        jobs.remove(id)?.cancel()
        val task = list.firstOrNull { it.id == id } ?: return
        list.remove(task)
        save()
        // Only a file this app saved into its own folder is ever deleted.
        if (deleteFile) {
            task.uri?.let { uri ->
                runCatching { File(java.net.URI(uri)).takeIf { it.parentFile == folder }?.delete() }
            }
        }
    }

    private fun update(id: String, change: (VideoDownloadTask) -> VideoDownloadTask) {
        val at = list.indexOfFirst { it.id == id }
        if (at >= 0) list[at] = change(list[at])
    }

    private fun save() {
        val json = buildJsonArray {
            list.forEach { task ->
                add(
                    buildJsonObject {
                        put("id", task.id)
                        put("url", task.url)
                        put("title", task.title)
                        put("uri", task.uri.orEmpty())
                        put("bytes", task.bytes)
                        put("created", task.createdMs)
                    },
                )
            }
        }
        runCatching { writeAtomically(index, json.toString().toByteArray()) }
    }

    /** A task without a saved file was cut off by closing the app: it shows as failed, ready to retry. */
    private fun load(): List<VideoDownloadTask> = runCatching {
        Json.parseToJsonElement(index.readText()).jsonArray.map { element ->
            val item = element.jsonObject
            fun text(name: String) = item[name]?.jsonPrimitive?.content.orEmpty()
            val uri = text("uri").ifEmpty { null }
            val bytes = text("bytes").toLongOrNull() ?: 0L
            VideoDownloadTask(
                id = text("id"), url = text("url"), title = text("title"),
                state = if (uri != null) VideoDownloadState.Done else VideoDownloadState.Failed,
                progress = if (uri != null) 1f else -1f, bytes = bytes, totalBytes = bytes, uri = uri,
                createdMs = text("created").toLongOrNull() ?: 0L,
            )
        }
    }.getOrDefault(emptyList())

    /** One download, on an IO thread; interrupting that thread stops it between two blocks. */
    private class Download(
        private val headers: List<String>,
        private val report: (bytes: Long, total: Long, progress: Float) -> Unit,
    ) {
        private var written = 0L
        private var reportedAt = 0L
        private var originHost: String? = null

        fun run(url: String, title: String): File {
            var address = url
            address.toHttpUrlOrNull()?.let { http ->
                NetworkAuthRegistry.embyTokenFor(http)?.let { token ->
                    address = http.newBuilder().setQueryParameter("api_key", token).build().toString()
                }
            }
            // Sources that need the app's login or pinned certificate are served locally, as for playback.
            MpvStreamProxy.urlFor(address, null, null)?.let { address = it }
            originHost = address.toHttpUrlOrNull()?.host
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot create folder")
            val part = File.createTempFile("mplayer-", ".part", folder)
            try {
                var playlist: String? = null
                var extension = "mp4"
                open(address).use { response ->
                    val type = response.header("Content-Type").orEmpty().lowercase()
                    if ("mpegurl" in type || VideoDownloadNaming.isHlsUrl(url)) {
                        address = response.request.url.toString()
                        playlist = text(response)
                    } else {
                        // An expired link often answers 200 with an error page; DASH is not supported.
                        if (type.startsWith("text/") || "json" in type || "dash" in type) throw IOException("Not a video")
                        extension = VideoDownloadNaming.extensionOf(url, type)
                        val body = response.body!!
                        val expected = body.contentLength()
                        part.outputStream().use { out -> copy(body.byteStream(), out, expected) }
                        if (expected >= 0 && written < expected) throw IOException("Cut off")
                    }
                }
                playlist?.let { extension = hls(it, address, part) }
                if (written == 0L) throw IOException("Empty download")
                return publish(part, title, extension)
            } finally {
                part.delete()
            }
        }

        private fun publish(part: File, title: String, extension: String): File {
            val base = windowsFileName(VideoDownloadNaming.safeName(title))
            for (number in 1..999) {
                val target = File(folder, (if (number == 1) base else "$base ($number)") + ".$extension")
                try {
                    Files.move(part.toPath(), target.toPath())
                    return target
                } catch (_: FileAlreadyExistsException) {
                    // Taken: try the next number.
                }
            }
            throw IOException("No free file name")
        }

        private fun open(url: String): Response {
            val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
            val host = url.toHttpUrlOrNull()?.host
            if (host != null) PlayHeaders.headersFor(host).forEach { (name, value) -> request.header(name, value) }
            headers.forEach { line ->
                val at = line.indexOf(':')
                if (at <= 0) return@forEach
                val name = line.substring(0, at).trim()
                // A login never follows a playlist to another host.
                val secret = name.equals("Authorization", true) || name.equals("Cookie", true)
                if (!secret || host == originHost) request.header(name, line.substring(at + 1).trim())
            }
            val response = SourceCallFactory.newCall(request.build()).execute()
            if (response.code != 200) {
                response.close()
                throw IOException("HTTP ${response.code}")
            }
            return response
        }

        private fun text(response: Response): String {
            val source = response.body!!.source()
            if (source.request(PLAYLIST_LIMIT + 1)) throw IOException("Playlist too large")
            return source.readUtf8()
        }

        private fun bytes(url: String): ByteArray = open(url).use { it.body!!.bytes() }

        private fun copy(input: java.io.InputStream, out: OutputStream, expected: Long) {
            val block = ByteArray(64 * 1024)
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val read = input.read(block)
                if (read < 0) break
                out.write(block, 0, read)
                written += read
                progress(expected, if (expected > 0) written.toFloat() / expected else -1f)
            }
        }

        private fun progress(total: Long, fraction: Float) {
            val now = System.currentTimeMillis()
            if (now - reportedAt < 300L) return
            reportedAt = now
            report(written, total, fraction)
        }

        private fun resolve(base: String, ref: String): String = base.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: ref

        /** Joins the segments of a finished (not live) playlist into [target] and returns the file extension. */
        private fun hls(first: String, firstUrl: String, target: File): String {
            var text = first
            var url = firstUrl
            var depth = 0
            while (true) {
                // Sound kept in its own playlist would be lost, leaving a silent file.
                val separateAudio = text.lineSequence()
                    .any { it.startsWith("#EXT-X-MEDIA:") && "TYPE=AUDIO" in it && "URI=" in it }
                if (separateAudio) throw IOException("Separate audio is not supported")
                val next = HlsPlaylistParser.bestVariant(text, url, ::resolve) ?: break
                if (++depth > 3) throw IOException("Playlists nested too deeply")
                open(next).use { response ->
                    url = response.request.url.toString()
                    text = text(response)
                }
            }
            if ("#EXT-X-BYTERANGE" in text) throw IOException("Byte ranges are not supported")
            val playlist = HlsPlaylistParser.parseMedia(text, url, ::resolve)
            if (playlist.live) throw IOException("A live stream cannot be saved")
            val keys = HashMap<String, ByteArray>()
            target.outputStream().use { out ->
                playlist.initUrl?.let { bytes(it) }?.let {
                    out.write(it)
                    written += it.size
                }
                playlist.segments.forEachIndexed { i, segment ->
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    val data = decrypt(segment, bytes(segment.url), keys)
                    out.write(data)
                    written += data.size
                    progress(-1L, (i + 1f) / playlist.segments.size)
                }
            }
            return if (playlist.initUrl != null) "mp4" else "ts"
        }

        private fun decrypt(segment: HlsSegment, data: ByteArray, keys: HashMap<String, ByteArray>): ByteArray {
            val keyUrl = segment.keyUrl ?: return data
            val key = keys.getOrPut(keyUrl) { bytes(keyUrl) }
            val hex = segment.ivHex
            val iv = if (hex != null) {
                val padded = hex.padStart(32, '0')
                ByteArray(16) { padded.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            } else {
                ByteBuffer.allocate(16).putLong(8, segment.sequence).array()
            }
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return cipher.doFinal(data)
        }
    }
}
