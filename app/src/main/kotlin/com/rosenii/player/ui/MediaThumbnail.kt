@file:JvmName("AndroidMediaThumbnailKt")

package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.rosenii.player.network.FetchedSongMeta
import com.rosenii.player.network.NETWORK_ART_DIR
import com.rosenii.player.network.NetSongMeta
import com.rosenii.player.network.networkArtworkFile
import com.rosenii.player.player.LocalSongTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val THUMBNAIL_PX = 256
private val ThumbnailCache = object : LruCache<String, ImageBitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/** Android implementation of the shared [MediaArtworkLoader]: MediaStore/MediaMetadataRetriever thumbnails and covers. */
class AndroidMediaArtworkLoader(private val context: Context) : MediaArtworkLoader {
    override fun cacheKey(uri: String?, isVideo: Boolean): Any? = "${uri.orEmpty()}#${FetchedSongMeta.version}"

    override suspend fun load(uri: String, isVideo: Boolean): Any? {
        val key = cacheKey(uri, isVideo).toString()
        ThumbnailCache.get(key)?.let { return it }
        val bitmap = withContext(Dispatchers.IO) {
            (loadThumbnail(context, uri, isVideo) ?: loadNetworkArtwork(context, uri, isVideo))?.fitThumbnail()
        } ?: return null
        val loaded = bitmap.asImageBitmap()
        ThumbnailCache.put(key, loaded)
        return loaded
    }

    @Composable
    override fun Render(data: Any, modifier: Modifier) {
        Image(
            bitmap = data as ImageBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

private fun loadThumbnail(context: Context, uriString: String, isVideo: Boolean): Bitmap? {
    val uri = Uri.parse(uriString)
    // Network files are handled by the caller (see networkArtworkFile).
    if (uri.scheme != ContentResolver.SCHEME_CONTENT && uri.scheme != ContentResolver.SCHEME_FILE) {
        return null
    }
    // Cover files written by the app (a streamed song's, see NetSongMeta.coverFile; in the mpv build also a local
    // song's embedded one, see LocalSongTags) are plain images, not audio files.
    if (!isVideo && uri.scheme == ContentResolver.SCHEME_FILE && isCoverFile(uri.path.orEmpty())) {
        return runCatching { decodeFileSampled(uri.path.orEmpty()) }.getOrNull()
    }
    // The system's audio thumbnail letterboxes non-square artwork inside the bitmap itself (white / grey bars),
    // which no ContentScale can crop away. The embedded picture is the real artwork, so read that first and
    // let the row's centre-crop fill the square.
    if (!isVideo) {
        // Fetched again by hand: it replaces the file's own.
        FetchedSongMeta.readPickedCover(context, FetchedSongMeta.keyOfLocal(uri))?.let { bytes ->
            runCatching { decodeBytesSampled(bytes) }.getOrNull()?.let { return it }
        }
        loadEmbeddedArtwork(context, uri)?.let { return it }
    }
    // A cover found on the network ("Get cover & lyrics") stands in for a missing embedded one.
    if (!isVideo) {
        FetchedSongMeta.readCover(context, FetchedSongMeta.keyOfLocal(uri))?.let { bytes ->
            runCatching { decodeBytesSampled(bytes) }.getOrNull()?.let { return it }
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
            context.contentResolver.loadThumbnail(uri, Size(THUMBNAIL_PX, THUMBNAIL_PX), null)
        }.getOrNull()?.let { return it }
    }
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                // Decoded at thumbnail size: a full 4K frame alone is about 33 MB.
                retriever.getScaledFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMBNAIL_PX, THUMBNAIL_PX)
            } else {
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } else {
            retriever.embeddedPicture?.let { decodeBytesSampled(it) }
        }
    } catch (_: RuntimeException) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

/** A network file's cover or video frame (mpv build), else the cover fetched for the song. */
private suspend fun loadNetworkArtwork(context: Context, uri: String, isVideo: Boolean): Bitmap? {
    val parsed = Uri.parse(uri)
    if (parsed.scheme == ContentResolver.SCHEME_CONTENT || parsed.scheme == ContentResolver.SCHEME_FILE) return null
    val fetched = if (isVideo) null else FetchedSongMeta.keyOfLocal(parsed)
    fetched?.let { FetchedSongMeta.readPickedCover(context, it) }
        ?.let { bytes -> runCatching { decodeBytesSampled(bytes) }.getOrNull() }
        ?.let { return it }
    networkArtworkFile(context, uri, isVideo)
        ?.let { file -> runCatching { decodeFileSampled(file.path) }.getOrNull() }
        ?.let { return it }
    return fetched?.let { FetchedSongMeta.readCover(context, it) }
        ?.let { bytes -> runCatching { decodeBytesSampled(bytes) }.getOrNull() }
}

private fun isCoverFile(path: String): Boolean =
    path.contains("/${NetSongMeta.COVER_DIR}/") || path.contains("/${LocalSongTags.COVER_DIR}/") ||
        path.contains("/$NETWORK_ART_DIR/")

/** The picture embedded in an audio file, decoded down to roughly [THUMBNAIL_PX] on its short side. */
private fun loadEmbeddedArtwork(context: Context, uri: Uri): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val bytes = retriever.embeddedPicture ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        val shortSide = minOf(bounds.outWidth, bounds.outHeight)
        while (shortSide / (sample * 2) >= THUMBNAIL_PX) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (_: RuntimeException) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

private fun sampleFor(width: Int, height: Int): Int {
    var sample = 1
    val shortSide = minOf(width, height)
    while (shortSide / (sample * 2) >= THUMBNAIL_PX) sample *= 2
    return sample
}

private fun decodeBytesSampled(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0) return null
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds.outWidth, bounds.outHeight) })
}

private fun decodeFileSampled(path: String): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0) return null
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds.outWidth, bounds.outHeight) })
}

/** Whatever size a provider handed back, the list only needs about [THUMBNAIL_PX] on the short side. */
private fun Bitmap.fitThumbnail(): Bitmap {
    val shortSide = minOf(width, height)
    if (shortSide <= THUMBNAIL_PX * 3 / 2) return this
    val scale = THUMBNAIL_PX.toFloat() / shortSide
    val scaled = runCatching {
        Bitmap.createScaledBitmap(this, (width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1), true)
    }.getOrNull() ?: return this
    if (scaled !== this) recycle()
    return scaled
}
