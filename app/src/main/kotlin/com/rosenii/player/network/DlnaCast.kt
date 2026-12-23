package com.rosenii.player.network

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Minimal DLNA "cast a URL" support: SSDP discovery of MediaRenderer devices and the two AVTransport calls
 * (SetAVTransportURI + Play) needed to hand them a network video. Everything blocks, so call it from IO.
 */
object DlnaCast {
    private const val SSDP_ADDRESS = "239.255.255.250"
    private const val SSDP_PORT = 1900
    private const val SERVICE_AVTRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"
    private const val HTTP_TIMEOUT_MS = 4_000

    /** http(s) streams go to the device as they are; content:// and file:// are served by [CastMediaServer]. */
    fun canCast(uri: String?): Boolean {
        val scheme = uri?.substringBefore(':', "")?.lowercase()
        return scheme == "http" || scheme == "https" || scheme == "content" || scheme == "file"
    }

    /**
     * Searches the network for [durationMs]; [onFound] is called once for every new device.
     * Cancelling the caller ends the search early.
     */
    suspend fun discover(context: Context, durationMs: Long = 5_000L, onFound: suspend (CastDevice) -> Unit) {
        withContext(Dispatchers.IO) {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            // Many phones drop multicast replies unless a lock is held.
            val lock = runCatching { wifi?.createMulticastLock("mplayer-dlna")?.apply { setReferenceCounted(false); acquire() } }.getOrNull()
            val socket = runCatching {
                MulticastSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(0))
                    soTimeout = 700
                    timeToLive = 4
                }
            }.getOrNull()
            try {
                if (socket == null) return@withContext
                val seen = HashSet<String>()
                val target = InetSocketAddress(InetAddress.getByName(SSDP_ADDRESS), SSDP_PORT)
                val search = buildString {
                    append("M-SEARCH * HTTP/1.1\r\n")
                    append("HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n")
                    append("MAN: \"ssdp:discover\"\r\n")
                    append("MX: 2\r\n")
                    append("ST: $SERVICE_AVTRANSPORT\r\n\r\n")
                }.toByteArray()
                fun send() {
                    runCatching { socket.send(DatagramPacket(search, search.size, target)) }
                }
                send()
                val end = System.currentTimeMillis() + durationMs
                var resent = 0
                val buffer = ByteArray(4096)
                while (System.currentTimeMillis() < end) {
                    currentCoroutineContext().ensureActive()
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        // Search a couple more times: UDP replies are easily lost.
                        if (resent < 2) {
                            resent++
                            send()
                        }
                        continue
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        break
                    }
                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val location = headerValue(text, "LOCATION") ?: continue
                    if (!seen.add(location)) continue
                    val device = try {
                        client.describe(location)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } ?: continue
                    onFound(device)
                }
            } finally {
                runCatching { socket?.close() }
                runCatching { if (lock?.isHeld == true) lock.release() }
            }
        }
    }

    private val client = DlnaClient(
        object : DlnaHttp {
            override suspend fun get(url: String) = withContext(Dispatchers.IO) { httpGet(url) }
            override suspend fun post(url: String, headers: Map<String, String>, body: String) =
                withContext(Dispatchers.IO) { httpPost(url, headers, body) }
        },
    )

    suspend fun play(device: CastDevice, url: String, title: String, mime: String = "video/mp4", audio: Boolean = false): Boolean {
        val ok = client.play(device, url, title, mime, audio)
        if (!ok) {
            com.rosenii.player.AppLog.playback(
                "Cast failed: ${device.name}",
                "fault: ${client.lastFault}\nmime: $mime\nurl: ${com.rosenii.player.AppLog.redact(url)}",
            )
        }
        return ok
    }

    suspend fun awaitStarted(device: CastDevice): Boolean = client.awaitStarted(device)

    /** The MIME type to announce for a network [url] when the phone does not relay it. */
    fun mimeFor(url: String, audio: Boolean): String = CastMediaServer.mimeForUrl(url, audio)

    suspend fun pause(device: CastDevice): Boolean = client.pause(device)

    suspend fun resume(device: CastDevice): Boolean = client.resume(device)

    suspend fun stop(device: CastDevice): Boolean = client.stop(device)

    suspend fun seek(device: CastDevice, positionMs: Long): Boolean = client.seek(device, positionMs)

    suspend fun status(device: CastDevice): CastStatus? = client.status(device)

    // ---- internals ------------------------------------------------------------------------

    private fun headerValue(response: String, name: String): String? =
        response.lineSequence()
            .firstOrNull { it.startsWith("$name:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.takeIf { it.isNotEmpty() }

    private fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = HTTP_TIMEOUT_MS
            conn.readTimeout = HTTP_TIMEOUT_MS
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPost(url: String, headers: Map<String, String>, body: String): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = HTTP_TIMEOUT_MS
            conn.readTimeout = HTTP_TIMEOUT_MS
            conn.doOutput = true
            headers.forEach { (name, value) -> conn.setRequestProperty(name, value) }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return code to stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        } finally {
            conn.disconnect()
        }
    }
}
