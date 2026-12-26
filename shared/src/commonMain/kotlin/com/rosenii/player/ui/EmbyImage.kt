package com.rosenii.player.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.EmbyBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Persistent artwork cache of the platform; [read] and [write] switch off the main thread themselves. */
interface ArtworkStore {
    suspend fun read(url: String): ByteArray?
    suspend fun write(url: String, bytes: ByteArray)
}

/** Set once at app start. Without a store (iOS for now) artwork is only cached in memory. */
object ArtworkStores {
    var disk: ArtworkStore? = null
}

/** Least-recently-used bitmaps, bounded by their pixel bytes. Main thread only. */
object ArtworkMemoryCache {
    private const val MAX_BYTES = 16 * 1024 * 1024
    private val entries = LinkedHashMap<String, ImageBitmap>()
    private var bytes = 0

    private fun sizeOf(value: ImageBitmap) = value.width * value.height * 4

    fun get(key: String): ImageBitmap? {
        val value = entries.remove(key) ?: return null
        entries[key] = value
        return value
    }

    fun put(key: String, value: ImageBitmap) {
        entries.remove(key)?.let { bytes -= sizeOf(it) }
        entries[key] = value
        bytes += sizeOf(value)
        while (bytes > MAX_BYTES && entries.isNotEmpty()) {
            val eldest = entries.keys.first()
            entries.remove(eldest)?.let { bytes -= sizeOf(it) }
        }
    }
}

/** Decodes card artwork; Android samples large pictures down. */
expect fun decodeCardArtwork(bytes: ByteArray): ImageBitmap?

/**
 * Artwork for an Emby card. The image goes through [EmbyBackend.imageBytes], so it reuses the source's
 * pinned certificate and `X-Emby-Token`; failures leave the placeholder instead of breaking the list.
 */
@Composable
fun EmbyImage(
    provider: EmbyBackend,
    url: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    contentScale: ContentScale = ContentScale.Crop,
    iconSize: Dp = 28.dp,
    transparentBackground: Boolean = false,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
    onBitmap: ((ImageBitmap) -> Unit)? = null,
) {
    val key = url.orEmpty()
    var image by remember(key) { mutableStateOf(ArtworkMemoryCache.get(key)) }

    val currentOnBitmap by rememberUpdatedState(onBitmap)
    LaunchedEffect(image) {
        image?.let { currentOnBitmap?.invoke(it) }
    }

    LaunchedEffect(provider, key) {
        if (image == null && url != null) {
            val store = ArtworkStores.disk
            val cached = store?.read(url)?.let { withContext(Dispatchers.Default) { decodeCardArtwork(it) } }
            val bitmap = cached ?: try {
                provider.imageBytes(url)?.let { bytes ->
                    store?.write(url, bytes)
                    withContext(Dispatchers.Default) { decodeCardArtwork(bytes) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null // keep the placeholder
            }
            if (bitmap != null) {
                ArtworkMemoryCache.put(key, bitmap)
                image = bitmap
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .then(
                if (transparentBackground) Modifier else Modifier.background(MiuixTheme.colorScheme.secondaryContainer),
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                // Channel logos (IPTV) are shown whole and centred, not cropped to the card.
                contentScale = if (provider.playsOnOpen) ContentScale.Fit else contentScale,
                colorFilter = colorFilter,
                modifier = if (provider.playsOnOpen) Modifier.fillMaxSize().padding(14.dp) else Modifier.fillMaxSize(),
            )
        } else if (!transparentBackground) {
            CoverPlaceholder(Modifier.fillMaxSize())
        }
    }
}
