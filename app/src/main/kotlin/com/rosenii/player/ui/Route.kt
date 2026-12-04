package com.rosenii.player.ui

import com.rosenii.player.library.LibraryKind
import top.yukonga.miuix.kmp.nav.core.NavKey

/**
 * Pages in the miuix-nav back stack. [Main] is the root (the tabbed shell); the others are pushed on top
 * of it and get the built-in slide transition and the system predictive back gesture.
 *
 * Data classes/objects on purpose: miuix-nav derives each entry's saveable-state key from `toString()`.
 */
sealed interface Route : NavKey {
    data object Main : Route

    /** Second-level library page opened from Home or Browse. */
    data class Library(val kind: LibraryKind) : Route

    /** A network source listing. Only the id travels in the route; the source itself lives in MPlayerApp. */
    data class Remote(val sourceId: Long) : Route

    /** Player gesture configuration, opened from Settings → Playback. */
    data object PlayerGestures : Route
}
