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

/**
 * "USB exclusive": Android 14's bit-perfect mixer mode. The system hands the track to the USB DAC without mixing,
 * resampling or volume processing. When the phone or the DAC cannot do it for a song, that song plays normally.
 */
object UsbExclusive {
    enum class State { Idle, Active, Unsupported, NoDevice, NoFormat }

    var state by mutableStateOf(State.Idle)
        private set

    /** "96000 Hz · 24 bit" while [State.Active]. */
    var format by mutableStateOf("")
        private set

    @UnstableApi
    fun provider(context: Context): AudioOutputProvider = Provider(context.applicationContext)

    private fun usbDevice(manager: AudioManager): AudioDeviceInfo? =
        manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

    private val mediaAttributes: AudioAttributes
        get() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()

    private fun bytesOf(encoding: Int) = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        else -> 4
    }

    /** Asks for bit-perfect playback of [config]; returns the sample encoding to open the track with, or null. */
    @RequiresApi(34)
    private fun request(manager: AudioManager, device: AudioDeviceInfo, config: AudioOutputProvider.OutputConfig): Int? {
        val candidates = manager.getSupportedMixerAttributes(device).filter {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                it.format.sampleRate == config.sampleRate &&
                it.format.channelMask == config.channelMask
        }
        // Only encodings that hold every bit of the source, closest first.
        val wanted = if (config.encoding == C.ENCODING_PCM_16BIT) {
            listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT)
        } else {
            listOf(AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED)
        }
        val chosen = wanted.firstNotNullOfOrNull { encoding -> candidates.firstOrNull { it.format.encoding == encoding } }
            ?: return null
        return chosen.format.encoding.takeIf { manager.setPreferredMixerAttributes(mediaAttributes, device, chosen) }
    }

    @UnstableApi
    private class Provider(context: Context) :
        ForwardingAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()) {
        private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
            val pcm = config.encoding == C.ENCODING_PCM_16BIT || config.encoding == C.ENCODING_PCM_FLOAT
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
                runCatching { request(manager, device, config) }.getOrNull()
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
                config.buildUpon().setEncoding(encoding).setBufferSize(config.bufferSize / from * to).build(),
            )
            format = "${config.sampleRate} Hz · ${if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 32 else to * 8} bit"
            state = State.Active
            return if (encoding == config.encoding) {
                output
            } else {
                Widening(output, config.encoding == C.ENCODING_PCM_FLOAT, to)
            }
        }

        private fun clear() {
            if (Build.VERSION.SDK_INT < 34) return
            val device = usbDevice(manager) ?: return
            runCatching { manager.clearPreferredMixerAttributes(mediaAttributes, device) }
        }

        override fun release() {
            clear()
            state = State.Idle
            super.release()
        }
    }

    /** Converts what the sink writes to the DAC's integer width; the sink keeps counting its own bytes. */
    @UnstableApi
    private class Widening(output: AudioOutput, private val isFloat: Boolean, private val targetBytes: Int) :
        ForwardingAudioOutput(output) {
        override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
            val converted = PcmConvert.widen(buffer, isFloat, targetBytes)
            super.write(converted, encodedAccessUnitCount, presentationTimeUs)
            val samples = converted.position() / targetBytes
            buffer.position(buffer.position() + samples * if (isFloat) 4 else 2)
            return !buffer.hasRemaining()
        }
    }
}
