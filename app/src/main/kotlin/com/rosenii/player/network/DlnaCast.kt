package com.rosenii.player.network

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.net.URL

/** A DLNA / UPnP renderer found on the local network (a TV, a box, a speaker ...). */
data class CastDevice(
    val id: String,
    val name: String,
    val model: String,
    /** Absolute URL of the AVTransport control endpoint. */
    val controlUrl: String,
)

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
                    val device = runCatching { describe(location) }.getOrNull() ?: continue
                    onFound(device)
                }
            } finally {
                runCatching { socket?.close() }
                runCatching { if (lock?.isHeld == true) lock.release() }
            }
        }
    }

    /** Hands [url] to the device and starts it. Returns true when the device accepted both calls. */
    suspend fun play(
        device: CastDevice,
        url: String,
        title: String,
        mime: String = "video/mp4",
        audio: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            fun set(metadata: String) = soap(
                device.controlUrl,
                "SetAVTransportURI",
                "<InstanceID>0</InstanceID><CurrentURI>${xmlEscape(url)}</CurrentURI>" +
                    "<CurrentURIMetaData>${xmlEscape(metadata)}</CurrentURIMetaData>",
            )
            // Some renderers answer 714 / 716 to metadata they dislike: the bare address is tried once more.
            if (!set(didl(url, title, mime, audio)) && !set("")) {
                logFailure(device, "SetAVTransportURI", url, mime)
                return@runCatching false
            }
            // A renderer that is still loading the address answers Play with 701 (transition): try again shortly.
            repeat(5) { attempt ->
                if (soap(device.controlUrl, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")) return@runCatching true
                if (attempt < 4) delay(500)
            }
            logFailure(device, "Play", url, mime)
            false
        }.getOrElse { e ->
            if (e is CancellationException) throw e
            logFailure(device, "exception ${e.javaClass.simpleName}", url, mime)
            false
        }
    }

    /**
     * After [play] was accepted: waits a few seconds to see whether the renderer really starts. A renderer that cannot open the
     * address accepts the commands and then drops to STOPPED / NO_MEDIA_PRESENT. True when it plays (or when it never says).
     */
    suspend fun awaitStarted(device: CastDevice, timeoutMs: Long = 8_000L): Boolean = withContext(Dispatchers.IO) {
        var polls = 0
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            delay(500)
            polls++
            val state = status(device)?.state ?: return@withContext true
            when (state) {
                "PLAYING", "PAUSED_PLAYBACK" -> return@withContext true
                // Some renderers show STOPPED for a moment while they connect: only a stop that stays counts.
                "STOPPED", "NO_MEDIA_PRESENT" -> if (polls >= 6) return@withContext false
            }
        }
        // Still connecting (TRANSITIONING) after the time: leave it to the renderer.
        status(device)?.state.let { it != "STOPPED" && it != "NO_MEDIA_PRESENT" }
    }

    /** The MIME type to announce for a network [url] when the phone does not relay it. */
    fun mimeFor(url: String, audio: Boolean): String = CastMediaServer.mimeForUrl(url, audio)

    @Volatile
    private var lastFault = ""

    private fun logFailure(device: CastDevice, step: String, url: String, mime: String) {
        com.rosenii.player.AppLog.playback(
            "Cast failed: ${device.name}",
            "step: $step\nfault: $lastFault\nmime: $mime\nurl: ${com.rosenii.player.AppLog.redact(url)}",
        )
    }

    /** Pauses the device's current item. */
    suspend fun pause(device: CastDevice): Boolean = withContext(Dispatchers.IO) {
        runCatching { soap(device.controlUrl, "Pause", "<InstanceID>0</InstanceID>") }.getOrDefault(false)
    }

    /** Resumes the device's current item. */
    suspend fun resume(device: CastDevice): Boolean = withContext(Dispatchers.IO) {
        runCatching { soap(device.controlUrl, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>") }.getOrDefault(false)
    }

    /** Stops the device's playback (used when the stream is handed back to this phone). */
    suspend fun stop(device: CastDevice): Boolean = withContext(Dispatchers.IO) {
        runCatching { soap(device.controlUrl, "Stop", "<InstanceID>0</InstanceID>") }.getOrDefault(false)
    }

    /** Jumps the device to [positionMs] of the current item. */
    suspend fun seek(device: CastDevice, positionMs: Long): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            soap(
                device.controlUrl,
                "Seek",
                "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>${formatTime(positionMs)}</Target>",
            )
        }.getOrDefault(false)
    }

    /** What the device is doing right now: its state and its position in the current item. Null when it did not answer. */
    data class RemoteStatus(
        /** AVTransport state, e.g. PLAYING, PAUSED_PLAYBACK, STOPPED, TRANSITIONING, NO_MEDIA_PRESENT. */
        val state: String,
        val positionMs: Long,
        /** 0 when the device does not report it. */
        val durationMs: Long,
    )

    suspend fun status(device: CastDevice): RemoteStatus? = withContext(Dispatchers.IO) {
        runCatching {
            val transport = soapResponse(device.controlUrl, "GetTransportInfo", "<InstanceID>0</InstanceID>") ?: return@runCatching null
            val position = soapResponse(device.controlUrl, "GetPositionInfo", "<InstanceID>0</InstanceID>")
            RemoteStatus(
                state = tag(transport, "CurrentTransportState").orEmpty(),
                positionMs = position?.let { tag(it, "RelTime") }?.let(::parseTime) ?: 0L,
                durationMs = position?.let { tag(it, "TrackDuration") }?.let(::parseTime) ?: 0L,
            )
        }.getOrNull()
    }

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

    /** Reads the device description and keeps only devices that expose an AVTransport service. */
    private fun describe(location: String): CastDevice? {
        val xml = httpGet(location)
        val serviceBlock = Regex("<service>(.*?)</service>", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml)
            .map { it.groupValues[1] }
            .firstOrNull { it.contains("AVTransport", ignoreCase = true) && it.contains("controlURL") }
            ?: return null
        val control = tag(serviceBlock, "controlURL") ?: return null
        val name = tag(xml, "friendlyName") ?: return null
        val model = tag(xml, "modelName").orEmpty()
        val base = tag(xml, "URLBase")?.takeIf { it.startsWith("http") } ?: location
        val controlUrl = URL(URL(base), control).toString()
        val udn = tag(xml, "UDN") ?: location
        return CastDevice(id = udn, name = xmlUnescape(name), model = xmlUnescape(model), controlUrl = controlUrl)
    }

    private fun tag(xml: String, name: String): String? =
        Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    private fun soap(controlUrl: String, action: String, arguments: String): Boolean =
        soapResponse(controlUrl, action, arguments) != null

    /** Posts one AVTransport action; returns the response body on a 2xx answer, null otherwise. */
    private fun soapResponse(controlUrl: String, action: String, arguments: String): String? {
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>" +
            "<u:$action xmlns:u=\"$SERVICE_AVTRANSPORT\">$arguments</u:$action></s:Body></s:Envelope>"
        val conn = URL(controlUrl).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = HTTP_TIMEOUT_MS
            conn.readTimeout = HTTP_TIMEOUT_MS
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            conn.setRequestProperty("SOAPAction", "\"$SERVICE_AVTRANSPORT#$action\"")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) {
                val fault = runCatching { conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } }.getOrNull().orEmpty()
                lastFault = "$action HTTP ${conn.responseCode} ${tag(fault, "errorCode").orEmpty()} ${tag(fault, "errorDescription").orEmpty()}".trim()
                return null
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d:%02d".format(total / 3600, total / 60 % 60, total % 60)
    }

    /** "H:MM:SS(.fff)" -> milliseconds; "NOT_IMPLEMENTED" and the like -> null. */
    private fun parseTime(text: String): Long? {
        val parts = text.trim().substringBefore('.').split(':')
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val sec = parts[2].toLongOrNull() ?: return null
        return ((h * 60 + m) * 60 + sec) * 1000
    }

    private fun didl(url: String, title: String, mime: String, audio: Boolean = false): String =
        "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>${xmlEscape(title.ifBlank { if (audio) "Audio" else "Video" })}</dc:title>" +
            "<upnp:class>${if (audio) "object.item.audioItem.musicTrack" else "object.item.videoItem"}</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mime:${protocolFeatures(mime)}\">${xmlEscape(url)}</res></item></DIDL-Lite>"

    /** The fourth field of protocolInfo: streams (HLS) cannot be sought by byte range, files can. */
    private fun protocolFeatures(mime: String): String {
        val seekable = !mime.contains("mpegurl", ignoreCase = true)
        return "DLNA.ORG_OP=${if (seekable) "01" else "00"};DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
    }

    private fun xmlEscape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    private fun xmlUnescape(text: String): String =
        text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}
