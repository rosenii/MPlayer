package com.rosenii.player.library

import com.rosenii.player.KeyValueStore

/**
 * The imported files' history store on iOS (keyed by file name, because the container path changes between
 * installs). The old line format is converted once; the old key is left in place.
 */
fun localHistory(store: KeyValueStore): PlaybackHistory {
    val migrate = !store.contains(LOCAL_HISTORY_KEY)
    val history = PlaybackHistory(store, storeKey = LOCAL_HISTORY_KEY)
    if (migrate) readOldLocalHistory(store).takeIf { it.isNotEmpty() }?.let(history::restore)
    return history
}

private const val LOCAL_HISTORY_KEY = "local_history_v2"

private fun readOldLocalHistory(store: KeyValueStore): List<RecentPlay> =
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
