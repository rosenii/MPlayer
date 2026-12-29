package com.rosenii.player.desktop

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private fun File.sibling(suffix: String) = File(absoluteFile.parentFile, name + suffix)

/**
 * Replaces [file] as a whole: an interrupted write leaves the old content, never a half of the new one. The previous
 * version is kept as `<name>.bak`.
 */
internal fun writeAtomically(file: File, bytes: ByteArray) {
    val dir = file.absoluteFile.parentFile
    dir.mkdirs()
    val temp = File.createTempFile(file.name, ".tmp", dir)
    try {
        FileOutputStream(temp).use {
            it.write(bytes)
            it.fd.sync()
        }
        if (file.isFile) Files.copy(file.toPath(), file.sibling(".bak").toPath(), REPLACE_EXISTING)
        var attempt = 0
        while (true) {
            try {
                Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                return
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), file.toPath(), REPLACE_EXISTING)
                return
            } catch (e: AccessDeniedException) {
                // Antivirus and indexers hold a file open for a moment on Windows.
                if (++attempt >= 5) throw e
                Thread.sleep(50L * attempt)
            }
        }
    } finally {
        temp.delete()
    }
}

internal class Loaded(val bytes: ByteArray?, val recovered: Boolean)

/**
 * The content of [file]; when it is there but not [valid], it is set aside as `<name>.corrupt` and the backup takes
 * its place. A missing file stays missing, so deleting it still resets.
 */
internal fun readRecovering(file: File, valid: (ByteArray) -> Boolean): Loaded {
    if (!file.isFile) return Loaded(null, false)
    fun read(source: File): ByteArray? = try {
        source.readBytes().takeIf { runCatching { valid(it) }.getOrDefault(false) }
    } catch (_: IOException) {
        null
    }
    read(file)?.let { return Loaded(it, false) }
    runCatching { Files.move(file.toPath(), file.sibling(".corrupt").toPath(), REPLACE_EXISTING) }
    val backup = read(file.sibling(".bak")) ?: return Loaded(null, true)
    runCatching { file.writeBytes(backup) }
    return Loaded(backup, true)
}

/** Runs [write] on a background thread; requests made while one is waiting are folded into it. */
internal class CoalescingWriter(private val write: () -> Unit, private val onError: (Throwable) -> Unit) {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "mplayer-writer").apply { isDaemon = true } }
    private val pending = AtomicBoolean()

    @Volatile
    private var healthy = true

    fun schedule() {
        if (!pending.compareAndSet(false, true)) return
        executor.execute {
            // Cleared first: a change made during the write schedules another one.
            pending.set(false)
            try {
                write()
                healthy = true
            } catch (e: Throwable) {
                healthy = false
                onError(e)
            }
        }
    }

    /** Waits for what was scheduled; false when it could not be written. */
    fun flush(): Boolean = runCatching { executor.submit {}.get(5, TimeUnit.SECONDS) }.isSuccess && healthy
}
