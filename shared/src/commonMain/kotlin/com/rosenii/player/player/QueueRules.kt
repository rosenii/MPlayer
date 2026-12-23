package com.rosenii.player.player

/** Where "play next" puts an item. Indices are those of the queue as it is before the change. */
sealed interface PlayNextStep {
    /** It is the playing item. */
    data object Keep : PlayNextStep
    data class Move(val from: Int, val to: Int) : PlayNextStep
    data class Insert(val at: Int) : PlayNextStep
}

/**
 * The queue rules of both players (Android's Media3 queue and [PlayerController]). Items are compared by identity
 * strings the caller supplies, one per queue entry.
 */
object QueueRules {
    /** An item already queued is moved right after the playing one instead of being duplicated. */
    fun playNext(ids: List<String>, current: Int, target: String): PlayNextStep {
        if (ids.getOrNull(current) == target) return PlayNextStep.Keep
        val existing = ids.indices.firstOrNull { it != current && ids[it] == target }
            ?: return PlayNextStep.Insert((current + 1).coerceIn(0, ids.size))
        return PlayNextStep.Move(existing, if (existing < current) current else current + 1)
    }

    /** The positions in [added] that are neither queued already nor repeated earlier in [added]. */
    fun freshIndices(queued: List<String>, added: List<String>): List<Int> {
        val seen = queued.toHashSet()
        return added.indices.filter { seen.add(added[it]) }
    }
}
