package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSNumber
import platform.Foundation.NSUserDefaults

/** [KeyValueStore] over UserDefaults. Writes are collected by [edit] and applied together, like SharedPreferences.Editor. */
class UserDefaultsStore(private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults) : KeyValueStore {
    override fun getInt(key: String, default: Int): Int =
        (defaults.objectForKey(key) as? NSNumber)?.intValue ?: default

    override fun getLong(key: String, default: Long): Long =
        (defaults.objectForKey(key) as? NSNumber)?.longLongValue ?: default

    override fun getFloat(key: String, default: Float): Float =
        (defaults.objectForKey(key) as? NSNumber)?.floatValue ?: default

    override fun getBoolean(key: String, default: Boolean): Boolean =
        (defaults.objectForKey(key) as? NSNumber)?.boolValue ?: default

    override fun getString(key: String, default: String?): String? = defaults.stringForKey(key) ?: default

    override fun contains(key: String): Boolean = defaults.objectForKey(key) != null

    override fun edit(): KeyValueStore.Editor = object : KeyValueStore.Editor {
        // null value = remove the key.
        private val pending = LinkedHashMap<String, Any?>()

        override fun putInt(key: String, value: Int) = apply { pending[key] = value }
        override fun putLong(key: String, value: Long) = apply { pending[key] = value }
        override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
        override fun putString(key: String, value: String?) = apply { pending[key] = value }
        override fun remove(key: String) = apply { pending[key] = null }

        override fun apply() {
            for ((key, value) in pending) {
                when (value) {
                    null -> defaults.removeObjectForKey(key)
                    is Int -> defaults.setInteger(value.toLong(), key)
                    is Long -> defaults.setInteger(value, key)
                    is Float -> defaults.setFloat(value, key)
                    is Boolean -> defaults.setBool(value, key)
                    is String -> defaults.setObject(value, key)
                }
            }
            pending.clear()
        }
    }
}

@Composable
actual fun rememberSettingsStore(): KeyValueStore = remember { UserDefaultsStore() }
