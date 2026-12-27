package com.rosenii.player.ui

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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Video
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Platform artwork loader. The shared UI owns the box, clipping, placeholder and refresh behaviour; a platform
 * implementation loads an opaque image value and draws it. Keeping the value opaque lets Android use Bitmap/ImageBitmap
 * and iOS use NSData/UIImageView without putting either platform's image types in commonMain.
 */
interface MediaArtworkLoader {
    /** Stable identity for one artwork; Android includes the fetched-cover version so a new cover refreshes the row. */
    fun cacheKey(uri: String?, isVideo: Boolean): Any? = uri

    /** An artwork already in memory, shown in the first frame (a page being collapsed into must not flash). */
    fun cached(uri: String, isVideo: Boolean): Any? = null

    /** Returns null when the item has no artwork; the shared UI then shows the original placeholder. */
    suspend fun load(uri: String, isVideo: Boolean): Any?

    @Composable
    fun Render(data: Any, modifier: Modifier)
}

val LocalMediaArtworkLoader = staticCompositionLocalOf<MediaArtworkLoader?> { null }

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
 * Media artwork whose size is supplied by the caller (rows use a square, grid cards use the full card width).
 * Videos and audio use the registered platform loader; when none is available, or the item has no cover, a matching
 * Miuix symbol is shown instead.
 */
@Composable
fun MediaArtwork(
    uri: String?,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    iconSize: Dp = 24.dp,
) {
    val loader = LocalMediaArtworkLoader.current
    val key = if (loader != null && uri != null) loader.cacheKey(uri, isVideo) else null
    var image by remember(key, loader, uri, isVideo) { mutableStateOf(uri?.let { loader?.cached(it, isVideo) }) }
    LaunchedEffect(key, loader, uri, isVideo) {
        if (loader != null && uri != null) {
            image = runCatching { loader.load(uri, isVideo) }.getOrNull()
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MiuixTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val data = image
        if (data != null && loader != null) {
            loader.Render(data, Modifier.fillMaxSize())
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
