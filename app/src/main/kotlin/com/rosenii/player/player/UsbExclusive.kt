package com.rosenii.player.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * "USB exclusive": Android 14's bit-perfect mixer mode. The system hands the track to the USB DAC without mixing,
 * resampling or volume processing. When the phone or the DAC cannot do it for a song, that song plays normally.
 *
 * The page behind it ([UsbExclusiveSettings]) adds an optional output depth, a software volume, headroom, dither and
 * a buffer size, and counts clipped / invalid samples for the session.
 */
object UsbExclusive {
    enum class State { Idle, Active, Unsupported, NoDevice, NoFormat }

    var state by mutableStateOf(State.Idle)
        private set

    /** "96000 Hz · 24 bit" while [State.Active]. */
    var format by mutableStateOf("")
        private set

    /** Sample rate and depth the DAC is really given while [State.Active]; 0 otherwise. */
    var activeRate by mutableIntStateOf(0)
        private set
    var activeBits by mutableIntStateOf(0)
        private set

    /** What the sink hands over (rate · depth · channels); "" until playback. */
    var sourceInfo by mutableStateOf("")
        private set

    /** What the page chose. Set by the playback service; read for every write, so volume changes apply at once. */
    @Volatile
    var options: UsbExclusiveSettings = UsbExclusiveSettings()

    /** A plugged-in USB DAC as the page shows it. */
    data class Device(val name: String, val address: String, val maxRate: Int, val maxBits: Int)

    /** Session statistics measured before quantisation. */
    data class Stats(val peak: Float, val clipped: Long, val invalid: Long, val writes: Long)

    private val statsLock = Any()
    private var peak = 0f
    private var clipped = 0L
    private var invalid = 0L
    private var writes = 0L

    fun stats(): Stats = synchronized(statsLock) { Stats(peak, clipped, invalid, writes) }

    fun resetStats() = synchronized(statsLock) {
        peak = 0f
        clipped = 0L
        invalid = 0L
        writes = 0L
    }

    private fun record(meter: PcmMeter) = synchronized(statsLock) {
        peak = max(peak, meter.peak)
        clipped += meter.clipped
        invalid += meter.invalid
        writes++
    }

    @UnstableApi
    fun provider(context: Context): AudioOutputProvider = Provider(context.applicationContext)

    private fun usbDevice(manager: AudioManager): AudioDeviceInfo? =
        manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

    /** The USB DAC that is plugged in right now with the best bit-perfect rate and depth it offers, or null. */
    fun describeDevice(manager: AudioManager): Device? {
        val device = usbDevice(manager) ?: return null
        var rate = 0
        var bits = 0
        if (Build.VERSION.SDK_INT >= 34) {
            runCatching {
                manager.getSupportedMixerAttributes(device)
                    .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
                    .forEach {
                        rate = max(rate, it.format.sampleRate)
                        bits = max(bits, bitsOf(it.format.encoding))
                    }
            }
        }
        return Device(device.productName?.toString().orEmpty(), device.address.orEmpty(), rate, bits)
    }

    private val mediaAttributes: AudioAttributes
        get() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()

    private fun bytesOf(encoding: Int) = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        else -> 4
    }

    private fun bitsOf(encoding: Int) = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> 0
    }

    /**
     * Encodings to try, best first. Without a chosen depth only those that hold every bit of the source; a chosen
     * depth goes first, and with [UsbExclusiveSettings.depthCompat] the lossless ones follow as a fallback.
     */
    private fun wantedEncodings(sourceEncoding: Int, options: UsbExclusiveSettings): List<Int> {
        val lossless = if (sourceEncoding == C.ENCODING_PCM_16BIT) {
            listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT)
        } else {
            listOf(AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED)
        }
        val chosen = when (options.bitDepth) {
            16 -> listOf(AudioFormat.ENCODING_PCM_16BIT)
            24 -> listOf(AudioFormat.ENCODING_PCM_24BIT_PACKED)
            32 -> listOf(AudioFormat.ENCODING_PCM_32BIT)
            else -> return lossless
        }
        return if (options.depthCompat) chosen + lossless else chosen
    }

    /** Asks for bit-perfect playback of [config]; returns the sample encoding to open the track with, or null. */
    @RequiresApi(34)
    private fun request(
        manager: AudioManager,
        device: AudioDeviceInfo,
        config: AudioOutputProvider.OutputConfig,
        options: UsbExclusiveSettings,
    ): Int? {
        val candidates = manager.getSupportedMixerAttributes(device).filter {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                it.format.sampleRate == config.sampleRate &&
                it.format.channelMask == config.channelMask
        }
        val chosen = wantedEncodings(config.encoding, options)
            .firstNotNullOfOrNull { encoding -> candidates.firstOrNull { it.format.encoding == encoding } }
            ?: return null
        return chosen.format.encoding.takeIf { manager.setPreferredMixerAttributes(mediaAttributes, device, chosen) }
    }

    @UnstableApi
    private class Provider(context: Context) :
        ForwardingAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()) {
        private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
            val pcm = config.encoding == C.ENCODING_PCM_16BIT || config.encoding == C.ENCODING_PCM_FLOAT
            val chosen = UsbExclusive.options
            sourceInfo = describeSource(config)
            if (Build.VERSION.SDK_INT < 34) {
                state = State.Unsupported
                return super.getAudioOutput(config)
            }
            val device = usbDevice(manager)
            if (device == null) {
                state = State.NoDevice
                return super.getAudioOutput(config)
            }
            val encoding = if (pcm && !config.isOffload && !config.isTunneling) {
                runCatching { request(manager, device, config, chosen) }.getOrNull()
            } else {
                null
            }
            if (encoding == null) {
                clear()
                state = State.NoFormat
                return super.getAudioOutput(config)
            }
            val from = bytesOf(config.encoding)
            val to = bytesOf(encoding)
            val output = super.getAudioOutput(
                config.buildUpon().setEncoding(encoding).setBufferSize(bufferSize(config, from, to, chosen)).build(),
            )
            val bits = bitsOf(encoding)
            activeRate = config.sampleRate
            activeBits = bits
            format = "${config.sampleRate} Hz · $bits bit"
            state = State.Active
            val converter = PcmConverter(
                isFloat = config.encoding == C.ENCODING_PCM_FLOAT,
                targetBytes = to,
                targetFloat = encoding == AudioFormat.ENCODING_PCM_FLOAT,
            )
            return Converting(output, converter, from)
        }

        /** The sink's own size scaled to the new sample width, but never below the page's output buffer. */
        private fun bufferSize(config: AudioOutputProvider.OutputConfig, from: Int, to: Int, options: UsbExclusiveSettings): Int {
            val scaled = config.bufferSize / from * to
            val channels = Integer.bitCount(config.channelMask).coerceAtLeast(1)
            val frame = to * channels
            val wanted = (config.sampleRate.toLong() * options.frontBufferMs / 1000).toInt() * frame
            return max(scaled, wanted)
        }

        private fun describeSource(config: AudioOutputProvider.OutputConfig): String {
            val bits = when (config.encoding) {
                C.ENCODING_PCM_16BIT -> "16 bit"
                C.ENCODING_PCM_FLOAT -> "32 bit float"
                else -> "encoded"
            }
            return "${config.sampleRate} Hz · $bits · ${Integer.bitCount(config.channelMask)} ch"
        }

        private fun clear() {
            if (Build.VERSION.SDK_INT < 34) return
            val device = usbDevice(manager) ?: return
            runCatching { manager.clearPreferredMixerAttributes(mediaAttributes, device) }
        }

        override fun release() {
            clear()
            state = State.Idle
            activeRate = 0
            activeBits = 0
            format = ""
            sourceInfo = ""
            super.release()
        }
    }

    /**
     * Sits between the sink and the DAC. Converts what the sink writes to the DAC's sample width, applies the page's
     * gain and dither, and measures the samples. When nothing has to change the samples it only measures; the sink
     * keeps counting its own bytes either way.
     */
    @UnstableApi
    private class Converting(output: AudioOutput, private val converter: PcmConverter, private val sourceBytes: Int) :
        ForwardingAudioOutput(output) {
        private val meter = PcmMeter()

        override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
            val chosen = UsbExclusive.options
            val gain = chosen.gain
            val start = buffer.position()
            meter.reset()
            val done = if (converter.isPassThrough(gain)) {
                val finished = super.write(buffer, encodedAccessUnitCount, presentationTimeUs)
                converter.measure(buffer, start, buffer.position(), gain, meter)
                finished
            } else {
                val converted = converter.convert(buffer, gain, chosen.volumeSmooth, chosen.tpdf)
                super.write(converted, encodedAccessUnitCount, presentationTimeUs)
                // Count the samples the DAC took, in the sink's own width.
                val samples = converted.position() / converter.targetBytes
                buffer.position(start + samples * sourceBytes)
                converter.measure(buffer, start, buffer.position(), gain, meter)
                !buffer.hasRemaining()
            }
            record(meter)
            return done
        }
    }
}
