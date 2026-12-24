package com.rosenii.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Android implementation of the shared [ScrubThumbnailSource]: frames come from [MediaMetadataRetriever], so only
 * content/file URIs and plain http(s) links work; SMB, FTP and authenticated remote sources fall back to the time.
 */
class AndroidScrubThumbnailSource(private val context: Context) : ScrubThumbnailSource {
    override suspend fun open(url: String): ScrubThumbnailSession? = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return@withContext null
        val retriever = MediaMetadataRetriever()
        try {
            when (uri.scheme?.lowercase()) {
                "http", "https" -> retriever.setDataSource(url, emptyMap())
                "content", "file", "android.resource" -> retriever.setDataSource(context, uri)
                else -> {
                    retriever.release()
                    return@withContext null
                }
            }
            AndroidScrubThumbnailSession(retriever)
        } catch (_: Exception) {
            runCatching { retriever.release() }
            null
        }
    }
}

private class AndroidScrubThumbnailSession(
    private val retriever: MediaMetadataRetriever,
) : ScrubThumbnailSession {
    override suspend fun frame(positionMs: Long, widthPx: Int, heightPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val timeUs = positionMs.coerceAtLeast(0L) * 1000L
        runCatching {
            val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, widthPx, heightPx)
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?.let { Bitmap.createScaledBitmap(it, widthPx, heightPx, true) }
            }
            bitmap?.asImageBitmap()
        }.getOrNull()
    }

    override suspend fun close() {
        withContext(NonCancellable + Dispatchers.IO) { runCatching { retriever.release() } }
    }
}
