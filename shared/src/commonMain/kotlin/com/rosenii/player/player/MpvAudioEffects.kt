package com.rosenii.player.player

/**
 * The music effects of [DspParams] as mpv's `af` value, shared by every platform that uses mpv; "" = no filter.
 * ReplayGain is not here: mpv reads the tags itself (`replaygain`). The reverb is an echo-based approximation of
 * [AudioDsp]'s, so it does not sound identical to the Media3 build.
 */
fun DspParams.mpvAudioFilter(): String {
    val filters = buildList {
        if (gain != 1f) add("volume=$gain")
        eqDb.take(AudioDsp.BANDS.size).forEachIndexed { i, db ->
            if (db != 0f) add("equalizer=f=${AudioDsp.BANDS[i].toInt()}:t=q:w=1.41:g=$db")
        }
        if (reverb) add("aecho=0.85:0.3:30|37|41|44:0.4|0.35|0.3|0.25")
        // As AudioDsp: 4:1 above -18 dBFS, 5 ms attack, 150 ms release, +5 dB of make-up gain.
        if (compressor) add("acompressor=threshold=0.126:ratio=4:attack=5:release=150:makeup=1.78")
    }
    return if (filters.isEmpty()) "" else filters.joinToString(",", prefix = "lavfi=[", postfix = "]")
}
