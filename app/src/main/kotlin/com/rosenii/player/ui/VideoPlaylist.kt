package com.rosenii.player.ui

import androidx.compose.runtime.Immutable
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbyProvider
import com.rosenii.player.network.NaturalNameComparator
import com.rosenii.player.network.RemoteEntry
import com.rosenii.player.network.RemoteMediaKind
import com.rosenii.player.network.RemoteProvider
import com.rosenii.player.network.mediaKind

/** One row of the video player's playlist. [key] is unique inside its list (a URI, a path or an item id). */
@Immutable
data class PlaylistEntry(
    val key: String,
    val title: String,
    val subtitle: String? = null,
)

/** What switching to a [PlaylistEntry] should play. */
data class PlaylistTarget(
    val url: String,
    val title: String,
    val startMs: Long = 0L,
    val durationMs: Long = 0L,
    /** Emby item id, so watch progress keeps being written back after switching episodes. */
    val embyItemId: String? = null,
)

/**
 * The videos next to the one that is playing: the files of its folder, or the episodes of its season / play
 * line. Videos are played one at a time, so this is only the list the player offers, not the Media3 queue.
 * [resolve] turns a row into something playable (network sources may need a request for the URL).
 */
@Immutable
data class VideoPlaylist(
    val title: String,
    val entries: List<PlaylistEntry>,
    val currentKey: String,
    /** Source id of a real Emby server, so switching episodes re-arms the watch-progress report; null otherwise. */
    val embySourceId: Long? = null,
    val resolve: suspend (PlaylistEntry) -> PlaylistTarget?,
)

/** The other videos of the folder a library video lives in; null when it is alone there. */
fun localVideoPlaylist(library: MediaLibrary, uri: String, history: PlaybackHistory): VideoPlaylist? {
    val current = library.videos.firstOrNull { it.uri == uri } ?: return null
    val siblings = library.videos
        .filter { it.folderPath == current.folderPath }
        .sortedWith(compareBy(NaturalNameComparator) { it.fileName })
    if (siblings.size < 2) return null
    val byUri = siblings.associateBy { it.uri }
    return VideoPlaylist(
        title = current.folderName,
        entries = siblings.map {
            PlaylistEntry(
                key = it.uri,
                title = it.title,
                subtitle = it.durationMs.takeIf { d -> d > 0L }?.let(::formatDuration),
            )
        },
        currentKey = uri,
        resolve = { entry ->
            byUri[entry.key]?.let {
                PlaylistTarget(
                    url = it.uri,
                    title = it.title,
                    startMs = history.positionFor(it.uri),
                    durationMs = it.durationMs,
                )
            }
        },
    )
}

/** The episodes (or sibling videos) of an Emby / VOD page; null when there is nothing else to switch to. */
fun embyVideoPlaylist(
    provider: EmbyBackend,
    sourceId: Long,
    title: String,
    items: List<EmbyItem>,
    current: EmbyItem,
): VideoPlaylist? {
    val playable = items.filter { it.isPlayable }
    if (playable.size < 2 || playable.none { it.id == current.id }) return null
    val byId = playable.associateBy { it.id }
    return VideoPlaylist(
        title = title,
        entries = playable.map {
            PlaylistEntry(
                key = it.id,
                title = it.displayTitle,
                subtitle = it.runtimeMs.takeIf { d -> d > 0L }?.let(::formatDuration),
            )
        },
        currentKey = current.id,
        embySourceId = sourceId.takeIf { provider is EmbyProvider },
        resolve = { entry ->
            byId[entry.key]?.let { item ->
                PlaylistTarget(
                    url = provider.immediatePlaybackUrl(item) ?: provider.playbackUrl(item),
                    title = item.displayTitle,
                    startMs = if (item.played) 0L else item.resumeMs,
                    durationMs = item.runtimeMs,
                    embyItemId = item.id,
                )
            }
        },
    )
}

/** The video files of the network folder that is open, in the order the browser shows them. */
fun remoteVideoPlaylist(
    provider: RemoteProvider,
    title: String,
    files: List<RemoteEntry>,
    current: RemoteEntry,
): VideoPlaylist? {
    val videos = files.filter { it.mediaKind == RemoteMediaKind.Video }
    if (videos.size < 2 || videos.none { it.path == current.path }) return null
    val byKey = videos.associateBy { it.url ?: it.path }
    return VideoPlaylist(
        title = title,
        entries = videos.map { PlaylistEntry(key = it.url ?: it.path, title = it.name.substringBeforeLast('.', it.name)) },
        currentKey = current.url ?: current.path,
        resolve = { entry ->
            byKey[entry.key]?.let { file ->
                PlaylistTarget(
                    url = provider.immediatePlaybackUrl(file) ?: provider.playbackUrl(file),
                    title = file.name.substringBeforeLast('.', file.name),
                )
            }
        },
    )
}
