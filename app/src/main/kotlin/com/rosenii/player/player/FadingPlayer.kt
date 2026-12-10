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

    /**
     * True while a pause is fading out. The raw player still plays then, but the session (and with it every
     * controller, notification and the app's own play button) must already see "paused": a controller flips its
     * state at once on a tap, and a stale "playing" in the updates the session sends meanwhile (the volume steps
     * of the ramp each trigger one) made the button jump back to pause and only settle on play once the fade ended.
     */
    private var pausing = false

    override fun getPlayWhenReady(): Boolean = raw.playWhenReady && !pausing

    override fun isPlaying(): Boolean = raw.isPlaying && !pausing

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
            raw.isPlaying || fading && raw.playWhenReady -> {
                pausing = true
                rampTo(0f) {
                    raw.playWhenReady = false
                    raw.volume = 1f
                    pausing = false
                }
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
        pausing = false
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
