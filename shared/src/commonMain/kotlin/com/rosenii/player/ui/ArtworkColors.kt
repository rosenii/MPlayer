package com.rosenii.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

/**
 * [TrackInfo] with the background colours taken from the cover. [grid] gives the cover scaled to n x n, its pixels
 * row by row (each platform samples its own image); null when there is no cover.
 */
fun trackInfoOf(
    artist: String?,
    album: String?,
    cover: ImageBitmap?,
    grid: ((Int) -> IntArray)?,
    albumArtist: String? = null,
    composer: String? = null,
    lyricist: String? = null,
    date: String? = null,
    genre: String? = null,
): TrackInfo {
    val base = grid?.let {
        runCatching { Color(ArtworkPalette.average(it(ArtworkPalette.AVERAGE_GRID))) }.getOrNull()
    } ?: DefaultBase
    val palette = grid?.let { runCatching { paletteOf(it(ArtworkPalette.PALETTE_GRID), base) }.getOrNull() }
        ?: variantsOf(base)

    fun edge(bottom: Boolean): List<Color> = if (grid == null) {
        palette.take(3)
    } else {
        runCatching { ArtworkPalette.edge(grid(ArtworkPalette.EDGE_GRID), bottom).map { Color(it) } }
            .getOrElse { listOf(DefaultBase, DefaultBase, DefaultBase) }
    }

    return TrackInfo(
        artist, album, cover, base, palette, edge(bottom = true), edge(bottom = false),
        albumArtist, composer, lyricist, date, genre,
    )
}

/** Dominant hues of the artwork, filled up with relatives of the first so there are always four blobs. */
private fun paletteOf(pixels: IntArray, base: Color): List<Color> {
    val picked = ArtworkPalette.dominant(pixels).map { Color(it) }
    return if (picked.size >= 4) {
        picked
    } else {
        picked + variantsOf(picked.firstOrNull() ?: base).drop(picked.size.coerceAtLeast(1)).take(4 - picked.size)
    }
}
