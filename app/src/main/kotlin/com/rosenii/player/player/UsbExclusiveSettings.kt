package com.rosenii.player.player

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlin.math.pow

/** Where the USB volume is applied. */
enum class UsbVolumeMode { Auto, Software, Hardware }

/**
 * Settings → Advanced → Audio output → USB exclusive mode. Persisted in the same "settings" file as
 * [AudioOutputSettings], which carries the master switch ([AudioOutputSettings.usbExclusive]) and owns this object.
 */
@Immutable
data class UsbExclusiveSettings(
    /** Output sample rate in Hz; 0 = the song's own (bit-perfect). */
    val sampleRate: Int = 0,
    /** Output bit depth; 0 = the closest depth that holds every bit of the song. */
    val bitDepth: Int = 0,
    val volumeMode: UsbVolumeMode = UsbVolumeMode.Auto,
    /** Software volume, 0..1 linear amplitude. Independent of the system volume. */
    val volume: Float = 1f,
    /** Ramp the gain across a buffer instead of stepping, so volume changes do not click. */
    val volumeSmooth: Boolean = true,
    /** Attenuation applied before quantisation, in dB (0, -1, -2, ...). */
    val headroomDb: Int = 0,
    /** TPDF dither when the samples are re-quantised. */
    val tpdf: Boolean = false,
    /** Output (AudioTrack) buffer, in milliseconds. */
    val frontBufferMs: Int = 200,
    /** Fall back to the song's own depth when the DAC cannot take the chosen one. */
    val depthCompat: Boolean = true,
) {
    /** Linear gain before quantisation. The DAC's own volume stays untouched in hardware mode. */
    val gain: Float
        get() = 10f.pow(headroomDb / 20f) * if (volumeMode == UsbVolumeMode.Hardware) 1f else volume

    companion object {
        private const val P = "ao_usb_"
        val BIT_DEPTHS = listOf(0, 16, 24, 32)
        val HEADROOMS = listOf(0, -1, -2, -3, -6)
        const val FRONT_MIN = 50
        const val FRONT_MAX = 1000

        fun read(prefs: SharedPreferences): UsbExclusiveSettings {
            val d = UsbExclusiveSettings()
            return UsbExclusiveSettings(
                sampleRate = prefs.getInt(P + "sample_rate", 0).takeIf { it in AudioOutputSettings.SAMPLE_RATES } ?: 0,
                bitDepth = prefs.getInt(P + "bit_depth", 0).takeIf { it in BIT_DEPTHS } ?: 0,
                volumeMode = UsbVolumeMode.entries.getOrElse(prefs.getInt(P + "volume_mode", 0)) { UsbVolumeMode.Auto },
                volume = prefs.getFloat(P + "volume", d.volume).coerceIn(0f, 1f),
                volumeSmooth = prefs.getBoolean(P + "volume_smooth", d.volumeSmooth),
                headroomDb = prefs.getInt(P + "headroom", 0).takeIf { it in HEADROOMS } ?: 0,
                tpdf = prefs.getBoolean(P + "tpdf", d.tpdf),
                frontBufferMs = prefs.getInt(P + "front_buffer", d.frontBufferMs).coerceIn(FRONT_MIN, FRONT_MAX),
                depthCompat = prefs.getBoolean(P + "depth_compat", d.depthCompat),
            )
        }

        fun write(editor: SharedPreferences.Editor, s: UsbExclusiveSettings): SharedPreferences.Editor = editor
            .putInt(P + "sample_rate", s.sampleRate)
            .putInt(P + "bit_depth", s.bitDepth)
            .putInt(P + "volume_mode", s.volumeMode.ordinal)
            .putFloat(P + "volume", s.volume)
            .putBoolean(P + "volume_smooth", s.volumeSmooth)
            .putInt(P + "headroom", s.headroomDb)
            .putBoolean(P + "tpdf", s.tpdf)
            .putInt(P + "front_buffer", s.frontBufferMs)
            .putBoolean(P + "depth_compat", s.depthCompat)
    }
}
