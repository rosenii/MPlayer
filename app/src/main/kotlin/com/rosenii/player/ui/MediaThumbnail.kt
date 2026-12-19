package com.rosenii.player.ui

import com.rosenii.player.network.FetchedSongMeta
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Video
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val THUMBNAIL_PX = 256
// Sized in bytes: counting entries let a few dozen full-size covers / video frames fill the whole 256 MB heap.
private val ThumbnailCache = object : LruCache<String, ImageBitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/** Fixed-size square artwork used by file rows. */
@Composable
fun MediaThumbnail(
    uri: String?,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    MediaArtwork(
        uri = uri,
        isVideo = isVideo,
        modifier = modifier.size(size),
        cornerRadius = 12.dp,
        iconSize = size * 0.42f,
    )
}

/**
 * Media artwork whose size is supplied by the caller (rows use a square, grid cards use the full
 * card width). Videos and audio use the platform thumbnail provider; when none is available a
 * matching Miuix symbol is shown instead.
 */
@Composable
fun MediaArtwork(
    uri: String?,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    iconSize: Dp = 24.dp,
) {
    val context = LocalContext.current
    // Changes when "Get cover & lyrics" stored a cover: the row is loaded again.
    val key = "${uri.orEmpty()}#${FetchedSongMeta.version}"
    var image by remember(key) { mutableStateOf(ThumbnailCache.get(key)) }

    LaunchedEffect(key) {
        if (image == null && uri != null) {
            val bitmap = withContext(Dispatchers.IO) { loadThumbnail(context, uri, isVideo)?.fitThumbnail() }
            if (bitmap != null) {
                val loaded = bitmap.asImageBitmap()
                ThumbnailCache.put(key, loaded)
                image = loaded
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MiuixTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = (if (isVideo) MiuixIcons.Symbol.Video else MiuixIcons.Symbol.Music1).toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

private fun loadThumbnail(context: Context, uriString: String, isVideo: Boolean): Bitmap? {
    val uri = Uri.parse(uriString)
    // Network streams have no local thumbnail; do not hit the network from the list.
    if (uri.scheme != ContentResolver.SCHEME_CONTENT && uri.scheme != ContentResolver.SCHEME_FILE) {
        return null
    }
    // A streamed song's small cover file (see NetSongMeta.coverFile): a plain image, not an audio file.
    if (!isVideo && uri.scheme == ContentResolver.SCHEME_FILE && uri.path?.contains("/net_cover/") == true) {
        return runCatching { decodeFileSampled(uri.path.orEmpty()) }.getOrNull()
    }
    // The system's audio thumbnail letterboxes non-square artwork inside the bitmap itself (white / grey bars),
    // which no ContentScale can crop away. The embedded picture is the real artwork, so read that first and
    // let the row's centre-crop fill the square.
    if (!isVideo) loadEmbeddedArtwork(context, uri)?.let { return it }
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
