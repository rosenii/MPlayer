package com.rosenii.player.network

import com.rosenii.player.network.DownloadKind
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Saves a streamed network video (Emby / subscription site / plain link) into the device's Movies folder
 * (Movies/MPlayer). Every download is a [Task]: the list is observable state (the player's share button and the
 * "Cache & downloads" page read it) and is kept on disk, so finished downloads survive a restart. A download that was
 * still running when the process died comes back as [State.Failed] and can be retried.
 *
 * Direct files are copied as they are; an HLS playlist (`.m3u8`, VOD only) is fetched segment by segment into one
 * `.ts` file (AES-128 is decrypted on the way).
 */
object VideoDownloader {
    enum class State { Downloading, Done, Failed }

    data class Task(
        val id: String,
        val url: String,
        val title: String,
        val state: State,
        /** 0..1 while downloading; negative when the size is not known. */
        val progress: Float,
        val bytes: Long,
        val totalBytes: Long,
        /** The saved file (content:// or file://); only for [State.Done]. */
        val uri: String?,
        val createdMs: Long,
        val kind: DownloadKind = DownloadKind.Video,
    )

    private const val PREFS = "video_downloads"
    private const val KEY = "tasks"
    private const val FOLDER = "MPlayer"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()
    private val list = mutableStateListOf<Task>()

    @Volatile
    private var loaded = false

    /** Newest first. Reading it in a composable recomposes when a task changes. */
    val tasks: List<Task> get() = list

    /** The task that downloads (or downloaded) [url], newest state; null when there is none. */
    fun taskFor(url: String): Task? = list.firstOrNull { it.url == url }

    fun idOf(url: String): String =
        MessageDigest.getInstance("MD5").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }

    // ---- Persistence ------------------------------------------------------------------------------

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val raw = prefs(context).getString(KEY, null) ?: return
        val restored = runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val state = runCatching { State.valueOf(o.optString("state")) }.getOrDefault(State.Failed)
                Task(
                    id = o.optString("id"),
                    url = o.optString("url"),
                    title = o.optString("title"),
                    // Whatever was running when the process ended cannot continue: offer a retry.
                    state = if (state == State.Downloading) State.Failed else state,
                    progress = o.optDouble("progress", -1.0).toFloat(),
                    bytes = o.optLong("bytes"),
                    totalBytes = o.optLong("total"),
                    uri = o.optString("uri").takeIf { it.isNotBlank() },
                    createdMs = o.optLong("created"),
                    kind = runCatching { DownloadKind.valueOf(o.optString("kind")) }.getOrDefault(DownloadKind.Video),
                ).takeIf { it.id.isNotBlank() && it.url.isNotBlank() }
            }
        }.getOrDefault(emptyList())
        list.clear()
        list.addAll(restored)
    }

    private fun persist(context: Context) {
        val array = JSONArray()
        list.forEach { t ->
            array.put(
                JSONObject()
                    .put("id", t.id).put("url", t.url).put("title", t.title).put("state", t.state.name)
                    .put("progress", t.progress.toDouble()).put("bytes", t.bytes).put("total", t.totalBytes)
                    .put("uri", t.uri ?: "").put("created", t.createdMs).put("kind", t.kind.name),
            )
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    private fun update(id: String, change: (Task) -> Task) {
        val index = list.indexOfFirst { it.id == id }
        if (index >= 0) list[index] = change(list[index])
    }

    // ---- Control ----------------------------------------------------------------------------------

    /** Starts (or retries) the download of [url]. Does nothing while it is running or already saved. */
    @Synchronized
    fun start(context: Context, url: String, title: String, kind: DownloadKind = DownloadKind.Video) {
        val app = context.applicationContext
        load(app)
        val id = idOf(url)
        val existing = list.firstOrNull { it.id == id }
        if (existing?.state == State.Downloading) return
        if (existing?.state == State.Done && existing.uri?.let { exists(app, it) } == true) return
        val name = title.ifBlank { Uri.parse(url).lastPathSegment.orEmpty().ifBlank { "video" } }
        val task = Task(id, url, name, State.Downloading, -1f, 0L, 0L, null, System.currentTimeMillis(), kind)
        list.removeAll { it.id == id }
        list.add(0, task)
        persist(app)
        jobs[id] = scope.launch {
            try {
                val saved = if (kind == DownloadKind.File) runFile(app, id, url, name) else run(app, id, url, name)
                update(id) { it.copy(state = State.Done, progress = 1f, uri = saved.toString()) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                update(id) { it.copy(state = State.Failed) }
            } finally {
                synchronized(this@VideoDownloader) { jobs.remove(id) }
                persist(app)
            }
        }
    }

    /** Lists an already saved file (a downloaded song) on the Downloads tab. */
    @Synchronized
    fun record(context: Context, url: String, title: String, uri: String, bytes: Long, kind: DownloadKind) {
        load(context)
        val id = idOf(url)
        list.removeAll { it.id == id }
        list.add(0, Task(id, url, title, State.Done, 1f, bytes, bytes, uri, System.currentTimeMillis(), kind))
        persist(context.applicationContext)
    }

    /** Cancels a running download and forgets the task; [deleteFile] also deletes the saved video. */
    @Synchronized
    fun remove(context: Context, id: String, deleteFile: Boolean = true) {
        val app = context.applicationContext
        jobs.remove(id)?.cancel()
        val task = list.firstOrNull { it.id == id } ?: return
        list.remove(task)
        persist(app)
        if (deleteFile) task.uri?.let { uri -> scope.launch { runCatching { delete(app, uri) } } }
    }

    // ---- Work -------------------------------------------------------------------------------------

    private class Sink(val out: OutputStream, val uri: Uri, val finish: () -> Unit, val abort: () -> Unit)

    private fun progress(id: String, bytes: Long, total: Long, fraction: Float? = null) {
        val p = fraction ?: if (total > 0L) (bytes.toFloat() / total).coerceIn(0f, 1f) else -1f
        update(id) { it.copy(progress = p, bytes = bytes, totalBytes = total) }
    }

    private suspend fun run(context: Context, id: String, url: String, title: String): Uri {
        val client = HttpClients.forPin("")
        val hls = VideoDownloadNaming.isHlsUrl(url)
        if (hls) return runHls(context, id, url, title, client)
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) throw IOException("HTTP ${response.code}")
            val type = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            if (type.contains("mpegurl")) {
                // An HLS playlist behind a link without ".m3u8" in it.
                return runHls(context, id, url, title, client)
            }
            val extension = VideoDownloadNaming.extensionOf(url, type)
            val total = body.contentLength()
            val sink = open(context, VideoDownloadNaming.safeName(title) + "." + extension, VideoDownloadNaming.mimeOf(extension))
            try {
                var done = 0L
                var last = 0L
                val buffer = ByteArray(64 * 1024)
                body.byteStream().use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        sink.out.write(buffer, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - last > 250L) {
                            last = now
                            progress(id, done, total)
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        }
                    }
                }
                sink.out.flush()
                sink.finish()
                progress(id, done, total, 1f)
                return sink.uri
            } catch (e: Throwable) {
                sink.abort()
                throw e
            }
        }
    }

    /** A non-media file of a network source, saved byte for byte into Download/MPlayer. */
    private suspend fun runFile(context: Context, id: String, url: String, fileName: String): Uri {
        // smb://, ftp:// and sources with a login or pinned certificate are read through the loopback proxy.
        val address = MpvStreamProxy.urlFor(url) ?: url
        HttpClients.forPin("").newCall(Request.Builder().url(address).build()).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) throw IOException("HTTP ${response.code}")
            val total = body.contentLength()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
                ?: "application/octet-stream"
            val sink = open(context, fileName.replace(Regex("""[\\/:*?"<>|]"""), "_"), mime, asFile = true)
            try {
                var done = 0L
                var last = 0L
                val buffer = ByteArray(64 * 1024)
                body.byteStream().use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        sink.out.write(buffer, 0, n)
                        done += n
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val now = System.currentTimeMillis()
                        if (now - last > 250L) {
                            last = now
                            progress(id, done, total)
                        }
                    }
                }
                if (total >= 0L && done < total) throw IOException("truncated")
                sink.finish()
                progress(id, done, if (total >= 0L) total else done, 1f)
                return sink.uri
            } catch (e: Throwable) {
                sink.abort()
                throw e
            }
        }
    }

    private suspend fun runHls(context: Context, id: String, url: String, title: String, client: okhttp3.OkHttpClient): Uri {
        fun fetch(u: String): String = client.newCall(Request.Builder().url(u).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body?.string() ?: throw IOException("empty playlist")
        }
        fun resolve(base: String, ref: String): String =
            base.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: ref

        var playlistUrl = url
        var text = fetch(playlistUrl)
        // A master playlist: take its best variant.
        HlsPlaylistParser.bestVariant(text, playlistUrl, ::resolve)?.let { variant ->
            playlistUrl = variant
            text = fetch(playlistUrl)
        }
        val playlist = HlsPlaylistParser.parseMedia(text, playlistUrl, ::resolve)
        if (playlist.live) throw IOException("live stream")
        val segments = playlist.segments
        val initUrl = playlist.initUrl

        val extension = if (initUrl != null) "mp4" else "ts"
        val sink = open(context, VideoDownloadNaming.safeName(title) + "." + extension, VideoDownloadNaming.mimeOf(extension))
        try {
            val keys = HashMap<String, ByteArray>()
            var written = 0L
            fun copyBody(u: String, segment: HlsSegment?) {
                client.newCall(Request.Builder().url(u).build()).execute().use { r ->
                    val body = r.body
                    if (!r.isSuccessful || body == null) throw IOException("HTTP ${r.code}")
                    val k = segment?.keyUrl
                    if (k == null) {
                        written += body.byteStream().copyTo(sink.out)
                    } else {
                        val key = keys.getOrPut(k) {
                            client.newCall(Request.Builder().url(k).build()).execute().use { kr ->
                                kr.body?.bytes()?.takeIf { kr.isSuccessful && it.size == 16 } ?: throw IOException("bad key")
                            }
                        }
                        val iv = segment.ivHex?.let(::hexToBytes)?.let { v -> ByteArray(16).also { v.copyInto(it, 16 - v.size) } }
                            ?: ByteArray(16).also { b ->
                                var s = segment.sequence
                                for (i in 15 downTo 8) { b[i] = (s and 0xff).toByte(); s = s shr 8 }
                            }
                        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
                        val plain = cipher.doFinal(body.bytes())
                        sink.out.write(plain)
                        written += plain.size
                    }
                }
            }
            initUrl?.let { copyBody(it, null) }
            for ((index, segment) in segments.withIndex()) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                copyBody(segment.url, segment)
                progress(id, written, 0L, (index + 1).toFloat() / segments.size)
            }
            sink.out.flush()
            sink.finish()
            return sink.uri
        } catch (e: Throwable) {
            sink.abort()
            throw e
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = if (hex.length % 2 == 1) "0$hex" else hex
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    // ---- Storage ----------------------------------------------------------------------------------

    private fun open(context: Context, fileName: String, mime: String, asFile: Boolean = false): Sink {
        val root = if (asFile) Environment.DIRECTORY_DOWNLOADS else Environment.DIRECTORY_MOVIES
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, "$root/$FOLDER")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(
                if (asFile) MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                values,
            ) ?: throw IOException("insert failed")
            val out = resolver.openOutputStream(uri) ?: run {
                runCatching { resolver.delete(uri, null, null) }
                throw IOException("no stream")
            }
            Sink(
                out = out,
                uri = uri,
                finish = {
                    out.close()
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                },
                abort = {
                    runCatching { out.close() }
                    runCatching { resolver.delete(uri, null, null) }
                },
            )
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(root), FOLDER)
            if (!dir.exists() && !dir.mkdirs()) throw IOException("no folder")
            val file = uniqueFile(dir, fileName)
            val out = file.outputStream()
            Sink(
                out = out,
                uri = Uri.fromFile(file),
                finish = {
                    out.close()
                    MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
                },
                abort = {
                    runCatching { out.close() }
                    file.delete()
                },
            )
        }
    }

    private fun exists(context: Context, uri: String): Boolean = runCatching {
        val parsed = Uri.parse(uri)
        if (parsed.scheme == "file") {
            File(parsed.path.orEmpty()).isFile
        } else {
            context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { true } ?: false
        }
    }.getOrDefault(false)

    private fun delete(context: Context, uri: String) {
        val parsed = Uri.parse(uri)
        if (parsed.scheme == "file") File(parsed.path.orEmpty()).delete() else context.contentResolver.delete(parsed, null, null)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var file = File(dir, name)
        var n = 1
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        while (file.exists()) file = File(dir, "$base ($n).$ext".also { n++ })
        return file
    }
}
