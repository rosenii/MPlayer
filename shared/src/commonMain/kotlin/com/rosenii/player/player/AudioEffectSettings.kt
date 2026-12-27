package com.rosenii.player.player

import com.rosenii.player.KeyValueStore

/** The music effects a user can set, under the same keys as Android's audio output page. */
data class AudioEffectSettings(
    val replayGain: Boolean = false,
    val equalizer: Boolean = false,
    /** Gain in dB per band of [AudioDsp.BANDS]. */
    val eqDb: List<Float> = List(AudioDsp.BANDS.size) { 0f },
    val reverb: Boolean = false,
    val reverbAmount: Int = REVERB_DEFAULT,
    val reverbSize: Int = REVERB_DEFAULT,
    val compressor: Boolean = false,
) {
    fun dsp() = DspParams(
        eqDb = if (equalizer) eqDb else emptyList(), reverb = reverb,
        reverbAmount = reverbAmount, reverbSize = reverbSize, compressor = compressor,
    )

    fun save(store: KeyValueStore) {
        store.edit()
            .putBoolean("ao_replay_gain", replayGain)
            .putBoolean("ao_eq", equalizer)
            .putString("ao_eq_db", eqDb.joinToString(","))
            .putBoolean("ao_reverb", reverb)
            .putInt("ao_reverb_amount", reverbAmount)
            .putInt("ao_reverb_size", reverbSize)
            .putBoolean("ao_compressor", compressor)
            .apply()
    }

    companion object {
        fun read(store: KeyValueStore): AudioEffectSettings {
            val bands = store.getString("ao_eq_db", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }
            return AudioEffectSettings(
                replayGain = store.getBoolean("ao_replay_gain", false),
                equalizer = store.getBoolean("ao_eq", false),
                eqDb = bands?.takeIf { it.size == AudioDsp.BANDS.size } ?: List(AudioDsp.BANDS.size) { 0f },
                reverb = store.getBoolean("ao_reverb", false),
                reverbAmount = store.getInt("ao_reverb_amount", REVERB_DEFAULT).coerceIn(0, 100),
                reverbSize = store.getInt("ao_reverb_size", REVERB_DEFAULT).coerceIn(0, 100),
                compressor = store.getBoolean("ao_compressor", false),
            )
        }
    }
}
