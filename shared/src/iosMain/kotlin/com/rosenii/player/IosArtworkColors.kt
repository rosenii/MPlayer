package com.rosenii.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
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
private fun PixelMap.sample(column: Int, row: Int, n: Int): Color =
    this[((column * 2 + 1) * width / (n * 2)).coerceIn(0, width - 1), ((row * 2 + 1) * height / (n * 2)).coerceIn(0, height - 1)]

private fun mean(colors: List<Pair<Color, Float>>): Color {
    var r = 0f
    var g = 0f
    var b = 0f
    var total = 0f
    for ((color, weight) in colors) {
        r += color.red * weight
        g += color.green * weight
        b += color.blue * weight
        total += weight
    }
    if (total <= 0f) return DefaultBase
    return Color((r / total).coerceIn(0f, 1f), (g / total).coerceIn(0f, 1f), (b / total).coerceIn(0f, 1f))
}

/** HSV saturation and value. */
private fun Color.saturationValue(): Pair<Float, Float> {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    return (if (max <= 0f) 0f else (max - min) / max) to max
}

private fun Color.hue(): Float {
    val max = maxOf(red, green, blue)
    val delta = max - minOf(red, green, blue)
    if (delta <= 0f) return 0f
    val h = when (max) {
        red -> (green - blue) / delta
        green -> (blue - red) / delta + 2f
        else -> (red - green) / delta + 4f
    } * 60f
    return if (h < 0f) h + 360f else h
}

private fun averageOf(pixels: PixelMap): Color = mean(
    buildList {
        for (y in 0 until 24) for (x in 0 until 24) {
            val color = pixels.sample(x, y, 24)
            val (s, v) = color.saturationValue()
            add(color to 0.15f + s * v)
        }
    },
)

private fun paletteOf(pixels: PixelMap, base: Color): List<Color> {
    val buckets = List(12) { mutableListOf<Pair<Color, Float>>() }
    for (y in 0 until 32) for (x in 0 until 32) {
        val color = pixels.sample(x, y, 32)
        val (s, v) = color.saturationValue()
        if (s < 0.18f || v < 0.18f) continue
        buckets[(color.hue() / 30f).toInt().coerceIn(0, 11)].add(color to s * v)
    }
    val weighted = buckets.map { bucket -> bucket to bucket.sumOf { it.second.toDouble() } }
        .filter { it.second > 0.0 }
        .sortedByDescending { it.second }
    val best = weighted.firstOrNull()?.second ?: 0.0
    val picked = weighted.filter { it.second >= best * 0.12 }.take(4).map { mean(it.first) }
    return if (picked.size >= 4) picked
    else picked + variantsOf(picked.firstOrNull() ?: base).drop(picked.size.coerceAtLeast(1)).take(4 - picked.size)
}

/** Average of the outer quarter of one edge in three parts. */
private fun edgeColors(pixels: PixelMap, bottom: Boolean): List<Color> {
    val n = 24
    return List(3) { part ->
        mean(
            buildList {
                for (along in part * n / 3 until (part + 1) * n / 3) for (depth in 0 until n / 4) {
                    val x = if (bottom) along else n - 1 - depth
                    val y = if (bottom) n - 1 - depth else along
                    add(pixels.sample(x, y, n) to 1f)
                }
            },
        )
    }
}
