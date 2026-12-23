package com.rosenii.player.ui

/**
 * Background colours taken from a cover, as ARGB ints. The platform supplies an n x n grid of pixels, row by row
 * (Android scales the bitmap down with filtering, iOS samples it); the choice of colours is the same everywhere.
 */
object ArtworkPalette {
    const val AVERAGE_GRID = 24
    const val PALETTE_GRID = 32
    const val EDGE_GRID = 24

    private fun red(c: Int) = (c shr 16) and 0xff
    private fun green(c: Int) = (c shr 8) and 0xff
    private fun blue(c: Int) = c and 0xff
    private fun rgb(r: Int, g: Int, b: Int) = (0xff shl 24) or (r shl 16) or (g shl 8) or b

    private class Sum {
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var weight = 0.0

        fun add(c: Int, w: Double) {
            r += red(c) * w
            g += green(c) * w
            b += blue(c) * w
            weight += w
        }

        fun color() = rgb((r / weight).toInt(), (g / weight).toInt(), (b / weight).toInt())
    }

    private fun saturation(c: Int): Float {
        val max = maxOf(red(c), green(c), blue(c))
        return if (max == 0) 0f else (max - minOf(red(c), green(c), blue(c))).toFloat() / max
    }

    private fun value(c: Int): Float = maxOf(red(c), green(c), blue(c)) / 255f

    private fun hue(c: Int): Float {
        val r = red(c)
        val g = green(c)
        val b = blue(c)
        val max = maxOf(r, g, b)
        val delta = (max - minOf(r, g, b)).toFloat()
        if (delta <= 0f) return 0f
        val h = when (max) {
            r -> (g - b) / delta
            g -> (b - r) / delta + 2f
            else -> (r - g) / delta + 4f
        } * 60f
        return if (h < 0f) h + 360f else h
    }

    /** Saturation-weighted average: grey pixels count for little. [grid] is AVERAGE_GRID squared. */
    fun average(grid: IntArray): Int {
        val sum = Sum()
        for (c in grid) sum.add(c, (0.15f + saturation(c) * value(c)).toDouble())
        return sum.color()
    }

    /** Up to four dominant hues, strongest first; empty for a grey cover. [grid] is PALETTE_GRID squared. */
    fun dominant(grid: IntArray): List<Int> {
        val buckets = Array(12) { Sum() }
        for (c in grid) {
            val s = saturation(c)
            val v = value(c)
            if (s < 0.18f || v < 0.18f) continue
            buckets[(hue(c) / 30f).toInt().coerceIn(0, 11)].add(c, (s * v).toDouble())
        }
        val top = buckets.filter { it.weight > 0.0 }.sortedByDescending { it.weight }
        val best = top.firstOrNull()?.weight ?: return emptyList()
        return top.filter { it.weight >= best * 0.12 }.take(4).map { it.color() }
    }

    /**
     * Plain average of the outer quarter of one edge in three parts: bottom gives left / middle / right, otherwise
     * the right edge gives top / middle / bottom. [grid] is EDGE_GRID squared.
     */
    fun edge(grid: IntArray, bottom: Boolean): List<Int> {
        val n = EDGE_GRID
        return List(3) { part ->
            val sum = Sum()
            for (along in part * n / 3 until (part + 1) * n / 3) for (depth in 0 until n / 4) {
                val x = if (bottom) along else n - 1 - depth
                val y = if (bottom) n - 1 - depth else along
                sum.add(grid[y * n + x], 1.0)
            }
            sum.color()
        }
    }
}
