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
    )
}
