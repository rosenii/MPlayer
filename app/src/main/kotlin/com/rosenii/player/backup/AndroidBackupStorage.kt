package com.rosenii.player.backup

import android.content.Context
import com.rosenii.player.KeyValueStore
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.network.CredentialCipher
import com.rosenii.player.network.NetworkSourceRepository
import com.rosenii.player.network.SecretBox
import org.json.JSONArray
import java.io.File

/** Android keeps each list in its own preferences file, the playlists in filesDir. */
class AndroidBackupStorage(context: Context) : BackupStorage {
    // Not applicationContext: during Application.onCreate the context itself is already the application.
    private val app = context.applicationContext ?: context

    private fun prefs(name: String) = app.getSharedPreferences(name, Context.MODE_PRIVATE)

    override val platform = "android"
    override val store: KeyValueStore get() = SharedPreferencesStore(prefs(SharedPreferencesStore.SETTINGS_FILE))
    override val cipher: CredentialCipher get() = SecretBox
    override val sources: NetworkSourceRepository
        get() = NetworkSourceRepository(SharedPreferencesStore(prefs("network_sources")), SecretBox)

    override fun settings(): Map<String, BackupValue> {
        val result = LinkedHashMap<String, BackupValue>()
        fun add(prefix: String, name: String) = prefs(name).all.forEach { (key, value) ->
            val type = when (value) {
                is Boolean -> 'b'
                is Int -> 'i'
                is Long -> 'l'
                is Float -> 'f'
                is String -> 's'
                else -> return@forEach
            }
            result[prefix + key] = BackupValue(type, value.toString())
        }
        add("", SharedPreferencesStore.SETTINGS_FILE)
        EXTRA_FILES.forEach { add("@$it/", it) }
        return result
    }

    /** `@file/key` goes back to its own preferences file. */
    override fun writeSettings(values: Map<String, BackupValue>) {
        values.entries.groupBy {
            if (it.key.startsWith("@")) it.key.drop(1).substringBefore('/') else SharedPreferencesStore.SETTINGS_FILE
        }.forEach { (file, entries) ->
            if (file == SharedPreferencesStore.SETTINGS_FILE || file in EXTRA_FILES) {
                SharedPreferencesStore(prefs(file)).putAll(
                    entries.associate { (key, value) -> (if (key.startsWith("@")) key.substringAfter('/') else key) to value },
                )
            }
        }
    }

    private val playlists get() = File(app.filesDir, "playlists.json")

    override fun read(slot: BackupSlot): String? = when (slot) {
        BackupSlot.Subscriptions -> prefs("network_subscriptions").getString("subscriptions", null)
        BackupSlot.Favorites -> prefs(FavoritesStore.PREFS_NAME).getString(FavoritesStore.KEY_ITEMS, null)
        BackupSlot.History -> prefs(PlaybackHistory.PREFS_NAME).getString("entries", null)
        BackupSlot.Playlists -> playlists.takeIf { it.exists() }?.readText()
        BackupSlot.MusicBinding -> readBinding("music_binding")
        BackupSlot.VideoBinding -> readBinding("discover_video_binding")
        BackupSlot.RadioBinding -> readBinding("discover_radio_binding")
        BackupSlot.StreamHistory, BackupSlot.VodHistory -> null
    }

    override fun write(slot: BackupSlot, value: String) {
        fun put(file: String, key: String) = prefs(file).edit().putString(key, value).apply()
        when (slot) {
            BackupSlot.Subscriptions -> put("network_subscriptions", "subscriptions")
            BackupSlot.Favorites -> put(FavoritesStore.PREFS_NAME, FavoritesStore.KEY_ITEMS)
            BackupSlot.History -> put(PlaybackHistory.PREFS_NAME, "entries")
            BackupSlot.Playlists -> playlists.writeText(value)
            BackupSlot.MusicBinding -> writeBinding("music_binding", value, active = false)
            BackupSlot.VideoBinding -> writeBinding("discover_video_binding", value, active = true)
            BackupSlot.RadioBinding -> writeBinding("discover_radio_binding", value, active = true)
            BackupSlot.StreamHistory, BackupSlot.VodHistory -> Unit
        }
    }

    private fun readBinding(file: String): String? {
        val raw = prefs(file).getString("bound_sites", null) ?: return null
        return runCatching {
            val array = JSONArray(raw)
            val bound = (0 until array.length()).map { array.getString(it) }.toSet()
            Binding(bound, prefs(file).getString("active_site", "").orEmpty()).encode()
        }.getOrNull()
    }

    private fun writeBinding(file: String, value: String, active: Boolean) {
        val binding = Binding.decode(value)
        val editor = prefs(file).edit().putString("bound_sites", JSONArray(binding.bound.toList()).toString())
        if (active) editor.putString("active_site", binding.active)
        editor.apply()
    }

    private val pending get() = File(app.filesDir, "restore-pending.json")

    override fun writePending(text: String) = pending.writeText(text)
    override fun readPending(): String? = pending.takeIf { it.exists() }?.readText()
    override fun deletePending() {
        pending.delete()
    }

    private companion object {
        val EXTRA_FILES = listOf("network_browse", "network_subscription_view")
    }
}
