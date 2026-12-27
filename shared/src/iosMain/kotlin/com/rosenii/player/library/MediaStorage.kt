@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player.library

import com.rosenii.player.ui.lrcFileNames
import com.rosenii.player.KeyValueStore
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVMetadataCommonKeyAlbumName
import platform.AVFoundation.AVMetadataCommonKeyArtwork
import platform.AVFoundation.AVMetadataCommonKeyArtist
import platform.AVFoundation.AVMetadataCommonKeyTitle
import platform.AVFoundation.AVMetadataItem
import platform.AVFoundation.commonKey
import platform.AVFoundation.commonMetadata
import platform.AVFoundation.dataValue
import platform.AVFoundation.stringValue
import platform.AVFoundation.AVURLAsset
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeDirectory
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile

/**
 * The imported library is the folder Documents/Media. Scanning it is the whole index, so files (and folders) dropped in
 * through the Files app show up too. Only relative paths are ever remembered, because the container path changes when
 * the app is reinstalled.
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

    private data class Probe(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val durationMs: Long = 0L,
    )

    /** Every media file in Documents/Media (recursively), newest first. Tags and durations are cached in [store]. */
    fun scan(store: KeyValueStore, filterShortAudio: Boolean = false): List<MediaEntry> {
        val files = ArrayList<Pair<String, String>>() // absolute path to relative path
        walk(directory, "", files)
        val result = files.mapNotNull { (path, relative) ->
            val name = relative.substringAfterLast('/')
            if (name.startsWith(".")) return@mapNotNull null
            val isVideo = LocalMediaTypes.isVideo(name) ?: return@mapNotNull null
            val attrs = fm.attributesOfItemAtPath(path, error = null)
            val size = (attrs?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
            val date = (attrs?.get(NSFileCreationDate) as? NSDate) ?: (attrs?.get(NSFileModificationDate) as? NSDate)
            val addedMs = ((date?.timeIntervalSince1970 ?: 0.0) * 1000.0).toLong()
            val key = "ios_media_meta_v1:$relative:$size"
            val cached = decodeProbe(store.getString(key, null))
            val probe = if (cached != null) {
                cached
            } else {
                val fresh = probe(path)
                store.edit().putString(key, encodeProbe(fresh)).apply()
                fresh
            }
            if (!isVideo && filterShortAudio && probe.durationMs in 1..SHORT_AUDIO_LIMIT_MS) return@mapNotNull null
            val dir = path.substringBeforeLast('/', "")
            val base = name.substringBeforeLast('.', name)
            val lyrics = lrcFileNames(base).map { "$dir/$it" }.firstOrNull { fm.fileExistsAtPath(it) }
            val srt = "$dir/$base.srt".takeIf { fm.fileExistsAtPath(it) }
            val vtt = "$dir/$base.vtt".takeIf { fm.fileExistsAtPath(it) }
            val folderPath = relative.substringBeforeLast('/', "")
            MediaEntry(
                id = name.hashCode().toLong(),
                uri = path,
                fileName = name,
                title = probe.title?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.', name),
                artist = probe.artist,
                album = probe.album,
                durationMs = probe.durationMs,
                dateAddedMs = addedMs,
                sizeBytes = size,
                mimeType = null,
                folderPath = folderPath,
                folderName = folderPath.substringAfterLast('/').ifBlank { "Media" },
                isVideo = isVideo,
                lyricsPath = lyrics ?: srt ?: vtt,
            )
        }
        return result.sortedByDescending { it.dateAddedMs }
    }

    private fun walk(dir: String, relative: String, out: MutableList<Pair<String, String>>) {
        val entries = fm.contentsOfDirectoryAtPath(dir, error = null) ?: return
        for (entry in entries) {
            val name = entry as? String ?: continue
            if (name.startsWith(".")) continue
            val path = "$dir/$name"
            val rel = if (relative.isEmpty()) name else "$relative/$name"
            val attrs = fm.attributesOfItemAtPath(path, error = null)
            if ((attrs?.get(NSFileType) as? String) == NSFileTypeDirectory) {
                walk(path, rel, out)
            } else {
                out += path to rel
            }
        }
    }

    /** Reads the tags and duration of one file with AVAsset. Synchronous, called once per file and then cached. */
    private fun probe(path: String): Probe {
        val asset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), null)
        val seconds = CMTimeGetSeconds(asset.duration)
        val durationMs = if (seconds.isFinite() && seconds > 0.0) (seconds * 1000.0).toLong() else 0L
        val items = asset.commonMetadata.mapNotNull { it as? AVMetadataItem }
        fun value(key: String?): String? = items.firstOrNull { it.commonKey == key }
            ?.stringValue?.trim()?.takeIf { it.isNotEmpty() }
        return Probe(
            title = value(AVMetadataCommonKeyTitle),
            artist = value(AVMetadataCommonKeyArtist),
            album = value(AVMetadataCommonKeyAlbumName),
            durationMs = durationMs,
        )
    }

    /** Cover data embedded in a file, or null when it has none. */
    fun artwork(path: String): NSData? {
        val asset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), null)
        val item = asset.commonMetadata.mapNotNull { it as? AVMetadataItem }
            .firstOrNull { it.commonKey == AVMetadataCommonKeyArtwork }
        return item?.dataValue ?: (item?.value() as? NSData) ?: com.rosenii.player.readIosEmbeddedCover(path)
    }

    fun readText(path: String, maxBytes: Long = Long.MAX_VALUE): String? {
        val data = NSData.dataWithContentsOfFile(path) ?: return null
        if (data.length.toLong() > maxBytes) return null
        return com.rosenii.player.decodeIosText(data)
    }

    private fun encodeProbe(probe: Probe): String = listOf(
        probe.title.orEmpty(),
        probe.artist.orEmpty(),
        probe.album.orEmpty(),
        probe.durationMs.toString(),
    ).joinToString("\t") { clean(it) }

    private fun decodeProbe(raw: String?): Probe? {
        if (raw == null) return null
        val p = raw.split('\t')
        if (p.size < 4) return null
        return Probe(
            title = p[0].takeIf { it.isNotEmpty() },
            artist = p[1].takeIf { it.isNotEmpty() },
            album = p[2].takeIf { it.isNotEmpty() },
            durationMs = p[3].toLongOrNull() ?: 0L,
        )
    }

    private fun clean(value: String): String = value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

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

    /**
     * Puts [source] into the library: a media file gets a unique name, while a .lrc/.srt/.vtt sidecar keeps its name so
     * it sits next to the media of the same base name. [move] is true for the copy the document picker already made.
     */
    fun importFile(source: NSURL, move: Boolean): Boolean {
        val name = source.lastPathComponent ?: return false
        val media = LocalMediaTypes.isVideo(name) != null
        val sidecar = LocalMediaTypes.isLyrics(name)
        if (!media && !sidecar) return false
        val destination: NSURL
        if (media) {
            destination = NSURL.fileURLWithPath(uniquePath(name))
        } else {
            val target = "$directory/$name"
            fm.removeItemAtPath(target, error = null)
            destination = NSURL.fileURLWithPath(target)
        }
        return if (move) {
            fm.moveItemAtURL(source, toURL = destination, error = null)
        } else {
            fm.copyItemAtURL(source, toURL = destination, error = null)
        }
    }

    /** Writes downloaded song bytes into the Media library under a unique name; returns that name or null. */
    fun saveDownloaded(fileName: String, data: NSData): String? {
        val dir = directory
        val safe = fileName.substringAfterLast('/')
        if (safe.isEmpty() || safe.startsWith(".")) return null
        val base = safe.substringBeforeLast('.', safe)
        val extension = safe.substringAfterLast('.', "").let { if (it.isEmpty() || it == safe) "mp3" else it }
        var name = "$base.$extension"
        var n = 1
        while (fm.fileExistsAtPath("$dir/$name")) {
            name = "$base ($n).$extension"
            n++
        }
        return if (data.writeToFile("$dir/$name", atomically = true)) name else null
    }

    fun delete(media: MediaEntry) {
        fm.removeItemAtPath(media.uri, error = null)
        media.lyricsPath?.let { fm.removeItemAtPath(it, error = null) }
    }

    /** Renames a library file (and its sidecar lyrics); returns the new file name, or null when it cannot be renamed. */
    fun rename(media: MediaEntry, requested: String): String? {
        val clean = requested.trim().replace('/', '_').replace('\\', '_')
        if (clean.isEmpty() || clean == "." || clean == "..") return null
        val oldName = media.fileName
        val oldExt = oldName.substringAfterLast('.', "")
        val hasExt = LocalMediaTypes.isVideo(clean) != null || LocalMediaTypes.isLyrics(clean)
        val newName = if (oldExt.isNotEmpty() && !hasExt) "$clean.$oldExt" else clean
        if (newName == oldName) return oldName
        val target = NSURL.fileURLWithPath("${media.uri.substringBeforeLast('/', "")}/$newName")
        if (fm.fileExistsAtPath(target.path ?: return null)) return null
        val source = NSURL.fileURLWithPath(media.uri)
        if (!fm.moveItemAtURL(source, toURL = target, error = null)) return null
        val newBase = newName.substringBeforeLast('.', newName)
        media.lyricsPath?.let { lyrics ->
            val dir = lyrics.substringBeforeLast('/', "")
            val ext = lyrics.substringAfterLast('.', "lrc")
            val newLyrics = "$dir/$newBase.$ext"
            if (lyrics != newLyrics) fm.moveItemAtPath(lyrics, toPath = newLyrics, error = null)
        }
        return newName
    }

    const val SHORT_AUDIO_LIMIT_MS = 60_000L
}
