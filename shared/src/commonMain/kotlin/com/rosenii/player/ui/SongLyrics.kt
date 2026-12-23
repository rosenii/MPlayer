package com.rosenii.player.ui

/**
 * The order lyrics are looked up in, the same on every platform: each source is asked only when the ones
 * before it had nothing usable.
 */
suspend fun firstLyrics(vararg sources: suspend () -> String?): LyricsState.Ready? {
    for (source in sources) source()?.let(::parseLyrics)?.let { return it }
    return null
}

/** A lyrics file larger than this is not read. */
const val MAX_LYRICS_FILE_BYTES = 2L * 1024L * 1024L

/** File names tried next to a song called [stem].<ext>, in this order (file systems may be case-sensitive). */
fun lrcFileNames(stem: String): List<String> = listOf("$stem.lrc", "$stem.LRC", "$stem.Lrc")
