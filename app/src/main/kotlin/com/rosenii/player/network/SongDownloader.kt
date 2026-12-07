package com.rosenii.player.network

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/**
 * Saves a streamed site song into the device's Music folder (Music/MPlayer), so it shows up in the local music
 * list. The status of each download is observable state, which the music screen's download button reads.
 */
object SongDownloader {
    enum class Status { Idle, Downloading, Done }

    private val status = mutableStateMapOf<String, Status>()

    /** Status of the song streamed from [url]; reading it in a composable recomposes when it changes. */
    fun statusOf(url: String): Status = status[SearchSongs.keyOf(url)] ?: Status.Idle

    /**
     * Downloads [url] as [info]'s song. Returns the saved file's URI, or null when it failed (or when the same
     * song is already being downloaded / was saved in this session).
     */
    suspend fun download(context: Context, url: String, info: SearchSongInfo): Uri? {
        val key = SearchSongs.keyOf(url)
        if (status[key] != null && status[key] != Status.Idle) return null
        status[key] = Status.Downloading
        val app = context.applicationContext
        val saved = try {
            withContext(Dispatchers.IO) { save(app, url, info) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            status.remove(key)
            throw e
        } catch (_: Exception) {
            null
        }
        if (saved != null) status[key] = Status.Done else status.remove(key)
        return saved
    }

    private fun save(context: Context, url: String, info: SearchSongInfo): Uri? {
        val request = Request.Builder().url(url).build()
        HttpClients.forPin("").newCall(request).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) return null
            val extension = extensionOf(url, response.header("Content-Type"))
            val mime = mimeOf(extension)
            val fileName = safeName(info.title.ifBlank { "song" }) + "." + extension
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.TITLE, info.title)
                    info.artist?.let { put(MediaStore.Audio.Media.ARTIST, it) }
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$FOLDER")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                try {
                    resolver.openOutputStream(uri)?.use { out -> body.byteStream().copyTo(out) } ?: error("no stream")
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                    uri
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER)
                if (!dir.exists() && !dir.mkdirs()) return null
                val file = uniqueFile(dir, fileName)
                try {
                    file.outputStream().use { out -> body.byteStream().copyTo(out) }
                } catch (e: Exception) {
                    file.delete()
                    throw e
                }
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
                Uri.fromFile(file)
            }
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var file = File(dir, name)
        var n = 1
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        while (file.exists()) file = File(dir, "$base ($n).$ext".also { n++ })
        return file
    }

    private fun safeName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().take(120).ifEmpty { "song" }

    private val AUDIO_EXTENSION = Regex("\\.(mp3|m4a|aac|flac|wav|ogg|opus|wma|ape)$", RegexOption.IGNORE_CASE)

    private fun extensionOf(url: String, contentType: String?): String {
        val path = runCatching { Uri.parse(url).encodedPath }.getOrNull().orEmpty()
        AUDIO_EXTENSION.find(path)?.let { return it.groupValues[1].lowercase() }
        val type = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when {
            "mpeg" in type || "mp3" in type -> "mp3"
            "flac" in type -> "flac"
            "aac" in type -> "aac"
            "mp4" in type || "m4a" in type -> "m4a"
            "ogg" in type -> "ogg"
            "wav" in type -> "wav"
            else -> "mp3"
        }
    }

    private fun mimeOf(extension: String): String = when (extension) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/x-wav"
        "ogg", "opus" -> "audio/ogg"
        "wma" -> "audio/x-ms-wma"
        else -> "audio/*"
    }

    private const val FOLDER = "MPlayer"
}
