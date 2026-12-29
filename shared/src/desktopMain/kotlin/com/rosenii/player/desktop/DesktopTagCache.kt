package com.rosenii.player.desktop

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Remembers what was read from each song, so a rescan only opens new and changed files. One scan uses one instance:
 * [get] for every song, then [save], which keeps only the songs that were asked for.
 */
internal class TagCache(
    private val file: File,
    private val read: (File) -> AudioTags = ::readAudioTags,
) {
    private class Entry(val size: Long, val modified: Long, val tags: AudioTags)

    private val old: Map<String, Entry> = runCatching {
        file.readLines().drop(1).mapNotNull(::decode).toMap()
    }.getOrDefault(emptyMap()).takeIf { runCatching { file.useLines { it.firstOrNull() } }.getOrNull() == HEADER }
        ?: emptyMap()
    private val used = LinkedHashMap<String, Entry>()
    private var changed = false

    fun get(song: File): AudioTags {
        val path = song.absolutePath
        val size = song.length()
        val modified = song.lastModified()
        val entry = old[path]?.takeIf { it.size == size && it.modified == modified }
            ?: Entry(size, modified, read(song)).also { changed = true }
        used[path] = entry
        return entry.tags
    }

    fun save() {
        if (!changed && used.size == old.size) return
        val text = buildString {
            appendLine(HEADER)
            used.forEach { (path, entry) ->
                val tags = entry.tags
                appendLine(
                    listOf(path, "${entry.size}", "${entry.modified}", "${tags.durationMs}", tags.title, tags.artist, tags.album)
                        .joinToString("\t") { URLEncoder.encode(it.orEmpty(), "UTF-8") },
                )
            }
        }
        // A cache that cannot be written only costs a slower next start.
        runCatching { writeAtomically(file, text.toByteArray()) }
    }

    private fun decode(line: String): Pair<String, Entry>? = runCatching {
        val f = line.split('\t').map { URLDecoder.decode(it, "UTF-8") }
        require(f.size == 7)
        fun text(i: Int) = f[i].ifEmpty { null }
        f[0] to Entry(f[1].toLong(), f[2].toLong(), AudioTags(text(4), text(5), text(6), f[3].toLong()))
    }.getOrNull()

    private companion object {
        // Raise the number when the reader learns something new, so old results are read again.
        const val HEADER = "tags 1"
    }
}
