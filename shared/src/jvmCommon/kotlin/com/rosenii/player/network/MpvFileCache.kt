package com.rosenii.player.network

import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * The music cache of the mpv builds: one file per song, filled by [MpvStreamProxy] while the song is streamed.
 * Only complete songs are kept; [maxBytes] is read on every use, so the limit can change while the app runs.
 */
class MpvFileCache(
    private val dir: File,
    private val maxBytes: () -> Long,
    private val onRemoved: (String) -> Unit,
) : MusicAudioStore {
    init {
        // Left over from a run that ended in the middle of a download.
        dir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    val enabled: Boolean get() = maxBytes() > 0L

    private fun stem(key: String): String =
        MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun audio(stem: String) = File(dir, "$stem.audio")
    private fun name(stem: String) = File(dir, "$stem.key")

    /** The complete song under [key], marked as just used; null when it is not cached. */
    @Synchronized
    fun open(key: String): File? {
        if (!enabled) return null
        val stem = stem(key)
        val file = audio(stem)
        if (!file.isFile || !name(stem).isFile) return null
        file.setLastModified(System.currentTimeMillis())
        return file
    }

    /** A download of [length] bytes; null when it would not fit or the disk refuses. */
    fun write(key: String, length: Long): Writer? {
        if (length <= 0L || length > maxBytes()) return null
        return runCatching {
            dir.mkdirs()
            Writer(key, length, File.createTempFile("song", ".tmp", dir))
        }.getOrNull()
    }

    inner class Writer internal constructor(private val key: String, private val length: Long, private val temp: File) {
        private var output: FileOutputStream? = FileOutputStream(temp)
        private var written = 0L

        /** A full disk only ends the caching, never the playback. */
        fun write(bytes: ByteArray, count: Int) {
            val target = output ?: return
            runCatching { target.write(bytes, 0, count) }
                .onSuccess { written += count }
                .onFailure { close() }
        }

        /** Keeps the song if every byte arrived, otherwise throws the partial file away. */
        fun close() {
            val target = output ?: return
            output = null
            runCatching { target.close() }
            if (written == length && maxBytes() > 0L) commit(key, temp) else temp.delete()
        }
    }

    @Synchronized
    private fun commit(key: String, temp: File) {
        val stem = stem(key)
        val target = audio(stem)
        target.delete()
        if (!temp.renameTo(target)) {
            temp.delete()
            return
        }
        name(stem).writeText(key)
        trim()
    }

    @Synchronized
    override fun entries(): List<MusicAudioStore.Entry> =
        dir.listFiles().orEmpty().filter { it.name.endsWith(".key") }.mapNotNull { file ->
            val song = audio(file.name.removeSuffix(".key"))
            if (!song.isFile) return@mapNotNull null
            MusicAudioStore.Entry(file.readText(), song.length(), true, song.lastModified())
        }

    @Synchronized
    override fun isFull(key: String): Boolean = stem(key).let { audio(it).isFile && name(it).isFile }

    @Synchronized
    override fun remove(key: String) {
        val stem = stem(key)
        audio(stem).delete()
        name(stem).delete()
        onRemoved(key)
    }

    @Synchronized
    override fun clear() {
        entries().forEach { remove(it.key) }
    }

    @Synchronized
    override fun trim() {
        val songs = entries().sortedBy { it.lastUsedMs }
        var size = songs.sumOf { it.bytes }
        for (song in songs) {
            if (size <= maxBytes()) break
            remove(song.key)
            size -= song.bytes
        }
    }
}
