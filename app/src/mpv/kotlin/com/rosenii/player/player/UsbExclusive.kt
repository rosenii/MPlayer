package com.rosenii.player.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.jdtech.mpv.MPVLib
import kotlin.math.max

/**
 * "USB exclusive" of the mpv build: Android 14's bit-perfect mixer mode, with mpv's AudioTrack output opened in the
 * DAC's own format (scripts/patch-mpv-usb.py). The state read by the page matches the Media3 build's.
 */
object UsbExclusive {
    /** [NoBuild]: the libmpv in this APK was built without the USB output patch. */
    enum class State { Idle, Active, Unsupported, NoDevice, NoFormat, NoBuild }

    var state by mutableStateOf(State.Idle)
        internal set

    /** "96000 Hz · 24 bit" while [State.Active]. */
    var format by mutableStateOf("")
        internal set

    var activeRate by mutableIntStateOf(0)
        internal set
    var activeBits by mutableIntStateOf(0)
        internal set

    /** The song's rate · depth · channels; "" until playback. */
    var sourceInfo by mutableStateOf("")
        internal set

    /** A plugged-in USB DAC as the page shows it. */
    data class Device(val name: String, val address: String, val maxRate: Int, val maxBits: Int)

    /** Session statistics measured before quantisation. */
    data class Stats(val peak: Float, val clipped: Long, val invalid: Long, val writes: Long)

    private var session = Stats(0f, 0, 0, 0)

    @Synchronized
    fun stats(): Stats = session

    @Synchronized
    fun resetStats() {
        session = Stats(0f, 0, 0, 0)
    }

    @Synchronized
    internal fun record(delta: Stats) {
        session = Stats(
            max(session.peak, delta.peak),
            session.clipped + delta.clipped,
            session.invalid + delta.invalid,
            session.writes + delta.writes,
        )
    }

    internal fun clearStatus(next: State) {
        state = next
        format = ""
        activeRate = 0
        activeBits = 0
    }

    internal fun usbDevice(manager: AudioManager): AudioDeviceInfo? =
        manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

    internal fun bitsOf(encoding: Int) = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> 0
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
}

/**
 * Keeps the system mixer and mpv's output matched to the song being played. Everything but [onLog] runs on
 * [MpvCore.thread].
 *
 * @param restoreOutput puts mpv's normal `ao` and audio session back.
 */
internal class MpvUsbOutput(context: Context, private val restoreOutput: () -> Unit) {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mediaAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()

    /** null = the switch is off. */
    private var settings: UsbExclusiveSettings? = null

    /** What was last negotiated; the output is only reopened when this changes. */
    private var key: String? = null

    /** True while mpv is told to open the output exclusively. */
    var applied = false
        private set

    @Volatile
    private var expected: Pair<Int, Int>? = null // rate to encoding

    private var watching = false
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = devicesChanged()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = devicesChanged()
    }

    private fun devicesChanged() {
        MpvCore.thread.post {
            key = null
            update()
        }
    }

    fun configure(next: UsbExclusiveSettings?) {
        settings = next
        if ((next != null) != watching) {
            watching = next != null
            if (watching) {
                manager.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
            } else {
                manager.unregisterAudioDeviceCallback(devices)
            }
        }
        update()
    }

    /** Called when the settings, the DAC or the song's audio format may have changed. */
    fun update() {
        val mpv = MpvCore.lib ?: return
        val chosen = settings ?: return off(mpv, UsbExclusive.State.Idle)
        if (mpv.getPropertyString("options/audiotrack-encoding") == null) return off(mpv, UsbExclusive.State.NoBuild)
        if (Build.VERSION.SDK_INT < 34) return off(mpv, UsbExclusive.State.Unsupported)
        val device = UsbExclusive.usbDevice(manager) ?: return off(mpv, UsbExclusive.State.NoDevice)

        // Nothing loaded yet: the format is not known until the decoder reports it.
        val rate = mpv.getPropertyString("audio-params/samplerate")?.toIntOrNull() ?: return
        val channels = mpv.getPropertyString("audio-params/channel-count")?.toIntOrNull() ?: return
        val sample = mpv.getPropertyString("audio-params/format")?.removeSuffix("p") ?: return

        mpv.setPropertyString("audiotrack-gain", chosen.gain.toString())
        // Takes effect at once on an open exclusive output.
        if (applied) mpv.setPropertyString("ao-volume", (chosen.gain * 100).toString())

        val next = listOf(
            rate, channels, sample, device.id, chosen.sampleRate, chosen.bitDepth, chosen.depthCompat,
            chosen.tpdf, chosen.volumeSmooth, chosen.frontBufferMs,
        ).joinToString("|")
        if (next == key) return
        key = next

        val depth = when (sample) {
            "u8", "s16" -> "16 bit"
            "s32", "s64" -> "24/32 bit"
            else -> "float"
        }
        UsbExclusive.sourceInfo = "$rate Hz · $depth · $channels ch"

        val encoding = runCatching { request(device, chosen, rate, channels, sample) }.getOrNull()
        if (encoding == null) {
            off(mpv, UsbExclusive.State.NoFormat)
            key = next // do not ask again for the same song
            return
        }
        // NoFormat stays if the output cannot be opened; "usbopen" in the log turns it into Active.
        UsbExclusive.clearStatus(UsbExclusive.State.NoFormat)
        expected = (chosen.sampleRate.takeIf { it != 0 } ?: rate) to encoding
        applied = true
        mapOf(
            "audiotrack-encoding" to encoding.toString(),
            "audiotrack-ramp" to if (chosen.volumeSmooth) "yes" else "no",
            "audiotrack-dither" to if (chosen.tpdf) "yes" else "no",
            "audiotrack-buffer-ms" to chosen.frontBufferMs.toString(),
            // A system effect on the session would change the samples.
            "audiotrack-session-id" to "0",
            "ao" to "audiotrack,opensles",
        ).forEach { (name, value) -> mpv.setPropertyString(name, value) }
        mpv.command(arrayOf("ao-reload"))
    }

    @RequiresApi(34)
    private fun request(
        device: AudioDeviceInfo,
        chosen: UsbExclusiveSettings,
        sourceRate: Int,
        channels: Int,
        sample: String,
    ): Int? {
        val rate = chosen.sampleRate.takeIf { it != 0 } ?: sourceRate
        val mask = when (channels) {
            1 -> AudioFormat.CHANNEL_OUT_MONO
            2 -> AudioFormat.CHANNEL_OUT_STEREO
            6 -> AudioFormat.CHANNEL_OUT_5POINT1
            8 -> AudioFormat.CHANNEL_OUT_7POINT1_SURROUND
            else -> return null
        }
        val candidates = manager.getSupportedMixerAttributes(device).filter {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                it.format.sampleRate == rate && it.format.channelMask == mask
        }
        val i16 = AudioFormat.ENCODING_PCM_16BIT
        val i24 = AudioFormat.ENCODING_PCM_24BIT_PACKED
        val i32 = AudioFormat.ENCODING_PCM_32BIT
        // Without a chosen depth only those that hold every bit of the song, as in the Media3 build.
        val lossless = when (sample) {
            "u8", "s16" -> listOf(i16, i24, i32)
            "s32", "s64" -> listOf(i32, i24)
            else -> listOf(AudioFormat.ENCODING_PCM_FLOAT, i32, i24)
        }
        val asked = when (chosen.bitDepth) {
            16 -> i16
            24 -> i24
            32 -> i32
            else -> null
        }
        val wanted = when {
            asked == null -> lossless
            chosen.depthCompat -> listOf(asked) + lossless
            else -> listOf(asked)
        }
        val match = wanted.firstNotNullOfOrNull { e -> candidates.firstOrNull { it.format.encoding == e } } ?: return null
        return match.format.encoding.takeIf { manager.setPreferredMixerAttributes(mediaAttributes, device, match) }
    }

    private fun clearMixer() {
        if (Build.VERSION.SDK_INT < 34) return
        val device = UsbExclusive.usbDevice(manager) ?: return
        runCatching { manager.clearPreferredMixerAttributes(mediaAttributes, device) }
    }

    private fun off(mpv: MPVLib, state: UsbExclusive.State) {
        key = null
        expected = null
        UsbExclusive.clearStatus(state)
        if (!applied) return
        applied = false
        clearMixer()
        mpv.setPropertyString("audiotrack-encoding", "0")
        restoreOutput()
        mpv.command(arrayOf("ao-reload"))
    }

    /** Playback stopped: give the mixer back; the next song asks again. */
    fun stop() {
        key = null
        expected = null
        clearMixer()
        UsbExclusive.clearStatus(UsbExclusive.State.Idle)
        UsbExclusive.sourceInfo = ""
    }

    /** mpv's log thread. */
    fun onLog(prefix: String, text: String) {
        if (!prefix.endsWith("audiotrack")) return
        val parts = text.trim().split(' ')
        if (parts.size >= 4 && parts[0] == "usbopen") {
            val opened = (parts[1].toIntOrNull() ?: return) to (parts[2].toIntOrNull() ?: return)
            if (opened != expected) return
            val bits = UsbExclusive.bitsOf(opened.second)
            UsbExclusive.activeRate = opened.first
            UsbExclusive.activeBits = bits
            UsbExclusive.format = "${opened.first} Hz · $bits bit"
            UsbExclusive.state = UsbExclusive.State.Active
        } else if (parts.size >= 5 && parts[0] == "usbstats") {
            UsbExclusive.record(
                UsbExclusive.Stats(
                    parts[1].toFloatOrNull() ?: return,
                    parts[2].toLongOrNull() ?: return,
                    parts[3].toLongOrNull() ?: return,
                    parts[4].toLongOrNull() ?: return,
                ),
            )
        }
    }
}
