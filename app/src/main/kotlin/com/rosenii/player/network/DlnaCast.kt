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
    suspend fun play(device: CastDevice, url: String, title: String, mime: String = "video/*"): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val metadata = didl(url, title, mime)
            val set = soap(
                device.controlUrl,
                "SetAVTransportURI",
                "<InstanceID>0</InstanceID><CurrentURI>${xmlEscape(url)}</CurrentURI>" +
                    "<CurrentURIMetaData>${xmlEscape(metadata)}</CurrentURIMetaData>",
            )
            if (!set) return@runCatching false
            soap(device.controlUrl, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
        }.getOrDefault(false)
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

    private fun soap(controlUrl: String, action: String, arguments: String): Boolean {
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
            return conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun didl(url: String, title: String, mime: String): String =
        "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>${xmlEscape(title.ifBlank { "Video" })}</dc:title>" +
            "<upnp:class>object.item.videoItem</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mime:*\">${xmlEscape(url)}</res></item></DIDL-Lite>"

    private fun xmlEscape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    private fun xmlUnescape(text: String): String =
        text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}
