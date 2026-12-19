package com.rosenii.player.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/** Output channel handling for [AudioTweakProcessor]. The numbers are what is saved in the settings. */
object ChannelMode {
    const val AUTO = 0
    const val STEREO = 1
    const val MONO = 2
}

/**
 * One audio stage for the two live audio controls of the player:
 *  - channel mode: Stereo folds a multichannel mix into the front left / right pair, Mono plays the average of
 *    all channels on every channel. The channel count never changes, so switching needs no re-configuration.
 *  - audio delay: a positive delay inserts silence in front of the audio, a negative one drops audio, so the
 *    sound is heard later / earlier relative to the picture. It is re-applied after every flush (seek).
 * Only 16-bit and float PCM are handled; anything else (passthrough, 24-bit) goes through untouched.
 */
@UnstableApi
class AudioTweakProcessor : BaseAudioProcessor() {
    @Volatile
    var channelMode: Int = ChannelMode.AUTO

    @Volatile
    var delayMs: Long = 0L

    private var appliedDelayMs = 0L
    private var silenceFrames = 0L
    private var dropFrames = 0L

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }

    override fun onFlush() {
        // The stream restarts (seek, new item): the delay has to be built up again from nothing.
        appliedDelayMs = 0L
        silenceFrames = 0L
        dropFrames = 0L
    }

    override fun onReset() {
        onFlush()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val channels = format.channelCount
        val bytesPerSample = if (format.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameSize = channels * bytesPerSample

        val target = delayMs.coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS)
        if (target != appliedDelayMs) {
            val deltaFrames = (target - appliedDelayMs) * format.sampleRate / 1000L
            if (deltaFrames > 0) silenceFrames += deltaFrames else dropFrames += -deltaFrames
            appliedDelayMs = target
        }

        if (dropFrames > 0) {
            val n = min(dropFrames, (inputBuffer.remaining() / frameSize).toLong())
            inputBuffer.position(inputBuffer.position() + (n * frameSize).toInt())
            dropFrames -= n
        }
        val inputFrames = inputBuffer.remaining() / frameSize
        if (inputFrames == 0 && silenceFrames == 0L) return

        val silenceBytes = (silenceFrames * frameSize).toInt()
        val output = replaceOutputBuffer(silenceBytes + inputFrames * frameSize)
        if (silenceBytes > 0) {
            // Zero bytes are silence for both 16-bit and float PCM; a reused buffer may hold old samples.
            val zeros = ByteArray(min(silenceBytes, 8192))
            var left = silenceBytes
            while (left > 0) {
                val n = min(left, zeros.size)
                output.put(zeros, 0, n)
                left -= n
            }
            silenceFrames = 0L
        }

        val mode = channelMode
        if (mode == ChannelMode.AUTO || channels < 2 || (mode == ChannelMode.STEREO && channels == 2)) {
            output.put(inputBuffer)
        } else {
            val frame = FloatArray(channels)
            val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
            repeat(inputFrames) {
                for (c in 0 until channels) {
                    frame[c] = if (isFloat) inputBuffer.getFloat() else inputBuffer.getShort() / 32768f
                }
                if (mode == ChannelMode.MONO) {
                    var sum = 0f
                    for (c in 0 until channels) sum += frame[c]
                    val avg = sum / channels
                    frame.fill(avg)
                } else {
                    foldToStereo(frame)
                }
                for (c in 0 until channels) {
                    if (isFloat) {
                        output.putFloat(frame[c])
                    } else {
                        output.putShort((max(-1f, min(1f, frame[c])) * 32767f).toInt().toShort())
                    }
                }
            }
        }
        output.flip()
    }

    /** In-place downmix of one frame (Android channel order FL FR FC LFE BL BR SL SR) into FL / FR; the rest is silenced. */
    private fun foldToStereo(f: FloatArray) {
        val n = f.size
        var l = f[0]
        var r = f[1]
        if (n == 4) {
            // Quad: FL FR BL BR.
            l += f[2] * HALF_DB
            r += f[3] * HALF_DB
        } else {
            if (n >= 3) {
                l += f[2] * HALF_DB
                r += f[2] * HALF_DB
            }
            if (n >= 6) {
                l += f[4] * HALF_DB
                r += f[5] * HALF_DB
            }
            if (n >= 8) {
                l += f[6] * HALF_DB
                r += f[7] * HALF_DB
            }
        }
        f.fill(0f)
        f[0] = l * NORMALIZE
        f[1] = r * NORMALIZE
    }

    private companion object {
        const val MAX_DELAY_MS = 10_000L
        const val HALF_DB = 0.7071f
        /** Keeps a full-scale 5.1 mix from clipping after the fold. */
        const val NORMALIZE = 0.6f
    }
}
