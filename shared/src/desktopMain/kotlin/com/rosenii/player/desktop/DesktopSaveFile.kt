package com.rosenii.player.desktop

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files

/** Names Windows keeps for devices, whatever the extension. */
private val RESERVED = Regex("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?")

/** [name] (already free of path characters) made acceptable to Windows as a file name without extension. */
internal fun windowsFileName(name: String): String {
    val trimmed = name.trim().trimEnd('.', ' ').ifEmpty { "song" }
    return if (RESERVED.matches(trimmed)) "_$trimmed" else trimmed
}

/**
 * Writes [input] to "[name].[extension]" in [folder], with " (2)", " (3)" … when the name is taken. An existing file is
 * never replaced, and nothing is left behind when the download fails, is empty, too large or shorter than
 * [expectedBytes].
 */
internal fun saveStream(
    folder: File,
    name: String,
    extension: String,
    input: InputStream,
    expectedBytes: Long = -1L,
    maxBytes: Long = 2L shl 30,
): File {
    if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot create $folder")
    // Not a music extension, so the library never lists a half-downloaded song.
    val part = File.createTempFile("mplayer-", ".part", folder)
    try {
        var total = 0L
        part.outputStream().use { out ->
            val block = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(block)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw IOException("Too large")
                out.write(block, 0, read)
            }
        }
        if (total == 0L) throw IOException("Empty download")
        if (expectedBytes >= 0 && total < expectedBytes) throw IOException("Cut off at $total of $expectedBytes bytes")
        val base = windowsFileName(name)
        for (number in 1..999) {
            val target = File(folder, (if (number == 1) base else "$base ($number)") + ".$extension")
            try {
                Files.move(part.toPath(), target.toPath())
                return target
            } catch (_: FileAlreadyExistsException) {
                // Try the next number.
            }
        }
        throw IOException("Too many files named $base")
    } finally {
        part.delete()
    }
}
