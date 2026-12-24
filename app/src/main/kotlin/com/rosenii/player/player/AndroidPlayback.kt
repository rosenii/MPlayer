package com.rosenii.player.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The service and the UI live in the same process; the shared player page reads the controller directly instead of
 * going through a MediaController round trip. Null while the service is not running.
 */
object AndroidPlayback {
    var controller: PlayerController? by mutableStateOf(null)
}
