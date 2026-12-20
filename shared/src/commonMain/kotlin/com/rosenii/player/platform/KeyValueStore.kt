package com.rosenii.player

import androidx.compose.runtime.Composable

/**
 * The few typed settings the UI persists (theme, layout, glass material …), shaped like Android's SharedPreferences so the
 * code that was written against it moves over unchanged. Android: the "settings" SharedPreferences file; iOS: UserDefaults.
 */
interface KeyValueStore {
    fun getInt(key: String, default: Int): Int
    fun getLong(key: String, default: Long): Long
    fun getFloat(key: String, default: Float): Float
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getString(key: String, default: String?): String?
    fun contains(key: String): Boolean
    fun edit(): Editor

    interface Editor {
        fun putInt(key: String, value: Int): Editor
        fun putLong(key: String, value: Long): Editor
        fun putFloat(key: String, value: Float): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun putString(key: String, value: String?): Editor
        fun remove(key: String): Editor

        /** Writes the batch; like SharedPreferences.apply() it does not wait for the disk. */
        fun apply()
    }
}

/** The app-wide settings store (Android: the "settings" SharedPreferences file, iOS: UserDefaults), remembered for the composition. */
@Composable
expect fun rememberSettingsStore(): KeyValueStore
