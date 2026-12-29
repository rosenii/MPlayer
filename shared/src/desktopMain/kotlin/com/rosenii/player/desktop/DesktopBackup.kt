package com.rosenii.player.desktop

import com.rosenii.player.DesktopStore
import com.rosenii.player.KeyValueStore
import com.rosenii.player.backup.BackupHttpResponse
import com.rosenii.player.backup.BackupPlatform
import com.rosenii.player.backup.BackupSlot
import com.rosenii.player.backup.BackupStorage
import com.rosenii.player.backup.BackupValue
import com.rosenii.player.backup.okHttpBackupRequest
import com.rosenii.player.network.CredentialCipher
import com.rosenii.player.network.NetworkSourceRepository
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** Settings, favorites, history and sources are in settings.properties; the rest in files beside it. */
internal class DesktopBackupStorage : BackupStorage {
    private val dir = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MPlayer")

    override val platform = "windows"
    override val store: KeyValueStore = DesktopStore
    override val cipher: CredentialCipher = DpapiCipher
    override val sources: NetworkSourceRepository get() = NetworkSourceRepository(DesktopStore, DpapiCipher)

    override fun settings(): Map<String, BackupValue> {
        val all = DesktopStore.snapshot()
        return all.filterKeys { !it.startsWith("type.") && !it.startsWith(WINDOW_KEY_PREFIX) }.mapValues { (key, value) ->
            BackupValue(all["type.$key"]?.firstOrNull() ?: guess(key, value), value)
        }
    }

    /** For values written before the type was stored beside them. */
    private fun guess(key: String, value: String): Char = when {
        value == "true" || value == "false" -> 'b'
        key == "home_emby_source" || key.startsWith("vod:") -> 'l'
        value.toIntOrNull() != null -> 'i'
        '.' in value && value.toFloatOrNull() != null -> 'f'
        else -> 's'
    }

    /** Windows has no playlists or bindings of its own yet; they are kept so the next backup still has them. */
    private fun file(slot: BackupSlot) = File(dir, if (slot == BackupSlot.Subscriptions) "subscriptions.json" else "${slot.key}.json")

    private fun keyOf(slot: BackupSlot): String? = when (slot) {
        BackupSlot.Favorites -> "items"
        BackupSlot.History -> "entries"
        else -> null
    }

    override fun read(slot: BackupSlot): String? {
        keyOf(slot)?.let { return DesktopStore.getString(it, null) }
        return file(slot).takeIf { it.isFile }?.readText()
    }

    override fun write(slot: BackupSlot, value: String) {
        val key = keyOf(slot)
        if (key != null) {
            DesktopStore.edit().putString(key, value).apply()
        } else {
            writeAtomically(file(slot), value.toByteArray())
        }
    }

    private val pending get() = File(dir, "restore-pending.json")

    override fun writePending(text: String) {
        writeAtomically(pending, text.toByteArray())
    }

    override fun readPending(): String? = pending.takeIf { it.isFile }?.readText()

    override fun deletePending() {
        // The restored settings must be on disk before the staged copy goes.
        if (DesktopStore.flush()) pending.delete()
    }
}

internal class DesktopBackupPlatform : BackupPlatform {
    override val storage: BackupStorage = DesktopBackupStorage()

    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): BackupHttpResponse =
        okHttpBackupRequest(method, url, headers, body)

    private fun choose(mode: Int, name: String?): File? {
        val dialog = FileDialog(null as Frame?, "MPlayer", mode)
        if (name != null) dialog.file = name
        dialog.isVisible = true
        return dialog.file?.let { File(dialog.directory, it) }
    }

    override fun exportFile(name: String, text: String, done: (Boolean) -> Unit) {
        val target = choose(FileDialog.SAVE, name) ?: return
        done(runCatching { writeAtomically(target, text.toByteArray()) }.isSuccess)
    }

    override fun pickFile(done: (String?) -> Unit) {
        val source = choose(FileDialog.LOAD, null) ?: return
        done(runCatching { source.takeIf { it.length() <= 48L * 1024 * 1024 }?.readText() }.getOrNull())
    }
}
