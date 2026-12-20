package com.rosenii.player

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** [KeyValueStore] over the app's "settings" SharedPreferences file (the file every setting has always lived in). */
class SharedPreferencesStore(private val prefs: SharedPreferences) : KeyValueStore {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences(SETTINGS_FILE, Context.MODE_PRIVATE))

    override fun getInt(key: String, default: Int): Int = prefs.getInt(key, default)
    override fun getLong(key: String, default: Long): Long = prefs.getLong(key, default)
    override fun getFloat(key: String, default: Float): Float = prefs.getFloat(key, default)
    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)
    override fun getString(key: String, default: String?): String? = prefs.getString(key, default)
    override fun contains(key: String): Boolean = prefs.contains(key)
    override fun edit(): KeyValueStore.Editor = EditorImpl(prefs.edit())

    private class EditorImpl(private val editor: SharedPreferences.Editor) : KeyValueStore.Editor {
        override fun putInt(key: String, value: Int) = apply { editor.putInt(key, value) }
        override fun putLong(key: String, value: Long) = apply { editor.putLong(key, value) }
        override fun putFloat(key: String, value: Float) = apply { editor.putFloat(key, value) }
        override fun putBoolean(key: String, value: Boolean) = apply { editor.putBoolean(key, value) }
        override fun putString(key: String, value: String?) = apply { editor.putString(key, value) }
        override fun remove(key: String) = apply { editor.remove(key) }
        override fun apply() = editor.apply()
    }

    companion object {
        const val SETTINGS_FILE = "settings"
    }
}

@Composable
actual fun rememberSettingsStore(): KeyValueStore {
    val context = LocalContext.current
    return remember(context) { SharedPreferencesStore(context) }
}
