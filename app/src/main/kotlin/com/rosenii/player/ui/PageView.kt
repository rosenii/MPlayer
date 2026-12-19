package com.rosenii.player.ui

import androidx.compose.runtime.Immutable
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import java.text.CollationKey
import java.text.Collator
import java.util.Locale

/** What a page orders its content by. [Default] keeps the order each list has always had. */
enum class SortKey { Default, OpenDate, AddedDate, Name, PlayCount }

/** The pages whose top bar has the sort / view button (Home, Network, the Videos / Music / Folders lists, the file browser of a network source and the private space), each configured on its own. */
enum class ViewPage { Home, Videos, Music, Folders, Network, Remote, Private, ListenHistory, VideoHistory, Playlists }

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
        /** Videos and Music start out sorted by name, A to Z. */
        val ByName = PageView(sort = SortKey.Name, ascending = true)

        fun decode(text: String?, default: PageView = PageView()): PageView {
            val parts = text?.split(',') ?: return default
            if (parts.size != 3) return default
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
 * Music's Default order is by name (A to Z, flipped by [PageView.ascending]), so it behaves like
 * [SortKey.Name] with the direction inverted; the quick-locate bar relies on this.
 */
fun PageView.musicEffective(): PageView =
    if (sort == SortKey.Default) copy(sort = SortKey.Name, ascending = !ascending) else this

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
