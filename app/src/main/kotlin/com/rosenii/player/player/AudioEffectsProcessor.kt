package com.rosenii.player.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/** Runs [AudioDsp] in the audio sink. Always in the chain, so the switches work while a song plays. */
@UnstableApi
class AudioEffectsProcessor : BaseAudioProcessor() {
    @Volatile
    var params = DspParams()

    private var dsp: AudioDsp? = null

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }

    override fun onFlush() {
        dsp = null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        val now = params
        val format = inputAudioFormat
        if (now.idle) {
            dsp = null
            output.put(inputBuffer)
        } else {
            val stage = dsp?.takeIf { it.params === now }
                ?: AudioDsp(format.sampleRate, format.channelCount, now).also { dsp = it }
            val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
            val frame = FloatArray(format.channelCount)
            val frameSize = format.channelCount * if (isFloat) 4 else 2
            while (inputBuffer.remaining() >= frameSize) {
                for (c in frame.indices) frame[c] = if (isFloat) inputBuffer.getFloat() else inputBuffer.getShort() / 32768f
                stage.process(frame)
                for (c in frame.indices) {
                    if (isFloat) output.putFloat(frame[c]) else output.putShort((frame[c] * 32767f).toInt().toShort())
                }
            }
        }
        output.flip()
    }
}
