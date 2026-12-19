package com.rosenii.player.network

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
                    .put("uri", t.uri ?: "").put("created", t.createdMs),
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
    fun start(context: Context, url: String, title: String) {
        val app = context.applicationContext
        load(app)
        val id = idOf(url)
        val existing = list.firstOrNull { it.id == id }
        if (existing?.state == State.Downloading) return
        if (existing?.state == State.Done && existing.uri?.let { exists(app, it) } == true) return
        val name = title.ifBlank { Uri.parse(url).lastPathSegment.orEmpty().ifBlank { "video" } }
        val task = Task(id, url, name, State.Downloading, -1f, 0L, 0L, null, System.currentTimeMillis())
        list.removeAll { it.id == id }
        list.add(0, task)
        persist(app)
        jobs[id] = scope.launch {
            try {
                val saved = run(app, id, url, name)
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
        val hls = Uri.parse(url).path.orEmpty().lowercase().endsWith(".m3u8")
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
            val extension = extensionOf(url, type)
            val total = body.contentLength()
            val sink = open(context, safeName(title) + "." + extension, mimeOf(extension))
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
        if (text.lines().any { it.startsWith("#EXT-X-STREAM-INF") }) {
            val lines = text.lines()
            var best = -1L
            var bestUrl: String? = null
            for (i in lines.indices) {
                if (!lines[i].startsWith("#EXT-X-STREAM-INF")) continue
                val bandwidth = Regex("BANDWIDTH=(\\d+)").find(lines[i])?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val ref = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim() ?: continue
                if (bandwidth > best) {
                    best = bandwidth
                    bestUrl = resolve(playlistUrl, ref)
                }
            }
            playlistUrl = bestUrl ?: throw IOException("no variant")
            text = fetch(playlistUrl)
        }
        if (!text.contains("#EXT-X-ENDLIST")) throw IOException("live stream")

        class Segment(val url: String, val sequence: Long, val keyUrl: String?, val iv: ByteArray?)

        val segments = ArrayList<Segment>()
        var initUrl: String? = null
        var sequence = Regex("#EXT-X-MEDIA-SEQUENCE:(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        var keyUrl: String? = null
        var keyIv: ByteArray? = null
        for (raw in text.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-KEY") -> {
                    val method = Regex("METHOD=([A-Z0-9-]+)").find(line)?.groupValues?.get(1)
                    when (method) {
                        "NONE" -> { keyUrl = null; keyIv = null }
                        "AES-128" -> {
                            keyUrl = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)?.let { resolve(playlistUrl, it) }
                            keyIv = Regex("IV=0[xX]([0-9a-fA-F]+)").find(line)?.groupValues?.get(1)?.let(::hexToBytes)
                        }
                        else -> throw IOException("unsupported encryption")
                    }
                }
                line.startsWith("#EXT-X-MAP") ->
                    initUrl = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)?.let { resolve(playlistUrl, it) }
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    segments += Segment(resolve(playlistUrl, line), sequence, keyUrl, keyIv)
                    sequence++
                }
            }
        }
        if (segments.isEmpty()) throw IOException("empty playlist")

        val extension = if (initUrl != null) "mp4" else "ts"
        val sink = open(context, safeName(title) + "." + extension, mimeOf(extension))
        try {
            val keys = HashMap<String, ByteArray>()
            var written = 0L
            fun copyBody(u: String, segment: Segment?) {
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
                        val iv = segment.iv?.let { v -> ByteArray(16).also { v.copyInto(it, 16 - v.size) } }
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

    private fun open(context: Context, fileName: String, mime: String): Sink {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$FOLDER")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("insert failed")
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
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), FOLDER)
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

    private fun safeName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().take(120).ifEmpty { "video" }

    private val VIDEO_EXTENSION = Regex("\\.(mp4|mkv|webm|mov|avi|flv|ts|m4v|wmv|3gp)$", RegexOption.IGNORE_CASE)

    private fun extensionOf(url: String, contentType: String): String {
        val path = runCatching { Uri.parse(url).encodedPath }.getOrNull().orEmpty()
        VIDEO_EXTENSION.find(path)?.let { return it.groupValues[1].lowercase() }
        return when {
            "matroska" in contentType -> "mkv"
            "webm" in contentType -> "webm"
            "quicktime" in contentType -> "mov"
            "mp2t" in contentType -> "ts"
            "flv" in contentType -> "flv"
            else -> "mp4"
        }
    }

    private fun mimeOf(extension: String): String = when (extension) {
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "avi" -> "video/x-msvideo"
        "wmv" -> "video/x-ms-wmv"
        "3gp" -> "video/3gpp"
        else -> "video/mp4"
    }
}
