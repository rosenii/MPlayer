package com.rosenii.player.desktop

import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Decodes a JPEG, PNG, GIF or BMP no larger than needed, turned the way its EXIF data says; null for other formats.
 * [edge] limits the longer side, or the shorter one when [shortSide] is set (square thumbnails).
 */
internal fun decodeScaled(file: File, edge: Int, shortSide: Boolean): BufferedImage? = runCatching {
    ImageIO.createImageInputStream(file)?.use { input ->
        val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return@use null
        try {
            reader.input = input
            val width = reader.getWidth(0)
            val height = reader.getHeight(0)
            val side = if (shortSide) minOf(width, height) else maxOf(width, height)
            val param = reader.defaultReadParam
            // Skipping pixels while reading keeps a 100 megapixel photo out of memory.
            val step = (side / edge).coerceAtLeast(1)
            param.setSourceSubsampling(step, step, 0, 0)
            val image = reader.read(0, param)
            val current = if (shortSide) minOf(image.width, image.height) else maxOf(image.width, image.height)
            orient(image, minOf(1.0, edge.toDouble() / current), exifOrientation(file))
        } finally {
            reader.dispose()
        }
    }
}.getOrNull()

private fun orient(image: BufferedImage, scale: Double, orientation: Int): BufferedImage {
    val w = maxOf(1, (image.width * scale).toInt())
    val h = maxOf(1, (image.height * scale).toInt())
    val turned = orientation in 5..8
    val result = BufferedImage(if (turned) h else w, if (turned) w else h, BufferedImage.TYPE_INT_ARGB)
    val transform = when (orientation) {
        2 -> AffineTransform(-1.0, 0.0, 0.0, 1.0, w.toDouble(), 0.0)
        3 -> AffineTransform(-1.0, 0.0, 0.0, -1.0, w.toDouble(), h.toDouble())
        4 -> AffineTransform(1.0, 0.0, 0.0, -1.0, 0.0, h.toDouble())
        5 -> AffineTransform(0.0, 1.0, 1.0, 0.0, 0.0, 0.0)
        6 -> AffineTransform(0.0, 1.0, -1.0, 0.0, h.toDouble(), 0.0)
        7 -> AffineTransform(0.0, -1.0, -1.0, 0.0, h.toDouble(), w.toDouble())
        8 -> AffineTransform(0.0, -1.0, 1.0, 0.0, 0.0, w.toDouble())
        else -> AffineTransform()
    }
    val graphics = result.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    graphics.transform(transform)
    graphics.drawImage(image, 0, 0, w, h, null)
    graphics.dispose()
    return result
}

/** The orientation tag of a JPEG's EXIF block, 1 (as stored) when there is none. */
internal fun exifOrientation(file: File): Int = runCatching {
    val data = file.inputStream().use { it.readNBytes(128 * 1024) }
    fun u(i: Int) = data[i].toInt() and 0xFF
    if (u(0) != 0xFF || u(1) != 0xD8) return 1
    var at = 2
    while (u(at) == 0xFF && u(at + 1) != 0xDA) {
        val length = (u(at + 2) shl 8) or u(at + 3)
        if (u(at + 1) == 0xE1 && String(data, at + 4, 4, Charsets.US_ASCII) == "Exif") {
            val tiff = at + 10
            val little = u(tiff) == 'I'.code
            fun short(i: Int) = if (little) u(i) or (u(i + 1) shl 8) else (u(i) shl 8) or u(i + 1)
            fun int(i: Int) = if (little) short(i) or (short(i + 2) shl 16) else (short(i) shl 16) or short(i + 2)
            val directory = tiff + int(tiff + 4)
            for (n in 0 until short(directory)) {
                val entry = directory + 2 + n * 12
                if (short(entry) == 0x0112) return short(entry + 8).takeIf { it in 1..8 } ?: 1
            }
            return 1
        }
        at += 2 + length
    }
    1
}.getOrDefault(1)
