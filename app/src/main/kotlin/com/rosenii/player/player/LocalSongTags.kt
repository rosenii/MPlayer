package com.rosenii.player.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Tags of a local song, for the mpv build, where no ExoPlayer reads the file. */
internal object LocalSongTags {
    /** Cache folder of the extracted covers: plain pictures, which the thumbnail loader must decode as such. */
    const val COVER_DIR = "local_covers"

    class Tags(val artist: String?, val album: String?, val cover: File?)

    /** Null if the file cannot be read. The cover is kept as a file, which the media notification can load. */
    suspend fun read(context: Context, uri: Uri): Tags? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            fun tag(key: Int) = retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            val cover = retriever.embeddedPicture?.let { bytes ->
                runCatching {
                    val dir = File(context.cacheDir, COVER_DIR).apply { mkdirs() }
                    // Named by content: songs of one album share a file, and an edited cover gets a new one.
                    val file = File(dir, "${bytes.contentHashCode()}-${bytes.size}")
                    if (file.length() != bytes.size.toLong()) file.writeBytes(bytes)
                    file
                }.getOrNull()
            }
            Tags(
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                cover = cover,
            )
        } catch (_: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
