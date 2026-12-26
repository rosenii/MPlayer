package com.rosenii.player.ui

/** A small least-recently-used cache for the session. Used from the main thread only. */
class SessionLru<V : Any>(private val capacity: Int) {
    private val entries = LinkedHashMap<String, V>()

    fun get(key: String): V? {
        val value = entries.remove(key) ?: return null
        entries[key] = value
        return value
    }

    fun put(key: String, value: V) {
        entries.remove(key)
        entries[key] = value
        while (entries.size > capacity) entries.remove(entries.keys.first())
    }
}
