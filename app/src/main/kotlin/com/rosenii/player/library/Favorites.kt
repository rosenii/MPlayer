package com.rosenii.player.library

import android.content.Context
import com.rosenii.player.SharedPreferencesStore

private fun favoritePrefs(context: Context) =
    context.applicationContext.getSharedPreferences(FavoritesStore.PREFS_NAME, Context.MODE_PRIVATE)

/** The shared [FavoritesStore] over the SharedPreferences file the app has always used. */
fun FavoritesStore(context: Context): FavoritesStore =
    FavoritesStore(SharedPreferencesStore(favoritePrefs(context)), preloaded = FavoritesWarmup.take())

/**
 * Reads and parses the stored favorites on a background thread while the first screen is being set up (started by
 * PlayerApplication.onCreate). The first [FavoritesStore] takes the result, waiting only if it is still running;
 * when nothing was prewarmed the store reads them itself as before.
 */
object FavoritesWarmup {
    private var warm: java.util.concurrent.FutureTask<List<FavoriteItem>>? = null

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

    fun take(): List<FavoriteItem>? {
        val task = synchronized(this) { warm.also { warm = null } } ?: return null
        return runCatching { task.get() }.getOrNull()
    }
}
