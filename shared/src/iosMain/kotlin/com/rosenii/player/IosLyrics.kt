@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.ui.LyricsByteSource
import com.rosenii.player.ui.decodeLyricsText
import com.rosenii.player.ui.readEmbeddedCover
import com.rosenii.player.ui.readEmbeddedLyrics
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.*
import platform.posix.memcpy

/** NSStringEncoding of GB18030 (CFStringConvertEncodingToNSStringEncoding of kCFStringEncodingGB_18030_2000). */
private const val GB18030_ENCODING: ULong = 0x80000632u

private fun NSData.bytesCopy(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

internal fun decodeIosText(data: NSData): String = decodeLyricsText(data.bytesCopy()) {
    NSString.create(data = data, encoding = GB18030_ENCODING)?.toString()
}

private class FileLyricsSource(private val file: NSFileHandle) : LyricsByteSource {
    override fun readFully(buffer: ByteArray): Boolean {
        val data = file.readDataOfLength(buffer.size.toULong())
        if (data.length.toInt() != buffer.size) return false
        data.bytesCopy().copyInto(buffer)
        return true
    }

    override fun skip(count: Int): Boolean {
        file.seekToFileOffset(file.offsetInFile + count.toULong())
        return true
    }
}

/** The cover in FLAC picture blocks / ID3 frames, which AVFoundation does not always report. */
internal fun readIosEmbeddedCover(path: String): NSData? {
    val file = NSFileHandle.fileHandleForReadingAtPath(path) ?: return null
    val bytes = try {
        runCatching { readEmbeddedCover(FileLyricsSource(file)) }.getOrNull()
    } finally {
        file.closeFile()
    }
    if (bytes == null || bytes.isEmpty()) return null
    return bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
}

/** Lyrics from the audio file's own tags. */
internal fun readIosEmbeddedLyrics(path: String): String? {
    val file = NSFileHandle.fileHandleForReadingAtPath(path) ?: return null
    return try {
        runCatching { readEmbeddedLyrics(FileLyricsSource(file)) }.getOrNull()
    } finally {
        file.closeFile()
    }
}
