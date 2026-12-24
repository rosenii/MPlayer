package com.rosenii.player.player

import androidx.media3.common.Player
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The service and the UI live in the same process; the shared player page reads the controller directly instead of
 * going through a MediaController round trip. [player] is the Media3 Player the service built around the controller
 * (the same object the MediaSession uses): the video surface, track selection and the remaining Media3-only screens
 * use it directly, without a binder round trip. Null while the service is not running.
 */
object AndroidPlayback {
    var controller: PlayerController? by mutableStateOf(null)
    var player: Player? by mutableStateOf(null)
    var commands: AndroidPlayerCommands? = null
}

/** Direct service operations the app used to send as MediaController custom session commands. */
class AndroidPlayerCommands(
    val applyMedia3Settings: () -> Unit,
    val setScrubbingMode: (Boolean) -> Unit,
    val setPreferredAudioOutput: (Int) -> Unit,
    val applyVideoColor: () -> Unit,
    val applyVideoDecoder: (Int) -> Unit,
    val applyAudioOutput: () -> Unit,
    val applyAudioTweaks: (Int, Long) -> Unit,
    val selectSubtitles: (Int, Int) -> Unit,
)
