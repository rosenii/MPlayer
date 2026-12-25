package com.rosenii.player.library

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.rosenii.player.SharedPreferencesStore

private fun favoritePrefs(context: Context) =
    context.applicationContext.getSharedPreferences(FavoritesStore.PREFS_NAME, Context.MODE_PRIVATE)

/** The shared [FavoritesStore] over the SharedPreferences file the app has always used. */
fun FavoritesStore(context: Context): FavoritesStore {
    val store = SharedPreferencesStore(favoritePrefs(context))
    FavoritesWarmup.takeIfDone()?.let { return FavoritesStore(store, preloaded = it) }
    val favorites = FavoritesStore(store, deferLoad = true)
    if (!FavoritesWarmup.deliver { favorites.adoptLoaded(it) }) {
        // No warm-up was started (e.g. a test process): read synchronously as before.
        favorites.adoptLoaded(FavoritesStore.parseStored(store.getString(FavoritesStore.KEY_ITEMS, null)))
    }
    return favorites
}

/**
 * Reads and parses the stored favorites on a background thread while the first screen is being set up (started by
 * PlayerApplication.onCreate). The first [FavoritesStore] takes the result when it is ready, otherwise it starts
 * empty and [FavoritesStore.adoptLoaded] is called on the main thread when the parse finishes: the first frame
 * never waits for a large favorites list. When nothing was prewarmed the store reads them itself as before.
 */
object FavoritesWarmup {
    private var warm: java.util.concurrent.FutureTask<List<FavoriteItem>>? = null
    private val main = Handler(Looper.getMainLooper())

    fun prewarm(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (warm != null) return
            val task = java.util.concurrent.FutureTask {
                FavoritesStore.parseStored(
                    favoritePrefs(app).getString(FavoritesStore.KEY_ITEMS, null),
                )
            }
            warm = task
            Thread(task, "favorites-warmup").apply { isDaemon = true }.start()
        }
    }

    /** The result when the background parse already finished; consumes it. */
    fun takeIfDone(): List<FavoriteItem>? {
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
     * (the caller then reads the stored list synchronously).
     */
    fun deliver(onLoaded: (List<FavoriteItem>) -> Unit): Boolean {
        val task = synchronized(this) { warm.also { warm = null } } ?: return false
        if (task.isDone) {
            onLoaded(runCatching { task.get() }.getOrNull().orEmpty())
        } else {
            Thread({
                val value = runCatching { task.get() }.getOrNull().orEmpty()
                main.post { onLoaded(value) }
            }, "favorites-deliver").apply { isDaemon = true }.start()
        }
        return true
    }
}
