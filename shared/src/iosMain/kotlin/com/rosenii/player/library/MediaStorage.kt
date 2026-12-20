@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player.library

import com.rosenii.player.KeyValueStore
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVURLAsset
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970

/**
 * The imported library is simply the folder Documents/Media: scanning it is the whole index, so files that the user drops
 * in through the Files app (UIFileSharingEnabled) show up too. Only the file name is ever remembered, because the app
 * container's path changes when the app is reinstalled.
 */
object MediaStorage {
    private val fm get() = NSFileManager.defaultManager

    val directory: String by lazy {
        val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String
            ?: NSTemporaryDirectory()
        val dir = "$docs/Media"
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        dir
    }

    /** Every media file in the folder, newest first. Durations are probed once per file and cached in [store]. */
    fun scan(store: KeyValueStore): List<LocalMedia> {
        val names = fm.contentsOfDirectoryAtPath(directory, error = null) ?: return emptyList()
        return names.mapNotNull { entry ->
            val name = entry as? String ?: return@mapNotNull null
            if (name.startsWith(".")) return@mapNotNull null
            val isVideo = LocalMediaTypes.isVideo(name) ?: return@mapNotNull null
            val path = "$directory/$name"
            val attrs = fm.attributesOfItemAtPath(path, error = null)
            val size = (attrs?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
            val date = (attrs?.get(NSFileCreationDate) as? NSDate) ?: (attrs?.get(NSFileModificationDate) as? NSDate)
            val addedMs = ((date?.timeIntervalSince1970 ?: 0.0) * 1000.0).toLong()
            val key = "media_duration:$name:$size"
            val duration = store.getLong(key, -1L).takeIf { it >= 0L }
                ?: probeDurationMs(path).also { store.edit().putLong(key, it).apply() }
            LocalMedia(name, path, isVideo, size, duration, addedMs)
        }.sortedByDescending { it.addedAtMs }
    }

    private fun probeDurationMs(path: String): Long {
        val asset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), null)
        val seconds = CMTimeGetSeconds(asset.duration)
        return if (seconds.isFinite() && seconds > 0.0) (seconds * 1000.0).toLong() else 0L
    }

    /** "name.mp4" → "name 2.mp4" → "name 3.mp4" … so importing the same file twice keeps both. */
    private fun uniquePath(name: String): String {
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var candidate = name
        var n = 2
        while (fm.fileExistsAtPath("$directory/$candidate")) {
            candidate = if (ext.isEmpty()) "$base $n" else "$base $n.$ext"
            n++
        }
        return "$directory/$candidate"
    }

    /** Puts [source] into the library: [move] for a copy the system already made for us, copy otherwise. False when it is not a media file. */
    fun importFile(source: NSURL, move: Boolean): Boolean {
        val name = source.lastPathComponent ?: return false
        if (LocalMediaTypes.isVideo(name) == null) return false
        val destination = NSURL.fileURLWithPath(uniquePath(name))
        return if (move) {
            fm.moveItemAtURL(source, toURL = destination, error = null)
        } else {
            fm.copyItemAtURL(source, toURL = destination, error = null)
        }
    }

    fun delete(media: LocalMedia) {
        fm.removeItemAtPath(media.path, error = null)
    }
}
