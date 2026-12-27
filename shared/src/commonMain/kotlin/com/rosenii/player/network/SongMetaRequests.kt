package com.rosenii.player.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What "Get cover & lyrics" looks for, for one song. */
data class SongMetaRequest(
    val key: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    val needLyrics: Boolean,
    val needCover: Boolean,
    /** Fetch again although the song has both, from the next music source. */
    val replace: Boolean = false,
)

/** What the user who asked from the menu is told. */
sealed interface SongMetaNotice {
    data object Running : SongMetaNotice
    data object Have : SongMetaNotice
    data class Finished(val outcome: SongMetaOutcome) : SongMetaNotice
}

/**
 * The "Get cover & lyrics" flow, automatic or from the menu: one search per song at a time, and only a search the
 * user asked for (also one that was already running by itself) reports back. Used from the main thread only.
 */
class SongMetaRequests(
    private val scope: CoroutineScope,
    private val fetch: suspend (SongMetaRequest) -> SongMetaOutcome,
    private val markTried: (String) -> Unit,
    private val notify: suspend (SongMetaNotice) -> Unit,
) {
    private val fetching = mutableSetOf<String>()
    private val asked = mutableSetOf<String>()

    fun start(request: SongMetaRequest, auto: Boolean) {
        val key = request.key
        if (key in fetching) {
            if (!auto) {
                asked += key
                tell(SongMetaNotice.Running)
            }
            return
        }
        if (!request.needLyrics && !request.needCover) {
            if (!auto) tell(SongMetaNotice.Have)
            return
        }
        fetching += key
        if (!auto) {
            asked += key
            tell(SongMetaNotice.Running)
        }
        scope.launch {
            val outcome = try {
                fetch(request)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } finally {
                fetching -= key
            }
            // Without a music source nothing was searched; a failed search is tried again too.
            if (outcome != null && outcome.reason != SongMetaReason.NoSource) markTried(key)
            if (asked.remove(key)) {
                notify(SongMetaNotice.Finished(outcome ?: SongMetaOutcome(SongMetaReason.NotFound)))
            }
        }
    }

    private fun tell(notice: SongMetaNotice) {
        scope.launch { notify(notice) }
    }
}
