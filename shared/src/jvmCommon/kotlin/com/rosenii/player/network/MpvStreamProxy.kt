package com.rosenii.player.network

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.EnumSet
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * A loopback HTTP server that lets libmpv play what it cannot open itself: SMB, FTP, and HTTP(S) sources that need
 * the app's login or pinned certificate. Only addresses registered through [urlFor] are served, under a random token.
 */
object MpvStreamProxy {
    private const val CHUNK = 256 * 1024
    private val targets = ConcurrentHashMap<String, String>()
    private val tokens = ConcurrentHashMap<String, String>()
    /** Songs that go through the music cache: token to cache and key. */
    private val cached = ConcurrentHashMap<String, Pair<MpvFileCache, String>>()

    private val server: ServerSocket by lazy {
        ServerSocket(0, 16, InetAddress.getByName("127.0.0.1")).also { socket ->
            thread(name = "mpv-proxy", isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: continue
                    thread(name = "mpv-proxy-client", isDaemon = true) {
                        // mpv drops the connection on every seek, so a broken pipe here is normal.
                        runCatching { client.use(::serve) }
                    }
                }
            }
        }
    }

    /** `scheme://[user@]host[:port]/path`, parsed as leniently as Android's Uri, without depending on Android. */
    private class Address(url: String) {
        val scheme = url.substringBefore("://", "").lowercase()
        private val rest = url.substringAfter("://")
        private val authority = rest.substringBefore('/').substringAfterLast('@')
        private val bracketed = authority.startsWith("[")
        val host = if (bracketed) authority.substring(1).substringBefore(']') else authority.substringBefore(':')
        /** -1 when the address names none. */
        val port = (if (bracketed) authority.substringAfter(']') else authority.removePrefix(host))
            .removePrefix(":").toIntOrNull() ?: -1
        val segments = rest.substringAfter('/', "").substringBefore('?').substringBefore('#')
            .split('/').filter { it.isNotEmpty() }.map(::decode)
    }

    private fun decode(part: String): String =
        runCatching { URLDecoder.decode(part.replace("+", "%2B"), "UTF-8") }.getOrDefault(part)

    private fun encode(part: String): String = URLEncoder.encode(part, "UTF-8").replace("+", "%20")

    /**
     * The loopback address for [url], or null when mpv can open [url] directly. An http(s) song with a [cacheKey]
     * goes through here while [cache] is on.
     */
    fun urlFor(url: String, cacheKey: String? = null, cache: MpvFileCache? = null): String? {
        // mpv reads plain addresses itself, so a Synology file gets its session id here.
        val signed = SynologySessions.signed(url)
        return proxied(signed, cacheKey, cache) ?: signed.takeIf { it != url }
    }

    private fun proxied(url: String, cacheKey: String?, cache: MpvFileCache?): String? {
        val scheme = url.substringBefore("://", "").lowercase()
        val http = url.toHttpUrlOrNull()
        val caching = http != null && !cacheKey.isNullOrEmpty() && cache?.enabled == true &&
            !http.encodedPath.endsWith(".m3u8", ignoreCase = true)
        val needed = caching || scheme == "smb" || FtpEndpoint.isFtpScheme(scheme) || http != null &&
            (NetworkAuthRegistry.credentialsFor(http) != null || NetworkAuthRegistry.trustedCertFor(http).isNotEmpty())
        if (!needed) return null
        val token = tokens.getOrPut(url) { UUID.randomUUID().toString().replace("-", "") }
        targets[token] = url
        if (caching) cached[token] = cache!! to cacheKey!! else cached.remove(token)
        // HTTP keeps its path, so relative references (HLS segments, sidecar files) stay under the same token.
        val tail = if (http != null) {
            http.encodedPath + http.encodedQuery?.let { "?$it" }.orEmpty()
        } else {
            "/" + encode(Address(url).segments.lastOrNull().orEmpty())
        }
        return "http://127.0.0.1:${server.localPort}/$token$tail"
    }

    private fun serve(client: Socket) {
        val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val parts = input.readLine()?.split(' ') ?: return
        if (parts.size < 2) return
        val headers = HashMap<String, String>()
        while (true) {
            val line = input.readLine()
            if (line.isNullOrEmpty()) break
            headers[line.substringBefore(':').trim().lowercase()] = line.substringAfter(':').trim()
        }
        val out = client.getOutputStream()
        val head = parts[0] == "HEAD"
        val path = parts[1].removePrefix("/")
        val token = path.substringBefore('/')
        val target = targets[token] ?: return reply(out, 404)
        val http = target.toHttpUrlOrNull()
        var started = false
        val begin = { started = true }
        val store = cached[token]
        val saved = store?.let { (cache, key) -> cache.open(key) }
        try {
            when {
                saved != null -> local(out, saved, headers["range"], head, begin)
                http != null -> forward(out, http, path.removePrefix(token), headers, head, begin, store)
                target.startsWith("smb://", ignoreCase = true) -> smb(out, Address(target), headers["range"], head, begin)
                else -> ftp(out, Address(target), headers["range"], head, begin)
            }
        } catch (e: Exception) {
            // Once the status line is out, closing the connection is the only way to report a failure.
            if (!started) reply(out, 502)
        }
    }

    private fun reply(out: OutputStream, code: Int, vararg headers: String) {
        val text = buildString {
            append("HTTP/1.1 $code ${if (code < 300) "OK" else "Error"}\r\n")
            headers.forEach { append(it).append("\r\n") }
            if (headers.none { it.startsWith("Content-Length", ignoreCase = true) } && code >= 300) {
                append("Content-Length: 0\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        out.write(text.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun forward(
        out: OutputStream,
        base: HttpUrl,
        tail: String,
        headers: Map<String, String>,
        head: Boolean,
        begin: () -> Unit,
        store: Pair<MpvFileCache, String>?,
    ) {
        val url = base.resolve(tail) ?: return reply(out, 404)
        // Never carry the source's login to another host.
        if (url.host != base.host || url.port != base.port || url.scheme != base.scheme) return reply(out, 404)
        val request = Request.Builder().url(url)
        // mpv's own headers (User-Agent, Referer, a site's PlayHeaders, Range) go through unchanged.
        headers.filterKeys { it !in setOf("host", "connection", "accept-encoding", "icy-metadata") }
            .forEach { (name, value) -> request.header(name, value) }
        request.header("Accept-Encoding", "identity")
        if (head) request.head()
        SourceCallFactory.newCall(request.build()).execute().use { response ->
            val body = response.body
            val passed = listOf("Content-Type", "Content-Range", "Accept-Ranges")
                .mapNotNull { name -> response.header(name)?.let { "$name: $it" } }
                .toMutableList()
            response.header("Content-Length")?.let { passed.add("Content-Length: $it") }
            begin()
            reply(out, response.code, *passed.toTypedArray())
            if (head) return
            // Only a read from the very start can fill the cache; mpv reads ahead, so a song is usually complete soon.
            val writer = store?.takeIf { headers["range"].let { it == null || it == "bytes=0-" } }
                ?.let { (cache, key) -> wholeLength(response)?.let { cache.write(key, it) } }
            try {
                val input = body.byteStream()
                val block = ByteArray(CHUNK)
                while (true) {
                    val read = input.read(block)
                    if (read < 0) break
                    writer?.write(block, read)
                    out.write(block, 0, read)
                }
                out.flush()
            } finally {
                writer?.close()
            }
        }
    }

    /** The size of the whole song when [response] carries all of it; null for a part, a playlist or an error page. */
    private fun wholeLength(response: Response): Long? {
        val type = response.header("Content-Type").orEmpty().lowercase()
        if ("mpegurl" in type || type.startsWith("text/")) return null
        return when (response.code) {
            200 -> response.header("Content-Length")?.toLongOrNull()
            206 -> {
                val range = response.header("Content-Range").orEmpty()
                val total = range.substringAfter('/', "").toLongOrNull()
                total?.takeIf { range == "bytes 0-${it - 1}/$it" }
            }
            else -> null
        }
    }

    private fun local(out: OutputStream, file: File, header: String?, head: Boolean, begin: () -> Unit) {
        RandomAccessFile(file, "r").use { input ->
            val size = input.length()
            val span = range(header, size)
            begin()
            if (span == null) return reply(out, 416, "Content-Range: bytes */$size")
            status(out, header, span, size)
            if (head) return
            input.seek(span.first)
            val block = ByteArray(CHUNK)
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

    /** `bytes=a-b` against a file of [size] bytes (-1 when unknown): the first and last byte to send. */
    private fun range(header: String?, size: Long): LongRange? {
        val spec = header?.removePrefix("bytes=")?.substringBefore(',') ?: return 0L..size - 1
        val from = spec.substringBefore('-').toLongOrNull()
        val to = spec.substringAfter('-', "").toLongOrNull()
        if (size < 0) return (from ?: 0L)..-2L
        val first = from ?: (size - (to ?: size)).coerceAtLeast(0L)
        val last = if (from != null && to != null) minOf(to, size - 1) else size - 1
        return if (first > last) null else first..last
    }

    private fun status(out: OutputStream, header: String?, span: LongRange, size: Long) {
        if (size < 0) return reply(out, 200)
        val length = "Content-Length: ${span.last - span.first + 1}"
        if (header == null) {
            reply(out, 200, "Accept-Ranges: bytes", length)
        } else {
            reply(out, 206, "Accept-Ranges: bytes", length, "Content-Range: bytes ${span.first}-${span.last}/$size")
        }
    }

    private fun smb(out: OutputStream, uri: Address, header: String?, head: Boolean, begin: () -> Unit) {
        val host = uri.host
        val port = if (uri.port > 0) uri.port else SmbEndpoint.DEFAULT_PORT
        val segments = uri.segments
        if (host.isEmpty() || segments.size < 2) throw IOException("Bad SMB address")
        val share = segments.first()
        val path = segments.drop(1).joinToString("/")
        val credentials = NetworkAuthRegistry.smbCredentialsFor(host, port, share, path) ?: SmbCredentials("", "", "")
        val endpoint = SmbEndpoint.forFile(host, port, share, path, credentials)
        val lease = SmbConnections.acquire(endpoint)
        try {
            val file = lease.share.openFile(
                endpoint.sharePath("").replace('/', '\\'),
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null,
            )
            file.use {
                val size = file.fileInformation.standardInformation.endOfFile
                val span = range(header, size)
                begin()
                if (span == null) return reply(out, 416, "Content-Range: bytes */$size")
                status(out, header, span, size)
                if (head) return
                val block = ByteArray(lease.maxReadSize)
                var position = span.first
                while (position <= span.last) {
                    val wanted = minOf(block.size.toLong(), span.last - position + 1).toInt()
                    val read = file.read(block, position, 0, wanted)
                    if (read <= 0) break
                    out.write(block, 0, read)
                    position += read
                }
                out.flush()
            }
        } finally {
            SmbConnections.release(lease)
        }
    }

    private fun ftp(out: OutputStream, uri: Address, header: String?, head: Boolean, begin: () -> Unit) {
        val scheme = uri.scheme
        val host = uri.host
        val port = if (uri.port > 0) uri.port else FtpEndpoint.defaultPort(scheme)
        val path = uri.segments.joinToString("/")
        if (host.isEmpty() || path.isEmpty()) throw IOException("Bad FTP address")
        val access = NetworkAuthRegistry.ftpAccessFor(scheme, host, port, path)
        val endpoint = FtpEndpoint.forFile(
            scheme = scheme,
            host = host,
            port = port,
            path = path,
            credentials = access?.credentials ?: FtpCredentials("", ""),
            certSha256 = access?.certSha256.orEmpty(),
        )
        val remote = endpoint.remotePath("")
        val lease = FtpConnections.acquire(endpoint)
        try {
            val client = lease.client
            val size = client.getSize(remote)?.trim()?.toLongOrNull()
                ?: client.listFiles(remote).firstOrNull()?.size
                ?: -1L
            val span = range(header, size)
            begin()
            if (span == null) return reply(out, 416, "Content-Range: bytes */$size")
            if (head) return status(out, header, span, size)
            // Without a size there is no valid Content-Range, so only a read from the start can be served.
            if (size < 0 && span.first > 0) return reply(out, 416)
            client.restartOffset = span.first
            val stream = client.retrieveFileStream(remote) ?: throw IOException("FTP server refused the file")
            stream.use {
                status(out, header, span, size)
                val block = ByteArray(CHUNK)
                var left = if (size < 0) Long.MAX_VALUE else span.last - span.first + 1
                while (left > 0) {
                    val read = stream.read(block, 0, minOf(block.size.toLong(), left).toInt())
                    if (read < 0) break
                    out.write(block, 0, read)
                    left -= read
                }
                out.flush()
            }
        } finally {
            // A transfer leaves the control connection in an unknown state.
            FtpConnections.discard(lease)
        }
    }
}
