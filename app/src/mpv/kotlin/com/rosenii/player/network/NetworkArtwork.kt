package com.rosenii.player.network

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.SystemClock
import com.rosenii.player.library.sha1Hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Cache folder of what [networkArtworkFile] extracted: plain pictures. */
internal const val NETWORK_ART_DIR = "net_art"

private const val FRAME_PX = 480
private const val BLOCK = 512 * 1024
private const val MAX_BLOCKS = 16
/** The most one file may cost, however its container is laid out. */
private const val MAX_BYTES = 48L * 1024 * 1024
private const val TIME_LIMIT_MS = 30_000L
private const val RETRY_AFTER_MS = 24L * 60 * 60 * 1000
private const val MAX_FILES = 1500

private val SCHEMES = setOf("http", "https", "smb", "ftp", "ftps", "ftpes")
private val VIDEO = setOf("mp4", "m4v", "mkv", "webm", "mov", "ts", "m2ts", "mts", "avi", "flv", "wmv", "3gp", "mpg", "mpeg", "rmvb")
private val AUDIO = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "ape", "alac", "aif", "aiff", "dsf", "dff")

/** Few at a time: each one is a connection to the source and a decoder. */
private val gate = Semaphore(2)

/**
 * The embedded cover of the network file at [url] (SMB, FTP, WebDAV, OpenList), or for a video without one a frame
 * of it, as a JPEG in the app cache. Only the parts of the file the system's reader asks for are downloaded, through
 * the same proxy and logins as playback. Null when there is none; that answer is remembered for a day.
 */
internal suspend fun networkArtworkFile(context: Context, url: String, isVideo: Boolean): File? {
    if (url.substringBefore("://", "").lowercase() !in SCHEMES) return null
    // Live streams, playlists and addresses that do not name a media file are left alone.
    val extension = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
    if (extension !in (if (isVideo) VIDEO else AUDIO)) return null
    // A music source's song brings its own cover.
    if (SearchSongs.find(url) != null) return null
    return withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, NETWORK_ART_DIR).apply { mkdirs() }
        val name = sha1Hex(url)
        val picture = File(dir, "$name.jpg")
        val none = File(dir, "$name.none")
        fun known() = when {
            picture.length() > 0L -> true
            else -> none.isFile && System.currentTimeMillis() - none.lastModified() < RETRY_AFTER_MS
        }
        if (!known()) {
            gate.withPermit {
                if (!known()) {
                    val source = HttpRangeSource(MpvStreamProxy.urlFor(url) ?: url)
                    val saved = runCatching { extract(source, isVideo, picture) }.getOrDefault(false)
                    // A connection failure says nothing about the file: it is tried again next time.
                    if (!saved && !source.failed) none.writeText("")
                    trim(dir)
                }
            }
        }
        picture.takeIf { it.length() > 0L }
    }
}

private fun extract(source: HttpRangeSource, isVideo: Boolean, target: File): Boolean {
    val retriever = MediaMetadataRetriever()
    val temp = File(target.path + ".tmp")
    return try {
        retriever.setDataSource(source)
        val cover = retriever.embeddedPicture
        if (cover != null) {
            temp.writeBytes(cover)
        } else {
            if (!isVideo) return false
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            // A little way in, past black openings.
            val atUs = minOf(durationMs / 10, 30_000L) * 1000
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, FRAME_PX, FRAME_PX)
            } else {
                retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: return false
            temp.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            frame.recycle()
        }
        temp.renameTo(target)
    } finally {
        temp.delete()
        runCatching { retriever.release() }
        runCatching { source.close() }
    }
}

private fun trim(dir: File) {
    val files = dir.listFiles() ?: return
    if (files.size <= MAX_FILES) return
    files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES + 200).forEach { it.delete() }
}

/** Random access to [url] with HTTP range requests, in blocks, so the retriever's small reads cost few requests. */
private class HttpRangeSource(private val url: String) : MediaDataSource() {
    private val blocks = object : LinkedHashMap<Long, ByteArray>(MAX_BLOCKS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>) = size > MAX_BLOCKS
    }
    private var length = -1L
    private var downloaded = 0L
    private val deadline = SystemClock.elapsedRealtime() + TIME_LIMIT_MS

    /** The server could not be read, as opposed to a file without a picture. */
    var failed = false
        private set

    @Synchronized
    override fun getSize(): Long {
        if (length < 0) block(0)
        return length
    }

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0 || (length >= 0 && position >= length)) return -1
        val data = block(position / BLOCK)
        val from = (position % BLOCK).toInt()
        if (from >= data.size) return -1
        val count = minOf(size, data.size - from)
        data.copyInto(buffer, offset, from, from + count)
        return count
    }

    private fun block(index: Long): ByteArray {
        blocks[index]?.let { return it }
        if (downloaded >= MAX_BYTES || SystemClock.elapsedRealtime() > deadline) throw IOException("Limit reached")
        return try {
            load(index).also {
                downloaded += it.size
                blocks[index] = it
            }
        } catch (e: IOException) {
            failed = true
            throw e
        }
    }

    private fun load(index: Long): ByteArray {
        val start = index * BLOCK
        val request = Request.Builder().url(url)
            .header("Range", "bytes=$start-${start + BLOCK - 1}")
            .header("Accept-Encoding", "identity")
            .build()
        val call = SourceCallFactory.newCall(request)
        call.timeout().timeout(20, TimeUnit.SECONDS)
        call.execute().use { response ->
            // A server that ignores ranges sends the whole file: only its beginning can be used.
            if (response.code != 206 && !(response.code == 200 && index == 0L)) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty response")
            if (length < 0) {
                length = if (response.code == 206) {
                    response.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1L
                } else {
                    body.contentLength()
                }
            }
            val input = body.byteStream()
            val data = ByteArray(BLOCK)
            var filled = 0
            while (filled < BLOCK) {
                val read = input.read(data, filled, BLOCK - filled)
                if (read < 0) break
                filled += read
            }
            return data.copyOf(filled)
        }
    }

    override fun close() = blocks.clear()
}
