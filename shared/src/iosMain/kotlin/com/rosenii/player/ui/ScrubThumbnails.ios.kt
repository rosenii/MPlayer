@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player.ui

import androidx.compose.ui.graphics.ImageBitmap
import com.rosenii.player.PlayerEngineBridge
import com.rosenii.player.ScrubThumbnailBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * iOS implementation of the shared [ScrubThumbnailSource]: AVFoundation reads the frame in Swift
 * (NativeScrubThumbnails) and the shared artwork decoder turns its JPEG into an ImageBitmap. Local files and plain
 * HTTP(S) links work; SMB, FTP and authenticated sources fall back to showing the time.
 */
object IosScrubThumbnailSource : ScrubThumbnailSource {
    override suspend fun open(url: String): ScrubThumbnailSession? {
        val lower = url.lowercase()
        if (!lower.startsWith("file://") && !lower.startsWith("http://") && !lower.startsWith("https://")) return null
        val bridge = PlayerEngineBridge.scrubThumbnails ?: return null
        return IosScrubThumbnailSession(bridge, url)
    }
}

private class IosScrubThumbnailSession(
    private val bridge: ScrubThumbnailBridge,
    private val url: String,
) : ScrubThumbnailSession {
    @OptIn(ExperimentalEncodingApi::class)
    override suspend fun frame(positionMs: Long, widthPx: Int, heightPx: Int): ImageBitmap? {
        val encoded = suspendCancellableCoroutine<String?> { continuation ->
            try {
                bridge.frame(url, positionMs, widthPx, heightPx) { result ->
                    if (continuation.isActive) continuation.resumeWith(Result.success(result))
                }
            } catch (_: Exception) {
                if (continuation.isActive) continuation.resumeWith(Result.success(null))
            }
        } ?: return null
        val bytes = runCatching { Base64.decode(encoded) }.getOrNull() ?: return null
        return withContext(Dispatchers.Default) {
            runCatching { decodeArtwork(bytes) }.getOrNull()
        }
    }

    override suspend fun close() = Unit
}
