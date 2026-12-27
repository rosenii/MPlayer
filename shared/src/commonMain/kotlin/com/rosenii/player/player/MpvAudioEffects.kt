package com.rosenii.player.player

import kotlin.math.roundToInt

/**
 * The music effects of [DspParams] as mpv's `af` value, shared by every platform that uses mpv; "" = no filter.
 * ReplayGain is not here: mpv reads the tags itself (`replaygain`). The reverb is an echo-based approximation of
 * [AudioDsp]'s, so it does not sound identical to the Media3 build.
 *
 * [available] names the libavfilter filters the platform's libmpv was built with ([MpvPlatform.audioFilters]).
 * A graph naming a missing filter fails as a whole, so effects the build cannot do are left out.
 */
fun DspParams.mpvAudioFilter(available: Set<String>): String {
    val filters = buildList {
        if (gain != 1f && "volume" in available) add("volume=$gain")
        eqDb.take(AudioDsp.BANDS.size).forEachIndexed { i, db ->
            if (db != 0f && "equalizer" in available) add("equalizer=f=${AudioDsp.BANDS[i].toInt()}:t=q:w=1.41:g=$db")
        }
        if (reverb && reverbAmount > 0 && "aecho" in available) add(reverbFilter())
        // As AudioDsp: 4:1 above -18 dBFS, 5 ms attack, 150 ms release, +5 dB of make-up gain.
        if (compressor && "acompressor" in available) add("acompressor=threshold=0.126:ratio=4:attack=5:release=150:makeup=1.78")
    }
    return if (filters.isEmpty()) "" else filters.joinToString(",", prefix = "lavfi=[", postfix = "]")
}

/**
 * aecho multiplies everything, the dry signal too, by its second argument, so that one stays 1: the dry level is the
 * first argument (as AudioDsp's), and each echo's level is its decay.
 */
private fun DspParams.reverbFilter(): String {
    val amount = reverbAmount.coerceIn(0, 100) / 100f
    val scale = 0.5f + reverbSize.coerceIn(0, 100) / 100f
    fun round(value: Float) = (value * 1000).roundToInt() / 1000f
    val delays = listOf(30, 37, 41, 44).joinToString("|") { round(it * scale).toString() }
    val decays = listOf(0.24f, 0.21f, 0.18f, 0.15f).joinToString("|") { round(it * amount).toString() }
    return "aecho=${round(1f - 0.3f * amount)}:1:$delays:$decays"
}
