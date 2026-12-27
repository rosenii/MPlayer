package com.rosenii.player

import com.rosenii.player.ui.SongSaver
import com.rosenii.player.ui.SongDownload
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.network.AudioDownload
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL

/** Saves a streamed song into the iOS Media library. */
internal class IosSongDownloader(private val state: IosAppState) : SongSaver {
    override suspend fun save(song: SongDownload): Boolean {
        val url = song.url
        val data: NSData
        val extension: String
        if (IosMusicCache.isCachedSong(url)) {
            // Already on the phone: copy the cached file into the Media library.
            data = NSURL.URLWithString(url)?.let { NSData.dataWithContentsOfURL(it) } ?: return false
            extension = url.substringAfterLast('.')
        } else {
            val headerMap = LinkedHashMap<String, String>()
            for (line in song.headers) {
                val at = line.indexOf(':')
                if (at > 0) headerMap[line.substring(0, at).trim()] = line.substring(at + 1).trim()
            }
            val response = iosHttp(url, headers = headerMap, timeoutSeconds = 120.0, decodeText = false)
            if (response.status !in 200..299) return false
            data = response.data ?: return false
            extension = AudioDownload.extensionOf(url, response.contentType)
        }
        val fileName = AudioDownload.safeName(song.title.ifBlank { "song" }) + "." + extension
        val saved = MediaStorage.saveDownloaded(fileName, data) ?: return false
        IosVideoDownloads.record(url, song.title, MediaStorage.directory + "/" + saved)
        state.reloadLibrary()
        return true
    }
}
