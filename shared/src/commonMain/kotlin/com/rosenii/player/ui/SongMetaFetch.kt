package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.rosenii.player.network.SongMetaNotice
import com.rosenii.player.network.SongMetaOutcome
import com.rosenii.player.network.SongMetaReason
import com.rosenii.player.network.SongMetaRequest
import com.rosenii.player.network.SongMetaRequests
import com.rosenii.player.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.getString

/**
 * "Get cover & lyrics" on the music player: searches by itself for what the song lacks (when [autoEnabled]) and
 * returns the state of the menu item. [key] null = nothing to search for. While [lyrics] or the cover are still
 * loading nothing is searched automatically.
 */
@Composable
fun rememberSongMetaFetch(
    key: String?,
    title: String,
    artist: String?,
    durationMs: Long,
    lyrics: LyricsState,
    coverLoading: Boolean,
    hasCover: Boolean,
    autoEnabled: () -> Boolean,
    shouldAutoTry: (String) -> Boolean,
    markTried: (String) -> Unit,
    fetch: suspend (SongMetaRequest) -> SongMetaOutcome,
    toast: (message: String, long: Boolean) -> Unit,
): SongMetaAction {
    val scope = rememberCoroutineScope()
    val latestFetch by rememberUpdatedState(fetch)
    val latestMarkTried by rememberUpdatedState(markTried)
    val latestToast by rememberUpdatedState(toast)
    val requests = remember {
        SongMetaRequests(
            scope = scope,
            fetch = { latestFetch(it) },
            markTried = { latestMarkTried(it) },
            notify = { latestToast(it.message(), it is SongMetaNotice.Finished) },
        )
    }
    val start by rememberUpdatedState { auto: Boolean ->
        if (key != null) {
            requests.start(
                SongMetaRequest(
                    key, title, artist, durationMs,
                    // Asked from the menu while it has both: replace them.
                    needLyrics = lyrics !is LyricsState.Ready || (!auto && hasCover),
                    needCover = !hasCover || (!auto && lyrics is LyricsState.Ready),
                    replace = !auto && lyrics is LyricsState.Ready && hasCover,
                ),
                auto,
            )
        }
    }
    LaunchedEffect(key, lyrics, coverLoading, hasCover) {
        if (key == null || coverLoading || lyrics is LyricsState.Loading) return@LaunchedEffect
        if (lyrics is LyricsState.Ready && hasCover) return@LaunchedEffect
        if (!autoEnabled() || !shouldAutoTry(key)) return@LaunchedEffect
        // Skipping through songs cancels this before anything is searched.
        delay(1500)
        start(true)
    }
    return SongMetaAction(refetch = lyrics is LyricsState.Ready && hasCover) { start(false) }
}

/** The menu item: [refetch] when the song already has cover and lyrics, which changes its label. */
class SongMetaAction(val refetch: Boolean, val run: () -> Unit)

private suspend fun SongMetaNotice.message(): String = when (this) {
    SongMetaNotice.Running -> getString(Res.string.music_fetch_meta_running)
    SongMetaNotice.Have -> getString(Res.string.music_fetch_meta_have)
    is SongMetaNotice.Finished -> {
        val matched = outcome.matched.orEmpty()
        when (outcome.reason) {
            SongMetaReason.NoSource -> getString(Res.string.music_fetch_meta_no_source)
            SongMetaReason.NotFound -> getString(Res.string.music_fetch_meta_none)
            SongMetaReason.Ok -> when {
                outcome.lyrics && outcome.cover -> getString(Res.string.music_fetch_meta_done_both, matched)
                outcome.lyrics -> getString(Res.string.music_fetch_meta_done_lyrics, matched)
                else -> getString(Res.string.music_fetch_meta_done_cover, matched)
            }
        }
    }
}
