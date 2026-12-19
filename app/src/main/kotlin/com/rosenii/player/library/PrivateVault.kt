package com.rosenii.player.library

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** What reading the encrypted index of the private space found. */
internal sealed interface VaultIndex {
    /** No index yet: the private space was never used (or still lives in the old SharedPreferences). */
    data object Missing : VaultIndex

    /** The decrypted index (JSON). */
    data class Ok(val json: String) : VaultIndex

    /** An index exists but cannot be decrypted (the Keystore key is gone, e.g. after a restore onto a new device). */
    data object Unreadable : VaultIndex
}

/**
 * The on-disk part of the private space.
 *
 * - Files that are moved in live in the app's own *no-backup* storage, which the system media scanner, the file
 *   manager and other apps cannot see (and which is left out of cloud / adb backups). They are stored as they
 *   are, **not encrypted**, so playback and thumbnails stay as fast as for any other file; they only get a random
 *   name so that the folder itself tells nothing.
 * - Everything that describes them (original names, the folder tree, where each file came from, and the
 *   network items kept in the private space) is the **index**, and the index is encrypted with an AES-256-GCM key
 *   that never leaves the Android Keystore. That encrypted index is "the encrypted private-space folder": without
 *   this app on this device nobody can tell what is in there or where it belongs.
 */
internal class PrivateVault(context: Context) {
    private val app = context.applicationContext

    /** Private to this app, and excluded from backups (unlike `filesDir`, which would travel with them). */
    val dir: File = File(app.noBackupFilesDir, DIR_NAME).apply { mkdirs() }

    private val indexFile = File(dir, INDEX_NAME)

    init {
        // Not for anyone's sake (nothing outside the app can reach this folder): just belt and braces.
        runCatching { File(dir, ".nomedia").takeIf { !it.exists() }?.createNewFile() }
    }

    fun fileOf(stored: String): File = File(dir, stored)

    fun uriOf(stored: String): String = Uri.fromFile(fileOf(stored)).toString()

    fun freeBytes(): Long = runCatching { dir.usableSpace }.getOrDefault(Long.MAX_VALUE)

    // ---------------------------------------------------------------- files

    /**
     * Copies what [source] points at into the vault under a random name and returns that name, or null when the copy
     * failed or is not the size it should be ([expectedSize] > 0). The original is left untouched.
     */
    fun copyIn(source: Uri, originalName: String, expectedSize: Long): String? {
        val extension = originalName.substringAfterLast('.', "").lowercase()
            .takeIf { it.length in 1..8 && it.all { c -> c.isLetterOrDigit() } }
        val stored = UUID.randomUUID().toString().replace("-", "") + (extension?.let { ".$it" } ?: "")
        val target = fileOf(stored)
        val part = File(dir, "$stored$PART_SUFFIX")
        return try {
            val input = app.contentResolver.openInputStream(source)
            if (input == null) {
                null
            } else {
                input.use { from -> part.outputStream().use { to -> from.copyTo(to, COPY_BUFFER) } }
                val sizeOk = part.length() > 0L && (expectedSize <= 0L || part.length() == expectedSize)
                if (sizeOk && part.renameTo(target)) {
                    stored
                } else {
                    part.delete()
                    null
                }
            }
        } catch (_: Exception) {
            part.delete()
            target.delete()
            null
        }
    }

    fun delete(stored: String) {
        runCatching { fileOf(stored).delete() }
    }

    /** Puts [file] back into the device's media library, in the folder it came from when that is still possible. */
    fun copyOut(file: PrivateFile): Boolean {
        val source = fileOf(file.stored)
        if (!source.isFile) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) copyOutViaMediaStore(file, source) else copyOutViaFile(file, source)
        }.getOrDefault(false)
    }

    private fun copyOutViaMediaStore(file: PrivateFile, source: File): Boolean {
        val resolver = app.contentResolver
        val collection = if (file.isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val fallback = if (file.isVideo) "Movies/MPlayer" else "Music/MPlayer"
        // MediaStore only accepts some top-level folders per media type, so a folder it refuses falls back.
        val candidates = listOfNotNull(file.originFolder.takeIf { it.isNotBlank() }, fallback)
        for (relative in candidates) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.originalName)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relative.trim('/') + "/")
                file.mimeType?.let { put(MediaStore.MediaColumns.MIME_TYPE, it) }
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: continue
            val written = runCatching {
                val output = resolver.openOutputStream(uri, "w") ?: error("no stream")
                output.use { to -> source.inputStream().use { from -> from.copyTo(to, COPY_BUFFER) } }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }.isSuccess
            if (written) return true
            runCatching { resolver.delete(uri, null, null) }
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun copyOutViaFile(file: PrivateFile, source: File): Boolean {
        val root = Environment.getExternalStorageDirectory()
        val fallback = if (file.isVideo) "Movies/MPlayer" else "Music/MPlayer"
        var folder = File(root, file.originFolder.takeIf { it.isNotBlank() } ?: fallback)
        if (!folder.isDirectory && !folder.mkdirs()) {
            folder = File(root, fallback)
            if (!folder.isDirectory && !folder.mkdirs()) return false
        }
        val base = file.originalName.substringBeforeLast('.', file.originalName)
        val extension = file.originalName.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var target = File(folder, file.originalName)
        var n = 1
        while (target.exists()) {
            target = File(folder, "$base ($n)$extension")
            n++
        }
        source.inputStream().use { from -> target.outputStream().use { to -> from.copyTo(to, COPY_BUFFER) } }
        MediaScannerConnection.scanFile(app, arrayOf(target.path), null, null)
        return true
    }

    /** Removes everything in the vault that the index does not know (left over from an interrupted move). */
    fun deleteOrphans(referenced: Set<String>) {
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name != INDEX_NAME && f.name != ".nomedia" && (f.name.endsWith(PART_SUFFIX) || f.name !in referenced)) {
                runCatching { f.delete() }
            }
        }
    }

    // ---------------------------------------------------------------- index

    fun readIndex(): VaultIndex {
        if (!indexFile.isFile) return VaultIndex.Missing
        val blob = runCatching { indexFile.readBytes() }.getOrNull() ?: return VaultIndex.Unreadable
        val plain = VaultCrypto.decrypt(blob) ?: return VaultIndex.Unreadable
        return VaultIndex.Ok(String(plain, Charsets.UTF_8))
    }

    /** Keeps the unreadable index aside (it may become readable again) so that a fresh one can be started. */
    fun setUnreadableIndexAside() {
        runCatching { indexFile.renameTo(File(dir, "$INDEX_NAME.lost")) }
    }

    /** Encrypts and writes the index. False when that failed: nothing that depends on it may be treated as saved. */
    fun writeIndex(json: String): Boolean = runCatching {
        val blob = VaultCrypto.encrypt(json.toByteArray(Charsets.UTF_8))
        val temp = File(dir, "$INDEX_NAME.tmp")
        temp.writeBytes(blob)
        if (!temp.renameTo(indexFile)) {
            indexFile.delete()
            check(temp.renameTo(indexFile)) { "cannot store index" }
        }
        true
    }.getOrDefault(false)

    private companion object {
        const val DIR_NAME = "pv"
        const val INDEX_NAME = "index.bin"
        const val PART_SUFFIX = ".part"
        const val COPY_BUFFER = 256 * 1024
    }
}

/** AES-256-GCM with a key that is generated inside, and never leaves, the Android Keystore. */
private object VaultCrypto {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "mplayer_private_space_index"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val IV_BYTES = 12

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    /** The random IV, then the ciphertext with its authentication tag. */
    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.iv + cipher.doFinal(plain)
    }

    /** Null when the data is not ours, was altered, or the key is gone. */
    fun decrypt(blob: ByteArray): ByteArray? {
        if (blob.size <= IV_BYTES) return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, blob.copyOfRange(0, IV_BYTES)))
            cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
        }.getOrNull()
    }
}
