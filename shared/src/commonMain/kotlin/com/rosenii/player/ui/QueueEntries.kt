package com.rosenii.player.ui

import com.rosenii.player.player.PlayerItem
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * The rows of the play queue. A song that has not been played yet often has no cover address; [findCover] looks one
 * up for it when its row is first shown. It must never resolve the song's stream: only artwork is asked for.
 */
fun queueEntries(
    items: List<PlayerItem>,
    uriOf: (PlayerItem) -> String?,
    findCover: suspend (PlayerItem) -> String?,
): List<QueueEntry> {
    val seen = HashMap<String, Int>()
    return items.map { item ->
        val base = item.id.ifBlank { item.url }
        // The same song may be queued twice; a list key must not repeat.
        val nth = (seen[base] ?: 0) + 1
        seen[base] = nth
        val artwork = item.artworkUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { if (it.startsWith("//")) "https:$it" else it }
        QueueEntry(
            key = "$base#$nth",
            uri = uriOf(item),
            title = item.title,
            artist = item.artist,
            artwork = artwork,
            loadArtwork = if (artwork == null) ({ QueueCovers.get(base) { findCover(item) } }) else null,
        )
    }
}

/**
 * Covers found for queue rows, kept while the app runs; only a few are looked up at a time. A miss is asked again
 * after a while, so a cover that failed to load offline is not lost for good. Main thread only.
 */
internal object QueueCovers {
    private val found = HashMap<String, String>()
    private val missed = HashMap<String, TimeMark>()
    private val gate = Semaphore(2)

    suspend fun get(key: String, find: suspend () -> String?): String? {
        found[key]?.let { return it }
        if (missed[key]?.let { it.elapsedNow() < 60.seconds } == true) return null
        val address = gate.withPermit {
            found[key] ?: try {
                find()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (address == null) {
            missed[key] = TimeSource.Monotonic.markNow()
        } else {
            found[key] = address
            missed.remove(key)
        }
        return address
    }
}
