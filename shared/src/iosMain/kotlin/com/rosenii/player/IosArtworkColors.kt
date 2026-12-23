package com.rosenii.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import com.rosenii.player.ui.ArtworkPalette
import com.rosenii.player.ui.DefaultBase
import com.rosenii.player.ui.TrackInfo
import com.rosenii.player.ui.variantsOf

/** Track info with the background colours taken from the cover, the same way as Android's MusicTrackInfo. */
internal fun iosTrackInfo(artist: String?, album: String?, cover: ImageBitmap?): TrackInfo {
    val pixels = cover?.let { runCatching { it.toPixelMap() }.getOrNull() }
    val base = pixels?.let(::averageOf) ?: DefaultBase
    val palette = pixels?.let { paletteOf(it, base) } ?: variantsOf(base)
    return TrackInfo(
        artist = artist,
        album = album,
        artwork = cover,
        base = base,
        palette = palette,
        bottomEdge = pixels?.let { edgeColors(it, bottom = true) } ?: palette.take(3),
        rightEdge = pixels?.let { edgeColors(it, bottom = false) } ?: palette.take(3),
    )
}

/** An n x n grid of samples, standing in for scaling the bitmap down. */
private fun PixelMap.grid(n: Int): IntArray = IntArray(n * n) { i ->
    val x = ((i % n * 2 + 1) * width / (n * 2)).coerceIn(0, width - 1)
    val y = ((i / n * 2 + 1) * height / (n * 2)).coerceIn(0, height - 1)
    this[x, y].toArgb()
}

private fun averageOf(pixels: PixelMap): Color = Color(ArtworkPalette.average(pixels.grid(ArtworkPalette.AVERAGE_GRID)))

private fun paletteOf(pixels: PixelMap, base: Color): List<Color> {
    val picked = ArtworkPalette.dominant(pixels.grid(ArtworkPalette.PALETTE_GRID)).map { Color(it) }
    return if (picked.size >= 4) picked
    else picked + variantsOf(picked.firstOrNull() ?: base).drop(picked.size.coerceAtLeast(1)).take(4 - picked.size)
}

private fun edgeColors(pixels: PixelMap, bottom: Boolean): List<Color> =
    ArtworkPalette.edge(pixels.grid(ArtworkPalette.EDGE_GRID), bottom).map { Color(it) }
