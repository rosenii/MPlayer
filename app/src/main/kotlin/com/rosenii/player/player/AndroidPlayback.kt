package com.rosenii.player.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The service and the UI live in the same process; the shared player page reads the controller directly. Null while the
 * service is not running.
 */
object AndroidPlayback {
    var controller: PlayerController? by mutableStateOf(null)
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
