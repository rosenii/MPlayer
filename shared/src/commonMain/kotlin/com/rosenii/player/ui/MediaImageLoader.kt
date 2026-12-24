package com.rosenii.player.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Platform loader for the pictures of the image page and of remote sources. Android reads MediaStore URIs
 * (and SMB/FTP/HTTP through the source credentials), iOS reads Photos assets (`ph://…`), local files and HTTP.
 * The shared UI owns the cache, loading state, viewer and gestures; only decoding is platform-specific.
 */
interface MediaImageLoader {
    /** A picture downscaled to roughly [px] on the short side (the grid's thumbnails). */
    suspend fun thumbnail(source: String, px: Int): ImageBitmap?

    /** The full picture, downscaled to a bounded edge for the viewer. */
    suspend fun full(source: String): ImageBitmap?
}

val LocalMediaImageLoader = staticCompositionLocalOf<MediaImageLoader?> { null }
