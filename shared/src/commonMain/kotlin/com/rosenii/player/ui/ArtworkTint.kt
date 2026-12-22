package com.rosenii.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

/**
 * A page tint taken from the lower part of the artwork: the average colour, pushed dark (for dark theme)
 * or pastel (for light theme) so text drawn over it stays readable. [Color.Unspecified] when unreadable.
 */
fun ImageBitmap.dominantTint(dark: Boolean): Color {
    val w = width
    val h = height
    if (w <= 0 || h <= 0) return Color.Unspecified
    val startY = (h * 0.55f).toInt()
    val pixels = IntArray(w * (h - startY))
    try {
        readPixels(pixels, startY = startY, width = w, height = h - startY)
    } catch (_: Exception) {
        return Color.Unspecified
    }
    val stepX = maxOf(1, w / 24)
    val stepY = maxOf(1, (h - startY) / 16)
    var r = 0L
    var g = 0L
    var b = 0L
    var n = 0
    for (y in 0 until h - startY step stepY) {
        for (x in 0 until w step stepX) {
            val px = pixels[y * w + x]
            r += (px shr 16) and 0xFF
            g += (px shr 8) and 0xFF
            b += px and 0xFF
            n++
        }
    }
    if (n == 0) return Color.Unspecified
    // RGB to HSV, then replace saturation and brightness.
    val red = (r / n) / 255f
    val green = (g / n) / 255f
    val blue = (b / n) / 255f
    val max = maxOf(red, green, blue)
    val delta = max - minOf(red, green, blue)
    val hue = when {
        delta == 0f -> 0f
        max == red -> 60f * ((green - blue) / delta).mod(6f)
        max == green -> 60f * ((blue - red) / delta + 2f)
        else -> 60f * ((red - green) / delta + 4f)
    }
    val saturation = if (max == 0f) 0f else delta / max
    return if (dark) {
        Color.hsv(hue, minOf(saturation * 1.1f, 0.7f), 0.24f)
    } else {
        Color.hsv(hue, minOf(saturation * 0.45f, 0.3f), 0.95f)
    }
}
