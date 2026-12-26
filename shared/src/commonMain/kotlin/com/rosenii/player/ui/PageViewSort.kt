package com.rosenii.player.ui

import androidx.compose.runtime.Immutable
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary

internal expect fun <T> List<T>.sortByLocalizedName(ascending: Boolean, name: (T) -> String): List<T>

/**
 * Orders a list by [view]. [SortKey.Default] leaves the list as it came (ascending flips it); the other
 * keys sort by the given selector, newest / last first unless [PageView.ascending]. Names use the
 * locale collator, so Chinese sorts by pinyin.
 */
fun <T> List<T>.sortedFor(
    view: PageView,
    opened: (T) -> Long = { 0L },
    added: (T) -> Long = { 0L },
    name: (T) -> String = { "" },
    count: (T) -> Int = { 0 },
): List<T> {
    val ascending: Comparator<T> = when (view.sort) {
        SortKey.Default -> return if (view.ascending) asReversed() else this
        SortKey.OpenDate -> compareBy(opened)
        SortKey.AddedDate -> compareBy(added)
        SortKey.PlayCount -> compareBy(count)
        SortKey.Name -> return sortByLocalizedName(view.ascending, name)
    }
    return sortedWith(if (view.ascending) ascending else ascending.reversed())
}

/**
 * The play queue a tapped local song starts: every local song, in the order the Music page lists them.
 * [opened] maps uri -> last played.
 */
fun List<MediaEntry>.musicQueue(view: PageView, opened: Map<String, Long>): List<MediaEntry> = sortedFor(
    view.musicEffective(),
    opened = { opened[it.uri] ?: 0L },
    added = { it.dateAddedMs },
    name = { it.title },
)

/**
 * The library with each list ordered by its own page's view: [videos], [music] and [folders] are independent
 * choices ([folders] also orders the files inside every folder). [opened] maps uri -> last played.
 */
fun MediaLibrary.sortedFor(
    videos: PageView,
    music: PageView,
    folders: PageView,
    opened: Map<String, Long>,
): MediaLibrary {
    fun List<MediaEntry>.ordered(view: PageView) = sortedFor(
        view,
        opened = { opened[it.uri] ?: 0L },
        added = { it.dateAddedMs },
        name = { it.title },
    )
    return copy(
        videos = this.videos.ordered(videos),
        music = this.music.ordered(music.musicEffective()),
        folders = this.folders
            .map { it.copy(items = it.items.ordered(folders)) }
            .sortedFor(
                folders,
                opened = { folder -> folder.items.maxOfOrNull { opened[it.uri] ?: 0L } ?: 0L },
                added = { folder -> folder.items.maxOfOrNull { it.dateAddedMs } ?: 0L },
                name = { it.name },
            ),
    )
}
