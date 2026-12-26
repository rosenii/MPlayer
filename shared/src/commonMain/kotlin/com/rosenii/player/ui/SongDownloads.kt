package com.rosenii.player.ui

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** One streamed song to keep. */
data class SongDownload(
    val url: String,
    val title: String,
    val artist: String? = null,
    /** "Name: value" request headers. */
    val headers: List<String> = emptyList(),
)

/** The platform's part of a download: fetch the song and put it into the local music. False = it failed. */
fun interface SongSaver {
    suspend fun save(song: SongDownload): Boolean
}

/**
 * The downloads of this session. The status is observable state, which the music player's download button reads;
 * a song that is downloading or was saved is not downloaded again.
 */
object SongDownloads {
    private val status = mutableStateMapOf<String, DownloadState>()

    fun statusOf(key: String): DownloadState = status[key] ?: DownloadState.Idle

    fun start(
        scope: CoroutineScope,
        key: String,
        song: SongDownload,
        saver: SongSaver,
        onStarted: suspend () -> Unit,
        onFinished: suspend (saved: Boolean) -> Unit,
    ) {
        if (statusOf(key) != DownloadState.Idle) return
        status[key] = DownloadState.Downloading
        // Undispatched: the clean-up below runs even when the scope is cancelled right away.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var saved = false
            try {
                onStarted()
                saved = try {
                    saver.save(song)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            } finally {
                if (saved) status[key] = DownloadState.Done else status.remove(key)
            }
            onFinished(saved)
        }
    }
}
