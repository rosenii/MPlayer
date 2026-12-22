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
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset

// Lyrics are read from a sibling .lrc file first and from the audio tags second. Everything here is
// deliberately forgiving: a damaged tag must never cost the user the player, it just shows "no lyrics".

private const val MAX_LYRICS_FILE_BYTES = 2L * 1024L * 1024L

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

private suspend fun loadLyrics(context: Context, uri: Uri): LyricsState.Ready? = firstLyrics(
    { sidecarLyrics(context, uri) },
    { embeddedLyrics(context, uri) },
    // Last: lyrics that "Get cover & lyrics" found on the network for this file.
    { FetchedSongMeta.readLyrics(context, FetchedSongMeta.keyOfLocal(uri)) },
)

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

private fun decodeTextBytes(bytes: ByteArray): String =
    decodeLyricsText(bytes) { runCatching { String(it, Charset.forName("GB18030")) }.getOrNull() }

// ---- Embedded tags ----------------------------------------------------------------------

private fun embeddedLyrics(context: Context, uri: Uri): String? {
    if (uri.scheme != "content" && uri.scheme != "file") return null
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            readEmbeddedLyrics(StreamLyricsSource(BufferedInputStream(stream, 32 * 1024)))
        }
    }.getOrNull()
}

private class StreamLyricsSource(private val input: InputStream) : LyricsByteSource {
    override fun readFully(buffer: ByteArray): Boolean {
        var read = 0
        while (read < buffer.size) {
            val count = input.read(buffer, read, buffer.size - read)
            if (count <= 0) return false
            read += count
        }
        return true
    }

    override fun skip(count: Int): Boolean {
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
}
