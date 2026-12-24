package com.rosenii.player

import androidx.compose.runtime.mutableStateMapOf
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.network.AudioDownload
import com.rosenii.player.ui.DownloadState
import kotlinx.coroutines.CancellationException

/** Saves a streamed song into the iOS Media library; the status is observable for the shared music screen. */
internal object IosSongDownloader {
    private val status = mutableStateMapOf<String, DownloadState>()

    /** Status of the song under [key]; reading it in a composable recomposes when it changes. */
    fun statusOf(key: String): DownloadState = status[key] ?: DownloadState.Idle

    suspend fun download(
        key: String,
        url: String,
        headers: List<String>,
        title: String,
        state: IosAppState,
    ): Boolean {
        if (status[key] != null) return false
        status[key] = DownloadState.Downloading
        val saved = try {
            save(url, headers, title, state)
        } catch (e: CancellationException) {
            status.remove(key)
            throw e
        } catch (_: Exception) {
            false
        }
        if (saved) status[key] = DownloadState.Done else status.remove(key)
        return saved
    }

    private suspend fun save(url: String, headers: List<String>, title: String, state: IosAppState): Boolean {
        val headerMap = LinkedHashMap<String, String>()
        for (line in headers) {
            val at = line.indexOf(':')
            if (at > 0) headerMap[line.substring(0, at).trim()] = line.substring(at + 1).trim()
        }
        val response = iosHttp(url, headers = headerMap, timeoutSeconds = 120.0, decodeText = false)
        if (response.status !in 200..299) return false
        val data = response.data ?: return false
        val extension = AudioDownload.extensionOf(url, response.contentType)
        val fileName = AudioDownload.safeName(title.ifBlank { "song" }) + "." + extension
        if (MediaStorage.saveDownloaded(fileName, data) == null) return false
        state.reloadLibrary()
        return true
    }
}
