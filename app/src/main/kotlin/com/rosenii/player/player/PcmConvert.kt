package com.rosenii.player.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToLong

/** What the samples looked like before they were quantised (see [PcmConverter.measure]). */
internal class PcmMeter {
    /** Largest |sample| after gain, 1.0 = full scale. */
    var peak = 0f

    /** Samples that went past full scale and were clamped. */
    var clipped = 0L

    /** NaN or infinite samples; they are replaced by silence. */
    var invalid = 0L

    fun reset() {
        peak = 0f
        clipped = 0L
        invalid = 0L
    }
}

/**
 * Converts little-endian PCM (16-bit or float) to 16/24/32-bit integers or float for the USB output, applying a gain
 * (volume and headroom) and optional TPDF dither on the way, and can measure the samples before they are quantised.
 * One instance serves one output; it is used from the audio thread only.
 */
internal class PcmConverter(
    private val isFloat: Boolean,
    /** Bytes per output sample: 2, 3 or 4. */
    val targetBytes: Int,
    private val targetFloat: Boolean,
) {
    private val sourceBytes = if (isFloat) 4 else 2
    private var scratch: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var lastGain = Float.NaN
    private var seed = 0x2545F491

    /** True when the samples can go to the DAC untouched: same layout, unity gain and nothing to dither. */
    fun isPassThrough(gain: Float): Boolean =
        gain == 1f && targetFloat == isFloat && (targetFloat || targetBytes == sourceBytes)

    /**
     * Looks at the samples of [source] from [start] to [end] (byte positions), as they are after [gain] and before
     * they are quantised, without changing them or moving the position.
     */
    fun measure(source: ByteBuffer, start: Int, end: Int, gain: Float, meter: PcmMeter) {
        if (end <= start) return
        val input = source.duplicate().order(ByteOrder.nativeOrder())
        input.limit(end)
        input.position(start)
        repeat(input.remaining() / sourceBytes) {
            val x = if (isFloat) input.getFloat().toDouble() else input.getShort() / 32768.0
            if (x.isNaN() || x.isInfinite()) {
                meter.invalid++
            } else {
                val a = abs(x * gain)
                if (a > meter.peak) meter.peak = a.toFloat()
                if (a > 1.0) meter.clipped++
            }
        }
    }

    /**
     * Converts the remaining samples of [source] (its position is not moved). The result is only valid until the
     * next call. [smooth] ramps from the previous gain to [gain] across the buffer.
     */
    fun convert(source: ByteBuffer, gain: Float, smooth: Boolean, dither: Boolean): ByteBuffer {
        val input = source.duplicate().order(ByteOrder.nativeOrder())
        val samples = input.remaining() / sourceBytes
        val needed = samples * targetBytes
        if (scratch.capacity() < needed) {
            scratch = ByteBuffer.allocateDirect(needed + needed / 4).order(ByteOrder.nativeOrder())
        }
        val out = scratch
        out.clear()

        val from = if (smooth && !lastGain.isNaN()) lastGain else gain
        val step = if (samples > 0) (gain - from) / samples else 0f
        lastGain = gain

        // Full scale of an integer target; float is rounded at the target's own width, so 24-bit songs come back exactly.
        val scale = when (targetBytes) {
            2 -> 32_768.0
            3 -> 8_388_608.0
            else -> 2_147_483_648.0
        }
        val low = -scale
        val high = scale - 1.0
        var g = from
        repeat(samples) {
            val raw = if (isFloat) input.getFloat().toDouble() else input.getShort() / 32768.0
            // Invalid samples become silence.
            val y = if (raw.isNaN() || raw.isInfinite()) 0.0 else raw * g
            g += step
            if (targetFloat) {
                out.putFloat(y.coerceIn(-1.0, 1.0).toFloat())
            } else {
                var v = y * scale
                if (dither) v += triangular()
                val q = v.roundToLong().toDouble().coerceIn(low, high).toLong().toInt()
                when (targetBytes) {
                    2 -> out.putShort(q.toShort())
                    3 -> out.put(q.toByte()).put((q shr 8).toByte()).put((q shr 16).toByte())
                    else -> out.putInt(q)
                }
            }
        }
        out.flip()
        return out
    }

    /** TPDF noise of +-1 LSB: the difference of two uniform values in [0, 1). */
    private fun triangular(): Double = uniform() - uniform()

    private fun uniform(): Double {
        var x = seed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        seed = x
        return (x ushr 8) / 16_777_216.0
    }
}
