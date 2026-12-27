package com.rosenii.player.player

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable

/** What happens while another app holds the audio focus for a moment (notification, navigation prompt). */
enum class FocusLoss { Duck, Pause }

/** Settings → Advanced → Audio output, persisted in the shared "settings" file. */
@Immutable
data class AudioOutputSettings(
    val audioFocus: Boolean = true,
    val focusLoss: FocusLoss = FocusLoss.Duck,
    val replayGain: Boolean = false,
    val fade: Boolean = false,
    /** Output sample rate in Hz; 0 = the song's own. */
    val sampleRate: Int = 0,
    /** Playback speed music starts at. */
    val speed: Float = 1f,
    val equalizer: Boolean = false,
    val eqDb: List<Float> = List(AudioDsp.BANDS.size) { 0f },
    val reverb: Boolean = false,
    val reverbAmount: Int = REVERB_DEFAULT,
    val reverbSize: Int = REVERB_DEFAULT,
    val compressor: Boolean = false,
    /** Bit-perfect output to a USB DAC (M Pro). */
    val usbExclusive: Boolean = false,
    /** The USB exclusive configuration page; only used while [usbExclusive] is on. */
    val usb: UsbExclusiveSettings = UsbExclusiveSettings(),
) {
    /**
     * What the player should really do. USB exclusive (M Pro) leaves the samples alone, so everything that would
     * change them is off, and a short focus loss pauses instead of lowering the volume. Only the sample rate
     * chosen on the USB page (0 = the song's own) is kept.
     */
    fun effective(pro: Boolean): AudioOutputSettings = if (usbExclusive && pro) {
        copy(
            focusLoss = FocusLoss.Pause, replayGain = false, fade = false, sampleRate = usb.sampleRate, speed = 1f,
            equalizer = false, reverb = false, compressor = false,
        )
    } else {
        copy(usbExclusive = false)
    }

    /**
     * True while something has to touch the samples. High-resolution (float) output skips every processor, so the
     * player is then built with 16-bit output.
     */
    val processing: Boolean get() = replayGain || equalizer || reverb || compressor || sampleRate != 0 || speed != 1f

    /** The parts a running player cannot change: it is rebuilt before the next item when they differ. */
    fun engineKey(): Triple<Boolean, Int, Boolean> = Triple(processing, sampleRate, usbExclusive)

    fun dsp(gain: Float) = DspParams(
        gain = if (replayGain) gain else 1f,
        eqDb = if (equalizer) eqDb else emptyList(),
        reverb = reverb,
        reverbAmount = reverbAmount,
        reverbSize = reverbSize,
        compressor = compressor,
    )

    companion object {
        private const val P = "ao_"
        val SAMPLE_RATES = listOf(0, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000)
        val SPEEDS = listOf(0.5f, 0.75f, 0.8f, 0.9f, 0.95f, 1f, 1.05f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 3.5f, 4f)

        fun read(prefs: SharedPreferences): AudioOutputSettings {
            val bands = prefs.getString(P + "eq_db", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }
            return AudioOutputSettings(
                // The audio focus switch used to live on the Media3 page: keep what was chosen there.
                audioFocus = prefs.getBoolean(P + "focus", Media3Settings.read(prefs).effective().audioFocus),
                focusLoss = FocusLoss.entries.getOrElse(prefs.getInt(P + "focus_loss", 0)) { FocusLoss.Duck },
                replayGain = prefs.getBoolean(P + "replay_gain", false),
                fade = prefs.getBoolean(P + "fade", false),
                sampleRate = prefs.getInt(P + "sample_rate", 0).takeIf { it in SAMPLE_RATES } ?: 0,
                speed = prefs.getFloat(P + "speed", 1f).takeIf { it in SPEEDS } ?: 1f,
                equalizer = prefs.getBoolean(P + "eq", false),
                eqDb = bands?.takeIf { it.size == AudioDsp.BANDS.size } ?: List(AudioDsp.BANDS.size) { 0f },
                reverb = prefs.getBoolean(P + "reverb", false),
                reverbAmount = prefs.getInt(P + "reverb_amount", REVERB_DEFAULT).coerceIn(0, 100),
                reverbSize = prefs.getInt(P + "reverb_size", REVERB_DEFAULT).coerceIn(0, 100),
                compressor = prefs.getBoolean(P + "compressor", false),
                usbExclusive = prefs.getBoolean(P + "usb_exclusive", false),
                usb = UsbExclusiveSettings.read(prefs),
            )
        }

        fun write(prefs: SharedPreferences, s: AudioOutputSettings) {
            val editor = prefs.edit()
                .putBoolean(P + "focus", s.audioFocus)
                .putInt(P + "focus_loss", s.focusLoss.ordinal)
                .putBoolean(P + "replay_gain", s.replayGain)
                .putBoolean(P + "fade", s.fade)
                .putInt(P + "sample_rate", s.sampleRate)
                .putFloat(P + "speed", s.speed)
                .putBoolean(P + "eq", s.equalizer)
                .putString(P + "eq_db", s.eqDb.joinToString(","))
                .putBoolean(P + "reverb", s.reverb)
                .putInt(P + "reverb_amount", s.reverbAmount)
                .putInt(P + "reverb_size", s.reverbSize)
                .putBoolean(P + "compressor", s.compressor)
                .putBoolean(P + "usb_exclusive", s.usbExclusive)
            UsbExclusiveSettings.write(editor, s.usb).apply()
        }
    }
}
