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

/** Name-keyed view of the shared [PlaybackHistory] for imported files (iOS). Converts the old line format once. */
class LocalRecents(store: KeyValueStore) {
    private val history: PlaybackHistory

    init {
        val migrate = !store.contains(KEY)
        history = PlaybackHistory(store, storeKey = KEY)
        if (migrate) readOld(store).takeIf { it.isNotEmpty() }?.let(history::restore)
    }

    fun read(): List<LocalRecent> =
        history.entries.map { LocalRecent(it.uri, it.updatedAt, it.positionMs, it.durationMs, it.listenCount) }

    /** Moves [fileName] to the top. A file played to (nearly) its end is stored as finished (position 0). */
    fun record(fileName: String, positionMs: Long, durationMs: Long, nowMs: Long, isVideo: Boolean) {
        val finished = durationMs > 0L && positionMs >= durationMs - 3_000L
        history.markOpened(fileName, fileName, artist = null, isVideo = isVideo, now = nowMs)
        history.record(
            RecentPlay(
                uri = fileName,
                title = fileName,
                isVideo = isVideo,
                durationMs = durationMs.coerceAtLeast(0L),
                positionMs = if (finished) 0L else positionMs.coerceAtLeast(0L),
                updatedAt = nowMs,
            ),
        )
    }

    /** One more completed listen; first adds the file to the history when it is not there yet. */
    fun addListen(fileName: String, nowMs: Long) = history.addValidListen(fileName, fileName, artist = null, now = nowMs)

    fun rename(oldName: String, newName: String) = history.retarget(oldName, newName, newName)

    fun remove(fileName: String) = history.remove(fileName)

    fun clear() = history.clear()

    fun clearWhere(predicate: (LocalRecent) -> Boolean) = history.removeWhere { entry ->
        predicate(LocalRecent(entry.uri, entry.updatedAt, entry.positionMs, entry.durationMs, entry.listenCount))
    }

    private fun readOld(store: KeyValueStore): List<RecentPlay> =
        (store.getString("local_recents", null) ?: "").lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) return@mapNotNull null
            RecentPlay(
                uri = p[0],
                title = p[0],
                isVideo = false,
                updatedAt = p[1].toLongOrNull() ?: return@mapNotNull null,
                positionMs = p[2].toLongOrNull() ?: 0L,
                durationMs = p[3].toLongOrNull() ?: 0L,
                listenCount = p.getOrNull(4)?.toIntOrNull() ?: 0,
            )
        }

    private companion object {
        const val KEY = "local_history_v2"
    }
}
