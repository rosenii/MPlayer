package com.rosenii.player.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToLong

/** Widens little-endian PCM (16-bit or float) to 24-bit packed or 32-bit integers without losing a bit. */
internal object PcmConvert {
    /** Converts the remaining samples of [source] (its position is not moved) for a [targetBytes] (3 or 4) wide output. */
    fun widen(source: ByteBuffer, isFloat: Boolean, targetBytes: Int): ByteBuffer {
        val input = source.duplicate().order(ByteOrder.nativeOrder())
        val sourceBytes = if (isFloat) 4 else 2
        val samples = input.remaining() / sourceBytes
        val out = ByteBuffer.allocateDirect(samples * targetBytes).order(ByteOrder.nativeOrder())
        // Full scale of the target; float is rounded at the target's own width, so 24-bit songs come back exactly.
        val scale = if (targetBytes == 3) 8_388_608L else 2_147_483_648L
        repeat(samples) {
            val value = if (isFloat) {
                (input.getFloat().toDouble() * scale).roundToLong().coerceIn(-scale, scale - 1)
            } else {
                input.getShort().toLong() * (scale / 32_768L)
            }.toInt()
            if (targetBytes == 3) {
                out.put(value.toByte()).put((value shr 8).toByte()).put((value shr 16).toByte())
            } else {
                out.putInt(value)
            }
        }
        out.flip()
        return out
    }
}
