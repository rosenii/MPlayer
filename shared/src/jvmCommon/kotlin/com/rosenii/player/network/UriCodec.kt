package com.rosenii.player.network

import java.io.ByteArrayOutputStream

// The two parts of android.net.Uri the network code relies on, without Android. The URLs built here are stored in
// history and favourites, so they have to stay character for character what Uri produced.

/** Same as `Uri.encode(segment)`: everything but `A-Za-z0-9_-!.~'()*` is percent-encoded as UTF-8. */
fun encodeUriSegment(segment: String): String = buildString(segment.length) {
    for (byte in segment.toByteArray(Charsets.UTF_8)) {
        val c = (byte.toInt() and 0xFF).toChar()
        if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_-!.~'()*") {
            append(c)
        } else {
            append('%').append(HEX[c.code shr 4]).append(HEX[c.code and 0xF])
        }
    }
}

/** Same as `Uri.decode(text)`: `%XX` is read as UTF-8, `+` stays `+`, a broken escape becomes U+FFFD. */
fun decodeUriText(text: String): String {
    if ('%' !in text) return text
    val out = StringBuilder(text.length)
    val bytes = ByteArrayOutputStream()
    fun flush() {
        if (bytes.size() > 0) {
            out.append(String(bytes.toByteArray(), Charsets.UTF_8))
            bytes.reset()
        }
    }
    var i = 0
    while (i < text.length) {
        if (text[i] != '%') {
            flush()
            out.append(text[i++])
            continue
        }
        val high = text.getOrNull(i + 1)?.let { hexValue(it) } ?: -1
        val low = if (high < 0) -1 else text.getOrNull(i + 2)?.let { hexValue(it) } ?: -1
        if (low < 0) {
            flush()
            out.append('\uFFFD')
            // Skip what was read of the broken escape.
            i += if (high < 0) 2 else 3
        } else {
            bytes.write(high * 16 + low)
            i += 3
        }
    }
    flush()
    return out.toString()
}

private const val HEX = "0123456789ABCDEF"

private fun hexValue(c: Char): Int = when (c) {
    in '0'..'9' -> c - '0'
    in 'a'..'f' -> c - 'a' + 10
    in 'A'..'F' -> c - 'A' + 10
    else -> -1
}
