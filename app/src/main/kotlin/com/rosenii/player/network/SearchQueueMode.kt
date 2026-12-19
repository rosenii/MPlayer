package com.rosenii.player.network

import android.content.Context

/**
 * Settings → Music playback → "Add search results to playlist": what happens to the play queue when a song is tapped
 * in the music page's search results (a bound site or a music source).
 *
 *  - [CURRENT_ONLY]: only the tapped song joins the queue that is playing (and is played), or starts a queue of its own.
 *  - [LOADED]: the tapped song joins like that, and the other results that are loaded are queued behind it.
 *  - [NEW_LIST]: the queue is cleared; the tapped song and the loaded results become a new one.
 */
object SearchQueueMode {
    const val PREF = "search_queue_mode"
    const val CURRENT_ONLY = 0
    const val LOADED = 1
    const val NEW_LIST = 2

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun mode(context: Context): Int = prefs(context).getInt(PREF, CURRENT_ONLY).coerceIn(CURRENT_ONLY, NEW_LIST)

    fun setMode(context: Context, mode: Int) {
        prefs(context).edit().putInt(PREF, mode.coerceIn(CURRENT_ONLY, NEW_LIST)).apply()
    }
}
