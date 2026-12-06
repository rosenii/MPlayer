package com.rosenii.player.network

import android.content.Context

/** Settings of the 网络源 file browser that are switched from the 网络源 tab's more menu. */
object NetworkBrowseSettings {
    private const val PREFS = "network_browse"
    private const val KEY_HIDE_NON_MEDIA = "hide_non_media"

    /** Only video and audio files are listed (default); off also lists every other file, which cannot be opened. */
    fun hideNonMedia(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HIDE_NON_MEDIA, true)

    fun setHideNonMedia(context: Context, value: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HIDE_NON_MEDIA, value).apply()
    }
}
