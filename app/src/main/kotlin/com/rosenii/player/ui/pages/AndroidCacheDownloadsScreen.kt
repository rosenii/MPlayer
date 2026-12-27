package com.rosenii.player.ui.pages

import com.rosenii.player.network.DownloadKind
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.network.CachedMusicSong
import com.rosenii.player.network.MusicCache
import com.rosenii.player.network.NetworkMusicCache
import com.rosenii.player.network.VideoDownloadState
import com.rosenii.player.network.VideoDownloadTask
import com.rosenii.player.network.VideoDownloader
import com.rosenii.player.network.VideoDownloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android side of the shared [VideoDownloads]: the existing MediaStore downloader behind the common model. */
class AndroidVideoDownloads(private val context: Context) : VideoDownloads {
    private fun ensureLoaded() = VideoDownloader.load(context.applicationContext)

    override val tasks: List<VideoDownloadTask>
        get() {
            ensureLoaded()
            return VideoDownloader.tasks.map { it.toShared() }
        }

    override fun taskFor(url: String): VideoDownloadTask? {
        ensureLoaded()
        return VideoDownloader.taskFor(url)?.toShared()
    }

    override fun start(url: String, title: String, headers: List<String>) {
        ensureLoaded()
        VideoDownloader.start(context, url, title)
    }

    override fun startFile(url: String, name: String) {
        ensureLoaded()
        VideoDownloader.start(context, url, name, DownloadKind.File)
    }

    override fun remove(id: String, deleteFile: Boolean) {
        ensureLoaded()
        VideoDownloader.remove(context, id, deleteFile)
    }

    private fun VideoDownloader.Task.toShared() = VideoDownloadTask(
        id = id,
        url = url,
        title = title,
        state = when (state) {
            VideoDownloader.State.Downloading -> VideoDownloadState.Downloading
            VideoDownloader.State.Done -> VideoDownloadState.Done
            VideoDownloader.State.Failed -> VideoDownloadState.Failed
        },
        progress = progress,
        bytes = bytes,
        totalBytes = totalBytes,
        uri = uri,
        createdMs = createdMs,
        kind = kind,
    )
}

/** Android side of the shared [MusicCache]: the existing Media3 song cache behind the common model. */
class AndroidMusicCache(private val context: Context) : MusicCache {
    private val app = context.applicationContext

    override fun limitMb(): Int = NetworkMusicCache.limitMb(app)

    override suspend fun setLimitMb(mb: Int) = withContext(Dispatchers.IO) {
        NetworkMusicCache.setLimitMb(app, mb)
    }

    override suspend fun songCount(): Int = withContext(Dispatchers.IO) {
        runCatching { NetworkMusicCache.songCount(app) }.getOrDefault(0)
    }

    override suspend fun list(): List<CachedMusicSong> = withContext(Dispatchers.IO) {
        NetworkMusicCache.list(app).map { song ->
            CachedMusicSong(
                key = song.key,
                title = song.title,
                artist = song.artist,
                bytes = song.bytes,
                fullyCached = song.fullyCached,
                streamUrl = song.streamUrl,
                siteKey = song.siteKey,
                itemId = song.itemId,
                quality = song.quality,
                extra = song.extra,
                coverUrl = song.coverUrl,
            )
        }
    }

    override suspend fun remove(key: String) = withContext(Dispatchers.IO) {
        runCatching { NetworkMusicCache.remove(app, key) }
        Unit
    }

    override suspend fun updateInfo(key: String, title: String, artist: String) = withContext(Dispatchers.IO) {
        runCatching { NetworkMusicCache.updateInfo(app, key, title, artist) }
        Unit
    }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        runCatching { NetworkMusicCache.clearAll(app) }
        Unit
    }
}

@Composable
fun AndroidCacheDownloadsScreen(
    onBack: () -> Unit,
    onPlayDownload: (uri: String, title: String) -> Unit,
    onPlayCached: (CachedMusicSong) -> Unit,
    onPlayAudio: (uri: String, title: String) -> Unit,
    initialTab: Int = 0,
) {
    val context = LocalContext.current
    CacheDownloadsScreen(
        onBack = onBack,
        onPlayDownload = onPlayDownload,
        onPlayCached = onPlayCached,
        onPlayAudio = onPlayAudio,
        onOpenFile = { uri, title -> openDownloadedFile(context, uri, title) },
        initialTab = initialTab,
        formatSize = { Formatter.formatShortFileSize(context, it) },
        onMessage = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
    )
}

/** Hands a downloaded file to whichever app can open it. */
private fun openDownloadedFile(context: Context, uri: String, name: String) {
    runCatching {
        var target = Uri.parse(uri)
        if (target.scheme == "file") {
            target = FileProvider.getUriForFile(context, context.packageName + ".update", File(target.path.orEmpty()))
        }
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(target, mime ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { Toast.makeText(context, name, Toast.LENGTH_SHORT).show() }
}
