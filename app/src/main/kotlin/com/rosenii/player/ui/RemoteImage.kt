package com.rosenii.player.ui

import com.rosenii.player.network.fetch
import android.content.Context
import android.net.Uri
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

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
    var image by remember(key) { mutableStateOf(ArtworkMemoryCache.get(key)) }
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
                ArtworkMemoryCache.put(key, bitmap)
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


/** Android implementation of the shared [RemoteImageLoader]: HTTP with the app's image cache, decoded off the UI thread. */
class AndroidRemoteImageLoader(private val context: Context) : RemoteImageLoader {
    override suspend fun load(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        EmbyCache.init(context.applicationContext)
        val bytes = if (url.startsWith("file://")) {
            runCatching { Uri.parse(url).path?.let { File(it).readBytes() } }.getOrNull()
        } else {
            EmbyCache.readImage(url) ?: runCatching {
                val request = okhttp3.Request.Builder().url(url).build()
                com.rosenii.player.network.HttpClients.forPin("").newCall(request).fetch { response ->
                    if (response.isSuccessful) response.body?.bytes() else null
                }
            }.getOrNull()?.also { EmbyCache.writeImage(url, it) }
        } ?: return@withContext null
        runCatching { decodeArtwork(bytes)?.asImageBitmap() }.getOrNull()
    }
}
