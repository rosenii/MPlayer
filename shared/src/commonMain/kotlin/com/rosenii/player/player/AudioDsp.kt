package com.rosenii.player.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** The reverb sliders' middle position, which is the sound the reverb had before it could be adjusted. */
const val REVERB_DEFAULT = 50

/** What the DSP stage does. Replaced as a whole, so the audio thread always sees a consistent set. */
data class DspParams(
    /** Linear replay-gain factor of the current song (1 = unchanged). */
    val gain: Float = 1f,
    /** Gain in dB per band of [AudioDsp.BANDS]; empty = equalizer off. */
    val eqDb: List<Float> = emptyList(),
    val reverb: Boolean = false,
    /** Reverb strength in percent; only used while [reverb] is on. */
    val reverbAmount: Int = REVERB_DEFAULT,
    /** Reverb room size in percent: longer delays, and on Media3 a longer tail. */
    val reverbSize: Int = REVERB_DEFAULT,
    val compressor: Boolean = false,
) {
    val idle: Boolean get() = gain == 1f && eqDb.all { it == 0f } && !reverb && !compressor
}

/** Gain, 10-band equalizer, reverb and compressor on interleaved float frames. Plain Kotlin, no Android. */
class AudioDsp(private val sampleRate: Int, private val channels: Int, val params: DspParams) {
    /** One peaking filter (RBJ cookbook), with its own state per channel. */
    private inner class Biquad(freq: Float, db: Float) {
        private val a = 10.0.pow(db / 40.0)
        private val w = 2 * PI * freq / sampleRate
        private val alpha = sin(w) / (2 * 1.41)
        private val a0 = 1 + alpha / a
        private val b0 = ((1 + alpha * a) / a0).toFloat()
        private val b1 = (-2 * cos(w) / a0).toFloat()
        private val b2 = ((1 - alpha * a) / a0).toFloat()
        private val a2 = ((1 - alpha / a) / a0).toFloat()
        private val z1 = FloatArray(channels)
        private val z2 = FloatArray(channels)

        fun run(x: Float, c: Int): Float {
            val y = b0 * x + z1[c]
            z1[c] = b1 * x - b1 * y + z2[c]
            z2[c] = b2 * x - a2 * y
            return y
        }
    }

    private class Delay(size: Int) {
        val line = FloatArray(max(1, size))
        var at = 0
        var low = 0f
        fun next() {
            at = (at + 1) % line.size
        }
    }

    private val filters = BANDS.indices
        .filter { params.eqDb.getOrElse(it) { 0f } != 0f && BANDS[it] < sampleRate * 0.45f }
        .map { Biquad(BANDS[it], params.eqDb[it]) }

    private val roomSize = params.reverbSize.coerceIn(0, 100) / 100f
    /** Delay lengths relative to the default room: 0.5x to 1.5x. */
    private val roomScale = 0.5f + roomSize
    private val feedback = 0.70f + 0.16f * roomSize
    private val amount = params.reverbAmount.coerceIn(0, 100) / 100f
    private val dry = 1f - 0.3f * amount
    private val wet = 0.6f * amount

    // Schroeder reverb: four damped combs side by side, then one all-pass.
    private val combs = if (params.reverb) {
        List(channels) { c -> COMB_MS.map { Delay((sampleRate * (it * roomScale + c * 0.5f) / 1000f).toInt()) } }
    } else {
        emptyList()
    }
    private val allPasses = if (params.reverb) List(channels) { Delay(sampleRate * 5 / 1000) } else emptyList()

    private var envelope = 0f
    private val attack = coefficient(5f)
    private val release = coefficient(150f)

    private fun coefficient(ms: Float) = kotlin.math.exp(-1.0 / (sampleRate * ms / 1000.0)).toFloat()

    private fun reverb(x: Float, c: Int): Float {
        var sum = 0f
        for (comb in combs[c]) {
            val out = comb.line[comb.at]
            comb.low = out * 0.7f + comb.low * 0.3f
            comb.line[comb.at] = x + comb.low * feedback
            comb.next()
            sum += out
        }
        val all = allPasses[c]
        val delayed = all.line[all.at]
        val input = sum / COMB_MS.size
        all.line[all.at] = input + delayed * 0.5f
        all.next()
        return x * dry + (delayed - input * 0.5f) * wet
    }

    /** Processes one frame (one sample per channel) in place. */
    fun process(frame: FloatArray) {
        var peak = 0f
        for (c in 0 until channels) {
            var x = frame[c] * params.gain
            for (filter in filters) x = filter.run(x, c)
            if (params.reverb) x = reverb(x, c)
            frame[c] = x
            peak = max(peak, abs(x))
        }
        var factor = 1f
        if (params.compressor) {
            val k = if (peak > envelope) attack else release
            envelope = k * envelope + (1 - k) * peak
            // 4:1 above -18 dBFS, then +5 dB of make-up gain.
            if (envelope > THRESHOLD) factor = (envelope / THRESHOLD).pow(1f / 4f - 1f)
            factor *= MAKEUP
        }
        for (c in 0 until channels) frame[c] = (frame[c] * factor).coerceIn(-1f, 1f)
    }

    companion object {
        val BANDS = listOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f)
        private val COMB_MS = listOf(29.7f, 37.1f, 41.1f, 43.7f)
        private const val THRESHOLD = 0.126f
        private const val MAKEUP = 1.78f

        /**
         * The linear replay-gain factor from a song's tags (name to value, names in any case). The track gain wins over
         * the album gain; the peak tag, when there is one, keeps a positive gain from clipping.
         */
        fun replayGain(tags: Map<String, String>): Float {
            val t = tags.mapKeys { it.key.uppercase() }
            fun number(key: String) = t[key]?.trim()?.split(' ', 'd', 'D')?.firstOrNull()?.toFloatOrNull()
            var peak = number("REPLAYGAIN_TRACK_PEAK")
            var db = number("REPLAYGAIN_TRACK_GAIN")
            if (db == null) {
                db = number("REPLAYGAIN_ALBUM_GAIN")
                peak = number("REPLAYGAIN_ALBUM_PEAK")
            }
            // Opus: Q7.8 dB relative to -23 LUFS, 5 dB below the ReplayGain reference.
            if (db == null) db = number("R128_TRACK_GAIN")?.let { it / 256f + 5f }
            if (db == null) return 1f
            val factor = 10f.pow(db.coerceIn(-30f, 20f) / 20f)
            return if (peak != null && peak > 0f) minOf(factor, 1f / peak) else factor
        }
    }
}
