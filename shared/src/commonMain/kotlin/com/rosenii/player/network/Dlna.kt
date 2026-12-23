package com.rosenii.player.network

import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** A DLNA / UPnP renderer found on the local network (a TV, a box, a speaker ...). */
data class CastDevice(
    val id: String,
    val name: String,
    val model: String,
    /** Absolute URL of the AVTransport control endpoint. */
    val controlUrl: String,
)

/** What a renderer is doing right now. */
data class CastStatus(
    /** AVTransport state, e.g. PLAYING, PAUSED_PLAYBACK, STOPPED, TRANSITIONING, NO_MEDIA_PRESENT. */
    val state: String,
    val positionMs: Long,
    /** 0 when the device does not report it. */
    val durationMs: Long,
)

/** The HTTP client of the platform. Both calls may throw on network errors. */
interface DlnaHttp {
    suspend fun get(url: String): String
    /** Returns the status code and the body (the error body for a fault). */
    suspend fun post(url: String, headers: Map<String, String>, body: String): Pair<Int, String>
}

/** The UPnP AVTransport protocol shared by both platforms; SSDP discovery stays with each platform. */
class DlnaClient(private val http: DlnaHttp) {
    /** The last fault a renderer answered with, for the log. */
    var lastFault = ""
        private set

    /** Reads the device description at [location]; null unless the device exposes AVTransport. */
    suspend fun describe(location: String): CastDevice? {
        val xml = http.get(location)
        val service = Regex("<service>([\\s\\S]*?)</service>")
            .findAll(xml)
            .map { it.groupValues[1] }
            .firstOrNull { it.contains("AVTransport", ignoreCase = true) && it.contains("controlURL") }
            ?: return null
        val control = tag(service, "controlURL") ?: return null
        val name = tag(xml, "friendlyName") ?: return null
        val base = tag(xml, "URLBase")?.takeIf { it.startsWith("http") } ?: location
        return CastDevice(
            id = tag(xml, "UDN") ?: location,
            name = unescape(name),
            model = unescape(tag(xml, "modelName").orEmpty()),
            controlUrl = resolve(base, control),
        )
    }

    /** Hands [url] to the device and starts it. Returns true when the device accepted both calls. */
    suspend fun play(device: CastDevice, url: String, title: String, mime: String, audio: Boolean = false): Boolean {
        suspend fun set(metadata: String) = action(
            device, "SetAVTransportURI",
            "<CurrentURI>${escape(url)}</CurrentURI><CurrentURIMetaData>${escape(metadata)}</CurrentURIMetaData>",
        ) != null
        // Some renderers answer 714 / 716 to metadata they dislike: the bare address is tried once more.
        if (!set(didl(url, title, mime, audio)) && !set("")) return false
        // A renderer that is still loading the address answers Play with 701 (transition): try again shortly.
        repeat(5) { attempt ->
            if (resume(device)) return true
            if (attempt < 4) delay(500)
        }
        return false
    }

    /**
     * After [play] was accepted: waits to see whether the renderer really starts. One that cannot open the address
     * accepts the commands and then drops to STOPPED / NO_MEDIA_PRESENT. True when it plays (or never says).
     */
    suspend fun awaitStarted(device: CastDevice, timeoutMs: Long = 8_000L): Boolean {
        var polls = 0
        val start = TimeSource.Monotonic.markNow()
        while (start.elapsedNow().inWholeMilliseconds < timeoutMs) {
            delay(500)
            polls++
            when (status(device)?.state ?: return true) {
                "PLAYING", "PAUSED_PLAYBACK" -> return true
                // Some renderers show STOPPED for a moment while they connect: only a stop that stays counts.
                "STOPPED", "NO_MEDIA_PRESENT" -> if (polls >= 6) return false
            }
        }
        return status(device)?.state.let { it != "STOPPED" && it != "NO_MEDIA_PRESENT" }
    }

    suspend fun pause(device: CastDevice): Boolean = action(device, "Pause") != null

    suspend fun resume(device: CastDevice): Boolean = action(device, "Play", "<Speed>1</Speed>") != null

    suspend fun stop(device: CastDevice): Boolean = action(device, "Stop") != null

    suspend fun seek(device: CastDevice, positionMs: Long): Boolean =
        action(device, "Seek", "<Unit>REL_TIME</Unit><Target>${formatTime(positionMs)}</Target>") != null

    suspend fun status(device: CastDevice): CastStatus? {
        val transport = action(device, "GetTransportInfo") ?: return null
        val position = action(device, "GetPositionInfo")
        return CastStatus(
            state = tag(transport, "CurrentTransportState").orEmpty(),
            positionMs = position?.let { tag(it, "RelTime") }?.let(::parseTime) ?: 0L,
            durationMs = position?.let { tag(it, "TrackDuration") }?.let(::parseTime) ?: 0L,
        )
    }

    /** Posts one AVTransport action; returns the response body on a 2xx answer, null otherwise. */
    private suspend fun action(device: CastDevice, name: String, arguments: String = ""): String? {
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>" +
            "<u:$name xmlns:u=\"$SERVICE\"><InstanceID>0</InstanceID>$arguments</u:$name></s:Body></s:Envelope>"
        val headers = mapOf("Content-Type" to "text/xml; charset=\"utf-8\"", "SOAPAction" to "\"$SERVICE#$name\"")
        return try {
            val (status, text) = http.post(device.controlUrl, headers, body)
            if (status in 200..299) {
                text
            } else {
                lastFault = "$name HTTP $status ${tag(text, "errorCode").orEmpty()} ${tag(text, "errorDescription").orEmpty()}".trim()
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastFault = "$name ${e.message.orEmpty()}"
            null
        }
    }

    private fun tag(xml: String, name: String): String? =
        Regex("<$name>([\\s\\S]*?)</$name>").find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    private fun resolve(base: String, reference: String): String {
        if (reference.startsWith("http://") || reference.startsWith("https://")) return reference
        val authorityStart = base.indexOf("://") + 3
        val pathStart = base.indexOf('/', authorityStart).let { if (it < 0) base.length else it }
        return when {
            reference.startsWith("/") -> base.substring(0, pathStart) + reference
            pathStart == base.length -> "$base/$reference"
            else -> base.substringBefore('?').substringBeforeLast('/') + "/" + reference
        }
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        fun two(value: Long) = value.toString().padStart(2, '0')
        return "${total / 3600}:${two(total / 60 % 60)}:${two(total % 60)}"
    }

    /** "H:MM:SS(.fff)" -> milliseconds; "NOT_IMPLEMENTED" and the like -> null. */
    private fun parseTime(text: String): Long? {
        val parts = text.trim().substringBefore('.').split(':')
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val s = parts[2].toLongOrNull() ?: return null
        return ((h * 60 + m) * 60 + s) * 1000
    }

    private fun didl(url: String, title: String, mime: String, audio: Boolean): String {
        // Streams (HLS) cannot be sought by byte range, files can.
        val seek = if (mime.contains("mpegurl", ignoreCase = true)) "00" else "01"
        return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>${escape(title.ifBlank { if (audio) "Audio" else "Video" })}</dc:title>" +
            "<upnp:class>${if (audio) "object.item.audioItem.musicTrack" else "object.item.videoItem"}</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mime:DLNA.ORG_OP=$seek;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\">" +
            "${escape(url)}</res></item></DIDL-Lite>"
    }

    private fun escape(text: String) =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    private fun unescape(text: String) =
        text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private companion object {
        const val SERVICE = "urn:schemas-upnp-org:service:AVTransport:1"
    }
}
