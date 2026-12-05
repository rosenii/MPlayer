package com.rosenii.player.player

import androidx.media3.common.text.Cue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Hand-over point for subtitle cues. The playback service and the UI live in the same process, so the two
 * text renderers the service builds simply publish their cues here and the player screen draws them.
 *
 * Two text renderers means two subtitle tracks can be decoded at once. The service tells the UI which renderer
 * ended up with the primary and which with the secondary track ([primarySlot] / [secondarySlot], -1 = none).
 */
object SubtitleBus {
    private val raw = listOf(MutableStateFlow<List<Cue>>(emptyList()), MutableStateFlow<List<Cue>>(emptyList()))

    /** Cues currently shown by text renderer 0 / 1. */
    val slot0: StateFlow<List<Cue>> get() = raw[0]
    val slot1: StateFlow<List<Cue>> get() = raw[1]

    private val _primarySlot = MutableStateFlow(-1)
    private val _secondarySlot = MutableStateFlow(-1)
    val primarySlot: StateFlow<Int> get() = _primarySlot
    val secondarySlot: StateFlow<Int> get() = _secondarySlot

    fun publish(slot: Int, cues: List<Cue>) {
        raw.getOrNull(slot)?.value = cues
    }

    fun setSlots(primary: Int, secondary: Int) {
        _primarySlot.value = primary
        _secondarySlot.value = secondary
    }

    fun clear() {
        raw.forEach { it.value = emptyList() }
        setSlots(-1, -1)
    }
}
