package com.rosenii.player.network

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedOutputStream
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
import java.util.concurrent.TimeUnit

/** What a DLNA renderer is given: the address it can open and the MIME type to announce for it. */
class CastSource(val url: String, val mime: String, val relayed: Boolean)

/**
 * Serves ONE item over HTTP on the local network, so a DLNA renderer can fetch it. The item is either
 *  - a phone file (content:// or file://), served with range support; or
 *  - a network video the renderer cannot open by itself (a **relay**): the phone fetches it with the same HTTP client
 *    the player uses (site headers, cookies, DNS, credentials, ad filter, 127.0.0.1 spider proxy …) and hands it on.
 *    HLS playlists are rewritten so that every segment / key / sub-playlist comes through the relay too.
 *
 * The address contains a random token and only the current item is served; starting another cast replaces it.
 */
object CastMediaServer {
    private const val TAG = "CastMediaServer"
    private const val HLS_MIME = "application/vnd.apple.mpegurl"
    private const val MAX_PLAYLIST_BYTES = 8L * 1024 * 1024
    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    private val URI_ATTRIBUTE = Regex("URI=\"([^\"]*)\"")
    private val RANGE = Regex("bytes=(\\d*)-(\\d*)")

    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "cast-media").apply { isDaemon = true } }

    private class Entry(val local: Uri?, val remote: String?, val mime: String, val hls: Boolean)

    private var server: ServerSocket? = null
    @Volatile private var token = ""
    @Volatile private var entry: Entry? = null
    @Volatile private var appContext: Context? = null

    /** MIME type of the last published phone file (see [publish]). */
    @Volatile var mime: String = "video/mp4"
        private set

    // ---- Publishing ------------------------------------------------------------------------

    /** Starts (or re-points) the server for a phone file and returns the http:// address a device on the LAN can open, or null. */
    @Synchronized
    fun publish(context: Context, uri: Uri): String? {
        val ctx = context.applicationContext
        val host = lanAddress() ?: return null
        appContext = ctx
        mime = guessMime(ctx, uri)
        val name = displayName(ctx, uri).replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "media" }
        return register(host, Entry(uri, null, mime, false), name)
    }

    /**
     * Starts (or re-points) the server as a relay for the network video [url]. The first bytes of the link are looked at
     * (blocking, call it from IO) to find out whether it is an HLS playlist and which MIME type to announce.
     */
    fun publishRemote(context: Context, url: String, audio: Boolean = false): CastSource? {
        val host = lanAddress() ?: return null
        var hls = isHlsUrl(url)
        var type: String? = null
        runCatching {
            val probe = Request.Builder().url(url)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=0-1023")
                .build()
            val call = SourceCallFactory.newCall(probe)
            call.timeout().timeout(8, TimeUnit.SECONDS)
            call.execute().use { response ->
                if (!response.isSuccessful) return@use
                val contentType = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
                if (contentType.contains("mpegurl") || response.peekBody(16).string().trimStart('\uFEFF').startsWith("#EXTM3U")) hls = true
                if (contentType.startsWith("video/") || contentType.startsWith("audio/")) type = contentType
                Unit
            }
        }
        val finalMime = if (hls) HLS_MIME else type ?: mimeForUrl(url, audio)
        val published = synchronized(this) {
            appContext = context.applicationContext
            val name = if (hls) "index.m3u8" else remoteName(url, finalMime)
            register(host, Entry(null, url, finalMime, hls), name)
        } ?: return null
        return CastSource(published, finalMime, relayed = true)
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        entry = null
    }

    private fun register(host: InetAddress, item: Entry, name: String): String? {
        token = UUID.randomUUID().toString().replace("-", "").take(16)
        entry = item
        val socket = server?.takeUnless { it.isClosed } ?: try {
            ServerSocket(0, 32).also { s ->
                server = s
                Thread({ acceptLoop(s) }, "cast-media-accept").apply { isDaemon = true }.start()
            }
        } catch (e: IOException) {
            Log.w(TAG, "Cannot open a port", e)
            return null
        }
        return "http://${host.hostAddress}:${socket.localPort}/$token/$name"
    }

    // ---- Which links need the relay --------------------------------------------------------

    /**
     * True when the renderer certainly cannot open [url] by itself, so the phone relays it from the start: the phone's own
     * loopback (the spider proxy), a host that needs headers / credentials / a rule mirror, and an HLS playlist the
     * subscription's ad rules cut (the renderer would get the uncut one). Everything else (plain IPTV streams, https,
     * ordinary HLS) is tried directly first; [CastDispatch] relays it when the renderer does not start.
     */
    fun needsRelay(url: String): Boolean {
        val http = url.toHttpUrlOrNull() ?: return false
        val host = http.host
        return isLoopback(host) ||
            PlayHeaders.hasFor(host) ||
            WebRules.mirrorOf(host) != null ||
            NetworkAuthRegistry.credentialsFor(http) != null ||
            NetworkAuthRegistry.embyTokenFor(http) != null ||
            (isHlsUrl(url) && (WebRules.playlistRegexFor(host).isNotEmpty() || AdHosts.isActive()))
    }

    private fun isLoopback(host: String): Boolean =
        host == "localhost" || host == "0.0.0.0" || host == "::1" || host.startsWith("127.")

    private fun isHlsUrl(url: String): Boolean =
        url.substringBefore('?').lowercase().endsWith(".m3u8") || PlayMime.of(url) != null

    // ---- Serving ---------------------------------------------------------------------------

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
        val out = BufferedOutputStream(client.getOutputStream())
        val item = entry
        val segments = parts[1].substringBefore('?').trimStart('/').split('/')
        val method = parts[0]
        if (item == null || appContext == null || segments.firstOrNull() != token || (method != "GET" && method != "HEAD")) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            return
        }
        if (item.local != null) serveLocal(out, method, item, range) else serveRemote(out, method, item, segments, range)
        out.flush()
    }

    private fun dlnaHeaders(seekable: Boolean): String =
        "transferMode.dlna.org: Streaming\r\n" +
            "contentFeatures.dlna.org: DLNA.ORG_OP=${if (seekable) "01" else "00"};DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n"

    private fun serveLocal(out: BufferedOutputStream, method: String, item: Entry, range: String?) {
        val ctx = appContext ?: return
        val uri = item.local ?: return
        val length = length(ctx, uri)
        var start = 0L
        var end = if (length > 0) length - 1 else -1L
        var partial = false
        if (range != null && length > 0) {
            RANGE.find(range)?.let { m ->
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
            append("Content-Type: ${item.mime}\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (count >= 0) append("Content-Length: $count\r\n")
            if (partial) append("Content-Range: bytes $start-$end/$length\r\n")
            append(dlnaHeaders(seekable = true))
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray())
        if (method == "HEAD") return
        open(ctx, uri)?.use { stream ->
            skipFully(stream, start)
            copy(stream, out, count)
        }
    }

    /** Fetches the item (or one of its HLS parts) with the player's HTTP client and passes it on. */
    private fun serveRemote(out: BufferedOutputStream, method: String, item: Entry, segments: List<String>, range: String?) {
        val sub = segments.getOrNull(1) == "x"
        val target = if (sub) {
            decodeRef(segments.getOrNull(2)) ?: return notFound(out)
        } else {
            item.remote ?: return notFound(out)
        }
        val url = target.toHttpUrlOrNull() ?: return notFound(out)
        val playlistUrl = (!sub && item.hls) || url.encodedPath.lowercase().endsWith(".m3u8")
        val request = Request.Builder().url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            // The bytes are passed on as they are: no transparent gzip, so the length stays known.
            .header("Accept-Encoding", "identity")
            .apply { if (range != null && !playlistUrl) header("Range", range) }
            .build()
        SourceCallFactory.newCall(request).execute().use { response ->
            val body = response.body
            val type = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
            val playlist = response.isSuccessful && body.contentLength() <= MAX_PLAYLIST_BYTES && (
                playlistUrl || type.contains("mpegurl") ||
                    ((type.isEmpty() || type.startsWith("text/") || type.contains("octet-stream")) &&
                        response.peekBody(16).string().trimStart('\uFEFF').startsWith("#EXTM3U"))
                )
            when {
                playlist -> {
                    val text = rewritePlaylist(body.string(), response.request.url)
                    val bytes = text.toByteArray(Charsets.UTF_8)
                    out.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: $HLS_MIME\r\nContent-Length: ${bytes.size}\r\n" +
                            "Cache-Control: no-cache\r\nConnection: close\r\n\r\n").toByteArray(),
                    )
                    if (method != "HEAD") out.write(bytes)
                    Unit
                }

                !response.isSuccessful && response.code != 416 -> {
                    out.write("HTTP/1.1 ${response.code} ${reason(response.code)}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }

                else -> relayBody(out, method, response, range, type, if (sub) null else item.mime)
            }
            Unit
        }
    }

    private fun relayBody(out: BufferedOutputStream, method: String, response: Response, range: String?, type: String, fallbackMime: String?) {
        val body = response.body
        val upstreamLength = body.contentLength()
        var code = response.code
        var contentRange = response.header("Content-Range")
        var count = upstreamLength
        var skip = 0L
        // The server ignored the Range header (answered 200 for the whole file): cut the range out here, a renderer seeks with it.
        if (range != null && code == 200 && upstreamLength > 0) {
            RANGE.find(range)?.let { m ->
                val a = m.groupValues[1]
                val b = m.groupValues[2]
                var start = 0L
                var end = upstreamLength - 1
                if (a.isNotEmpty()) {
                    start = a.toLong()
                    if (b.isNotEmpty()) end = minOf(b.toLong(), upstreamLength - 1)
                } else if (b.isNotEmpty()) {
                    start = maxOf(0L, upstreamLength - b.toLong())
                }
                if (start >= upstreamLength) {
                    out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$upstreamLength\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    return
                }
                code = 206
                skip = start
                count = end - start + 1
                contentRange = "bytes $start-$end/$upstreamLength"
            }
        }
        val partial = code == 206
        val contentType = when {
            type.startsWith("video/") || type.startsWith("audio/") -> type
            else -> mimeByExtension(response.request.url.encodedPath.substringAfterLast('/').substringAfterLast('.', "")) ?: fallbackMime ?: "application/octet-stream"
        }
        val head = buildString {
            append("HTTP/1.1 $code ${reason(code)}\r\n")
            append("Content-Type: $contentType\r\n")
            if (partial || response.header("Accept-Ranges") != null || upstreamLength > 0) append("Accept-Ranges: bytes\r\n")
            if (count >= 0) append("Content-Length: $count\r\n")
            if (contentRange != null && !contentRange.any { it == '\r' || it == '\n' }) append("Content-Range: $contentRange\r\n")
            append(dlnaHeaders(seekable = partial || upstreamLength > 0))
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray())
        if (method == "HEAD") return
        val stream = body.byteStream()
        skipFully(stream, skip)
        copy(stream, out, count)
    }

    private fun notFound(out: BufferedOutputStream) {
        out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
    }

    // ---- HLS -------------------------------------------------------------------------------

    /** Points every URI of the playlist at the relay (absolute paths, so it works from the playlist's own address as from a sub-playlist's). */
    private fun rewritePlaylist(text: String, base: HttpUrl): String =
        text.lines().joinToString("\n") { line ->
            val t = line.trim()
            when {
                t.isEmpty() -> line
                t.startsWith("#") -> URI_ATTRIBUTE.replace(line) { m -> "URI=\"" + ref(m.groupValues[1], base) + "\"" }
                else -> ref(t, base)
            }
        }

    private fun ref(uri: String, base: HttpUrl): String {
        if (uri.startsWith("data:", ignoreCase = true)) return uri
        val absolute = base.resolve(uri) ?: return uri
        if (absolute.scheme != "http" && absolute.scheme != "https") return uri
        val extension = absolute.encodedPath.substringAfterLast('/').substringAfterLast('.', "")
            .takeIf { it.length in 1..5 && it.all { c -> c.isLetterOrDigit() } }
            ?.let { ".$it" }.orEmpty()
        val encoded = Base64.encodeToString(absolute.toString().toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return "/$token/x/$encoded$extension"
    }

    private fun decodeRef(part: String?): String? {
        val encoded = part?.substringBefore('.')?.takeIf { it.isNotEmpty() } ?: return null
        val text = runCatching {
            String(Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8)
        }.getOrNull() ?: return null
        return text.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    // ---- Streams ---------------------------------------------------------------------------

    private fun copy(stream: InputStream, out: BufferedOutputStream, count: Long) {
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

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        206 -> "Partial Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        416 -> "Range Not Satisfiable"
        in 500..599 -> "Server Error"
        else -> "Error"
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

    // ---- MIME types ------------------------------------------------------------------------

    /** The MIME type for a file extension, null when unknown. */
    internal fun mimeByExtension(extension: String): String? = when (extension.lowercase(Locale.ROOT)) {
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "wav" -> "audio/wav"
        "ogg", "oga", "opus" -> "audio/ogg"
        "wma" -> "audio/x-ms-wma"
        "ape" -> "audio/x-ape"
        "mp4", "m4v", "m4s" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "mpg", "mpeg" -> "video/mpeg"
        "wmv" -> "video/x-ms-wmv"
        "3gp" -> "video/3gpp"
        "m3u8" -> HLS_MIME
        else -> null
    }

    /** The MIME type to announce for a network link: from its extension, else a generic video / audio one. */
    internal fun mimeForUrl(url: String, audio: Boolean): String {
        if (isHlsUrl(url)) return HLS_MIME
        val ext = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "")
        return mimeByExtension(ext) ?: if (audio) "audio/mpeg" else "video/mp4"
    }

    private fun extensionFor(mime: String): String = when (mime) {
        "video/x-matroska" -> "mkv"
        "video/webm" -> "webm"
        "video/x-msvideo" -> "avi"
        "video/quicktime" -> "mov"
        "video/mp2t" -> "ts"
        "video/x-flv" -> "flv"
        "audio/mpeg" -> "mp3"
        "audio/flac" -> "flac"
        "audio/mp4" -> "m4a"
        "audio/aac" -> "aac"
        "audio/wav" -> "wav"
        "audio/ogg" -> "ogg"
        else -> if (mime.startsWith("audio/")) "mp3" else "mp4"
    }

    /** A file name for the relayed link; renderers that decide by extension need a real one. */
    private fun remoteName(url: String, mime: String): String {
        val last = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val ext = last.substringAfterLast('.', "")
        val stem = last.substringBeforeLast('.', last).replace(Regex("[^A-Za-z0-9_-]"), "_").take(40).ifBlank { "video" }
        return if (mimeByExtension(ext) != null) "$stem.${ext.lowercase(Locale.ROOT)}" else "$stem.${extensionFor(mime)}"
    }

    private fun guessMime(ctx: Context, uri: Uri): String {
        val fromProvider = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
        if (fromProvider != null && (fromProvider.startsWith("video/") || fromProvider.startsWith("audio/"))) return fromProvider
        return mimeByExtension(displayName(ctx, uri).substringAfterLast('.', "")) ?: "video/mp4"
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
