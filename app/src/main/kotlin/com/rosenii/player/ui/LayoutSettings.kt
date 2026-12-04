package com.rosenii.player.ui

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable

/** How local media files are laid out in lists. */
enum class FileLayout {
    List,
    Grid,
}

/** Limits offered by Settings for the two Home sections; 0 hides the section. */
val HomeContentLimits = listOf(2, 4, 6)

/**
 * UI preferences that affect layout rather than playback. Persisted in the existing "settings"
 * SharedPreferences file so no database or DataStore is needed for a handful of choices.
 */
@Immutable
data class LayoutSettings(
    val fileLayout: FileLayout = FileLayout.List,
    val homeRecentLimit: Int = DEFAULT_LIMIT,
    val homeAddedLimit: Int = DEFAULT_LIMIT,
    val homeLibraryVisible: Boolean = true,
    val homeFavoritesLimit: Int = DEFAULT_LIMIT,
) {
    companion object {
        const val DEFAULT_LIMIT = 4

        private const val KEY_FILE_LAYOUT = "file_layout"
        private const val KEY_HOME_RECENT = "home_recent_limit"
        private const val KEY_HOME_ADDED = "home_added_limit"
        private const val KEY_HOME_LIBRARY = "home_library_visible"
        private const val KEY_HOME_FAVORITES = "home_favorites_limit"

        private fun validLimit(value: Int): Int =
            if (value == 0 || value in HomeContentLimits) value else DEFAULT_LIMIT

        fun read(prefs: SharedPreferences): LayoutSettings = LayoutSettings(
            fileLayout = FileLayout.entries.getOrElse(prefs.getInt(KEY_FILE_LAYOUT, 0)) {
                FileLayout.List
            },
            homeRecentLimit = validLimit(prefs.getInt(KEY_HOME_RECENT, DEFAULT_LIMIT)),
            homeAddedLimit = validLimit(prefs.getInt(KEY_HOME_ADDED, DEFAULT_LIMIT)),
            homeLibraryVisible = prefs.getBoolean(KEY_HOME_LIBRARY, true),
            homeFavoritesLimit = validLimit(prefs.getInt(KEY_HOME_FAVORITES, DEFAULT_LIMIT)),
        )

        fun write(prefs: SharedPreferences, settings: LayoutSettings) {
            prefs.edit()
                .putInt(KEY_FILE_LAYOUT, settings.fileLayout.ordinal)
                .putInt(KEY_HOME_RECENT, settings.homeRecentLimit)
                .putInt(KEY_HOME_ADDED, settings.homeAddedLimit)
                .putBoolean(KEY_HOME_LIBRARY, settings.homeLibraryVisible)
                .putInt(KEY_HOME_FAVORITES, settings.homeFavoritesLimit)
                .apply()
        }
    }
}
