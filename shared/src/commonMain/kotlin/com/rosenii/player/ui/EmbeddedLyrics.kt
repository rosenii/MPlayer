package com.rosenii.player.ui

// Lyrics stored inside audio files (FLAC Vorbis comments, ID3v2 frames) and the text encodings of lyric
// files. Plain Kotlin, so Android and iOS share it; each platform only supplies the bytes and GB18030.

private const val MAX_ID3_TAG_BYTES = 8 * 1024 * 1024
private const val MAX_FLAC_BLOCK_BYTES = 16 * 1024 * 1024

/** Sequential access to an audio file, so large blocks (cover art) can be skipped without loading them. */
interface LyricsByteSource {
    /** Fills [buffer] completely; false when the file ends first. */
    fun readFully(buffer: ByteArray): Boolean
    fun skip(count: Int): Boolean
}

/** The lyrics text stored in the file's tags, or null. */
fun readEmbeddedLyrics(input: LyricsByteSource): String? {
    val magic = ByteArray(4)
    if (!input.readFully(magic)) return null
    val name = latin1(magic)
    return when {
        name == "fLaC" -> readFlacLyrics(input)
        name.startsWith("ID3") -> readId3Lyrics(input, magic)
        else -> null
    }
}

/** UTF-8 or UTF-16 with a byte order mark, else strict UTF-8, else [gb18030] (older Chinese files). */
fun decodeLyricsText(bytes: ByteArray, gb18030: (ByteArray) -> String?): String {
    fun starts(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
    return when {
        starts(0xEF, 0xBB, 0xBF) -> bytes.decodeToString(3, bytes.size)
        starts(0xFF, 0xFE) -> utf16(bytes, 2, false)
        starts(0xFE, 0xFF) -> utf16(bytes, 2, true)
        else -> runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
            .getOrElse { gb18030(bytes) ?: latin1(bytes) }
    }
}

private fun latin1(bytes: ByteArray): String = CharArray(bytes.size) { (bytes[it].toInt() and 0xFF).toChar() }.concatToString()

private fun utf16(bytes: ByteArray, from: Int, bigEndian: Boolean): String = CharArray((bytes.size - from) / 2) {
    val first = bytes[from + it * 2].toInt() and 0xFF
    val second = bytes[from + it * 2 + 1].toInt() and 0xFF
    (if (bigEndian) (first shl 8) or second else (second shl 8) or first).toChar()
}.concatToString()

/** FLAC stores lyrics in a VORBIS_COMMENT metadata block near the start of the file. */
private fun readFlacLyrics(input: LyricsByteSource): String? {
    val head = ByteArray(4)
    while (input.readFully(head)) {
        val last = (head[0].toInt() and 0x80) != 0
        val type = head[0].toInt() and 0x7F
        val length = ((head[1].toInt() and 0xFF) shl 16) or ((head[2].toInt() and 0xFF) shl 8) or (head[3].toInt() and 0xFF)
        if (length > MAX_FLAC_BLOCK_BYTES) return null
        if (type == 4) {
            val block = ByteArray(length)
            if (!input.readFully(block)) return null
            vorbisLyrics(block)?.let { return it }
        } else if (!input.skip(length)) {
            return null
        }
        if (last) return null
    }
    return null
}

private fun vorbisLyrics(block: ByteArray): String? {
    val vendorLength = readLeUInt(block, 0) ?: return null
    if (vendorLength > block.size.toLong()) return null
    var position = 4 + vendorLength.toInt()
    if (position + 4 > block.size) return null
    val count = readLeUInt(block, position) ?: return null
    position += 4
    var index = 0L
    while (index < count && index < 512L && position + 4 <= block.size) {
        val length = readLeUInt(block, position) ?: return null
        position += 4
        if (length > (block.size - position).toLong()) return null
        val comment = block.decodeToString(position, position + length.toInt())
        position += length.toInt()
        val equals = comment.indexOf('=')
        if (equals > 0) {
            val key = comment.substring(0, equals).trim().uppercase()
            if (key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "LYRIC") {
                val value = comment.substring(equals + 1).replace("\\n", "\n").trim()
                if (value.isNotEmpty()) return value
            }
        }
        index++
    }
    return null
}

/** MP3 / AIFF style ID3v2 tags: USLT (unsynced), SYLT (synced) and lyric TXXX frames. */
private fun readId3Lyrics(input: LyricsByteSource, magic: ByteArray): String? {
    val rest = ByteArray(6)
    if (!input.readFully(rest)) return null
    val header = magic + rest
    val major = header[3].toInt() and 0xFF
    val flags = header[5].toInt() and 0xFF
    val size = syncSafe(header, 6) ?: return null
    if (major !in 2..4 || size <= 0 || size > MAX_ID3_TAG_BYTES) return null
    var body = ByteArray(size)
    if (!input.readFully(body)) return null
    if ((flags and 0x80) != 0) body = unsynchronize(body)
    return if (major == 2) id3v22Lyrics(body) else id3v23Lyrics(body, major == 4)
}

private fun id3v22Lyrics(body: ByteArray): String? {
    var position = 0
    while (position + 6 <= body.size) {
        if (body[position].toInt() == 0) break
        val id = latin1(body.copyOfRange(position, position + 3))
        val size = ((body[position + 3].toInt() and 0xFF) shl 16) or
            ((body[position + 4].toInt() and 0xFF) shl 8) or
            (body[position + 5].toInt() and 0xFF)
        position += 6
        if (size <= 0 || size > body.size - position) break
        val frame = body.copyOfRange(position, position + size)
        position += size
        when (id) {
            "ULT" -> decodeLyricsFrame(frame)?.let { return it }
            "TXX" -> decodeTxxxFrame(frame)?.let { return it }
        }
    }
    return null
}

private fun id3v23Lyrics(body: ByteArray, version4: Boolean): String? {
    var position = 0
    while (position + 10 <= body.size) {
        if (body[position].toInt() == 0) break
        val id = latin1(body.copyOfRange(position, position + 4))
        val size = if (version4) {
            syncSafe(body, position + 4) ?: break
        } else {
            beInt(body, position + 4)?.takeIf { it > 0 } ?: break
        }
        position += 10
        if (size <= 0 || size > body.size - position) break
        val frame = body.copyOfRange(position, position + size)
        position += size
        when (id) {
            "USLT" -> decodeLyricsFrame(frame)?.let { return it }
            "SYLT" -> decodeSyncedLyricsFrame(frame)?.let { return it }
            "TXXX" -> decodeTxxxFrame(frame)?.let { return it }
        }
    }
    return null
}

/** USLT / ULT: encoding, language, content descriptor, then the text. */
private fun decodeLyricsFrame(frame: ByteArray): String? {
    if (frame.size < 5) return null
    val encoding = frame[0].toInt() and 0xFF
    val descriptorEnd = findTerminator(frame, 4, encoding)
    if (descriptorEnd < 0) return null
    val start = descriptorEnd + terminatorSize(encoding)
    if (start >= frame.size) return null
    return decodeString(frame, start, frame.size, encoding).takeIf { it.isNotBlank() }
}

/** TXXX with a lyric description; taggers use LYRICS / UNSYNCEDLYRICS for the same purpose. */
private fun decodeTxxxFrame(frame: ByteArray): String? {
    if (frame.size < 2) return null
    val encoding = frame[0].toInt() and 0xFF
    val descriptionEnd = findTerminator(frame, 1, encoding)
    if (descriptionEnd < 0) return null
    val description = decodeString(frame, 1, descriptionEnd, encoding)
        .replace(" ", "")
        .replace("_", "")
        .uppercase()
    val known = description == "LYRICS" || description == "LYRIC" ||
        description == "UNSYNCEDLYRICS" || description == "SYNCEDLYRICS"
    if (!known) return null
    val start = descriptionEnd + terminatorSize(encoding)
    if (start >= frame.size) return null
    return decodeString(frame, start, frame.size, encoding).takeIf { it.isNotBlank() }
}

/**
 * SYLT: encoding, language, timestamp format, content type, descriptor, then
 * (text, 4 byte timestamp) pairs. Timestamps in MPEG frame units are skipped because they cannot
 * be converted to milliseconds without the audio's frame header.
 */
private fun decodeSyncedLyricsFrame(frame: ByteArray): String? {
    if (frame.size < 7) return null
    val encoding = frame[0].toInt() and 0xFF
    val timestampFormat = frame[4].toInt() and 0xFF
    if (timestampFormat != 2) return null
    val descriptorEnd = findTerminator(frame, 6, encoding)
    if (descriptorEnd < 0) return null
    var position = descriptorEnd + terminatorSize(encoding)
    val builder = StringBuilder()
    while (position < frame.size) {
        val textEnd = findTerminator(frame, position, encoding)
        if (textEnd < 0) break
        val text = decodeString(frame, position, textEnd, encoding)
        val timePosition = textEnd + terminatorSize(encoding)
        val timestamp = beInt(frame, timePosition) ?: break
        position = timePosition + 4
        if (text.isEmpty()) continue
        val timeMs = timestamp.toLong() and 0xFFFFFFFFL
        builder.append('[')
            .append((timeMs / 60_000L).toString().padStart(2, '0'))
            .append(':')
            .append(((timeMs / 1_000L) % 60L).toString().padStart(2, '0'))
            .append('.')
            .append((timeMs % 1_000L).toString().padStart(3, '0'))
            .append(']')
            .append(text)
            .append('\n')
    }
    return builder.toString().ifBlank { null }
}

private fun readLeUInt(bytes: ByteArray, position: Int): Long? {
    if (position < 0 || position + 4 > bytes.size) return null
    return (bytes[position].toLong() and 0xFF) or
        ((bytes[position + 1].toLong() and 0xFF) shl 8) or
        ((bytes[position + 2].toLong() and 0xFF) shl 16) or
        ((bytes[position + 3].toLong() and 0xFF) shl 24)
}

private fun syncSafe(bytes: ByteArray, position: Int): Int? {
    if (position < 0 || position + 4 > bytes.size) return null
    return ((bytes[position].toInt() and 0x7F) shl 21) or
        ((bytes[position + 1].toInt() and 0x7F) shl 14) or
        ((bytes[position + 2].toInt() and 0x7F) shl 7) or
        (bytes[position + 3].toInt() and 0x7F)
}

private fun beInt(bytes: ByteArray, position: Int): Int? {
    if (position < 0 || position + 4 > bytes.size) return null
    return ((bytes[position].toInt() and 0xFF) shl 24) or
        ((bytes[position + 1].toInt() and 0xFF) shl 16) or
        ((bytes[position + 2].toInt() and 0xFF) shl 8) or
        (bytes[position + 3].toInt() and 0xFF)
}

private fun unsynchronize(bytes: ByteArray): ByteArray {
    val output = ByteArray(bytes.size)
    var size = 0
    var index = 0
    while (index < bytes.size) {
        val value = bytes[index].toInt() and 0xFF
        output[size++] = bytes[index]
        index++
        if (value == 0xFF && index < bytes.size && (bytes[index].toInt() and 0xFF) == 0) index++
    }
    return output.copyOf(size)
}

private fun terminatorSize(encoding: Int): Int = if (encoding == 1 || encoding == 2) 2 else 1

/** Index of the first terminator for [encoding], or -1 when the frame is truncated. */
private fun findTerminator(bytes: ByteArray, from: Int, encoding: Int): Int {
    if (from < 0 || from >= bytes.size) return -1
    if (encoding == 1 || encoding == 2) {
        var index = from
        while (index + 1 < bytes.size) {
            if (bytes[index].toInt() == 0 && bytes[index + 1].toInt() == 0) return index
            index += 2
        }
    } else {
        for (index in from until bytes.size) {
            if (bytes[index].toInt() == 0) return index
        }
    }
    return -1
}

private fun decodeString(bytes: ByteArray, start: Int, end: Int, encoding: Int): String {
    if (start < 0 || end <= start || start >= bytes.size) return ""
    val from = start.coerceAtMost(bytes.size)
    val to = end.coerceIn(from, bytes.size)
    if (from >= to) return ""
    val slice = bytes.copyOfRange(from, to)
    val text = when (encoding) {
        // UTF-16 with a byte order mark; big endian without one.
        1 -> if (slice.size >= 2 && slice[0] == 0xFF.toByte() && slice[1] == 0xFE.toByte()) utf16(slice, 2, false) else utf16(slice, 0, true)
        2 -> utf16(slice, 0, true)
        3 -> slice.decodeToString()
        else -> latin1(slice)
    }
    return text.replace("\u0000", "").removePrefix("\uFEFF").trim()
}
