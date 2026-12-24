package com.rosenii.player.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Platform loader for a picture at a plain URL (comment avatars, imported playlist covers). */
interface RemoteImageLoader {
    /** Loads and decodes [url]; null when it cannot be read. */
    suspend fun load(url: String): ImageBitmap?
}

val LocalRemoteImageLoader = staticCompositionLocalOf<RemoteImageLoader?> { null }

/**
 * A picture loaded from a plain URL through the platform loader, with the shared in-memory cache and the app's
 * placeholder while loading or when it fails.
 */
@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
) {
    val loader = LocalRemoteImageLoader.current
    var image by remember(url, loader) { mutableStateOf(url?.let { ArtworkMemoryCache.get(it) }) }
    LaunchedEffect(url, loader) {
        if (url == null || loader == null || image != null) return@LaunchedEffect
        val loaded = runCatching { loader.load(url) }.getOrNull() ?: return@LaunchedEffect
        ArtworkMemoryCache.put(url, loaded)
        image = loaded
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
