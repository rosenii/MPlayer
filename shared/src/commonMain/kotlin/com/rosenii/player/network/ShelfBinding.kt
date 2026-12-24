package com.rosenii.player.network

/** Persisted binding of one Discover shelf row (which sites are ticked and which one is shown). */
interface ShelfBinding {
    fun bound(): Set<String>
    fun active(): String?
    fun save(bound: Set<String>, active: String?)
}
