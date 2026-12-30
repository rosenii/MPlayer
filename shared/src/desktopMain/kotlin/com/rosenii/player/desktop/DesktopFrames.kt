package com.rosenii.player.desktop

import androidx.compose.ui.graphics.ImageBitmap
import com.rosenii.player.AppLog
import com.rosenii.player.network.MpvStreamProxy
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.PlayHeaders
import com.rosenii.player.ui.ScrubThumbnailSession
import com.rosenii.player.ui.ScrubThumbnailSource
import com.rosenii.player.ui.decodeArtwork
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import java.io.File
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val EVENT_SHUTDOWN = 1
private const val EVENT_END_FILE = 7
private const val EVENT_PLAYBACK_RESTART = 21
private const val VIDEO_THUMBNAIL_WIDTH = 480
private const val MAX_STORED_THUMBNAILS = 2000

/**
 * A second, windowless libmpv that only takes still pictures: no sound, no subtitles, paused, seeking to keyframes.
 * Every call blocks, so it is used from an IO thread, one caller at a time.
 */
private class FrameGrabber(private val mpv: LibMpv, private val handle: Pointer) {
    private val picture = File.createTempFile("mplayer-frame-", ".jpg")

    fun load(address: String, headers: List<String>): Boolean {
        headers.forEach { command("change-list", "http-header-fields", "append", it) }
        return command("loadfile", address) && waitForFrame(15_000)
    }

    fun seek(target: String, mode: String): Boolean {
        drain()
        return command("seek", target, mode) && waitForFrame(5_000)
    }

    fun jpeg(): ByteArray? {
        picture.delete()
        if (!command("screenshot-to-file", picture.absolutePath, "video")) return null
        return picture.takeIf { it.isFile && it.length() > 0 }?.readBytes()
    }

    fun close() {
        mpv.mpv_terminate_destroy(handle)
        picture.delete()
    }

    private fun command(vararg args: String): Boolean =
        mpv.mpv_command(handle, StringArray(arrayOf(*args), "UTF-8")) >= 0

    private fun drain() {
        while (mpv.mpv_wait_event(handle, 0.0).getInt(0) != 0) {
            // Events of an earlier seek must not answer the next one.
        }
    }

    private fun waitForFrame(timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            when (mpv.mpv_wait_event(handle, 0.05).getInt(0)) {
                EVENT_PLAYBACK_RESTART -> return true
                EVENT_END_FILE, EVENT_SHUTDOWN -> return false
            }
        }
        return false
    }

    companion object {
        /** Null where libmpv cannot be loaded or started. */
        fun open(width: Int): FrameGrabber? {
            preloadVulkanLoader()
            val mpv = runCatching {
                Native.load("libmpv-2", LibMpv::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
            }.getOrNull() ?: return null
            val handle = mpv.mpv_create() ?: return null
            listOf(
                "vo" to "null", "ao" to "null", "aid" to "no", "sid" to "no", "pause" to "yes",
                "hr-seek" to "no", "keep-open" to "yes", "idle" to "yes", "load-scripts" to "no",
                "vf" to "lavfi=[scale=$width:-2]",
            ).forEach { (name, value) -> mpv.mpv_set_option_string(handle, name, value) }
            if (mpv.mpv_initialize(handle) < 0) {
                mpv.mpv_terminate_destroy(handle)
                return null
            }
            return FrameGrabber(mpv, handle)
        }
    }
}

/** The address and headers to read [url] with, prepared the way the player prepares them. */
private fun frameSource(url: String, headers: List<String>): Pair<String, List<String>> {
    if (url.startsWith("file:")) return File(URI(url)).absolutePath to emptyList()
    var address = url
    val all = ArrayList<String>()
    address.toHttpUrlOrNull()?.let { http ->
        NetworkAuthRegistry.embyTokenFor(http)?.let { token ->
            address = http.newBuilder().setQueryParameter("api_key", token).build().toString()
        }
        PlayHeaders.headersFor(http.host).forEach { (name, value) -> all.add("$name: $value") }
    }
    MpvStreamProxy.urlFor(address, null, null)?.let { address = it }
    return address to all + headers
}

/**
 * Pictures for the drag preview. [current] gives the address the player actually opened, which differs from the
 * queued one for songs and episodes whose address is asked for when they start.
 */
internal class DesktopScrubThumbnails(
    private val headers: List<String>,
    private val current: () -> String?,
) : ScrubThumbnailSource {
    override suspend fun open(url: String): ScrubThumbnailSession? = runInterruptible(Dispatchers.IO) {
        val (address, all) = frameSource(current() ?: url, headers)
        val grabber = FrameGrabber.open(width = 320) ?: return@runInterruptible null
        var loaded = false
        try {
            loaded = grabber.load(address, all)
        } finally {
            if (!loaded) grabber.close()
        }
        if (!loaded) return@runInterruptible null
        object : ScrubThumbnailSession {
            // A dragged-past position may still be running when the next one, or close, arrives.
            private val lock = Mutex()
            private var closed = false

            override suspend fun frame(positionMs: Long, widthPx: Int, heightPx: Int): ImageBitmap? = lock.withLock {
                if (closed) return@withLock null
                runInterruptible(Dispatchers.IO) {
                    if (!grabber.seek((positionMs / 1000.0).toString(), "absolute+keyframes")) null
                    else grabber.jpeg()?.let(::decodeArtwork)
                }
            }

            override suspend fun close() = lock.withLock {
                if (!closed) {
                    closed = true
                    grabber.close()
                }
            }
        }
    }
}

/** A picture a tenth of the way into each local video, kept in the cache folder. */
internal object DesktopVideoThumbnails {
    private val dir = File(desktopCacheDir, "video_thumbs")

    // One decoder at a time, however many rows are on screen.
    private val lock = Mutex()
    private val failed = HashSet<String>()

    suspend fun load(file: File): ImageBitmap? = lock.withLock {
        try {
            runInterruptible(Dispatchers.IO) { read(file) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.other("video thumbnail", e.javaClass.simpleName)
            null
        }
    }

    private fun read(file: File): ImageBitmap? {
        val key = key(file)
        val stored = File(dir, "$key.jpg")
        if (stored.isFile) return decodeArtwork(stored.readBytes())
        if (key in failed) return null
        val grabber = FrameGrabber.open(VIDEO_THUMBNAIL_WIDTH) ?: return null
        try {
            val bytes = if (grabber.load(file.absolutePath, emptyList())) {
                // Past the usual black opening; a file that cannot seek keeps its first picture.
                grabber.seek("10", "absolute-percent+keyframes")
                grabber.jpeg()
            } else {
                null
            }
            if (bytes == null) {
                failed.add(key)
                return null
            }
            writeAtomically(stored, bytes)
            trim()
            return decodeArtwork(bytes)
        } finally {
            grabber.close()
        }
    }

    private fun key(file: File): String = MessageDigest.getInstance("SHA-1")
        .digest("${file.absolutePath}|${file.lastModified()}|${file.length()}".toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun trim() {
        val files = dir.listFiles() ?: return
        if (files.size <= MAX_STORED_THUMBNAILS) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_STORED_THUMBNAILS).forEach { it.delete() }
    }
}
