package com.rosenii.player.network

import com.rosenii.player.KeyValueStore
import com.rosenii.player.library.long
import com.rosenii.player.library.parseJsonObjects
import com.rosenii.player.library.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Protects a source's password at rest: AES-GCM through the Keystore on Android, the Keychain on iOS. */
interface CredentialCipher {
    fun encrypt(sourceId: Long, plain: String): String

    /** "" when the value can no longer be read. */
    fun decrypt(sourceId: Long, stored: String): String

    /** The source was deleted. */
    fun forget(sourceId: Long) {}
}

/** The stored list of network sources, in the JSON format of the Android app. */
class NetworkSourceRepository(
    private val store: KeyValueStore,
    private val cipher: CredentialCipher,
    private val storeKey: String = "sources",
) {
    fun load(): List<NetworkSource> {
        val raw = store.getString(storeKey, null) ?: return emptyList()
        return runCatching {
            parseJsonObjects(raw).mapNotNull { o ->
                val type = NetworkSourceType.entries.firstOrNull { it.name == o.str("type") } ?: return@mapNotNull null
                val id = o.long("id")
                NetworkSource(
                    id = id,
                    type = type,
                    name = o.str("name"),
                    address = o.str("address"),
                    username = o.str("username"),
                    password = cipher.decrypt(id, o.str("password")),
                    trustedCertSha256 = o.str("certSha256"),
                    rootPath = o.str("rootPath").ifBlank { "/" },
                )
            }
        }.getOrDefault(emptyList()).also(SynologySessions::update)
    }

    fun save(sources: List<NetworkSource>) {
        val kept = sources.mapTo(HashSet()) { it.id }
        store.getString(storeKey, null)?.let { raw ->
            runCatching { parseJsonObjects(raw).map { it.long("id") } }.getOrDefault(emptyList())
                .filterNot { it in kept }
                .forEach(cipher::forget)
        }
        val array = JsonArray(
            sources.map { s ->
                buildJsonObject {
                    put("id", s.id)
                    put("type", s.type.name)
                    put("name", s.name)
                    put("address", s.address)
                    put("username", s.username)
                    put("password", cipher.encrypt(s.id, s.password))
                    put("certSha256", s.trustedCertSha256)
                    put("rootPath", s.rootPath)
                }
            },
        )
        store.edit().putString(storeKey, array.toString()).apply()
        SynologySessions.update(sources)
    }
}
