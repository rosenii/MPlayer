package com.rosenii.player.desktop

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.rosenii.player.ui.LyricsByteSource
import com.rosenii.player.ui.MediaArtworkLoader
import com.rosenii.player.ui.decodeArtwork
import com.rosenii.player.ui.readEmbeddedCover
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.io.InputStream
import java.net.URI
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val THUMBNAIL_SIZE = 256
private const val CACHE_SIZE = 200

internal fun localFile(url: String): File? = runCatching {
    (if (url.startsWith("file:")) File(URI(url)) else File(url)).takeIf { it.isFile }
}.getOrNull()

internal class StreamByteSource(private val input: InputStream) : LyricsByteSource {
    override fun readFully(buffer: ByteArray) = input.readNBytes(buffer, 0, buffer.size) == buffer.size
    override fun skip(count: Int) = runCatching { input.skipNBytes(count.toLong()) }.isSuccess
}

/** The picture in the song's tags, else one beside it, where Windows albums usually keep theirs. */
internal fun songCover(song: File): ImageBitmap? = embeddedCover(song) ?: folderCover(song)

private fun embeddedCover(song: File): ImageBitmap? = runCatching {
    song.inputStream().buffered().use { readEmbeddedCover(StreamByteSource(it)) }?.let(::decodeArtwork)
}.getOrNull()

private fun folderCover(song: File): ImageBitmap? {
    val names = listOf(song.nameWithoutExtension, "cover", "folder", "front")
    val pictures = song.parentFile?.listFiles().orEmpty()
        .filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp") }
    val found = names.firstNotNullOfOrNull { name ->
        pictures.firstOrNull { it.nameWithoutExtension.equals(name, ignoreCase = true) }
    }
    return found?.let { runCatching { decodeArtwork(it.readBytes()) }.getOrNull() }
}

internal fun scaled(image: ImageBitmap, size: Int): BufferedImage {
    val result = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val graphics = result.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    // Centre-cropped to a square, so wide pictures are not squashed.
    val side = minOf(image.width, image.height)
    val x = (image.width - side) / 2
    val y = (image.height - side) / 2
    graphics.drawImage(image.toAwtImage(), 0, 0, size, size, x, y, x + side, y + side, null)
    graphics.dispose()
    return result
}

/** Covers for the shared rows, queue and bottom bar. Videos show a frame of their own. */
internal object DesktopArtworkLoader : MediaArtworkLoader {
    private val cache: MutableMap<String, ImageBitmap> = Collections.synchronizedMap(
        object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) = size > CACHE_SIZE
        },
    )

    override suspend fun load(uri: String, isVideo: Boolean): Any? {
        cache[uri]?.let { return it }
        if (isVideo) {
            // Network videos are not fetched just to draw a row.
            val file = withContext(Dispatchers.IO) { localFile(uri) } ?: return null
            return DesktopVideoThumbnails.load(file)?.also { cache[uri] = it }
        }
        return withContext(Dispatchers.IO) {
            localFile(uri)?.let(::songCover)
                ?.let { scaled(it, THUMBNAIL_SIZE).toComposeImageBitmap() }
                ?.also { cache[uri] = it }
        }
    }

    @Composable
    override fun Render(data: Any, modifier: Modifier) {
        Image(data as ImageBitmap, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
    }
}
