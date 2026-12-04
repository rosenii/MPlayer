package com.rosenii.player.ui

import androidx.compose.runtime.Immutable
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import java.text.Collator
import java.util.Locale

/** What a page orders its content by. [Default] keeps the order each list has always had. */
enum class SortKey { Default, OpenDate, AddedDate, Name }

/** The pages whose top bar has the sort / view button (the three tabs and the private space). */
enum class ViewPage { Home, Media, Network, Private }

/**
 * Per-page view choice made from the top-bar menu: [layout] overrides the Settings list/grid style for
 * this page only (null = follow Settings), [sort] and [ascending] order its content.
 */
@Immutable
data class PageView(
    val layout: FileLayout? = null,
    val sort: SortKey = SortKey.Default,
    val ascending: Boolean = false,
) {
    fun encode(): String = "${layout?.ordinal ?: -1},${sort.ordinal},${if (ascending) 1 else 0}"

    companion object {
        fun decode(text: String?): PageView {
            val parts = text?.split(',') ?: return PageView()
            if (parts.size != 3) return PageView()
            return PageView(
                layout = parts[0].toIntOrNull()?.let { FileLayout.entries.getOrNull(it) },
                sort = parts[1].toIntOrNull()?.let { SortKey.entries.getOrNull(it) } ?: SortKey.Default,
                ascending = parts[2] == "1",
            )
        }
    }
}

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
): List<T> {
    val ascending: Comparator<T> = when (view.sort) {
        SortKey.Default -> return if (view.ascending) asReversed() else this
        SortKey.OpenDate -> compareBy(opened)
        SortKey.AddedDate -> compareBy(added)
        SortKey.Name -> {
            val collator = Collator.getInstance(Locale.getDefault())
            Comparator { a, b -> collator.compare(name(a), name(b)) }
        }
    }
    return sortedWith(if (view.ascending) ascending else ascending.reversed())
}

/** The library with its lists (and every folder's files) ordered by [view]; [opened] maps uri -> last played. */
fun MediaLibrary.sortedFor(view: PageView, opened: Map<String, Long>): MediaLibrary {
    if (view.sort == SortKey.Default && !view.ascending) return this
    fun List<MediaEntry>.ordered() = sortedFor(
        view,
        opened = { opened[it.uri] ?: 0L },
        added = { it.dateAddedMs },
        name = { it.title },
    )
    return copy(
        items = items.ordered(),
        videos = videos.ordered(),
        music = music.ordered(),
        folders = folders
            .map { it.copy(items = it.items.ordered()) }
            .sortedFor(
                view,
                opened = { folder -> folder.items.maxOfOrNull { opened[it.uri] ?: 0L } ?: 0L },
                added = { folder -> folder.items.maxOfOrNull { it.dateAddedMs } ?: 0L },
                name = { it.name },
            ),
    )
}
