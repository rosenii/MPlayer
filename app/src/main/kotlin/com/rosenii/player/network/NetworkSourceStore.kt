package com.rosenii.player.network

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.SharedPreferencesStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Persists the configured network sources in a private preferences file. Passwords are encrypted
 * with an AES-GCM key held by the Android Keystore, so they are neither stored nor backed up in
 * plain text.
 */
class NetworkSourceStore(context: Context) {
    private val repository = NetworkSourceRepository(
        SharedPreferencesStore(context.applicationContext.getSharedPreferences("network_sources", Context.MODE_PRIVATE)),
        SecretBox,
    )

    fun load(): List<NetworkSource> = repository.load()

    fun save(sources: List<NetworkSource>) {
        repository.save(sources)
        revision++
    }

    /** Pins (or, with a blank [sha256], forgets) the trusted server certificate of one source. */
    fun setTrustedCert(id: Long, sha256: String): NetworkSource? {
        val updated = load().map { if (it.id == id) it.copy(trustedCertSha256 = sha256) else it }
        save(updated)
        NetworkAuthRegistry.update(updated)
        return updated.firstOrNull { it.id == id }
    }

    companion object {
        /** Bumped on every save, so UI holding its own copy of the sources can notice outside changes. */
        var revision by mutableIntStateOf(0)
            private set
    }
}

internal object SecretBox : CredentialCipher {
    private const val ALIAS = "mplayer_network_sources"
    private const val IV_BYTES = 12

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    override fun encrypt(sourceId: Long, plain: String): String {
        if (plain.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        }.getOrDefault("")
    }

    /** Returns "" when the value cannot be decrypted (for example after restoring a backup on another device). */
    override fun decrypt(sourceId: Long, stored: String): String {
        if (stored.isEmpty()) return ""
        return runCatching {
            val raw = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                .apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, IV_BYTES)) }
            String(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES), Charsets.UTF_8)
        }.getOrDefault("")
    }
}
