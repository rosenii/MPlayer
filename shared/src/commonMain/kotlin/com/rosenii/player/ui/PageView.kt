package com.rosenii.player.ui

import androidx.compose.runtime.Immutable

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
 * Music's Default order is by name (A to Z, flipped by [PageView.ascending]), so it behaves like
 * [SortKey.Name] with the direction inverted; the quick-locate bar relies on this.
 */
fun PageView.musicEffective(): PageView =
    if (sort == SortKey.Default) copy(sort = SortKey.Name, ascending = !ascending) else this
