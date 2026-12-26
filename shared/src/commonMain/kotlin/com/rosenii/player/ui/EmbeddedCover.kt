package com.rosenii.player.ui

// The cover picture stored inside audio files: FLAC PICTURE blocks and ID3v2 APIC / PIC frames. Plain Kotlin like
// EmbeddedLyrics.kt; the platform supplies the bytes and decodes the picture.

private const val MAX_COVER_TAG_BYTES = 16 * 1024 * 1024
private const val FRONT_COVER = 3

private class Cover(val type: Int, val data: ByteArray)

/** The encoded picture (JPEG, PNG...) of the file's front cover, else its first picture, else null. */
fun readEmbeddedCover(input: LyricsByteSource): ByteArray? {
    val magic = ByteArray(4)
    if (!input.readFully(magic)) return null
    return when {
        magic.decodeToString() == "fLaC" -> flacCover(input)
        magic.decodeToString(0, 3) == "ID3" -> id3Cover(input, magic[3].toInt() and 0xFF)
        else -> null
    }
}

private fun ByteArray.uint(from: Int, count: Int, bits: Int = 8): Int {
    var value = 0
    for (i in from until from + count) value = (value shl bits) or (this[i].toInt() and ((1 shl bits) - 1))
    return value
}

private fun flacCover(input: LyricsByteSource): ByteArray? {
    val head = ByteArray(4)
    var first: ByteArray? = null
    while (input.readFully(head)) {
        val length = head.uint(1, 3)
        if ((head[0].toInt() and 0x7F) == 6 && length <= MAX_COVER_TAG_BYTES) {
            val block = ByteArray(length)
            if (!input.readFully(block)) break
            val cover = flacPicture(block)
            if (cover != null) {
                if (cover.type == FRONT_COVER) return cover.data
                if (first == null) first = cover.data
            }
        } else if (!input.skip(length)) {
            break
        }
        if ((head[0].toInt() and 0x80) != 0) break
    }
    return first
}

// type, MIME length + text, description length + text, width, height, depth, colours, data length + data.
private fun flacPicture(block: ByteArray): Cover? = runCatching {
    val type = block.uint(0, 4)
    var at = 8 + block.uint(4, 4)
    at += 4 + block.uint(at, 4) + 16
    val length = block.uint(at, 4)
    Cover(type, block.copyOfRange(at + 4, at + 4 + length))
}.getOrNull()

private fun id3Cover(input: LyricsByteSource, major: Int): ByteArray? {
    // The rest of the 10 byte header: revision, flags, sync-safe size.
    val rest = ByteArray(6)
    if (!input.readFully(rest) || major !in 2..4) return null
    val flags = rest[1].toInt() and 0xFF
    val size = rest.uint(2, 4, bits = 7)
    if (size <= 0 || size > MAX_COVER_TAG_BYTES) return null
    var body = ByteArray(size)
    if (!input.readFully(body)) return null
    if ((flags and 0x80) != 0 && major < 4) body = removeUnsynchronisation(body)

    val idLength = if (major == 2) 3 else 4
    val headerLength = if (major == 2) 6 else 10
    var at = 0
    // An extended header would otherwise be read as a frame.
    if (major > 2 && (flags and 0x40) != 0 && body.size >= 4) {
        at = if (major == 4) body.uint(0, 4, bits = 7) else body.uint(0, 4) + 4
    }
    var first: ByteArray? = null
    while (at >= 0 && at + headerLength <= body.size && body[at].toInt() != 0) {
        val id = body.decodeToString(at, at + idLength)
        val length = when (major) {
            2 -> body.uint(at + 3, 3)
            4 -> body.uint(at + 4, 4, bits = 7)
            else -> body.uint(at + 4, 4)
        }
        val frameFlags = if (major == 4) body[at + 9].toInt() and 0xFF else 0
        at += headerLength
        if (length <= 0 || length > body.size - at) break
        if (id == "APIC" || id == "PIC") {
            var frame = body.copyOfRange(at, at + length)
            if (major == 4 && ((flags and 0x80) != 0 || (frameFlags and 0x02) != 0)) frame = removeUnsynchronisation(frame)
            // A data length indicator precedes the content.
            if ((frameFlags and 0x01) != 0 && frame.size > 4) frame = frame.copyOfRange(4, frame.size)
            val cover = id3Picture(frame, major)
            if (cover != null) {
                if (cover.type == FRONT_COVER) return cover.data
                if (first == null) first = cover.data
            }
        }
        at += length
    }
    return first
}

// encoding, MIME type (PIC: three letters), picture type, description, data.
private fun id3Picture(frame: ByteArray, major: Int): Cover? = runCatching {
    val encoding = frame[0].toInt()
    var at = if (major == 2) {
        4
    } else {
        var end = 1
        while (frame[end].toInt() != 0) end++
        end + 1
    }
    val type = frame[at++].toInt() and 0xFF
    // UTF-16 descriptions end with two zero bytes on a two byte boundary.
    if (encoding == 1 || encoding == 2) {
        while (frame[at].toInt() != 0 || frame[at + 1].toInt() != 0) at += 2
        at += 2
    } else {
        while (frame[at].toInt() != 0) at++
        at++
    }
    Cover(type, frame.copyOfRange(at, frame.size))
}.getOrNull()

/** Drops the zero byte that unsynchronisation inserts after every 0xFF. */
private fun removeUnsynchronisation(data: ByteArray): ByteArray {
    val out = ByteArray(data.size)
    var length = 0
    var previous = 0
    for (byte in data) {
        val value = byte.toInt() and 0xFF
        if (!(previous == 0xFF && value == 0)) out[length++] = byte
        previous = value
    }
    return out.copyOf(length)
}
