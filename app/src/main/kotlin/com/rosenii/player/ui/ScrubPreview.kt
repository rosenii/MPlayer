package com.rosenii.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

private const val THUMB_WIDTH_PX = 320
private const val THUMB_BUCKET_MS = 500L
private const val THUMB_DEBOUNCE_MS = 60L

/**
 * A frame near [positionMs] for the drag preview, or null while none is available.
 *
 * Frames come from [MediaMetadataRetriever], so only content/file URIs and plain http(s) links work; sources
 * that need the app's own data sources (SMB, FTP, authenticated WebDAV) simply never produce a thumbnail and
 * the preview falls back to showing the time. Positions are bucketed and debounced so fast drags stay cheap.
 */
@Composable
fun rememberScrubThumbnail(uri: Uri?, enabled: Boolean, positionMs: Long?, aspect: Float): State<ImageBitmap?> {
    val context = LocalContext.current
    val frame = remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    val latestPosition = rememberUpdatedState(positionMs)
    val latestAspect = rememberUpdatedState(aspect)
    LaunchedEffect(uri, enabled) {
        if (!enabled || uri == null) return@LaunchedEffect
        val retriever = withContext(Dispatchers.IO) { openRetriever(context, uri) } ?: return@LaunchedEffect
        try {
            snapshotFlow { latestPosition.value?.let { it / THUMB_BUCKET_MS } }
                .distinctUntilChanged()
                .collectLatest { bucket ->
                    if (bucket == null) return@collectLatest
                    delay(THUMB_DEBOUNCE_MS)
                    val bitmap = withContext(Dispatchers.IO) {
                        frameAt(retriever, bucket * THUMB_BUCKET_MS * 1000L, latestAspect.value)
                    }
                    if (bitmap != null) frame.value = bitmap.asImageBitmap()
                }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { runCatching { retriever.release() } }
        }
    }
    return frame
}

private fun openRetriever(context: Context, uri: Uri): MediaMetadataRetriever? {
    val retriever = MediaMetadataRetriever()
    return try {
        when (uri.scheme?.lowercase()) {
            "http", "https" -> retriever.setDataSource(uri.toString(), emptyMap())
            "content", "file", "android.resource" -> retriever.setDataSource(context, uri)
            else -> {
                retriever.release()
                return null
            }
        }
        retriever
    } catch (e: Exception) {
        runCatching { retriever.release() }
        null
    }
}

private fun frameAt(retriever: MediaMetadataRetriever, timeUs: Long, aspect: Float): Bitmap? = runCatching {
    val width = THUMB_WIDTH_PX
    val height = (width / aspect.coerceIn(0.4f, 4f)).toInt().coerceAtLeast(1)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, width, height)
    } else {
        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?.let { Bitmap.createScaledBitmap(it, width, height, true) }
    }
}.getOrNull()

/** The bubble shown above the progress bar while dragging: an optional frame and the target time. */
@Composable
fun ScrubPreviewBubble(
    timeMs: Long,
    thumbnail: ImageBitmap?,
    aspect: Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(168.dp)
                    .aspectRatio(aspect.coerceIn(0.4f, 4f))
                    .clip(RoundedCornerShape(9.dp)),
            )
        }
        Text(
            text = formatTime(timeMs),
            color = Color.White,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
