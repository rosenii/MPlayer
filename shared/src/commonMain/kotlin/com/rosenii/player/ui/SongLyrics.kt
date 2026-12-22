package com.rosenii.player.ui

/**
 * The order lyrics are looked up in, the same on every platform: each source is asked only when the ones
 * before it had nothing usable.
 */
suspend fun firstLyrics(vararg sources: suspend () -> String?): LyricsState.Ready? {
    for (source in sources) source()?.let(::parseLyrics)?.let { return it }
    return null
}
