package com.rosenii.player.desktop

import java.io.File

private val subtitleTypes = setOf("srt", "ass", "ssa", "vtt", "sub")

/** What was dropped on the window, or opened from Explorer, sorted by what can be done with it. */
internal class OpenedFiles(val videos: List<File>, val songs: List<File>, val subtitles: List<File>)

/** Files and, one level deep, folders. Anything that cannot be played is left out. */
internal fun sortOpened(paths: List<String>, videoTypes: Set<String>, musicTypes: Set<String>): OpenedFiles {
    val files = paths.map(::File).flatMap { entry ->
        if (entry.isDirectory) entry.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name.lowercase() }
        else listOf(entry).filter { it.isFile }
    }
    fun of(types: Set<String>) = files.filter { it.extension.lowercase() in types }
    return OpenedFiles(of(videoTypes), of(musicTypes), of(subtitleTypes))
}
