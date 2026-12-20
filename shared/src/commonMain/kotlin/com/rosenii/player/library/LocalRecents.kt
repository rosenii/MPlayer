package com.rosenii.player.library

import com.rosenii.player.KeyValueStore

/** One entry of the imported files' play history: where playback stopped. */
data class LocalRecent(
    val fileName: String,
    val playedAtMs: Long,
    val positionMs: Long,
    val durationMs: Long,
    /** Completed listens; a play counts once it has passed 60 % of the duration. */
    val listenCount: Int = 0,
)

/**
 * The play history of imported files, newest first, kept in the settings store as one line per file:
 * `name TAB playedAt TAB position TAB duration TAB listens` (the last column was added later). Plain Kotlin,
 * so the same store can be used on every platform.
 */
object LocalRecents {
    private const val KEY = "local_recents"
    private const val MAX = 50

    fun read(store: KeyValueStore): List<LocalRecent> =
        (store.getString(KEY, null) ?: "").lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) return@mapNotNull null
            LocalRecent(
                fileName = p[0],
                playedAtMs = p[1].toLongOrNull() ?: return@mapNotNull null,
                positionMs = p[2].toLongOrNull() ?: 0L,
                durationMs = p[3].toLongOrNull() ?: 0L,
                listenCount = p.getOrNull(4)?.toIntOrNull() ?: 0,
            )
        }

    /** Moves [fileName] to the top. A file played to (nearly) its end is stored as finished (position 0). */
    fun record(store: KeyValueStore, fileName: String, positionMs: Long, durationMs: Long, nowMs: Long) {
        val name = fileName.replace('\t', ' ').replace('\n', ' ')
        val finished = durationMs > 0L && positionMs >= durationMs - 3_000L
        val previous = read(store).firstOrNull { it.fileName == name }
        val entry = LocalRecent(
            fileName = name,
            playedAtMs = nowMs,
            positionMs = if (finished) 0L else positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            listenCount = previous?.listenCount ?: 0,
        )
        write(store, listOf(entry) + read(store).filter { it.fileName != name })
    }

    /** One more completed listen for [fileName]; first adds the file to the history when it is not there yet. */
    fun addListen(store: KeyValueStore, fileName: String, durationMs: Long, nowMs: Long) {
        val name = fileName.replace('\t', ' ').replace('\n', ' ')
        val existing = read(store).firstOrNull { it.fileName == name }
        val entry = existing?.copy(
            playedAtMs = nowMs,
            listenCount = existing.listenCount + 1,
            durationMs = if (existing.durationMs > 0L) existing.durationMs else durationMs,
        ) ?: LocalRecent(name, nowMs, 0L, durationMs, 1)
        write(store, listOf(entry) + read(store).filter { it.fileName != name })
    }

    /** Keeps history pointing at a renamed local file. */
    fun rename(store: KeyValueStore, oldName: String, newName: String) {
        val list = read(store)
        if (list.none { it.fileName == oldName }) return
        write(store, list.map { if (it.fileName == oldName) it.copy(fileName = newName) else it })
    }

    fun remove(store: KeyValueStore, fileName: String) {
        write(store, read(store).filter { it.fileName != fileName })
    }

    fun clear(store: KeyValueStore) {
        write(store, emptyList())
    }

    /**
     * Clears one side of the history. [isVideo] holds the predicate; omitted clears everything. The caller supplies it
     * because the recents store itself does not know whether a file name is a video or a song.
     */
    fun clearWhere(store: KeyValueStore, predicate: (LocalRecent) -> Boolean) {
        write(store, read(store).filterNot(predicate))
    }

    private fun write(store: KeyValueStore, list: List<LocalRecent>) {
        val text = list.take(MAX).joinToString("\n") {
            "${it.fileName}\t${it.playedAtMs}\t${it.positionMs}\t${it.durationMs}\t${it.listenCount}"
        }
        store.edit().putString(KEY, text).apply()
    }
}
