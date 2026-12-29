package com.rosenii.player.desktop

import java.io.File

/** The media folders as one setting, a path per line (no path can hold a line break). */
internal fun decodeFolders(stored: String?, legacy: String?): List<File> =
    (stored ?: legacy).orEmpty().lines().filter { it.isNotBlank() }.map(::File).distinct()

internal fun encodeFolders(folders: List<File>): String = folders.joinToString("\n") { it.absolutePath }
