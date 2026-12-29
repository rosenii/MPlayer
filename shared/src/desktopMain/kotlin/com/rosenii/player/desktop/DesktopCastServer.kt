package com.rosenii.player.desktop

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** What the server hands on for a link the renderer cannot open by itself. */
internal class CastUpstream(
    val code: Int,
    val contentType: String?,
    val contentLength: Long?,
    val contentRange: String?,
    val body: InputStream,
    private val closer: () -> Unit,
) : AutoCloseable {
    override fun close() = closer()
}

/** Fetches the relayed link; [range] is the renderer's own `Range` header. Blocks. */
internal fun interface CastFetcher {
    fun fetch(range: String?, head: Boolean): CastUpstream
}

/**
 * Serves ONE item on the local network so a DLNA renderer can fetch it: a file on this PC, or a link relayed with the
 * headers and logins only this app has. It listens on the one address that faces the renderer, and only answers for a
 * random token. Publishing another item replaces the first; [stop] closes the port.
 */
internal class DesktopCastServer {
    private class Item(val token: String, val mime: String, val file: File?, val fetcher: CastFetcher?)

    private var server: ServerSocket? = null

    private val clients = AtomicInteger()

    @Volatile
    private var servedAt = 0L

    @Volatile
    private var item: Item? = null

    fun publishFile(bind: InetAddress, file: File, mime: String): String =
        publish(bind, mime, file, null, file.extension)

    fun publishRelay(bind: InetAddress, mime: String, extension: String, fetcher: CastFetcher): String =
        publish(bind, mime, null, fetcher, extension)

    @Synchronized
    private fun publish(bind: InetAddress, mime: String, file: File?, fetcher: CastFetcher?, extension: String): String {
        val socket = server?.takeIf { !it.isClosed && it.inetAddress == bind } ?: run {
            server?.close()
            ServerSocket(0, 16, bind).also { fresh ->
                server = fresh
                thread(name = "cast-server", isDaemon = true) {
                    while (!fresh.isClosed) {
                        val client = runCatching { fresh.accept() }.getOrNull() ?: continue
                        thread(name = "cast-client", isDaemon = true) {
                            // A renderer drops the connection on every seek, so a broken pipe here is normal.
                            runCatching { client.use(::serve) }
                        }
                    }
                }
            }
        }
        val token = UUID.randomUUID().toString().replace("-", "")
        item = Item(token, mime, file, fetcher)
        // Some renderers pick the decoder from the extension in the address.
        val suffix = extension.lowercase().filter { it.isLetterOrDigit() }.take(5)
        val host = bind.hostAddress.let { if (':' in it) "[${it.substringBefore('%')}]" else it }
        return "http://$host:${socket.localPort}/$token/media" + if (suffix.isEmpty()) "" else ".$suffix"
    }

    /** Whether a renderer is fetching, or did within the last [millis]: it buffers ahead and comes back later. */
    fun busy(millis: Long): Boolean =
        item != null && (clients.get() > 0 || servedAt != 0L && System.nanoTime() - servedAt < millis * 1_000_000)

    @Synchronized
    fun stop() {
        servedAt = 0L
        item = null
        runCatching { server?.close() }
        server = null
    }

    private fun serve(client: Socket) {
        client.soTimeout = 15_000
        val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val parts = input.readLine()?.split(' ') ?: return
        if (parts.size < 2) return
        var range: String? = null
        var lines = 0
        while (lines++ < 100) {
            val line = input.readLine()
            if (line.isNullOrEmpty()) break
            if (line.substringBefore(':').trim().equals("range", ignoreCase = true)) range = line.substringAfter(':').trim()
        }
        val out = client.getOutputStream()
        val current = item
        val head = parts[0] == "HEAD"
        if (current == null || (!head && parts[0] != "GET") || parts[1].removePrefix("/").substringBefore('/') != current.token) {
            return header(out, 404, listOf("Content-Length: 0"))
        }
        clients.incrementAndGet()
        try {
            if (current.file != null) sendFile(out, current, current.file, range, head) else relay(out, current, range, head)
        } finally {
            servedAt = System.nanoTime()
            clients.decrementAndGet()
        }
    }

    private fun sendFile(out: OutputStream, item: Item, file: File, rangeHeader: String?, head: Boolean) {
        RandomAccessFile(file, "r").use { input ->
            val size = input.length()
            val span = byteSpan(rangeHeader, size)
                ?: return header(out, 416, listOf("Content-Range: bytes */$size", "Content-Length: 0"))
            val headers = mutableListOf(
                "Content-Type: ${item.mime}",
                "Accept-Ranges: bytes",
                "Content-Length: ${span.last - span.first + 1}",
            )
            if (rangeHeader != null) headers.add("Content-Range: bytes ${span.first}-${span.last}/$size")
            header(out, if (rangeHeader != null) 206 else 200, headers + dlnaHeaders(true))
            if (head) return
            input.seek(span.first)
            val block = ByteArray(BLOCK)
            var left = span.last - span.first + 1
            while (left > 0) {
                val read = input.read(block, 0, minOf(block.size.toLong(), left).toInt())
                if (read < 0) break
                out.write(block, 0, read)
                left -= read
            }
            out.flush()
        }
    }

    private fun relay(out: OutputStream, item: Item, range: String?, head: Boolean) {
        val upstream = runCatching { item.fetcher!!.fetch(range, head) }.getOrNull()
            ?: return header(out, 502, listOf("Content-Length: 0"))
        upstream.use {
            if (upstream.code !in 200..299) return header(out, upstream.code, listOf("Content-Length: 0"))
            val type = upstream.contentType?.takeIf { it.startsWith("video/") || it.startsWith("audio/") } ?: item.mime
            val headers = mutableListOf("Content-Type: ${oneLine(type)}")
            upstream.contentLength?.takeIf { it >= 0 }?.let { headers.add("Content-Length: $it") }
            upstream.contentRange?.let { headers.add("Content-Range: ${oneLine(it)}") }
            val seekable = upstream.code == 206 || upstream.contentLength != null
            if (seekable) headers.add("Accept-Ranges: bytes")
            header(out, upstream.code, headers + dlnaHeaders(seekable))
            if (head) return
            val block = ByteArray(BLOCK)
            while (true) {
                val read = upstream.body.read(block)
                if (read < 0) break
                out.write(block, 0, read)
            }
            out.flush()
        }
    }

    private fun oneLine(value: String) = value.filter { it != '\r' && it != '\n' }

    private fun dlnaHeaders(seekable: Boolean) = listOf(
        "transferMode.dlna.org: Streaming",
        "contentFeatures.dlna.org: DLNA.ORG_OP=${if (seekable) "01" else "00"};DLNA.ORG_CI=0;" +
            "DLNA.ORG_FLAGS=01700000000000000000000000000000",
    )

    private fun header(out: OutputStream, code: Int, headers: List<String>) {
        val reason = when (code) {
            200 -> "OK"
            206 -> "Partial Content"
            404 -> "Not Found"
            416 -> "Range Not Satisfiable"
            else -> "Error"
        }
        val text = "HTTP/1.1 $code $reason\r\n" + headers.joinToString("") { "$it\r\n" } + "Connection: close\r\n\r\n"
        out.write(text.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private companion object {
        const val BLOCK = 256 * 1024
    }
}

/** The bytes a `Range` header asks of a file of [size] bytes; all of it without a header, null when out of range. */
internal fun byteSpan(header: String?, size: Long): LongRange? {
    val spec = header?.removePrefix("bytes=")?.substringBefore(',')?.trim() ?: return 0L..size - 1
    val from = spec.substringBefore('-').toLongOrNull()
    val to = spec.substringAfter('-', "").toLongOrNull()
    if (from == null && to == null) return 0L..size - 1
    val first = from ?: (size - to!!).coerceAtLeast(0L)
    val last = if (from != null && to != null) minOf(to, size - 1) else size - 1
    return if (first > last || first >= size) null else first..last
}
