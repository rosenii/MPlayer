package com.rosenii.player.network

import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors

/**
 * The local proxy TVBox hosts hand to their spiders: `http://127.0.0.1:9978/proxy?do=...`. Net-disk spiders (夸克, UC,
 * 阿里, ...) answer a play request with such an address, because the file behind it needs the account's cookie or
 * token and is served in ranges by the jar's own `Proxy` class. Spiders also look for the server themselves: they
 * probe ports from 9978 upward with `/proxy?do=ck` and expect `ok`.
 *
 * Every other request is handed to the loaded jars ([SpiderRuntime.proxy]); the answer is `{status, mime, stream[, headers]}`.
 * Only loopback connections are accepted.
 */
object LocalProxyServer {
    private const val TAG = "LocalProxyServer"
    private const val FIRST_PORT = 9978
    private const val LAST_PORT = 10_000
    private const val MAX_HEAD_BYTES = 64 * 1024

    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "local-proxy").apply { isDaemon = true } }

    @Volatile
    var port: Int = -1
        private set

    /** The server's `/proxy` address once it runs, else the default one a spider would look for. */
    fun url(): String = "http://127.0.0.1:${if (port > 0) port else FIRST_PORT}/proxy"

    /** Starts the server on the first free port from 9978 (once; later calls do nothing). */
    @Synchronized
    fun ensureStarted() {
        if (port > 0) return
        val loopback = InetAddress.getByName("127.0.0.1")
        for (candidate in FIRST_PORT until LAST_PORT) {
            val socket = try {
                ServerSocket(candidate, 64, loopback)
            } catch (_: IOException) {
                continue
            }
            port = candidate
            Thread({ acceptLoop(socket) }, "local-proxy-accept").apply { isDaemon = true }.start()
            Log.i(TAG, "Listening on 127.0.0.1:$candidate")
            return
        }
        Log.w(TAG, "No free port for the local proxy")
        com.rosenii.player.AppLog.other("Local proxy: no free port to listen on")
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            try {
                val client = server.accept()
                pool.execute { serve(client) }
            } catch (e: IOException) {
                if (server.isClosed) return
            } catch (e: Throwable) {
                Log.w(TAG, "accept failed", e)
                com.rosenii.player.AppLog.other("Local proxy: accept failed", e)
            }
        }
    }

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>)

    private fun serve(socket: Socket) {
        socket.use {
            try {
                it.soTimeout = 30_000
                val input = BufferedInputStream(it.getInputStream())
                val output = BufferedOutputStream(it.getOutputStream())
                val request = readRequest(input) ?: return
                respond(request, output)
                output.flush()
            } catch (_: IOException) {
                // The player closed the connection (a seek, a stop): normal.
            } catch (e: Throwable) {
                Log.w(TAG, "request failed: ${e.javaClass.simpleName}", e)
                com.rosenii.player.AppLog.other("Local proxy: request failed (${e.javaClass.simpleName})", e)
            }
        }
    }

    private fun readRequest(input: InputStream): Request? {
        val head = ByteArrayOutputStream()
        var matched = 0
        while (matched < 4) {
            val b = input.read()
            if (b < 0) return null
            head.write(b)
            if (head.size() > MAX_HEAD_BYTES) return null
            matched = when {
                b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
        }
        val lines = head.toString("UTF-8").split("\r\n")
        val parts = lines.firstOrNull()?.split(' ') ?: return null
        if (parts.size < 2) return null
        val target = parts[1]
        val path = target.substringBefore('?')
        val query = LinkedHashMap<String, String>()
        if (target.contains('?')) {
            for (pair in target.substringAfter('?').split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                val key = decode(if (eq < 0) pair else pair.substring(0, eq))
                query[key] = if (eq < 0) "" else decode(pair.substring(eq + 1))
            }
        }
        val headers = LinkedHashMap<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        return Request(parts[0].uppercase(), path, query, headers)
    }

    private fun decode(text: String): String = try {
        URLDecoder.decode(text, "UTF-8")
    } catch (_: Exception) {
        text
    }

    private fun respond(request: Request, out: BufferedOutputStream) {
        if (request.path != "/proxy" || (request.method != "GET" && request.method != "HEAD")) {
            writeSimple(out, 404, "text/plain; charset=utf-8", "not found")
            return
        }
        // Spiders look for the server with this request.
        if (request.query["do"] == "ck") {
            writeSimple(out, 200, "text/plain; charset=utf-8", "ok")
            return
        }
        // Like TVBox: the query and the request headers (lower-case names, as NanoHTTPD gives them) form the parameters.
        val params = HashMap<String, String>(request.query)
        params.putAll(request.headers)
        request.headers["range"]?.let { params["Range"] = it }
        val answer = try {
            SpiderRuntime.proxy(params)
        } catch (e: Throwable) {
            Log.w(TAG, "proxy failed: ${e.javaClass.simpleName}", e)
            com.rosenii.player.AppLog.other("Spider proxy callback failed (${e.javaClass.simpleName})", e)
            null
        }
        if (answer == null || answer.size < 3) {
            writeSimple(out, 404, "text/plain; charset=utf-8", "not found")
            return
        }
        val status = (answer[0] as? Number)?.toInt() ?: 200
        val mime = answer[1] as? String ?: "application/octet-stream"
        val stream = answer[2] as? InputStream
        @Suppress("UNCHECKED_CAST")
        val extra = (answer.getOrNull(3) as? Map<Any?, Any?>).orEmpty()
        val head = StringBuilder("HTTP/1.1 $status ${reason(status)}\r\n")
        head.append("Content-Type: ").append(mime).append("\r\n")
        for ((k, v) in extra) {
            val name = k?.toString()?.trim().orEmpty()
            val value = v?.toString()?.trim().orEmpty()
            if (name.isEmpty() || name.equals("content-type", true) || name.equals("connection", true) ||
                name.equals("transfer-encoding", true) || name.equals("keep-alive", true)
            ) continue
            if (value.any { it == '\r' || it == '\n' }) continue
            head.append(name).append(": ").append(value).append("\r\n")
        }
        // The body ends with the connection when the answer gives no length.
        head.append("Connection: close\r\n\r\n")
        out.write(head.toString().toByteArray(Charsets.UTF_8))
        if (stream == null) return
        stream.use { body ->
            if (request.method == "HEAD") return
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val n = body.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
        }
    }

    private fun writeSimple(out: BufferedOutputStream, status: Int, mime: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        out.write("HTTP/1.1 $status ${reason(status)}\r\nContent-Type: $mime\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes)
    }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        206 -> "Partial Content"
        301 -> "Moved Permanently"
        302 -> "Found"
        304 -> "Not Modified"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        416 -> "Range Not Satisfiable"
        500 -> "Internal Server Error"
        else -> "OK"
    }
}
