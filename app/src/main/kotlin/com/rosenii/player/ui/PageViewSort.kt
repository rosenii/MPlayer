package com.rosenii.player.ui

import androidx.compose.runtime.Immutable
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import java.text.CollationKey
import java.text.Collator
import java.util.Locale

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
        SortKey.Name -> {
            // A collation key is built once per item and the keys are compared; collating the two strings afresh
            // on every comparison (n log n times) made a few thousand songs take hundreds of milliseconds.
            val collator = Collator.getInstance(Locale.getDefault())
            val keyed = map { it to collator.getCollationKey(name(it)) }
            val byKey = Comparator<Pair<T, CollationKey>> { a, b -> a.second.compareTo(b.second) }
            return keyed.sortedWith(if (view.ascending) byKey else byKey.reversed()).map { it.first }
        }
    }
    return sortedWith(if (view.ascending) ascending else ascending.reversed())
}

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
