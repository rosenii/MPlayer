package com.rosenii.player.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.CastStatus
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

/** The song to hand to a renderer: [address] is what tells one song from the next. */
class CastSong(val address: String, val title: String, val item: PlayerItem? = null)

/** The platform's side of 音乐流转: getting a song to a DLNA renderer and controlling it there. */
interface MusicRenderer {
    suspend fun send(target: CastDevice, song: CastSong): Boolean
    suspend fun pause(target: CastDevice): Boolean
    suspend fun resume(target: CastDevice): Boolean
    suspend fun seek(target: CastDevice, positionMs: Long): Boolean
    /** Stops the renderer and whatever was serving the song to it. */
    suspend fun stop(target: CastDevice)
    suspend fun status(target: CastDevice): CastStatus?
}

/**
 * 音乐流转, shared by Android and iOS: while [device] is set the phone's own player stays paused and the music screen
 * shows / controls the renderer. Main thread only.
 */
class MusicCastSession(private val renderer: MusicRenderer) {
    /** The renderer that is playing right now; null = playing on this phone. */
    var device by mutableStateOf<CastDevice?>(null)
        private set

    /** Whether the renderer reports PLAYING. */
    var playing by mutableStateOf(false)
        private set

    var positionMs by mutableStateOf(0L)
        private set

    /** 0 while the renderer does not say. */
    var durationMs by mutableStateOf(0L)
        private set

    /** The song last handed to the renderer, so a re-composition never pushes the same song twice. */
    private var lastAddress: String? = null
    private var pushedAt: TimeMark? = null

    // Renderers briefly report STOPPED while they switch songs, which is not "finished".
    private val justPushed: Boolean get() = pushedAt?.let { it.elapsedNow() < 5.seconds } == true

    /** Sends [song] to [target] and starts it. Becomes the active device when the renderer accepts it. */
    suspend fun push(target: CastDevice, song: CastSong): Boolean {
        pushedAt = TimeSource.Monotonic.markNow()
        val ok = renderer.send(target, song)
        pushedAt = TimeSource.Monotonic.markNow()
        if (ok) {
            device = target
            lastAddress = song.address
            playing = true
            positionMs = 0L
            durationMs = 0L
        }
        return ok
    }

    /** Pause / resume. A renderer that has finished the song cannot resume, so the song is sent again. */
    suspend fun toggle(song: CastSong?) {
        val target = device ?: return
        if (playing) {
            if (renderer.pause(target)) playing = false
        } else if (renderer.resume(target)) {
            playing = true
        } else if (song != null) {
            push(target, song)
        }
    }

    suspend fun seek(ms: Long) {
        val target = device ?: return
        if (renderer.seek(target, ms)) positionMs = ms
    }

    suspend fun stop() {
        val target = device ?: return
        device = null
        playing = false
        lastAddress = null
        renderer.stop(target)
    }

    /** Hands playback back to this phone, carrying on where the renderer was. */
    suspend fun handBack(controller: PlayerController) {
        val resumeAt = positionMs
        stop()
        if (resumeAt > 0L) controller.seekToMs(resumeAt)
        controller.play()
    }

    /**
     * The phone moved to another song (next / previous / queue tap): it goes to the renderer and the phone stays
     * silent. A song the renderer cannot take brings playback back to the phone and returns false.
     */
    suspend fun songChanged(controller: PlayerController, song: CastSong): Boolean {
        val target = device ?: return true
        if (lastAddress == song.address) return true
        val wasPlaying = controller.playWhenReady || playing
        controller.pause()
        if (push(target, song)) return true
        stop()
        if (wasPlaying) controller.play()
        return false
    }

    /** Follows the renderer's state and position and moves on when a song finishes. Runs until cancelled. */
    suspend fun follow(controller: PlayerController, current: () -> CastSong?) {
        val target = device ?: return
        var heard = false
        while (true) {
            delay(1000)
            val status = renderer.status(target) ?: continue
            if (device?.id != target.id) return
            when (status.state) {
                "PLAYING", "PAUSED_PLAYBACK" -> {
                    playing = status.state == "PLAYING"
                    if (playing) heard = true
                    positionMs = status.positionMs
                    if (status.durationMs > 0L) durationMs = status.durationMs
                }
                "STOPPED", "NO_MEDIA_PRESENT" -> if (heard && !justPushed) {
                    heard = false
                    playing = false
                    val song = current()
                    // A one-song queue "loops" to itself: the address does not change, so send it again.
                    val again = controller.playMode == QueueMode.RepeatOne ||
                        (controller.queue.size == 1 && controller.playMode == QueueMode.RepeatAll)
                    when {
                        again && song != null -> push(target, song)
                        controller.currentIndex < controller.queue.lastIndex -> controller.next()
                        else -> {
                            controller.pause()
                            controller.seekToMs(0L)
                            positionMs = 0L
                        }
                    }
                }
            }
        }
    }
}

/** A tap on a queue row: the song already playing just carries on, with no jump back to its start. */
fun PlayerController.playFromQueue(index: Int) {
    if (index != currentIndex) playIndex(index)
    if (status != PlayStatus.Playing) play()
}
