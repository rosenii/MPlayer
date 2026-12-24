package com.rosenii.player.player

import android.content.Context
import android.net.Uri
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.network.LazySong
import com.rosenii.player.network.NetworkMusicCache
import com.rosenii.player.network.PlayMime
import com.rosenii.player.network.SearchSongs

/** One entry of a queue handed to the playback controller (kept for the app-side queue builders). */
data class QueueItem(val uri: Uri, val title: String, val artist: String? = null)

/**
 * Builds the shared [PlayerItem] for a Media3-style address, carrying everything the Android playback service
 * used to derive from the MediaItem in its session callback: the network music cache key / info, the MIME hint
 * of the stream, and the stable identity of a bound-site or music-source song.
 */
fun androidPlaybackItem(
    context: Context,
    uri: Uri,
    title: String? = null,
    artist: String? = null,
    isVideo: Boolean? = null,
    networkMusic: Boolean = false,
): PlayerItem {
    val url = uri.toString()
    val scheme = uri.scheme?.lowercase()
    val fileName = when (scheme) {
        "content", "file" -> uri.lastPathSegment?.substringAfterLast('/')
        else -> url.substringBefore('?').substringBefore('#').substringAfterLast('/').takeIf { it.isNotEmpty() }
    }
    val video = isVideo ?: (fileName?.let { LocalMediaTypes.isVideo(it) } == true)
    val info = SearchSongs.find(url)
    val network = networkMusic || info != null
    val cacheKey = if (network) NetworkMusicCache.keyForStream(uri) else null
    if (cacheKey != null && !LazySong.isLazy(uri)) {
        runCatching {
            NetworkMusicCache.writeInfo(context.applicationContext, cacheKey, info, title.orEmpty(), artist)
        }
    }
    return PlayerItem(
        id = info?.let { "${it.siteKey}\u0000${it.itemId}" } ?: url,
        url = url,
        title = title?.takeIf { it.isNotBlank() } ?: info?.title ?: fileName ?: url,
        artist = artist ?: info?.artist,
        isVideo = video,
        localFileName = fileName?.takeIf { scheme == "content" || scheme == "file" },
        localPath = if (scheme == "file") uri.path else null,
        durationMs = info?.durationMs ?: 0L,
        remote = scheme == "http" || scheme == "https",
        networkMusic = network,
        cacheKey = cacheKey,
        mimeType = PlayMime.of(url),
    )
}

fun QueueItem.toPlayerItem(context: Context): PlayerItem =
    androidPlaybackItem(context, uri, title, artist)

/** True while the controller holds a loaded queue (the Media3 Player's mediaItemCount > 0 and not IDLE/ENDED). */
fun PlayerController.hasActiveQueue(): Boolean =
    queue.isNotEmpty() && status != PlayStatus.Idle && status != PlayStatus.Ended && status != PlayStatus.Failed
