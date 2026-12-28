package com.rosenii.player.backup

import com.rosenii.player.KeyValueStore
import com.rosenii.player.network.CredentialCipher
import com.rosenii.player.network.NetworkSourceRepository

/** A stored setting with its type: b(oolean), i(nt), l(ong), f(loat) or s(tring). */
data class BackupValue(val type: Char, val value: String)

/** The data lists a backup carries, each as the JSON text its shared store writes. */
enum class BackupSlot(val key: String) {
    Subscriptions("subscriptions"),
    Favorites("favorites"),
    Playlists("playlists"),
    History("history"),
    /** Only platforms with [BackupStorage.splitHistory] keep these two apart. */
    StreamHistory("streamHistory"),
    VodHistory("vodHistory"),
    /** `{"bound":[…],"active":""}`, the same shape for the three bindings. */
    MusicBinding("musicBinding"),
    VideoBinding("videoBinding"),
    RadioBinding("radioBinding"),
}

/** Where a platform keeps what a backup covers. Passwords go through [sources], so they are read decrypted. */
interface BackupStorage {
    val platform: String

    /** True when streams and VOD positions have their own history stores (iOS). */
    val splitHistory: Boolean get() = false

    /** The main settings store. */
    val store: KeyValueStore
    val sources: NetworkSourceRepository
    val cipher: CredentialCipher

    /** Every stored setting; the manager filters out data keys and what belongs to this device only. */
    fun settings(): Map<String, BackupValue>

    fun writeSettings(values: Map<String, BackupValue>) {
        store.putAll(values)
    }

    fun read(slot: BackupSlot): String?
    fun write(slot: BackupSlot, value: String)

    /** A restore waiting for the next launch. [writePending] must be on disk when it returns. */
    fun writePending(text: String)
    fun readPending(): String?
    fun deletePending()
}

fun KeyValueStore.putAll(values: Map<String, BackupValue>) {
    val editor = edit()
    values.forEach { (key, v) ->
        when (v.type) {
            'b' -> editor.putBoolean(key, v.value.toBoolean())
            'i' -> v.value.toIntOrNull()?.let { editor.putInt(key, it) }
            'l' -> v.value.toLongOrNull()?.let { editor.putLong(key, it) }
            'f' -> v.value.toFloatOrNull()?.let { editor.putFloat(key, it) }
            else -> editor.putString(key, v.value)
        }
    }
    editor.apply()
}

/** What the 备份与恢复 page needs from its platform besides the data. */
interface BackupPlatform {
    val storage: BackupStorage

    /** One HTTP request (WebDAV: PROPFIND, MKCOL, PUT, GET). Throws when there is no answer. */
    suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): BackupHttpResponse

    /** Lets the user choose where to save [text]; [done] is called only if something was (or failed to be) written. */
    fun exportFile(name: String, text: String, done: (Boolean) -> Unit)

    /** Lets the user pick a file; [done] gets its text, or null when it cannot be read. Not called on cancel. */
    fun pickFile(done: (String?) -> Unit)

    /** Null where the app cannot restart itself; the user is asked to do it. */
    val restart: (() -> Unit)? get() = null
}

class BackupHttpResponse(val status: Int, val body: String?)
