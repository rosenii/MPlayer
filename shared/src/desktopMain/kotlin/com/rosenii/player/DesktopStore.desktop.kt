package com.rosenii.player

import androidx.compose.runtime.Composable
import com.rosenii.player.desktop.CoalescingWriter
import com.rosenii.player.desktop.readRecovering
import com.rosenii.player.desktop.writeAtomically
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Properties

/** Settings in %APPDATA%\MPlayer\settings.properties. */
internal object DesktopStore : KeyValueStore {
    private val file = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MPlayer/settings.properties")
    /** Set when the file was damaged at start; logged once the log is installed. */
    var recoveredFromBackup = false
        private set

    private val values = Properties().apply {
        // A power cut can leave a file of the right length holding only zeros.
        val loaded = readRecovering(file) { bytes -> bytes.any { it != 0.toByte() } }
        recoveredFromBackup = loaded.recovered
        loaded.bytes?.let { runCatching { load(it.inputStream()) } }
    }

    // Playback saves its position every few seconds: the disk is not touched on the UI thread.
    private val writer = CoalescingWriter(::writeToDisk) { AppLog.other("settings.properties", it) }

    private fun writeToDisk() {
        val bytes = synchronized(values) { ByteArrayOutputStream().also { values.store(it, null) }.toByteArray() }
        writeAtomically(file, bytes)
    }

    /** Waits until changes are on disk; false when they could not be written. */
    fun flush(): Boolean = writer.flush()

    private fun get(key: String): String? = synchronized(values) { values.getProperty(key) }

    override fun getInt(key: String, default: Int) = get(key)?.toIntOrNull() ?: default
    override fun getLong(key: String, default: Long) = get(key)?.toLongOrNull() ?: default
    override fun getFloat(key: String, default: Float) = get(key)?.toFloatOrNull() ?: default
    override fun getBoolean(key: String, default: Boolean) = get(key)?.toBooleanStrictOrNull() ?: default
    override fun getString(key: String, default: String?) = get(key) ?: default
    override fun contains(key: String) = get(key) != null

    /** A copy of everything stored. */
    fun snapshot(): Map<String, String> = synchronized(values) {
        values.stringPropertyNames().associateWith { values.getProperty(it) }
    }

    override fun edit(): KeyValueStore.Editor = object : KeyValueStore.Editor {
        private val changes = LinkedHashMap<String, String?>()
        /** The type is kept beside the value: a backup restored on a phone must write the same type. */
        private fun set(key: String, value: String?, type: Char = 's') = apply {
            changes[key] = value
            changes["type.$key"] = value?.let { type.toString() }
        }
        override fun putInt(key: String, value: Int) = set(key, value.toString(), 'i')
        override fun putLong(key: String, value: Long) = set(key, value.toString(), 'l')
        override fun putFloat(key: String, value: Float) = set(key, value.toString(), 'f')
        override fun putBoolean(key: String, value: Boolean) = set(key, value.toString(), 'b')
        override fun putString(key: String, value: String?) = set(key, value)
        override fun remove(key: String) = set(key, null)

        override fun apply() {
            synchronized(values) {
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values.setProperty(key, value) }
            }
            writer.schedule()
        }
    }
}

@Composable
actual fun rememberSettingsStore(): KeyValueStore = DesktopStore
