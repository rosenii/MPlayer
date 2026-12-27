package com.rosenii.player.network

import androidx.compose.runtime.Immutable

/** The choices of the network music cache, in MB; 0 = no cache. */
val MUSIC_CACHE_OPTIONS_MB = listOf(0, 100, 200, 500, 1000)

enum class DownloadKind { Audio, Video, File }

enum class VideoDownloadState { Downloading, Done, Failed }

/** One network video download as the share menu and the "Cache & downloads" page show it. */
@Immutable
data class VideoDownloadTask(
    val id: String,
    val url: String,
    val title: String,
    val state: VideoDownloadState,
    /** 0..1 while downloading; negative when the size is not known. */
    val progress: Float,
    val bytes: Long,
    val totalBytes: Long,
    /** The saved file (content:// or file://); only for [VideoDownloadState.Done]. */
    val uri: String?,
    val createdMs: Long,
    val kind: DownloadKind = DownloadKind.Video,
)

/** Platform video downloads (Android MediaStore / iOS Documents). */
interface VideoDownloads {
    /** Newest first. Reading it in a composable recomposes when a task changes. */
    val tasks: List<VideoDownloadTask>
    fun taskFor(url: String): VideoDownloadTask?
    /** Starts saving [url]; [headers] are the Referer / User-Agent / auth lines the stream was played with. */
    fun start(url: String, title: String, headers: List<String> = emptyList())
    /** Saves a non-media file under its full [name]; a platform without this ignores it. */
    fun startFile(url: String, name: String) {}
    fun remove(id: String, deleteFile: Boolean = true)
}

/** One song of the network music cache as the shared Cache tab shows it. */
@Immutable
data class CachedMusicSong(
    val key: String,
    val title: String,
    val artist: String,
    val bytes: Long,
    val fullyCached: Boolean,
    /** Where it can be played from again; null when that is not known. */
    val streamUrl: String?,
    val siteKey: String,
    val itemId: String,
    val quality: String,
    val extra: String,
    val coverUrl: String?,
)

/** Platform network music cache (Android Media3 cache / iOS disk cache). */
interface MusicCache {
    fun limitMb(): Int
    suspend fun setLimitMb(mb: Int)
    suspend fun songCount(): Int
    suspend fun list(): List<CachedMusicSong>
    suspend fun remove(key: String)
    suspend fun updateInfo(key: String, title: String, artist: String)
    suspend fun clearAll()
}
