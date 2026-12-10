package com.rosenii.player.player

import android.os.Handler
import android.os.Looper
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/** The session's view of the player: play and pause ramp the volume while [enabled] says so. */
@UnstableApi
class FadingPlayer(private val raw: ExoPlayer, private val enabled: () -> Boolean) : ForwardingPlayer(raw) {
    private val handler = Handler(Looper.getMainLooper())
    private var ramp: Runnable? = null

    override fun play() = setPlayWhenReady(true)

    override fun pause() = setPlayWhenReady(false)

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        val fading = ramp != null
        cancel()
        when {
            !enabled() -> {
                raw.volume = 1f
                raw.playWhenReady = playWhenReady
            }
            playWhenReady -> {
                if (!raw.playWhenReady) raw.volume = 0f
                raw.playWhenReady = true
                rampTo(1f) {}
            }
            raw.isPlaying || fading && raw.playWhenReady -> rampTo(0f) {
                raw.playWhenReady = false
                raw.volume = 1f
            }
            else -> {
                raw.volume = 1f
                raw.playWhenReady = false
            }
        }
    }

    private fun rampTo(target: Float, done: () -> Unit) {
        val step = (target - raw.volume) / STEPS
        var left = STEPS
        val task = object : Runnable {
            override fun run() {
                left--
                raw.volume = (target - step * left).coerceIn(0f, 1f)
                if (left > 0) {
                    handler.postDelayed(this, STEP_MS)
                } else {
                    ramp = null
                    done()
                }
            }
        }
        ramp = task
        handler.post(task)
    }

    fun cancel() {
        ramp?.let(handler::removeCallbacks)
        ramp = null
    }

    override fun release() {
        cancel()
        super.release()
    }

    private companion object {
        const val STEPS = 15
        const val STEP_MS = 20L
    }
}
