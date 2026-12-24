package com.rosenii.player.player

/**
 * Direct commands of the in-process playback service. The UI and the playback pages call these through
 * [AndroidPlayback]; ExoPlayer-only features cannot be reached through the shared [PlayerController] itself.
 */

/** Asks the playback service to pick up changed Media3 settings before a new item starts. */
suspend fun applyMedia3Settings() {
    runCatching { AndroidPlayback.commands?.applyMedia3Settings() }
}

/** Enables or disables Media3 scrubbing mode (faster, coarser seeks while the progress bar is dragged). */
fun setScrubbingMode(enabled: Boolean) {
    AndroidPlayback.commands?.setScrubbingMode(enabled)
}

/** Routes playback to the output device with [deviceId] (an AudioDeviceInfo id), or the system's choice for -1. */
fun setPreferredAudioOutput(deviceId: Int) {
    AndroidPlayback.commands?.setPreferredAudioOutput(deviceId)
}

/** Tells the playback service that the saved [VideoColor] changed (save it first). */
fun applyVideoColor() {
    AndroidPlayback.commands?.applyVideoColor()
}

/** Tells the playback service which video decoder to prefer ([DecoderChoice]); the current video restarts its codec. */
fun applyVideoDecoder(choice: Int) {
    AndroidPlayback.commands?.applyVideoDecoder(choice)
}

/** Tells the playback service that the saved [AudioOutputSettings] changed (save them first). */
fun applyAudioOutput() {
    AndroidPlayback.commands?.applyAudioOutput()
}

/** The audio session of the playing player, for the system equalizer panel (same process as the service). */
object AudioSessionHolder {
    @Volatile
    var id = 0
}

/** Sets the channel mode ([ChannelMode]) and audio delay of the playback service. */
fun applyAudioTweaks(channelMode: Int, delayMs: Long) {
    AndroidPlayback.commands?.applyAudioTweaks(channelMode, delayMs)
}

/**
 * Selects which subtitle tracks the service decodes. Both arguments are indexes into the list of text track groups
 * (in [androidx.media3.common.Tracks] order), -1 for "nothing". Both -1 turns subtitle decoding off.
 */
fun applySubtitleSelection(primary: Int, secondary: Int) {
    AndroidPlayback.commands?.selectSubtitles(primary, secondary)
}
