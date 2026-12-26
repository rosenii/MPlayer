package com.rosenii.player.network

/** Where the audio of the network music cache is kept; each player engine stores it its own way. */
interface MusicAudioStore {
    data class Entry(val key: String, val bytes: Long, val full: Boolean, val lastUsedMs: Long)

    fun entries(): List<Entry>
    fun isFull(key: String): Boolean
    fun remove(key: String)
    fun clear()

    /** Drops the least recently used songs until the current size limit is kept. */
    fun trim()
}
