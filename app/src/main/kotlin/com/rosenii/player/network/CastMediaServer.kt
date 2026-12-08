package com.rosenii.player.network

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Serves ONE local video (content:// or file://) over HTTP on the local network, so a DLNA renderer can fetch it.
 * Range requests are supported (TVs seek with them). The address contains a random token and only the current
 * item is served; starting another cast replaces it.
 */
object CastMediaServer {
    private const val TAG = "CastMediaServer"
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "cast-media").apply { isDaemon = true } }

    private var server: ServerSocket? = null
    @Volatile private var token = ""
    @Volatile private var source: Uri? = null
    @Volatile private var appContext: Context? = null
    @Volatile var mime: String = "video/mp4"
        private set

    /** Starts (or re-points) the server and returns the http:// address a device on the LAN can open, or null. */
    @Synchronized
    fun publish(context: Context, uri: Uri): String? {
        val ctx = context.applicationContext
        val host = lanAddress() ?: return null
        appContext = ctx
        source = uri
        token = UUID.randomUUID().toString().replace("-", "").take(16)
        mime = guessMime(ctx, uri)
        val socket = server?.takeUnless { it.isClosed } ?: try {
            ServerSocket(0, 32).also { s ->
                server = s
                Thread({ acceptLoop(s) }, "cast-media-accept").apply { isDaemon = true }.start()
            }
        } catch (e: IOException) {
            Log.w(TAG, "Cannot open a port", e)
            return null
        }
        val name = displayName(ctx, uri).replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "media" }
        return "http://${host.hostAddress}:${socket.localPort}/$token/$name"
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        source = null
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val client = try { s.accept() } catch (_: IOException) { return }
            pool.execute { runCatching { handle(client) } ; runCatching { client.close() } }
        }
    }

    private fun handle(client: Socket) {
        client.soTimeout = 30_000
        val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val requestLine = input.readLine() ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        var range: String? = null
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Range:", ignoreCase = true)) range = line.substringAfter(':').trim()
        }
        val out = client.getOutputStream()
        val uri = source
        val ctx = appContext
        val path = parts[1].trimStart('/').substringBefore('/')
        if (uri == null || ctx == null || path != token || (parts[0] != "GET" && parts[0] != "HEAD")) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            return
        }
        val length = length(ctx, uri)
        var start = 0L
        var end = if (length > 0) length - 1 else -1L
        var partial = false
        if (range != null && length > 0) {
            Regex("bytes=(\\d*)-(\\d*)").find(range)?.let { m ->
                val a = m.groupValues[1]
                val b = m.groupValues[2]
                if (a.isNotEmpty()) {
                    start = a.toLong()
                    if (b.isNotEmpty()) end = minOf(b.toLong(), length - 1)
                } else if (b.isNotEmpty()) {
                    start = maxOf(0L, length - b.toLong())
                }
                partial = true
            }
            if (start >= length) {
                out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$length\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return
            }
        }
        val count = if (end >= 0) end - start + 1 else -1L
        val head = buildString {
            append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (count >= 0) append("Content-Length: $count\r\n")
            if (partial) append("Content-Range: bytes $start-$end/$length\r\n")
            append("transferMode.dlna.org: Streaming\r\n")
            append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray())
        if (parts[0] == "HEAD") return
        open(ctx, uri)?.use { stream ->
            skipFully(stream, start)
            val buf = ByteArray(64 * 1024)
            var left = count
            while (left != 0L) {
                val n = stream.read(buf, 0, if (left < 0) buf.size else minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                if (left > 0) left -= n
            }
            out.flush()
        }
    }

    private fun skipFully(stream: InputStream, bytes: Long) {
        var left = bytes
        while (left > 0) {
            val n = stream.skip(left)
            if (n <= 0) {
                if (stream.read() < 0) return
                left--
            } else {
                left -= n
            }
        }
    }

    private fun open(ctx: Context, uri: Uri): InputStream? = runCatching {
        if (uri.scheme == "file") FileInputStream(File(requireNotNull(uri.path))) else ctx.contentResolver.openInputStream(uri)
    }.getOrNull()

    private fun length(ctx: Context, uri: Uri): Long = runCatching {
        if (uri.scheme == "file") File(requireNotNull(uri.path)).length()
        else ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
    }.getOrDefault(-1L).let { if (it < 0) -1L else it }

    private fun displayName(ctx: Context, uri: Uri): String = runCatching {
        if (uri.scheme == "content") {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } else {
            uri.lastPathSegment
        }
    }.getOrNull().orEmpty()

    private fun guessMime(ctx: Context, uri: Uri): String {
        val fromProvider = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
        if (fromProvider != null && (fromProvider.startsWith("video/") || fromProvider.startsWith("audio/"))) return fromProvider
        return when (displayName(ctx, uri).substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "wav" -> "audio/wav"
            "ogg", "oga", "opus" -> "audio/ogg"
            "wma" -> "audio/x-ms-wma"
            "ape" -> "audio/x-ape"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts" -> "video/mp2t"
            "flv" -> "video/x-flv"
            else -> "video/mp4"
        }
    }

    /** This phone's IPv4 address on the Wi-Fi / Ethernet / hotspot network (the one a TV can reach). */
    private fun lanAddress(): InetAddress? {
        val candidates = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
            .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) }
            .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth") || it.name.startsWith("ap")) 0 else 1 }
        for (itf in candidates) {
            if (itf.name.startsWith("rmnet") || itf.name.startsWith("ccmni") || itf.name.startsWith("tun")) continue
            itf.inetAddresses.toList().firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.let { return it }
        }
        return null
    }
}
