package com.rosenii.player.desktop

import java.io.File
import java.io.RandomAccessFile

internal data class AudioTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
)

private const val MAX_BLOCK = 4 * 1024 * 1024

/**
 * Title, artist, album and length from the headers of an MP3, FLAC, MP4/M4A or WAV file; nothing for other formats
 * or a damaged file. Only header blocks are read.
 */
internal fun readAudioTags(file: File): AudioTags = runCatching {
    RandomAccessFile(file, "r").use { input ->
        val head = input.bytes(0, 12)
        when {
            head.size < 12 -> AudioTags()
            head.text(0, 4) == "fLaC" -> flac(input, 0)
            head.text(0, 3) == "ID3" -> id3(input)
            head.text(4, 4) == "ftyp" -> mp4(input)
            head.text(0, 4) == "RIFF" && head.text(8, 4) == "WAVE" -> wav(input)
            file.extension.equals("mp3", ignoreCase = true) -> AudioTags(durationMs = mp3Duration(input, 0))
            else -> AudioTags()
        }
    }
}.getOrDefault(AudioTags())

private fun RandomAccessFile.bytes(offset: Long, count: Int): ByteArray {
    if (offset >= length() || count <= 0) return ByteArray(0)
    seek(offset)
    return ByteArray(minOf(count.toLong(), length() - offset).toInt()).also { readFully(it) }
}

private fun ByteArray.text(from: Int, count: Int) =
    if (from + count <= size) String(this, from, count, Charsets.ISO_8859_1) else ""

private fun ByteArray.u(at: Int) = this[at].toInt() and 0xFF
private fun ByteArray.be(at: Int, count: Int = 4): Long = (at until at + count).fold(0L) { value, i -> (value shl 8) or u(i).toLong() }
private fun ByteArray.le(at: Int, count: Int = 4): Long = (at + count - 1 downTo at).fold(0L) { value, i -> (value shl 8) or u(i).toLong() }
private fun ByteArray.syncsafe(at: Int): Long = (at until at + 4).fold(0L) { value, i -> (value shl 7) or (u(i) and 0x7F).toLong() }

private fun String.clean(): String? = substringBefore('\u0000').trim().ifEmpty { null }

private fun id3(input: RandomAccessFile): AudioTags {
    val header = input.bytes(0, 10)
    val version = header.u(3)
    val size = header.syncsafe(6)
    val body = input.bytes(10, minOf(size, MAX_BLOCK.toLong()).toInt())
    val frames = HashMap<String, String>()
    val idLength = if (version == 2) 3 else 4
    val headerLength = if (version == 2) 6 else 10
    var at = 0
    while (at + headerLength <= body.size) {
        val id = body.text(at, idLength)
        if (id[0] !in 'A'..'Z') break
        val length = when (version) {
            2 -> body.be(at + 3, 3)
            3 -> body.be(at + 4)
            else -> body.syncsafe(at + 4)
        }
        val start = at + headerLength
        if (length <= 0 || start + length > body.size) break
        if (id.startsWith("T")) {
            val data = body.copyOfRange(start + 1, start + length.toInt())
            val charset = when (body.u(start)) {
                1 -> Charsets.UTF_16
                2 -> Charsets.UTF_16BE
                3 -> Charsets.UTF_8
                // Old Chinese taggers put GBK where the standard says Latin-1.
                else -> if (data.any { it < 0 }) charset("GB18030") else Charsets.ISO_8859_1
            }
            String(data, charset).clean()?.let { frames[id] = it }
        }
        at = start + length.toInt()
    }
    val end = 10 + size
    if (input.bytes(end, 4).text(0, 4) == "fLaC") return flac(input, end)
    return AudioTags(
        title = frames["TIT2"] ?: frames["TT2"],
        artist = frames["TPE1"] ?: frames["TP1"],
        album = frames["TALB"] ?: frames["TAL"],
        durationMs = mp3Duration(input, end),
    )
}

private val bitrates1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
private val bitrates2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)

/** From the Xing/Info frame count when there is one, else from the bitrate of the first frame (constant bitrate). */
private fun mp3Duration(input: RandomAccessFile, start: Long): Long {
    val data = input.bytes(start, 64 * 1024)
    for (i in 0..data.size - 4) {
        if (data.u(i) != 0xFF || data.u(i + 1) and 0xE0 != 0xE0) continue
        val version = (data.u(i + 1) shr 3) and 3
        val layer = (data.u(i + 1) shr 1) and 3
        val rateIndex = (data.u(i + 2) shr 2) and 3
        if (version == 1 || layer != 1 || rateIndex == 3) continue
        val mpeg1 = version == 3
        val bitrate = (if (mpeg1) bitrates1 else bitrates2)[data.u(i + 2) shr 4]
        if (bitrate == 0) continue
        val rate = intArrayOf(44100, 48000, 32000)[rateIndex] / when (version) { 3 -> 1; 2 -> 2; else -> 4 }
        val samples = if (mpeg1) 1152 else 576
        val mono = data.u(i + 3) shr 6 == 3
        val xing = i + 4 + if (mpeg1) { if (mono) 17 else 32 } else { if (mono) 9 else 17 }
        val tag = data.text(xing, 4)
        if ((tag == "Xing" || tag == "Info") && xing + 12 <= data.size && data.u(xing + 7) and 1 == 1) {
            return data.be(xing + 8) * samples * 1000 / rate
        }
        return (input.length() - start - i) * 8 / bitrate
    }
    return 0
}

private fun flac(input: RandomAccessFile, start: Long): AudioTags {
    var at = start + 4
    var duration = 0L
    val comments = HashMap<String, String>()
    for (block in 0 until 64) {
        val header = input.bytes(at, 4)
        if (header.size < 4) break
        val type = header.u(0) and 0x7F
        val length = header.be(1, 3).toInt()
        at += 4
        if (type == 0) {
            val info = input.bytes(at, 34)
            val rate = info.be(10, 3) shr 4
            val total = info.be(13, 5) and 0xFFFFFFFFFL
            if (rate > 0) duration = total * 1000 / rate
        } else if (type == 4 && length <= MAX_BLOCK) {
            val data = input.bytes(at, length)
            var p = 4 + data.le(0).toInt()
            val count = data.le(p)
            p += 4
            var i = 0
            while (i++ < count && p + 4 <= data.size) {
                val n = data.le(p).toInt()
                p += 4
                if (n < 0 || n > data.size - p) break
                val entry = String(data, p, n, Charsets.UTF_8)
                p += n
                entry.substringAfter('=', "").clean()?.let { comments.putIfAbsent(entry.substringBefore('=').uppercase(), it) }
            }
        }
        if (header.u(0) and 0x80 != 0) break
        at += length
    }
    return AudioTags(comments["TITLE"], comments["ARTIST"], comments["ALBUM"], duration)
}

private fun mp4(input: RandomAccessFile): AudioTags {
    var tags = AudioTags()
    fun walk(from: Long, to: Long, depth: Int) {
        var at = from
        var boxes = 0
        while (at + 8 <= to && boxes++ < 256) {
            val header = input.bytes(at, 16)
            var size = header.be(0)
            var skip = 8
            if (size == 1L) {
                size = header.be(8, 8)
                skip = 16
            } else if (size == 0L) {
                size = to - at
            }
            if (size < skip || size > to - at) return
            val body = at + skip
            val end = at + size
            when (val type = header.text(4, 4)) {
                "moov", "udta", "ilst" -> if (depth < 6) walk(body, end, depth + 1)
                // "meta" has four bytes of version and flags before its children.
                "meta" -> if (depth < 6) walk(body + 4, end, depth + 1)
                "mvhd" -> {
                    val data = input.bytes(body, 32)
                    val long = data.u(0) == 1
                    val scale = data.be(if (long) 20 else 12)
                    val duration = if (long) data.be(24, 8) else data.be(16)
                    if (scale > 0) tags = tags.copy(durationMs = duration * 1000 / scale)
                }
                "\u00A9nam", "\u00A9ART", "\u00A9alb" -> {
                    // A "data" box: size, name, type and locale, then UTF-8 text.
                    val data = input.bytes(body, minOf(end - body, 4096L).toInt())
                    if (data.size > 16 && data.text(4, 4) == "data") {
                        val value = String(data, 16, data.size - 16, Charsets.UTF_8).clean()
                        tags = when (type) {
                            "\u00A9nam" -> tags.copy(title = value)
                            "\u00A9ART" -> tags.copy(artist = value)
                            else -> tags.copy(album = value)
                        }
                    }
                }
            }
            at = end
        }
    }
    walk(0, input.length(), 0)
    return tags
}

private fun wav(input: RandomAccessFile): AudioTags {
    var at = 12L
    var byteRate = 0L
    for (chunk in 0 until 128) {
        val header = input.bytes(at, 8)
        if (header.size < 8) break
        val length = header.le(4)
        if (header.text(0, 4) == "fmt ") byteRate = input.bytes(at + 8, 16).le(8)
        if (header.text(0, 4) == "data" && byteRate > 0) {
            return AudioTags(durationMs = minOf(length, input.length() - at - 8) * 1000 / byteRate)
        }
        at += 8 + length + (length and 1)
    }
    return AudioTags()
}
