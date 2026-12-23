package com.rosenii.player.player

import com.rosenii.player.KeyValueStore

/**
 * State of "M Pro": whether the user ticked "I donated in good faith". Stored in the shared "settings" prefs.
 * An honour system (no server check), like the donate flow itself.
 */
data class ProSettings(val unlocked: Boolean = false) {
    companion object {
        const val KEY_UNLOCKED = "pro_unlocked"

        fun read(prefs: KeyValueStore) = ProSettings(prefs.getBoolean(KEY_UNLOCKED, false))

        fun write(prefs: KeyValueStore, value: ProSettings) {
            prefs.edit().putBoolean(KEY_UNLOCKED, value.unlocked).apply()
        }
    }
}
