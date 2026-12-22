package com.rosenii.player.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** Limits of the search for a song's lyrics / cover in the music sources. */
const val SONG_MATCH_MAX_SOURCES = 6
const val SONG_MATCH_MAX_CANDIDATES = 6
const val SONG_MATCH_STEP_TIMEOUT_MS = 25_000L
private const val SEARCH_TIMEOUT_MS = 20_000L
private const val MIN_SCORE = 0.7

/** [block]'s result; null when it fails or takes longer than [timeoutMs]. */
suspend fun <T> attemptWithin(timeoutMs: Long, block: suspend () -> T): T? = try {
    withTimeoutOrNull(timeoutMs) { block() }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/**
 * The songs of [sources] that match the wanted one, best first. Queries are tried in turn until one has a
 * match; a source that fails or answers slowly is skipped. [score] rates one result against the guesses.
 */
suspend fun <S, R> searchMatchingSongs(
    sources: List<S>,
    title: String,
    artist: String?,
    search: suspend (S, String) -> List<R>,
    score: (List<SongNameMatch.Guess>, R) -> Double,
): List<R> {
    val guesses = SongNameMatch.parse(title, artist)
    if (guesses.isEmpty()) return emptyList()
    for (query in SongNameMatch.queries(guesses)) {
        val matches = coroutineScope {
            sources.map { source -> async { attemptWithin(SEARCH_TIMEOUT_MS) { search(source, query) }.orEmpty() } }
                .awaitAll().flatten()
        }.map { it to score(guesses, it) }.filter { it.second >= MIN_SCORE }.sortedByDescending { it.second }
        if (matches.isNotEmpty()) return matches.map { it.first }
    }
    return emptyList()
}
