package com.rosenii.player.library

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.network.SearchSongs

/** The shared [PlaybackHistory] over the SharedPreferences files the app has always used. */
fun PlaybackHistory(context: Context): PlaybackHistory {
    fun prefs(name: String) = SharedPreferencesStore(context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE))
    val store = prefs(PlaybackHistory.PREFS_NAME)
    val legacy = prefs(PlaybackHistory.LEGACY_PREFS_NAME)
    val streamIdentity: (String) -> String? = { uri -> SearchSongs.find(uri)?.let { "${it.siteKey}\u0000${it.itemId}" } }
    fun create(initialEntries: List<RecentPlay>? = null, deferLoad: Boolean = false) = PlaybackHistory(
        store = store,
        legacyStore = legacy,
        streamIdentity = streamIdentity,
        initialEntries = initialEntries,
        deferLoad = deferLoad,
    )
    PlaybackHistoryWarmup.takeIfDone()?.let { return create(initialEntries = it) }
    val history = create(deferLoad = true)
    if (!PlaybackHistoryWarmup.deliver { history.adoptLoaded(it) }) {
        // No warm-up was started (e.g. a test process): read synchronously as before.
        history.adoptLoaded(create().entries)
    }
    return history
}

/**
 * Parses (and, on the first run after upgrading, migrates) the playback history off the main thread while the
 * activity is being created. The first screen's [PlaybackHistory] takes the result when it is ready, otherwise it
 * starts empty and receives the parsed entries on the main thread; without a prewarm it reads synchronously as before.
 */
object PlaybackHistoryWarmup {
    private var warm: java.util.concurrent.FutureTask<List<RecentPlay>>? = null
    private val main = Handler(Looper.getMainLooper())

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

    /** The result when the background parse already finished; consumes it. */
    fun takeIfDone(): List<RecentPlay>? {
        val task = synchronized(this) {
            val current = warm ?: return null
            if (current.isDone) warm = null
            current
        }
        if (!task.isDone) return null
        return runCatching { task.get() }.getOrNull()
    }

    /**
     * Consumes a still-running warm-up and delivers its result on the main thread. False when there is no warm-up
     * (the caller then reads the stored history synchronously).
     */
    fun deliver(onLoaded: (List<RecentPlay>) -> Unit): Boolean {
        val task = synchronized(this) { warm.also { warm = null } } ?: return false
        if (task.isDone) {
            onLoaded(runCatching { task.get() }.getOrNull().orEmpty())
        } else {
            Thread({
                val value = runCatching { task.get() }.getOrNull().orEmpty()
                main.post { onLoaded(value) }
            }, "playback-history-deliver").apply { isDaemon = true }.start()
        }
        return true
    }
}
