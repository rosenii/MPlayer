package com.rosenii.player.player

import kotlin.random.Random

/**
 * Shuffle playback order: a random permutation of the queue with the current item first, like Android's Media3
 * shuffle order. Every item is played once before any repeats, and "previous" walks the same order backwards.
 */
class ShuffleOrder {
    private var order: List<Int> = emptyList()
    private var size = -1

    fun reset(size: Int, current: Int, random: Random = Random.Default) {
        this.size = size
        val others = (0 until size).filter { it != current }.shuffled(random)
        order = if (current in 0 until size) listOf(current) + others else others
    }

    fun next(current: Int, size: Int, random: Random = Random.Default): Int {
        ensure(size, current, random)
        val at = order.indexOf(current)
        return order[(at + 1) % order.size]
    }

    fun previous(current: Int, size: Int, random: Random = Random.Default): Int {
        ensure(size, current, random)
        val at = order.indexOf(current)
        return order[(at - 1 + order.size) % order.size]
    }

    private fun ensure(size: Int, current: Int, random: Random) {
        if (this.size != size || current !in order) reset(size, current, random)
    }
}
