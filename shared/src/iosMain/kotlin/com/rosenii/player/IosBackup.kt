@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.backup.Binding
import com.rosenii.player.backup.BackupHttpResponse
import com.rosenii.player.backup.BackupPlatform
import com.rosenii.player.backup.BackupSlot
import com.rosenii.player.backup.BackupStorage
import com.rosenii.player.backup.BackupValue
import com.rosenii.player.backup.putAll
import com.rosenii.player.library.exportDocument
import com.rosenii.player.library.pickTextFile
import com.rosenii.player.network.CredentialCipher
import com.rosenii.player.network.NetworkSourceRepository
import kotlinx.cinterop.toKString
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.writeToFile

private fun writeFile(path: String, text: String): Boolean {
    @Suppress("CAST_NEVER_SUCCEEDS")
    return (text as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
}

/** iOS keeps everything in UserDefaults, passwords in the Keychain. */
internal class IosBackupStorage : BackupStorage {
    private val defaults = NSUserDefaults.standardUserDefaults

    override val platform = "ios"
    override val splitHistory = true
    override val store: KeyValueStore = UserDefaultsStore()
    override val cipher: CredentialCipher = KeychainCipher
    override val sources: NetworkSourceRepository get() = NetworkSourceRepository(store, KeychainCipher, "network_sources_v2")

    override fun settings(): Map<String, BackupValue> {
        // Only what the app itself stored, without the system-wide defaults.
        val domain = NSBundle.mainBundle.bundleIdentifier?.let { defaults.persistentDomainForName(it) } ?: return emptyMap()
        val result = LinkedHashMap<String, BackupValue>()
        for (key in domain.keys) {
            val name = key as? String ?: continue
            when (val value = defaults.objectForKey(name)) {
                is String -> result[name] = BackupValue('s', value)
                is NSNumber -> result[name] = when (value.objCType?.toKString()) {
                    "c", "B" -> BackupValue('b', value.boolValue.toString())
                    "f", "d" -> BackupValue('f', value.floatValue.toString())
                    else -> {
                        val number = value.longLongValue
                        // Android reads these two as Long.
                        val long = name == AppPreferences.KEY_HOME_EMBY_SOURCE || name.startsWith("vod:") ||
                            number < Int.MIN_VALUE.toLong() || number > Int.MAX_VALUE.toLong()
                        BackupValue(if (long) 'l' else 'i', number.toString())
                    }
                }
            }
        }
        return result
    }

    override fun writeSettings(values: Map<String, BackupValue>) {
        store.putAll(values)
        // iOS picks the app language at launch from AppleLanguages.
        val language = values["language"]?.value ?: return
        val next = AppLanguage.fromTag(language)
        if (next == AppLanguage.System) {
            defaults.removeObjectForKey("AppleLanguages")
        } else {
            val tag = when (next) {
                AppLanguage.SimplifiedChinese -> "zh-Hans-CN"
                AppLanguage.TraditionalChinese -> "zh-Hant-TW"
                else -> next.tag
            }
            defaults.setObject(listOf(tag), "AppleLanguages")
        }
    }

    private fun keyOf(slot: BackupSlot): String? = when (slot) {
        BackupSlot.Subscriptions -> "network_subscriptions_v1"
        BackupSlot.Favorites -> "favorites_v2"
        BackupSlot.Playlists -> "playlists_v2"
        BackupSlot.History -> "local_history_v2"
        BackupSlot.StreamHistory -> "stream_history"
        BackupSlot.VodHistory -> "vod_resume"
        BackupSlot.MusicBinding, BackupSlot.VideoBinding, BackupSlot.RadioBinding -> null
    }

    private fun shelf(slot: BackupSlot) = IosShelfBinding(
        store,
        if (slot == BackupSlot.VideoBinding) {
            com.rosenii.player.ui.pages.VodShelfKind.Videos.prefsName
        } else {
            com.rosenii.player.ui.pages.VodShelfKind.Radio.prefsName
        },
    )

    override fun read(slot: BackupSlot): String? {
        keyOf(slot)?.let { return store.getString(it, null) }
        if (slot == BackupSlot.MusicBinding) {
            val raw = store.getString(KEY_MUSIC_BOUND, null) ?: return null
            return Binding(raw.split('\n').filter { it.isNotBlank() }.toSet()).encode()
        }
        val shelf = shelf(slot)
        val bound = shelf.bound()
        return if (bound.isEmpty()) null else Binding(bound, shelf.active().orEmpty()).encode()
    }

    override fun write(slot: BackupSlot, value: String) {
        val key = keyOf(slot)
        if (key != null) {
            store.edit().putString(key, value).apply()
        } else {
            val binding = Binding.decode(value)
            if (slot == BackupSlot.MusicBinding) {
                store.edit().putString(KEY_MUSIC_BOUND, binding.bound.joinToString("\n")).apply()
            } else {
                shelf(slot).save(binding.bound, binding.active.takeIf { it.isNotEmpty() })
            }
        }
    }

    private val pending: String
        get() {
            val base = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true)
                .firstOrNull() as? String ?: ""
            NSFileManager.defaultManager.createDirectoryAtPath(base, withIntermediateDirectories = true, attributes = null, error = null)
            return "$base/restore-pending.json"
        }

    override fun writePending(text: String) {
        check(writeFile(pending, text)) { "cannot write $pending" }
    }

    override fun readPending(): String? =
        NSString.create(contentsOfFile = pending, encoding = NSUTF8StringEncoding, error = null)?.toString()

    override fun deletePending() {
        NSFileManager.defaultManager.removeItemAtPath(pending, error = null)
    }

    private companion object {
        const val KEY_MUSIC_BOUND = "ios_music_bound_sites_v1"
    }
}

internal class IosBackupPlatform : BackupPlatform {
    override val storage: BackupStorage = IosBackupStorage()

    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): BackupHttpResponse {
        val response = iosHttp(url, method = method, headers = headers, body = body, timeoutSeconds = 60.0)
        return BackupHttpResponse(response.status, response.text)
    }

    override fun exportFile(name: String, text: String, done: (Boolean) -> Unit) {
        val path = NSTemporaryDirectory() + name
        if (writeFile(path, text)) exportDocument(path, done) else done(false)
    }

    override fun pickFile(done: (String?) -> Unit) = pickTextFile(48UL * 1024UL * 1024UL, done)
}
