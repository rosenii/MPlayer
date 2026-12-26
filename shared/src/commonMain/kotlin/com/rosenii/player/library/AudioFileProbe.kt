package com.rosenii.player.library

import com.rosenii.player.player.PlayerTrack
import com.rosenii.player.ui.AudioQuality

/** Everything the player pages show about a local audio file beyond its basic tags. */
data class AudioProbeInfo(
    val bitDepth: Int = 0,
    val bitrateKbps: Int = 0,
    val quality: AudioQuality? = null,
    val albumArtist: String? = null,
    val released: String? = null,
    val lyricist: String? = null,
    val composer: String? = null,
    val genre: String? = null,
    val sampleRate: Int = 0,
    /** The container or codec is lossless, whatever the file is named. */
    val lossless: Boolean = false,
)

/** What a player engine reports about the audio stream; 0 / empty mean "not known". [bitrate] is bit/s. */
data class AudioFacts(
    val mime: String = "",
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val bitrate: Int = 0,
    val bitDepth: Int = 0,
)

fun PlayerTrack.toAudioFacts() = AudioFacts(
    mime = mimeType.orEmpty(),
    sampleRate = sampleRate,
    channels = channels,
    bitrate = bitrate,
    bitDepth = bitDepth,
)

/** What the song info sheet shows about the stream: size in bytes, bit depth and kbit/s (0 = unknown), tier. */
data class AudioDetails(
    val sizeBytes: Long,
    val bitDepth: Int,
    val bitrateKbps: Int,
    val quality: AudioQuality?,
)

/** Random access to a local file; [read] returns fewer bytes only at the end of the file. */
interface AudioFileSource {
    fun read(offset: Long, length: Int): ByteArray?
}

private val LosslessExtensions = setOf(
    "flac", "wav", "wave", "aif", "aiff", "ape", "wv", "tta", "alac", "dsf", "dff",
)

private val LosslessMimes = setOf(
    "audio/flac", "audio/x-flac", "audio/alac", "audio/raw", "audio/x-wav", "audio/wav",
    "audio/ape", "audio/x-ape", "audio/aiff", "audio/x-aiff",
)

/**
 * Reads the format header and the common text tags of a local audio file. It deliberately only reads a few
 * header/tag blocks, so a 100 MB FLAC is not loaded into memory just to show its SQ/HR badge or bit depth.
 */
object AudioFileProbe {
    private const val MAX_TAG_BYTES = 4 * 1024 * 1024
    private const val MAX_BLOCK_BYTES = 1024 * 1024

    fun probe(source: AudioFileSource, fileName: String, sizeBytes: Long, durationMs: Long): AudioProbeInfo {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        val head = source.read(0, 16) ?: return AudioProbeInfo()
        return when {
            startsWith(head, "fLaC") -> flac(source, extension, sizeBytes, durationMs)
            startsWith(head, "RIFF") && ascii(head, 8, 4) == "WAVE" -> wav(source, extension, sizeBytes, durationMs)
            startsWith(head, "FORM") && ascii(head, 8, 4) in setOf("AIFF", "AIFC") -> aiff(source, extension, sizeBytes, durationMs)
            startsWith(head, "ID3") -> id3(source, extension, sizeBytes, durationMs)
            startsWith(head, "MAC ") -> ape(source, extension, sizeBytes, durationMs)
            startsWith(head, "DSD ") -> dsf(source, extension, sizeBytes, durationMs)
            ascii(head, 4, 4) == "ftyp" -> mp4(source, extension, sizeBytes, durationMs)
            else -> finish(extension, sizeBytes, durationMs, 0, 0, 0)
        }
    }

    /**
     * Joins what the player says about the playing stream ([player], also covers network streams) with what was
     * read from the local file ([file], null for streams). The player wins where it knows a value.
     */
    fun details(
        file: AudioProbeInfo?,
        player: AudioFacts?,
        fileName: String,
        sizeBytes: Long,
        durationMs: Long,
    ): AudioDetails {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        val mime = player?.mime.orEmpty()
        val lossless = file?.lossless == true || mime in LosslessMimes ||
            (extension in LosslessExtensions && mime != "audio/mp4a-latm")
        val bitDepth = player?.bitDepth?.takeIf { it > 0 } ?: file?.bitDepth ?: 0
        val sampleRate = player?.sampleRate?.takeIf { it > 0 } ?: file?.sampleRate ?: 0
        val kbps = player?.bitrate?.takeIf { it > 0 }?.let { it / 1000 }
            ?: file?.bitrateKbps?.takeIf { it > 0 }
            ?: averageKbps(sizeBytes, durationMs)
        return AudioDetails(sizeBytes, bitDepth, kbps, tier(lossless, bitDepth, sampleRate, kbps))
    }

    /** Hi-Res needs both 24 bit or more and 96 kHz or more; a lossy file counts from 256 kbit/s. */
    private fun tier(lossless: Boolean, bitDepth: Int, sampleRate: Int, kbps: Int): AudioQuality? = when {
        lossless -> if (bitDepth >= 24 && sampleRate >= 96_000) AudioQuality.HR else AudioQuality.SQ
        kbps >= 256 -> AudioQuality.HQ
        else -> null
    }

    /** [start] is where the "fLaC" marker sits: 0, or behind an ID3 tag. */
    private fun flac(
        source: AudioFileSource,
        extension: String,
        sizeBytes: Long,
        durationMs: Long,
        start: Long = 0L,
    ): AudioProbeInfo {
        var sampleRate = 0
        var bitDepth = 0
        val tags = LinkedHashMap<String, String>()
        var offset = start + 4
        var blocks = 0
        while (blocks++ < 64) {
            val h = source.read(offset, 4) ?: break
            if (h.size < 4) break
            val last = (h[0].toInt() and 0x80) != 0
            val type = h[0].toInt() and 0x7f
            val length = ((h[1].toInt() and 0xFF) shl 16) or
                ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
            offset += 4
            when (type) {
                0 -> {
                    val d = source.read(offset, minOf(length, 34)) ?: break
                    if (d.size >= 18) {
                        sampleRate = ((d[10].toInt() and 0xFF) shl 12) or
                            ((d[11].toInt() and 0xFF) shl 4) or
                            ((d[12].toInt() and 0xFF) ushr 4)
                        bitDepth = (((d[12].toInt() and 0x01) shl 4) or
                            ((d[13].toInt() and 0xFF) ushr 4)) + 1
                    }
                }
                4 -> {
                    val d = source.read(offset, minOf(length, MAX_BLOCK_BYTES)) ?: break
                    parseVorbisComments(d, tags)
                }
            }
            if (last) break
            offset += length.toLong()
        }
        val kbps = averageKbps(sizeBytes, durationMs)
        return finish(extension, sizeBytes, durationMs, bitDepth, sampleRate, kbps, tags, lossless = true)
    }

    private fun wav(source: AudioFileSource, extension: String, sizeBytes: Long, durationMs: Long): AudioProbeInfo {
        var offset = 12L
        var bitDepth = 0
        var sampleRate = 0
        var headerKbps = 0
        var chunks = 0
        while (chunks++ < 128) {
            val h = source.read(offset, 8) ?: break
            if (h.size < 8) break
            val id = ascii(h, 0, 4)
            val length = le32(h, 4)
            offset += 8
            if (id == "fmt ") {
                val d = source.read(offset, minOf(length, 16)) ?: break
                if (d.size >= 16) {
                    sampleRate = le32(d, 4)
                    val byteRate = le32(d, 8)
                    bitDepth = le16(d, 14)
                    if (byteRate > 0) headerKbps = byteRate * 8 / 1000
                }
            } else if (id == "data") {
                break
            }
            offset += length.toLong() + (length and 1).toLong()
        }
        if (headerKbps == 0) headerKbps = averageKbps(sizeBytes, durationMs)
        return finish(extension, sizeBytes, durationMs, bitDepth, sampleRate, headerKbps, lossless = true)
    }

    private fun aiff(source: AudioFileSource, extension: String, sizeBytes: Long, durationMs: Long): AudioProbeInfo {
        var offset = 12L
        var bitDepth = 0
        var sampleRate = 0.0
        var chunks = 0
        while (chunks++ < 128) {
            val h = source.read(offset, 8) ?: break
            if (h.size < 8) break
            val id = ascii(h, 0, 4)
            val length = be32(h, 4)
            offset += 8
            if (id == "COMM") {
                val d = source.read(offset, minOf(length, 18)) ?: break
                if (d.size >= 18) {
                    bitDepth = be16(d, 6)
                    sampleRate = extended80(d, 8)
                }
            } else if (id == "SSND") {
                break
            }
            offset += length.toLong() + (length and 1).toLong()
        }
        val kbps = averageKbps(sizeBytes, durationMs)
        return finish(extension, sizeBytes, durationMs, bitDepth, sampleRate.toInt(), kbps, lossless = true)
    }

    private fun id3(source: AudioFileSource, extension: String, sizeBytes: Long, durationMs: Long): AudioProbeInfo {
        val tags = LinkedHashMap<String, String>()
        var tagBytes = 0L
        val header = source.read(0, 10)
        if (header != null && header.size >= 10) {
            val version = header[3].toInt() and 0xFF
            val size = syncsafe(header, 6)
            if (size > 0) {
                tagBytes = 10L + size
                val body = source.read(10, minOf(size, MAX_TAG_BYTES))
                if (body != null) parseId3Frames(body, version, tags)
            }
        }
        // Some FLAC files carry an ID3 tag in front of the stream; the audio facts are behind it.
        val after = if (tagBytes > 0L) source.read(tagBytes, 4) else null
        if (after != null && startsWith(after, "fLaC")) {
            val info = flac(source, extension, sizeBytes, durationMs, tagBytes)
            return info.copy(
                albumArtist = info.albumArtist ?: tags["ALBUMARTIST"],
                released = info.released ?: tags["TDRC"],
                lyricist = info.lyricist ?: tags["LYRICIST"],
                composer = info.composer ?: tags["COMPOSER"],
                genre = info.genre ?: tags["GENRE"],
            )
        }
        // An embedded cover must not count towards the bitrate (rounded, so a small tag changes nothing).
        val audioBytes = (sizeBytes - tagBytes).coerceAtLeast(0L)
        val kbps = if (audioBytes > 0L && durationMs > 0L) ((audioBytes * 8L + durationMs / 2) / durationMs).toInt() else 0
        return finish(extension, sizeBytes, durationMs, 0, 0, kbps, tags)
    }

    /** Monkey's Audio: the header moved behind a descriptor with version 3.98. */
    private fun ape(source: AudioFileSource, extension: String, sizeBytes: Long, durationMs: Long): AudioProbeInfo {
        var bitDepth = 0
        var sampleRate = 0
        val start = source.read(0, 16)
        if (start != null && start.size >= 16) {
            if (le16(start, 4) >= 3980) {
                val d = source.read(le32(start, 8).toLong(), 24)
                if (d != null && d.size >= 24) {
                    bitDepth = le16(d, 16)
                    sampleRate = le32(d, 20)
                }
            } else {
                val flags = le16(start, 8)
                bitDepth = when {
                    flags and 1 != 0 -> 8
                    flags and 8 != 0 -> 24
                    else -> 16
                }
                sampleRate = le32(start, 12)
            }
        }
        return finish(
            extension, sizeBytes, durationMs, bitDepth, sampleRate, averageKbps(sizeBytes, durationMs), lossless = true,
        )
    }

    /** DSD Stream File: a 28 byte "DSD " chunk, then "fmt ". */
    private fun dsf(source: AudioFileSource, extension: String, sizeBytes: Long, durationMs: Long): AudioProbeInfo {
        val d = source.read(28, 36)
        val valid = d != null && d.size >= 36 && ascii(d, 0, 4) == "fmt "
        val sampleRate = if (valid) le32(d!!, 28) else 0
        val bitDepth = if (valid) le32(d!!, 32) else 0
        return finish(
            extension, sizeBytes, durationMs, bitDepth, sampleRate, averageKbps(sizeBytes, durationMs), lossless = true,
        )
    }

    /**
     * MP4 / M4A: the extension does not say whether the audio is AAC or Apple Lossless, the sample description does.
     * An ALAC track counts as lossless; for AAC the track's own average bitrate is used when it is written down,
     * so that an embedded cover does not count towards it.
     */
    private fun mp4(source: AudioFileSource, extension: String, sizeBytes: Long, durationMs: Long): AudioProbeInfo {
        val description = sampleDescription(source, 0L, Long.MAX_VALUE, 0)
        val cookie = description?.let(::alacCookie)
        val kbps = averageKbps(sizeBytes, durationMs)
        return if (cookie == null) {
            val declared = description?.let(::esdsBitrate)?.let { (it + 500) / 1000 } ?: 0
            finish(extension, sizeBytes, durationMs, 0, 0, declared)
        } else {
            // ALACSpecificConfig: bit depth at byte 5, sample rate in the last four of its 24 bytes.
            finish(extension, sizeBytes, durationMs, u8(cookie, 5), be32(cookie, 20), kbps, lossless = true)
        }
    }

    /** Walks moov/trak/mdia/minf/stbl and returns the body of the first audio "stsd" box. */
    private fun sampleDescription(source: AudioFileSource, from: Long, to: Long, depth: Int): ByteArray? {
        var offset = from
        var boxes = 0
        while (boxes++ < 256 && offset + 8 <= to) {
            val h = source.read(offset, 16) ?: return null
            if (h.size < 8) return null
            var size = be32(h, 0).toLong() and 0xFFFFFFFFL
            var header = 8
            if (size == 1L) {
                if (h.size < 16) return null
                size = (be32(h, 8).toLong() shl 32) or (be32(h, 12).toLong() and 0xFFFFFFFFL)
                header = 16
            } else if (size == 0L) {
                size = to - offset
            }
            if (size < header || size > to - offset) return null
            val end = offset + size
            when (ascii(h, 4, 4)) {
                "moov", "trak", "mdia", "minf", "stbl" ->
                    if (depth < 8) sampleDescription(source, offset + header, end, depth + 1)?.let { return it }

                "stsd" -> {
                    val d = source.read(offset + header, minOf(size - header, 4096L).toInt()) ?: return null
                    // A video track has its own "stsd": keep looking for the audio one.
                    if (ascii(d, 12, 4) == "mp4a" || ascii(d, 12, 4) == "alac") return d
                }
            }
            offset = end
        }
        return null
    }

    /** The configuration is a 36 byte "alac" box inside the "alac" sample entry. */
    private fun alacCookie(d: ByteArray): ByteArray? {
        for (i in 0..d.size - 36) {
            if (be32(d, i) == 36 && ascii(d, i + 4, 4) == "alac") return d.copyOfRange(i + 12, i + 36)
        }
        return null
    }

    /** avgBitrate (bit/s) of the decoder configuration inside an AAC track's "esds" box; null when absent or 0. */
    private fun esdsBitrate(d: ByteArray): Int? {
        val box = (0..d.size - 4).firstOrNull { ascii(d, it, 4) == "esds" } ?: return null
        var pos = box + 8 // type, version and flags
        // A descriptor is a tag byte, a length of up to four bytes (high bit = more), then its body.
        fun enter(tag: Int): Boolean {
            if (u8(d, pos) != tag) return false
            pos++
            var bytes = 0
            while (bytes++ < 4 && u8(d, pos) and 0x80 != 0) pos++
            pos++
            return true
        }
        if (!enter(0x03)) return null
        val flags = u8(d, pos + 2)
        pos += 3
        if (flags and 0x80 != 0) pos += 2
        if (flags and 0x40 != 0) pos += 1 + u8(d, pos)
        if (flags and 0x20 != 0) pos += 2
        if (!enter(0x04) || pos + 13 > d.size) return null
        return be32(d, pos + 9).takeIf { it > 0 }
    }

    private fun finish(
        extension: String,
        sizeBytes: Long,
        durationMs: Long,
        bitDepth: Int,
        sampleRate: Int,
        headerKbps: Int,
        tags: Map<String, String> = emptyMap(),
        lossless: Boolean = extension in LosslessExtensions,
    ): AudioProbeInfo {
        val average = averageKbps(sizeBytes, durationMs)
        val bitrateKbps = headerKbps.takeIf { it > 0 } ?: average
        fun tag(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { tags[it]?.takeIf(String::isNotBlank) }
        return AudioProbeInfo(
            bitDepth = bitDepth,
            bitrateKbps = bitrateKbps,
            quality = tier(lossless, bitDepth, sampleRate, bitrateKbps),
            albumArtist = tag("ALBUMARTIST", "ALBUM ARTIST"),
            released = tag("DATE", "YEAR", "TDRC", "TYER", "TORY"),
            lyricist = tag("LYRICIST", "TEXT", "TXT"),
            composer = tag("COMPOSER", "TCOM", "TCM"),
            genre = tag("GENRE", "TCON", "TCO"),
            sampleRate = sampleRate,
            lossless = lossless,
        )
    }

    private fun averageKbps(sizeBytes: Long, durationMs: Long): Int =
        if (sizeBytes > 0L && durationMs > 0L) (sizeBytes * 8L / durationMs).toInt() else 0

    private fun parseId3Frames(body: ByteArray, version: Int, out: MutableMap<String, String>) {
        var pos = 0
        while (pos + 6 <= body.size) {
            val id: String
            val size: Int
            val headerLen: Int
            if (version == 2) {
                id = ascii(body, pos, 3)
                size = ((body[pos + 3].toInt() and 0xFF) shl 16) or
                    ((body[pos + 4].toInt() and 0xFF) shl 8) or (body[pos + 5].toInt() and 0xFF)
                headerLen = 6
            } else {
                id = ascii(body, pos, 4)
                val rawSize = be32(body, pos + 4)
                size = if (version >= 4) syncsafe(body, pos + 4) else rawSize
                headerLen = 10
            }
            if (id.isEmpty() || id[0] !in 'A'..'Z' || size <= 0) break
            val start = pos + headerLen
            val end = (start + size).coerceAtMost(body.size)
            if (start >= end) break
            val key = when (id) {
                "TPE2", "TP2" -> "ALBUMARTIST"
                "TDRC", "TYER", "TYE", "TORY", "TOR" -> "TDRC"
                "TEXT", "TXT" -> "LYRICIST"
                "TCOM", "TCM" -> "COMPOSER"
                "TCON", "TCO" -> "GENRE"
                else -> null
            }
            if (key != null) {
                decodeId3Text(body, start, end)?.let { out[key] = it }
            }
            pos = start + size
        }
    }

    private fun decodeId3Text(body: ByteArray, start: Int, end: Int): String? {
        if (start >= end) return null
        val encoding = body[start].toInt() and 0xFF
        val data = body.copyOfRange(start + 1, end)
        if (data.isEmpty()) return null
        val text = when (encoding) {
            0 -> data.map { (it.toInt() and 0xFF).toChar() }.joinToString("")
            1 -> {
                var offset = 0
                val bigEndian = if (data.size >= 2 && (data[0].toInt() and 0xFF) == 0xFE && (data[1].toInt() and 0xFF) == 0xFF) {
                    offset = 2
                    true
                } else if (data.size >= 2 && (data[0].toInt() and 0xFF) == 0xFF && (data[1].toInt() and 0xFF) == 0xFE) {
                    offset = 2
                    false
                } else {
                    false
                }
                decodeUtf16(data, offset, bigEndian)
            }
            2 -> decodeUtf16(data, 0, true)
            3 -> data.decodeToString()
            else -> null
        } ?: return null
        return cleanTagText(text)
    }

    private fun decodeUtf16(data: ByteArray, start: Int, bigEndian: Boolean): String {
        val chars = StringBuilder()
        var i = start
        while (i + 1 < data.size) {
            val hi = if (bigEndian) data[i].toInt() and 0xFF else data[i + 1].toInt() and 0xFF
            val lo = if (bigEndian) data[i + 1].toInt() and 0xFF else data[i].toInt() and 0xFF
            val code = (hi shl 8) or lo
            if (code == 0) break
            chars.append(code.toChar())
            i += 2
        }
        return chars.toString()
    }

    private fun parseVorbisComments(data: ByteArray, out: MutableMap<String, String>) {
        if (data.size < 8) return
        var pos = 0
        val vendorLen = le32(data, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen > data.size) return
        pos += vendorLen
        if (pos + 4 > data.size) return
        val count = le32(data, pos)
        pos += 4
        var i = 0
        while (i < count && pos + 4 <= data.size) {
            val len = le32(data, pos)
            pos += 4
            if (len < 0 || pos + len > data.size) break
            val entry = data.copyOfRange(pos, pos + len).decodeToString()
            pos += len
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).trim().uppercase()
                val value = cleanTagText(entry.substring(eq + 1))
                if (value.isNotEmpty() && key !in out) out[key] = value
            }
            i++
        }
    }

    private fun cleanTagText(text: String): String =
        text.substringBefore('\u0000').trim().takeIf { it.isNotEmpty() }.orEmpty()

    private fun startsWith(bytes: ByteArray, text: String): Boolean {
        if (bytes.size < text.length) return false
        for (i in text.indices) if ((bytes[i].toInt() and 0xFF).toChar() != text[i]) return false
        return true
    }

    private fun ascii(bytes: ByteArray, offset: Int, length: Int): String {
        if (offset < 0 || length <= 0 || offset + length > bytes.size) return ""
        return buildString(length) {
            for (i in 0 until length) append((bytes[offset + i].toInt() and 0xFF).toChar())
        }
    }

    private fun u8(bytes: ByteArray, offset: Int): Int =
        if (offset in bytes.indices) bytes[offset].toInt() and 0xFF else 0

    private fun le16(bytes: ByteArray, offset: Int): Int =
        u8(bytes, offset) or (u8(bytes, offset + 1) shl 8)

    private fun be16(bytes: ByteArray, offset: Int): Int =
        (u8(bytes, offset) shl 8) or u8(bytes, offset + 1)

    private fun le32(bytes: ByteArray, offset: Int): Int =
        u8(bytes, offset) or (u8(bytes, offset + 1) shl 8) or
            (u8(bytes, offset + 2) shl 16) or (u8(bytes, offset + 3) shl 24)

    private fun be32(bytes: ByteArray, offset: Int): Int =
        (u8(bytes, offset) shl 24) or (u8(bytes, offset + 1) shl 16) or
            (u8(bytes, offset + 2) shl 8) or u8(bytes, offset + 3)

    private fun syncsafe(bytes: ByteArray, offset: Int): Int =
        ((u8(bytes, offset) and 0x7F) shl 21) or ((u8(bytes, offset + 1) and 0x7F) shl 14) or
            ((u8(bytes, offset + 2) and 0x7F) shl 7) or (u8(bytes, offset + 3) and 0x7F)

    /** 80-bit IEEE 754 extended float of an AIFF COMM chunk. */
    private fun extended80(bytes: ByteArray, offset: Int): Double {
        if (offset + 10 > bytes.size) return 0.0
        val exponentRaw = be16(bytes, offset)
        val negative = (exponentRaw and 0x8000) != 0
        val exponent = exponentRaw and 0x7FFF
        if (exponent == 0 && bytes.copyOfRange(offset + 2, offset + 10).all { it == 0.toByte() }) return 0.0
        var mantissa = 0L
        for (i in 0 until 8) mantissa = (mantissa shl 8) or u8(bytes, offset + 2 + i).toLong()
        val value = mantissa.toDouble() * 2.0.pow(exponent - 16383 - 63)
        return if (negative) -value else value
    }

    private fun Double.pow(exp: Int): Double = when {
        exp >= 0 -> {
            var result = 1.0
            repeat(exp) { result *= 2.0 }
            result
        }
        else -> {
            var result = 1.0
            repeat(-exp) { result /= 2.0 }
            result
        }
    }
}
