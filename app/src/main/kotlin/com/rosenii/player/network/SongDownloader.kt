package com.rosenii.player.network

import com.rosenii.player.network.DownloadKind
import com.rosenii.player.ui.SongSaver
import com.rosenii.player.ui.SongDownload
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/** Saves a streamed site song into the device's Music folder (Music/MPlayer), so it shows up in the local music list. */
class SongDownloader(context: Context) : SongSaver {
    private val app = context.applicationContext

    override suspend fun save(song: SongDownload): Boolean =
        withContext(Dispatchers.IO) {
            val uri = save(app, song) ?: return@withContext false
            val bytes = runCatching {
                if (uri.scheme == "file") File(uri.path.orEmpty()).length()
                else app.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            }.getOrDefault(0L)
            VideoDownloader.record(app, song.url, song.title, uri.toString(), bytes.coerceAtLeast(0L), DownloadKind.Audio)
            true
        }

    private fun save(context: Context, song: SongDownload): Uri? {
        val url = song.url
        val request = Request.Builder().url(url).build()
        HttpClients.forPin("").newCall(request).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) return null
            val extension = AudioDownload.extensionOf(url, response.header("Content-Type"))
            val mime = AudioDownload.mimeOf(extension)
            val fileName = AudioDownload.safeName(song.title.ifBlank { "song" }) + "." + extension
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.TITLE, song.title)
                    song.artist?.let { put(MediaStore.Audio.Media.ARTIST, it) }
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

    companion object {
        private const val FOLDER = "MPlayer"

        /** The name of the song streamed from [url] in [com.rosenii.player.ui.SongDownloads]. */
        fun keyOf(url: String): String = SearchSongs.keyOf(url)
    }
}
