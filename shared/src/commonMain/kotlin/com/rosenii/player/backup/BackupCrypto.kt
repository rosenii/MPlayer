package com.rosenii.player.backup

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The platform primitives. Everything that defines the file format is below, shared by every platform.

/** HMAC-SHA256 with one key, reused for the many rounds of the key derivation. */
internal expect class HmacSha256(key: ByteArray) {
    fun sign(data: ByteArray): ByteArray
}

/** AES-256-CBC with PKCS#7 padding. */
internal expect fun aesCbc(encrypt: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray

internal expect fun secureRandomBytes(size: Int): ByteArray

/**
 * The encrypted form of a backup file, the same on Android, iOS and Windows. The key comes from the user's backup
 * password (PBKDF2-HMAC-SHA256), never from a device keystore, so any device can open the file with that password.
 * Encrypt-then-MAC: AES-256-CBC, then HMAC-SHA256 over the header fields and the ciphertext.
 */
@OptIn(ExperimentalEncodingApi::class)
object BackupCrypto {
    const val MIN_PASSWORD_LENGTH = 8

    private const val APP = "mplayer"
    /** Plain backups are version 1; releases that only know those reject this one instead of misreading it. */
    private const val VERSION = 2
    private const val ITERATIONS = 600_000
    /** A file asking for more than this would only hang the app. */
    private const val MAX_ITERATIONS = 2_000_000
    private const val MIN_ITERATIONS = 100_000

    private class Envelope(val iterations: Int, val salt: ByteArray, val iv: ByteArray, val data: ByteArray, val mac: ByteArray)

    fun isEncrypted(text: String): Boolean = read(text) != null

    /** Slow on purpose (the key derivation); call it off the main thread. */
    fun encrypt(plain: String, password: String, platform: String): String {
        require(password.isNotEmpty()) { "empty backup password" }
        val salt = secureRandomBytes(16)
        val iv = secureRandomBytes(16)
        val (encKey, macKey) = keys(password, salt, ITERATIONS)
        val data = aesCbc(true, encKey, iv, plain.encodeToByteArray())
        val mac = HmacSha256(macKey).sign(authenticated(ITERATIONS, salt, iv, data))
        return buildJsonObject {
            put("app", APP)
            put("version", VERSION)
            put("createdAt", Clock.System.now().toEpochMilliseconds())
            put("platform", platform)
            put("cipher", "AES-256-CBC+HMAC-SHA256")
            put("kdf", "PBKDF2-HMAC-SHA256")
            put("iterations", ITERATIONS)
            put("salt", Base64.encode(salt))
            put("iv", Base64.encode(iv))
            put("data", Base64.encode(data))
            put("mac", Base64.encode(mac))
        }.toString()
    }

    /** Null when the password is wrong or the file is damaged (the two cannot be told apart). */
    fun decrypt(text: String, password: String): String? {
        val file = read(text) ?: return null
        if (password.isEmpty()) return null
        return runCatching {
            val (encKey, macKey) = keys(password, file.salt, file.iterations)
            val expected = HmacSha256(macKey).sign(authenticated(file.iterations, file.salt, file.iv, file.data))
            if (!sameBytes(expected, file.mac)) return@runCatching null
            aesCbc(false, encKey, file.iv, file.data).decodeToString()
        }.getOrNull()
    }

    private fun read(text: String): Envelope? = runCatching {
        val root = Json.parseToJsonElement(text.removePrefix("\uFEFF")) as JsonObject
        fun field(key: String) = (root[key] as JsonPrimitive).content
        if (field("app") != APP || field("version").toInt() != VERSION) return@runCatching null
        val iterations = field("iterations").toInt()
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) return@runCatching null
        Envelope(
            iterations,
            Base64.decode(field("salt")),
            Base64.decode(field("iv")),
            Base64.decode(field("data")),
            Base64.decode(field("mac")),
        )
    }.getOrNull()

    private fun authenticated(iterations: Int, salt: ByteArray, iv: ByteArray, data: ByteArray): ByteArray =
        "$APP|$VERSION|$iterations|${Base64.encode(salt)}|${Base64.encode(iv)}|".encodeToByteArray() + data

    private fun keys(password: String, salt: ByteArray, iterations: Int): Pair<ByteArray, ByteArray> {
        val master = pbkdf2(password.encodeToByteArray(), salt, iterations)
        val expand = HmacSha256(master)
        return expand.sign("encrypt".encodeToByteArray()) to expand.sign("authenticate".encodeToByteArray())
    }

    /** PBKDF2-HMAC-SHA256, one 32-byte block. Android has no built-in one before API 26. */
    internal fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        val hmac = HmacSha256(password)
        var u = hmac.sign(salt + byteArrayOf(0, 0, 0, 1))
        val result = u.copyOf()
        repeat(iterations - 1) {
            u = hmac.sign(u)
            for (i in result.indices) result[i] = (result[i].toInt() xor u[i].toInt()).toByte()
        }
        return result
    }

    private fun sameBytes(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }
}
