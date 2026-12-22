@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.library.MetaFiles
import com.rosenii.player.library.SongMetaCache
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.*
import platform.posix.memcpy

private class DirectoryMetaFiles(private val dir: String) : MetaFiles {
    private val fm get() = NSFileManager.defaultManager

    override fun read(name: String): ByteArray? {
        val data = NSData.dataWithContentsOfFile("$dir/$name") ?: return null
        val out = ByteArray(data.length.toInt())
        if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return out
    }

    override fun write(name: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        data.writeToFile("$dir/$name", atomically = true)
    }

    override fun oldestFirst(): List<String> {
        val names = fm.contentsOfDirectoryAtPath(dir, error = null)?.map { it.toString() } ?: return emptyList()
        // Reading every date is only worth it once the directory is large enough to be trimmed.
        if (names.size <= 3000) return names
        return names.sortedBy {
            (fm.attributesOfItemAtPath("$dir/$it", error = null)?.get(NSFileModificationDate) as? NSDate)
                ?.timeIntervalSince1970 ?: 0.0
        }
    }

    override fun delete(name: String) {
        fm.removeItemAtPath("$dir/$name", error = null)
    }
}

/** Lyrics and covers of online songs, in Library/Caches (the system may empty it; they are fetched again). */
internal val iosSongMeta: SongMetaCache by lazy {
    val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String
    SongMetaCache(DirectoryMetaFiles("$caches/song_meta"))
}
