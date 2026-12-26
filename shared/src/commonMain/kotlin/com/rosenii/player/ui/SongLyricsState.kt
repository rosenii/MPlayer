package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

private val LyricsCache = SessionLru<LyricsState.Ready>(12)

/**
 * The lyrics of one song, loaded by [load] and remembered for the session under [key]. The key names the song and
 * whatever makes its lyrics change (the fetched-metadata version, the .lrc path); null = no song to look for.
 * Only lyrics that were found are remembered, so a failed look-up is tried again.
 */
@Composable
fun rememberSongLyrics(key: String?, load: suspend () -> LyricsState.Ready?): LyricsState {
    var state by remember(key) {
        mutableStateOf(if (key == null) LyricsState.None else (LyricsCache.get(key) ?: LyricsState.Loading))
    }
    LaunchedEffect(key) {
        if (key == null || state is LyricsState.Ready) return@LaunchedEffect
        val loaded = load()
        if (loaded != null) LyricsCache.put(key, loaded)
        state = loaded ?: LyricsState.None
    }
    return state
}

/** The lyrics offset the user set, in ms (positive: later lines show earlier). Starts at 0 for every [songKey]. */
@Composable
fun rememberLyricsOffset(songKey: Any?): MutableState<Long> = remember(songKey) { mutableStateOf(0L) }
