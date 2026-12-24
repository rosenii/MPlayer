package com.rosenii.player.ui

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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

private const val THUMB_WIDTH_PX = 320
private const val THUMB_BUCKET_MS = 500L
private const val THUMB_DEBOUNCE_MS = 60L

/**
 * One open frame reader of a video, for the drag preview. A platform implements [ScrubThumbnailSource] with its
 * media framework (Android MediaMetadataRetriever, iOS AVFoundation, a desktop engine later); the shared UI owns
 * when frames are asked for, how they are bucketed and how the bubble is drawn.
 */
interface ScrubThumbnailSession {
    /** A frame near [positionMs], scaled to fit [widthPx] x [heightPx], or null when none can be read. */
    suspend fun frame(positionMs: Long, widthPx: Int, heightPx: Int): ImageBitmap?

    /** Releases the reader; called once when the preview stops or the item changes. */
    suspend fun close()
}

interface ScrubThumbnailSource {
    /**
     * Opens a reader for [url] (the same address the player was given), or null when frames cannot be read from it.
     * Local files and plain HTTP(S) links work on Android; sources that need the app's own data sources (SMB, FTP,
     * authenticated WebDAV) simply return null and the preview falls back to showing the time.
     */
    suspend fun open(url: String): ScrubThumbnailSession?
}

val LocalScrubThumbnailSource = staticCompositionLocalOf<ScrubThumbnailSource?> { null }

/**
 * A frame near [positionMs] for the drag preview, or null while none is available. Positions are bucketed and
 * debounced so fast drags stay cheap; the reader is kept open for one item and closed when the preview stops.
 */
@Composable
fun rememberScrubThumbnail(
    url: String?,
    enabled: Boolean,
    positionMs: Long?,
    aspect: Float,
): State<ImageBitmap?> {
    val source = LocalScrubThumbnailSource.current
    val frame = remember(url) { mutableStateOf<ImageBitmap?>(null) }
    val latestPosition = rememberUpdatedState(positionMs)
    val latestAspect = rememberUpdatedState(aspect)
    LaunchedEffect(url, enabled, source) {
        if (!enabled || url == null || source == null) return@LaunchedEffect
        val session = try {
            source.open(url)
        } catch (_: Exception) {
            null
        } ?: return@LaunchedEffect
        val lock = Mutex()
        try {
            snapshotFlow { latestPosition.value?.let { it / THUMB_BUCKET_MS } }
                .distinctUntilChanged()
                .collectLatest { bucket ->
                    if (bucket == null) return@collectLatest
                    delay(THUMB_DEBOUNCE_MS)
                    val width = THUMB_WIDTH_PX
                    val height = (width / latestAspect.value.coerceIn(0.4f, 4f)).toInt().coerceAtLeast(1)
                    val bitmap = lock.withLock { session.frame(bucket * THUMB_BUCKET_MS, width, height) }
                    if (bitmap != null) frame.value = bitmap
                }
        } finally {
            withContext(NonCancellable) { lock.withLock { runCatching { session.close() } } }
        }
    }
    return frame
}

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
