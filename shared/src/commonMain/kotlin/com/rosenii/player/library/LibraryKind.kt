package com.rosenii.player.library

import kotlinx.serialization.Serializable

/** The three entry points of the local media library. */
@Serializable
enum class LibraryKind {
    Videos,
    Music,
    Folders,

    /** 图像和写真: only ever the Home tab's page (its list lives in ImagesScreen, not LibraryScreen). */
    Images,

    /** 聚合: the chosen subscription site's home page; only ever the Home tab's page (it is not a library list). */
    Aggregate,

    /** An Emby source's home page; only ever the Home tab's page. Which source is kept apart (see MPlayerApp's home_emby_source). */
    Emby,
}
