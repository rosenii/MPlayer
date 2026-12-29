package com.rosenii.player.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.rosenii.player.ui.MediaImageLoader
import com.rosenii.player.ui.decodeArtwork
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val VIEWER_EDGE = 4096

internal object DesktopImageLoader : MediaImageLoader {
    // A screen full of thumbnails must not decode all its photos at once.
    private val permits = Semaphore(4)

    override suspend fun thumbnail(source: String, px: Int): ImageBitmap? = decode(source, px, shortSide = true)

    override suspend fun full(source: String): ImageBitmap? = decode(source, VIEWER_EDGE, shortSide = false)

    private suspend fun decode(source: String, edge: Int, shortSide: Boolean): ImageBitmap? = permits.withPermit {
        withContext(Dispatchers.IO) {
            val file: File = localFile(source) ?: return@withContext null
            decodeScaled(file, edge.coerceAtLeast(1), shortSide)?.toComposeImageBitmap()
                // WebP is not known to ImageIO; Skia reads it at full size.
                ?: runCatching { decodeArtwork(file.readBytes()) }.getOrNull()
        }
    }
}
