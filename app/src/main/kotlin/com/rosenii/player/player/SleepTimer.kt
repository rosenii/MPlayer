package com.rosenii.player.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player

/**
 * Pauses playback after a set time. Lives outside the player screen, so closing the screen does not cancel it
 * (the controller it pauses is owned by the app root).
 */
object SleepTimer {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    /** [SystemClock.elapsedRealtime] at which playback pauses; 0 while no timer runs. */
    var endAt by mutableLongStateOf(0L)
        private set

    /** The length in minutes of the running timer (for the menu's check mark); 0 while no timer runs. */
    var minutes by mutableIntStateOf(0)
        private set

    fun start(player: Player, minutes: Int) {
        cancel()
        val delayMs = minutes * 60_000L
        val task = Runnable {
            runCatching { player.pause() }
            pending = null
            endAt = 0L
            this.minutes = 0
        }
        pending = task
        endAt = SystemClock.elapsedRealtime() + delayMs
        this.minutes = minutes
        handler.postDelayed(task, delayMs)
    }

    fun cancel() {
        pending?.let(handler::removeCallbacks)
        pending = null
        endAt = 0L
        minutes = 0
    }
}
