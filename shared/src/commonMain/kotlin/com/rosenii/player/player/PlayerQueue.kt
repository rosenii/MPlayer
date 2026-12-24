package com.rosenii.player.player

import kotlin.random.Random

enum class QueueMode { Sequential, RepeatAll, RepeatOne, Shuffle }

/** Queue order rules shared by all platforms. */
object PlayerQueue {
    private fun shuffled(current: Int, size: Int): Int =
        if (size <= 1) current else Random.nextInt(size - 1).let { if (it >= current) it + 1 else it }

    fun previousIndex(mode: QueueMode, current: Int, size: Int, shuffle: ShuffleOrder? = null): Int = when (mode) {
        QueueMode.Shuffle -> shuffle?.previous(current, size) ?: shuffled(current, size)
        QueueMode.RepeatAll -> (current - 1 + size) % size
        else -> (current - 1).coerceAtLeast(0)
    }

    /** Null when the queue has finished. */
    fun nextIndex(mode: QueueMode, current: Int, size: Int, fromEnd: Boolean, shuffle: ShuffleOrder? = null): Int? = when {
        mode == QueueMode.Shuffle -> shuffle?.next(current, size) ?: shuffled(current, size)
        mode == QueueMode.RepeatAll -> (current + 1) % size
        mode == QueueMode.RepeatOne && fromEnd -> current
        else -> (current + 1).takeIf { it < size }
    }
}
