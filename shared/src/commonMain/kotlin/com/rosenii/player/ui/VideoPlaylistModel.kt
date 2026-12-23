package com.rosenii.player.ui

import com.rosenii.player.network.NaturalNameComparator
import androidx.compose.runtime.Immutable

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
 * line. Videos are played one at a time, so this is only the list the player offers, not the player's queue.
 * [resolve] turns a row into something playable (network sources may need a request for the URL).
 */
@Immutable
data class VideoPlaylist(
    val title: String,
    val entries: List<PlaylistEntry>,
    val currentKey: String,
    /** Source id of a real Emby server, so switching episodes re-arms the watch-progress report; null otherwise. */
    val embySourceId: Long? = null,
    val resolve: suspend (PlaylistEntry) -> PlaylistTarget? = { null },
)

/** Position of the playing video, -1 when it is not in the list. */
val VideoPlaylist.currentIndex: Int get() = entries.indexOfFirst { it.key == currentKey }

/** The video [step] rows away from the playing one; null past either end or when the playing one is unknown. */
fun VideoPlaylist.neighbor(step: Int): PlaylistEntry? {
    val index = currentIndex
    return if (index < 0) null else entries.getOrNull(index + step)
}

/** The next video when the list repeats; starts over after the last one. */
fun VideoPlaylist.nextWrapped(): PlaylistEntry? =
    if (entries.isEmpty()) null else entries[(currentIndex + 1) % entries.size]

/** A random video other than the playing one. */
fun VideoPlaylist.randomOther(): PlaylistEntry? {
    val index = currentIndex
    return entries.filterIndexed { i, _ -> i != index }.randomOrNull()
}

/** The videos sharing [current]'s folder, in natural file-name order: what a tapped library video plays among. */
fun <T> folderSiblings(videos: List<T>, current: T, folder: (T) -> String, fileName: (T) -> String): List<T> =
    videos.filter { folder(it) == folder(current) }.sortedWith(compareBy(NaturalNameComparator) { fileName(it) })
