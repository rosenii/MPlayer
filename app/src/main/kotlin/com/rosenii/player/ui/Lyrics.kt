package com.rosenii.player.ui

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.network.FetchedSongMeta
import com.rosenii.player.network.NetSongMeta
import com.rosenii.player.network.SearchSongInfo
import com.rosenii.player.network.SearchSongs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

// Lyrics are read from a sibling .lrc file first and from the audio tags second. Everything here is
// deliberately forgiving: a damaged tag must never cost the user the player, it just shows "no lyrics".

private const val MAX_LYRICS_FILE_BYTES = 2L * 1024L * 1024L
private const val MAX_ID3_TAG_BYTES = 8 * 1024 * 1024
private const val MAX_FLAC_BLOCK_BYTES = 16 * 1024 * 1024

/** One line of lyrics. [timeMs] is 0 when the lyrics carry no timestamps. */
@Immutable
internal data class LyricLine(val timeMs: Long, val text: String)

/** What the lyrics panel has to show for the current track. */
internal sealed interface LyricsState {
    data object Loading : LyricsState
    data object None : LyricsState

    @Immutable
    data class Ready(val lines: List<LyricLine>, val synced: Boolean) : LyricsState
}

private val LyricsCache = LruCache<String, LyricsState.Ready>(12)

/**
 * Loads the lyrics for [uri] off the main thread and remembers them for the session.
 * Returns [LyricsState.None] for streams and for files without usable lyrics. A song streamed from a music
 * source ([remote], see [SearchSongs]) has no local file: its lyrics come from its plugin instead, and are
 * keyed by the song (not the stream address, which changes with the sound quality).
 */
@Composable
internal fun rememberLyrics(uri: Uri?, remote: SearchSongInfo? = null): LyricsState {
    val context = LocalContext.current
    val songKey = remote?.let { "net:${it.siteKey}:${it.itemId}" } ?: uri?.toString()
    // Changes when "Get cover & lyrics" stored something: the lyrics are looked up again.
    val fetched = FetchedSongMeta.version
    val key = songKey?.let { "$it#$fetched" }
    var state by remember(key) {
        mutableStateOf<LyricsState>(
            if (key == null) LyricsState.None else (LyricsCache.get(key) ?: LyricsState.Loading),
        )
    }
    LaunchedEffect(key) {
        if (uri == null || key == null) {
            state = LyricsState.None
            return@LaunchedEffect
        }
        val cached = LyricsCache.get(key)
        if (cached != null) {
            state = cached
            return@LaunchedEffect
        }
        state = LyricsState.Loading
        val loaded = if (remote != null) {
            NetSongMeta.lyricsText(context, remote)?.let { text -> withContext(Dispatchers.Default) { parseLyrics(text) } }
        } else {
            withContext(Dispatchers.IO) { loadLyrics(context, uri) }
        }
        if (loaded != null) {
            LyricsCache.put(key, loaded)
            state = loaded
        } else {
            state = LyricsState.None
        }
    }
    return state
}

private fun loadLyrics(context: Context, uri: Uri): LyricsState.Ready? {
    sidecarLyrics(context, uri)?.let { text ->
        parseLyrics(text)?.let { return it }
    }
    embeddedLyrics(context, uri)?.let { text ->
        parseLyrics(text)?.let { return it }
    }
    // Last: lyrics that "Get cover & lyrics" found on the network for this file.
    return FetchedSongMeta.readLyrics(context, FetchedSongMeta.keyOfLocal(uri))?.let { parseLyrics(it) }
}

// ---- Sidecar .lrc -----------------------------------------------------------------------

private fun sidecarLyrics(context: Context, uri: Uri): String? {
    val path = mediaFilePath(context, uri) ?: return null
    val file = File(path)
    if (!file.isFile) return null
    val directory = file.parentFile ?: return null
    val stem = file.nameWithoutExtension
    val candidates = listOf(
        File(directory, "$stem.lrc"),
        File(directory, "$stem.LRC"),
        File(directory, "$stem.Lrc"),
    )
    val lrc = candidates.firstOrNull { it.isFile } ?: return null
    return readTextFile(lrc)
}

/** The on-disk path of a local media item, or null when the provider does not expose one. */
private fun mediaFilePath(context: Context, uri: Uri): String? {
    if (uri.scheme == "file") return uri.path
    if (uri.scheme != "content") return null
    return runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
    }.getOrNull()
}

private fun readTextFile(file: File): String? = runCatching {
    if (file.length() <= 0L || file.length() > MAX_LYRICS_FILE_BYTES) return@runCatching null
    decodeTextBytes(file.readBytes())
}.getOrNull()

/** LRC files are usually UTF-8, but older Chinese ones are GBK; detect the common cases. */
private fun decodeTextBytes(bytes: ByteArray): String {
    if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
        return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
        return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
        return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    }
    return runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrElse {
        runCatching { String(bytes, Charset.forName("GB18030")) }
            .getOrDefault(String(bytes, Charsets.ISO_8859_1))
    }
}

// ---- Embedded tags ----------------------------------------------------------------------

private fun embeddedLyrics(context: Context, uri: Uri): String? {
    if (uri.scheme != "content" && uri.scheme != "file") return null
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val input = BufferedInputStream(stream, 32 * 1024)
            readFlacLyrics(input) ?: readId3Lyrics(input)
        }
    }.getOrNull()
}

/** FLAC stores lyrics in a VORBIS_COMMENT metadata block near the start of the file. */
private fun readFlacLyrics(input: BufferedInputStream): String? {
    input.mark(64)
    val magic = ByteArray(4)
    if (!readFully(input, magic) ||
        magic[0] != 'f'.code.toByte() ||
        magic[1] != 'L'.code.toByte() ||
        magic[2] != 'a'.code.toByte() ||
        magic[3] != 'C'.code.toByte()
    ) {
        input.reset()
        return null
    }
    while (true) {
        val head = input.read()
        if (head < 0) return null
        val last = (head and 0x80) != 0
        val type = head and 0x7F
        val length = readBeUInt24(input) ?: return null
        if (length > MAX_FLAC_BLOCK_BYTES) return null
        if (type == 4) {
            val block = ByteArray(length)
            if (!readFully(input, block)) return null
            vorbisLyrics(block)?.let { return it }
        } else if (!skipFully(input, length)) {
            return null
        }
        if (last) return null
    }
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
        val comment = String(block, position, length.toInt(), Charsets.UTF_8)
        position += length.toInt()
        val equals = comment.indexOf('=')
        if (equals > 0) {
            val key = comment.substring(0, equals).trim().uppercase(Locale.ROOT)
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
private fun readId3Lyrics(input: BufferedInputStream): String? {
    input.mark(64)
    val header = ByteArray(10)
    if (!readFully(input, header) ||
        header[0] != 'I'.code.toByte() ||
        header[1] != 'D'.code.toByte() ||
        header[2] != '3'.code.toByte()
    ) {
        input.reset()
        return null
    }
    val major = header[3].toInt() and 0xFF
    val flags = header[5].toInt() and 0xFF
    val size = syncSafe(header, 6) ?: return null
    if (major !in 2..4 || size <= 0 || size > MAX_ID3_TAG_BYTES) return null
    var body = ByteArray(size)
    if (!readFully(input, body)) return null
    if ((flags and 0x80) != 0) body = unsynchronize(body)
    return if (major == 2) id3v22Lyrics(body) else id3v23Lyrics(body, major == 4)
}

private fun id3v22Lyrics(body: ByteArray): String? {
    var position = 0
    while (position + 6 <= body.size) {
        if (body[position].toInt() == 0) break
        val id = String(body, position, 3, Charsets.ISO_8859_1)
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
        val id = String(body, position, 4, Charsets.ISO_8859_1)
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
        .uppercase(Locale.ROOT)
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

// ---- LRC parsing ------------------------------------------------------------------------

private val TimeTag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
private val OffsetTag = Regex("\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE)
private val MetaTag = Regex("^\\[[A-Za-z#][^]]*:.*]$")
private val EnhancedTag = Regex("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>")

private fun parseLyrics(source: String): LyricsState.Ready? {
    val text = source.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
    val offset = OffsetTag.find(text)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
    val timed = mutableListOf<LyricLine>()
    val plain = mutableListOf<String>()
    for (raw in text.split('\n')) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        val tags = TimeTag.findAll(line).toList()
        if (tags.isEmpty()) {
            if (!MetaTag.matches(line)) plain += line
            continue
        }
        val builder = StringBuilder()
        var last = 0
        for (tag in tags) {
            if (tag.range.first > last) builder.append(line, last, tag.range.first)
            last = tag.range.last + 1
        }
        if (last < line.length) builder.append(line, last, line.length)
        val body = EnhancedTag.replace(builder.toString(), "").trim()
        if (body.isEmpty()) continue
        for (tag in tags) {
            val minutes = tag.groupValues[1].toLongOrNull() ?: continue
            val seconds = tag.groupValues[2].toLongOrNull() ?: continue
            val fraction = tag.groupValues[3]
            val millis = when (fraction.length) {
                0 -> 0L
                1 -> fraction.toLongOrNull()?.times(100L) ?: 0L
                2 -> fraction.toLongOrNull()?.times(10L) ?: 0L
                else -> fraction.take(3).toLongOrNull() ?: 0L
            }
            val time = ((minutes * 60L + seconds) * 1_000L + millis - offset).coerceAtLeast(0L)
            timed += LyricLine(time, body)
        }
    }
    if (timed.isNotEmpty()) {
        return LyricsState.Ready(timed.sortedWith(compareBy<LyricLine> { it.timeMs }), true)
    }
    if (plain.isNotEmpty()) {
        return LyricsState.Ready(plain.map { LyricLine(0L, it) }, false)
    }
    return null
}

// ---- Byte helpers -----------------------------------------------------------------------

private fun readFully(input: InputStream, buffer: ByteArray): Boolean {
    var read = 0
    while (read < buffer.size) {
        val count = input.read(buffer, read, buffer.size - read)
        if (count <= 0) return false
        read += count
    }
    return true
}

private fun skipFully(input: InputStream, count: Int): Boolean {
    var left = count.toLong()
    while (left > 0L) {
        val skipped = input.skip(left)
        if (skipped <= 0L) {
            if (input.read() < 0) return false
            left--
        } else {
            left -= skipped
        }
    }
    return true
}

private fun readBeUInt24(input: InputStream): Int? {
    val first = input.read()
    val second = input.read()
    val third = input.read()
    if (first < 0 || second < 0 || third < 0) return null
    return (first shl 16) or (second shl 8) or third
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
    val output = ByteArrayOutputStream(bytes.size)
    var index = 0
    while (index < bytes.size) {
        val value = bytes[index].toInt() and 0xFF
        output.write(value)
        index++
        if (value == 0xFF && index < bytes.size && (bytes[index].toInt() and 0xFF) == 0) index++
    }
    return output.toByteArray()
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
        1 -> String(slice, Charsets.UTF_16)
        2 -> String(slice, Charsets.UTF_16BE)
        3 -> String(slice, Charsets.UTF_8)
        else -> String(slice, Charsets.ISO_8859_1)
    }
    return text.replace("\u0000", "").removePrefix("\uFEFF").trim()
}
