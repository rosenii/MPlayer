package com.rosenii.player.desktop

import com.rosenii.player.AppLog
import com.rosenii.player.network.AudioDownload
import com.rosenii.player.network.SourceCallFactory
import com.rosenii.player.ui.SongDownload
import com.rosenii.player.ui.SongSaver
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.runInterruptible
import okhttp3.Request

/** Downloads go on after the music page is closed. */
internal val desktopDownloadScope = MainScope()

/** Saves a streamed song into [folder], which the caller keeps among the library folders. */
internal class DesktopSongSaver(private val folder: () -> File, private val onSaved: (File) -> Unit) : SongSaver {
    override suspend fun save(song: SongDownload): Boolean = try {
        // Asked for on the UI thread: it may add a library folder.
        val target = folder()
        val saved = runInterruptible(Dispatchers.IO) {
            val request = Request.Builder().url(song.url).header("Accept-Encoding", "identity")
            song.headers.forEach { line ->
                val at = line.indexOf(':')
                if (at > 0) request.header(line.substring(0, at).trim(), line.substring(at + 1).trim())
            }
            SourceCallFactory.newCall(request.build()).execute().use { response ->
                val body = response.body!!
                val type = response.header("Content-Type")
                // An expired link often answers 200 with an error page.
                val page = type != null && (type.startsWith("text/") || type.contains("json") || type.contains("mpegurl"))
                if (response.code != 200 || page) return@use null
                saveStream(
                    folder = target,
                    name = AudioDownload.safeName(song.title),
                    extension = AudioDownload.extensionOf(song.url, type),
                    input = body.byteStream(),
                    expectedBytes = body.contentLength(),
                )
            }
        }
        saved?.let(onSaved)
        saved != null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The address is left out: it may carry a token.
        AppLog.other("song download", e.javaClass.simpleName)
        false
    }
}
