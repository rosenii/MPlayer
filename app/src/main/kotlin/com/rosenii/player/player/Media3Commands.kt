package com.rosenii.player.player

import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Custom session commands between the UI (a [MediaController]) and the ExoPlayer that lives in
 * [com.rosenii.player.PlaybackService]. ExoPlayer-only features cannot be reached through the plain
 * [Player] interface of a controller.
 */
object Media3Commands {
    /** Rebuild the ExoPlayer if the saved Media3 settings differ from the ones it was built with. */
    const val ACTION_APPLY = "com.rosenii.player.APPLY_MEDIA3_SETTINGS"

    /** Turn Media3 scrubbing mode on or off (argument [KEY_ENABLED]). */
    const val ACTION_SCRUBBING = "com.rosenii.player.SCRUBBING_MODE"
    const val KEY_ENABLED = "enabled"

    /** Re-read the saved [VideoColor] and apply it as video effects. */
    const val ACTION_VIDEO_COLOR = "com.rosenii.player.VIDEO_COLOR"

    /** Live audio controls (arguments [KEY_CHANNEL_MODE] and [KEY_DELAY_MS]). */
    const val ACTION_AUDIO_TWEAK = "com.rosenii.player.AUDIO_TWEAK"
    const val KEY_CHANNEL_MODE = "channel_mode"
    const val KEY_DELAY_MS = "delay_ms"

    /** Choose the primary / secondary subtitle track (arguments [KEY_PRIMARY_TEXT] and [KEY_SECONDARY_TEXT]). */
    const val ACTION_SUBTITLE_SELECT = "com.rosenii.player.SUBTITLE_SELECT"
    const val KEY_PRIMARY_TEXT = "primary_text"
    const val KEY_SECONDARY_TEXT = "secondary_text"

    /** Switch the video decoder preference live (argument [KEY_DECODER], 0 = hardware first, 1 = software first). */
    const val ACTION_VIDEO_DECODER = "com.rosenii.player.VIDEO_DECODER"
    const val KEY_DECODER = "decoder"

    /** Re-read the saved [AudioOutputSettings] and apply what can change while playing. */
    const val ACTION_AUDIO_OUTPUT = "com.rosenii.player.AUDIO_OUTPUT"
    val AudioOutput = SessionCommand(ACTION_AUDIO_OUTPUT, Bundle.EMPTY)

    /** Send the audio to one output device (argument [KEY_DEVICE_ID], an AudioDeviceInfo id; -1 = the system's choice). */
    const val ACTION_PREFERRED_AUDIO_DEVICE = "com.rosenii.player.PREFERRED_AUDIO_DEVICE"
    const val KEY_DEVICE_ID = "device_id"
    val PreferredAudioDevice = SessionCommand(ACTION_PREFERRED_AUDIO_DEVICE, Bundle.EMPTY)

    val VideoDecoder = SessionCommand(ACTION_VIDEO_DECODER, Bundle.EMPTY)
    val SubtitleSelect = SessionCommand(ACTION_SUBTITLE_SELECT, Bundle.EMPTY)
    val AudioTweak = SessionCommand(ACTION_AUDIO_TWEAK, Bundle.EMPTY)
    val VideoColorCommand = SessionCommand(ACTION_VIDEO_COLOR, Bundle.EMPTY)
    val Apply = SessionCommand(ACTION_APPLY, Bundle.EMPTY)
    val Scrubbing = SessionCommand(ACTION_SCRUBBING, Bundle.EMPTY)
}

/**
 * Asks the playback service to pick up changed Media3 settings. Call it right before starting a new
 * item: the player is swapped while nothing is on screen, so no video surface is lost. Never blocks
 * playback for long if the service does not answer.
 */
suspend fun Player.applyMedia3Settings() {
    val controller = this as? MediaController ?: return
    try {
        withTimeoutOrNull(APPLY_TIMEOUT_MS) {
            suspendCancellableCoroutine<Unit> { cont ->
                val future = controller.sendCustomCommand(Media3Commands.Apply, Bundle.EMPTY)
                future.addListener({ if (cont.isActive) cont.resume(Unit) }, MoreExecutors.directExecutor())
                cont.invokeOnCancellation { future.cancel(false) }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Playback must still start with whatever engine is running.
    }
}

/** Enables or disables Media3 scrubbing mode (faster, coarser seeks while the progress bar is dragged). */
fun Player.setScrubbingMode(enabled: Boolean) {
    val controller = this as? MediaController ?: return
    val args = Bundle().apply { putBoolean(Media3Commands.KEY_ENABLED, enabled) }
    controller.sendCustomCommand(Media3Commands.Scrubbing, args)
}

/** Routes the playback to the output device with [deviceId] (an AudioDeviceInfo id), or back to the system's choice for -1. */
fun Player.setPreferredAudioOutput(deviceId: Int) {
    val controller = this as? MediaController ?: return
    val args = Bundle().apply { putInt(Media3Commands.KEY_DEVICE_ID, deviceId) }
    controller.sendCustomCommand(Media3Commands.PreferredAudioDevice, args)
}

/** Tells the playback service that the saved [VideoColor] changed (save it first). */
fun Player.applyVideoColor() {
    val controller = this as? MediaController ?: return
    controller.sendCustomCommand(Media3Commands.VideoColorCommand, Bundle.EMPTY)
}

/** Tells the playback service which video decoder to prefer ([DecoderChoice]); the current video restarts its codec. */
fun Player.applyVideoDecoder(choice: Int) {
    val controller = this as? MediaController ?: return
    val args = Bundle().apply { putInt(Media3Commands.KEY_DECODER, choice) }
    controller.sendCustomCommand(Media3Commands.VideoDecoder, args)
}

/** Tells the playback service that the saved [AudioOutputSettings] changed (save them first). */
fun Player.applyAudioOutput() {
    val controller = this as? MediaController ?: return
    controller.sendCustomCommand(Media3Commands.AudioOutput, Bundle.EMPTY)
}

/** The audio session of the playing player, for the system equalizer panel (same process as the service). */
object AudioSessionHolder {
    @Volatile
    var id = 0
}

/** Preference key (in the shared "settings" file) and values of the player menu's decoder choice. */
object DecoderChoice {
    const val PREF = "video_decoder"
    const val HARDWARE = 0
    const val SOFTWARE = 1
}

/** Sets the channel mode ([ChannelMode]) and audio delay of the playback service. */
fun Player.applyAudioTweaks(channelMode: Int, delayMs: Long) {
    val controller = this as? MediaController ?: return
    val args = Bundle().apply {
        putInt(Media3Commands.KEY_CHANNEL_MODE, channelMode)
        putLong(Media3Commands.KEY_DELAY_MS, delayMs)
    }
    controller.sendCustomCommand(Media3Commands.AudioTweak, args)
}

/**
 * Selects which subtitle tracks the service decodes. Both arguments are indexes into the list of text track groups
 * (in [androidx.media3.common.Tracks] order), -1 for "nothing". Both -1 turns subtitle decoding off.
 */
fun Player.applySubtitleSelection(primary: Int, secondary: Int) {
    val controller = this as? MediaController ?: return
    val args = Bundle().apply {
        putInt(Media3Commands.KEY_PRIMARY_TEXT, primary)
        putInt(Media3Commands.KEY_SECONDARY_TEXT, secondary)
    }
    controller.sendCustomCommand(Media3Commands.SubtitleSelect, args)
}

private const val APPLY_TIMEOUT_MS = 3_000L
