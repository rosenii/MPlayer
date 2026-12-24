package com.rosenii.player.library

import android.content.Context
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.network.SearchSongs

/** The shared [PlaybackHistory] over the SharedPreferences files the app has always used. */
fun PlaybackHistory(context: Context): PlaybackHistory {
    fun prefs(name: String) = SharedPreferencesStore(context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE))
    return PlaybackHistory(
        store = prefs(PlaybackHistory.PREFS_NAME),
        legacyStore = prefs(PlaybackHistory.LEGACY_PREFS_NAME),
        streamIdentity = { uri -> SearchSongs.find(uri)?.let { "${it.siteKey}\u0000${it.itemId}" } },
        initialEntries = PlaybackHistoryWarmup.take(),
    )
}

/**
 * Parses (and, on the first run after upgrading, migrates) the playback history off the main thread while the
 * activity is being created. The first screen's [PlaybackHistory] takes the result; without a prewarm it reads
 * synchronously as before.
 */
object PlaybackHistoryWarmup {
    private var warm: java.util.concurrent.FutureTask<List<RecentPlay>>? = null

    fun prewarm(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (warm != null) return
            val task = java.util.concurrent.FutureTask {
                fun prefs(name: String) =
                    SharedPreferencesStore(app.getSharedPreferences(name, Context.MODE_PRIVATE))
                PlaybackHistory(
                    store = prefs(PlaybackHistory.PREFS_NAME),
                    legacyStore = prefs(PlaybackHistory.LEGACY_PREFS_NAME),
                    streamIdentity = { uri -> SearchSongs.find(uri)?.let { "${it.siteKey}\u0000${it.itemId}" } },
                ).entries
            }
            warm = task
            Thread(task, "playback-history-warmup").apply { isDaemon = true }.start()
        }
    }

    fun take(): List<RecentPlay>? {
        val task = synchronized(this) { warm.also { warm = null } } ?: return null
        return runCatching { task.get() }.getOrNull()
    }
}
