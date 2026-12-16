package com.rosenii.player.ui

import com.rosenii.player.network.fetch
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.network.EmbyCache
import com.rosenii.player.network.EmbyBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val RemoteImageCache = object : LruCache<String, ImageBitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/**
 * Artwork for an Emby card. The image goes through [EmbyBackend.imageBytes], so it reuses the source's
 * pinned certificate and `X-Emby-Token`; failures leave the placeholder instead of breaking the list.
 */
@Composable
internal fun EmbyImage(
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
    EmbyCache.init(LocalContext.current)
    val key = url.orEmpty()
    var image by remember(key) { mutableStateOf(RemoteImageCache.get(key)) }

    val currentOnBitmap by rememberUpdatedState(onBitmap)
    LaunchedEffect(image) {
        image?.let { currentOnBitmap?.invoke(it) }
    }

    LaunchedEffect(provider, key) {
        if (image == null && url != null) {
            val decoded = withContext(Dispatchers.IO) {
                val cached = EmbyCache.readImage(url)?.let(::decodeArtwork)
                if (cached != null) {
                    cached
                } else {
                    provider.imageBytes(url)?.let { bytes ->
                        EmbyCache.writeImage(url, bytes)
                        decodeArtwork(bytes)
                    }
                }
            }
            if (decoded != null) {
                val bitmap = decoded.asImageBitmap()
                RemoteImageCache.put(key, bitmap)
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

/**
 * A cover loaded from a plain URL (no source provider), e.g. the cover of a favorited site song. Shares the
 * in-memory and on-disk image caches with [EmbyImage]; a failed load leaves the placeholder.
 */
@Composable
internal fun CoverUrlImage(
    url: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    iconSize: Dp = 28.dp,
    /** Key of a cover found for a song ("Get cover & lyrics"): it is shown first, since it exists only for songs without a cover of their own. */
    fetchedCoverKey: String? = null,
    /** Asked for the address when [url] is null, only once the image is on screen (a list row that was scrolled to). */
    resolveUrl: (suspend () -> String?)? = null,
    /** Identity of the row when the address comes from [resolveUrl], so rows without an address do not share one cache entry. */
    resolveKey: String? = null,
) {
    val context = LocalContext.current
    EmbyCache.init(context)
    val fetchedVersion = if (fetchedCoverKey != null) com.rosenii.player.network.FetchedSongMeta.version else 0
    val key = (url ?: resolveKey).orEmpty() + (fetchedCoverKey?.let { "|$it|$fetchedVersion" } ?: "")
    var image by remember(key) { mutableStateOf(RemoteImageCache.get(key)) }
    LaunchedEffect(key) {
        if (image == null && (url != null || fetchedCoverKey != null || resolveUrl != null)) {
            val url = url ?: resolveUrl?.invoke()
            val decoded = withContext(Dispatchers.IO) {
                val fetched = fetchedCoverKey
                    ?.let { com.rosenii.player.network.FetchedSongMeta.readCover(context, it) }
                    ?.let { runCatching { decodeArtwork(it) }.getOrNull() }
                if (fetched != null || url == null) {
                    fetched
                } else {
                    val cached = EmbyCache.readImage(url)?.let(::decodeArtwork)
                    if (cached != null) {
                        cached
                    } else {
                        runCatching {
                            val request = okhttp3.Request.Builder().url(url).build()
                            com.rosenii.player.network.HttpClients.forPin("").newCall(request).fetch { response ->
                                if (response.isSuccessful) response.body?.bytes() else null
                            }
                        }.getOrNull()?.let { bytes ->
                            EmbyCache.writeImage(url, bytes)
                            decodeArtwork(bytes)
                        }
                    }
                }
            }
            if (decoded != null) {
                val bitmap = decoded.asImageBitmap()
                RemoteImageCache.put(key, bitmap)
                image = bitmap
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
            CoverPlaceholder(Modifier.fillMaxSize())
        }
    }
}

private fun decodeArtwork(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 768 && bounds.outHeight / (sample * 2) >= 768) sample *= 2
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}

/**
 * A page tint taken from the lower part of the artwork: the average colour, pushed dark (for dark theme)
 * or pastel (for light theme) so text drawn over it stays readable. [Color.Unspecified] when unreadable.
 */
internal fun ImageBitmap.dominantTint(dark: Boolean): Color {
    val bitmap = try {
        asAndroidBitmap()
    } catch (_: Exception) {
        return Color.Unspecified
    }
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return Color.Unspecified
    val startY = (h * 0.55f).toInt()
    val stepX = maxOf(1, w / 24)
    val stepY = maxOf(1, (h - startY) / 16)
    var r = 0L
    var g = 0L
    var b = 0L
    var n = 0
    try {
        var y = startY
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                r += (px shr 16) and 0xFF
                g += (px shr 8) and 0xFF
                b += px and 0xFF
                n++
                x += stepX
            }
            y += stepY
        }
    } catch (_: Exception) {
        return Color.Unspecified
    }
    if (n == 0) return Color.Unspecified
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (b / n).toInt(), hsv)
    if (dark) {
        hsv[1] = minOf(hsv[1] * 1.1f, 0.7f)
        hsv[2] = 0.24f
    } else {
        hsv[1] = minOf(hsv[1] * 0.45f, 0.3f)
        hsv[2] = 0.95f
    }
    return Color(android.graphics.Color.HSVToColor(hsv))
}
