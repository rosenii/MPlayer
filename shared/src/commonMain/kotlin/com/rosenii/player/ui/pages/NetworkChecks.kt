package com.rosenii.player.ui.pages

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Run probes in the caller's scope. A cancelled screen must not mark its sources as failed. */
suspend fun <T, K> checkSourceConnections(
    sources: List<T>,
    statuses: MutableMap<K, SourceStatus>,
    id: (T) -> K,
    probe: suspend (T) -> Boolean,
) = coroutineScope {
    val slots = Semaphore(4)
    statuses.keys.retainAll(sources.mapTo(mutableSetOf(), id))
    for (source in sources) launch {
        val connected = slots.withPermit {
            try {
                withTimeoutOrNull(25_000L) { probe(source) } ?: false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
        ensureActive()
        statuses[id(source)] = if (connected) SourceStatus.Connected else SourceStatus.Failed
    }
}
