package com.rosenii.player.network

/**
 * What the native Emby-style pages (home with backdrop carousel and shelves, category grid, detail with
 * seasons / episodes) need from an information source. [EmbyProvider] serves a real Emby server;
 * [VodProvider] maps a VOD (CMS / TVBox) site onto the same models so the pages are reused as they are.
 */
interface EmbyBackend {
    /** Stable key for the persistent page / image cache. */
    val cacheKey: String

    /** Whether opening a season (VOD: a play line) is a page of its own with a "view all" link. */
    val hasSeasonPages: Boolean get() = true

    /**
     * True when the detail page's play button plays the first episode of the season / play line the page is
     * showing (VOD), rather than asking [firstPlayable] (which only knows the item, not the selected line).
     */
    val playsShownSeason: Boolean get() = false

    /** True when tapping a playable card plays it at once instead of opening its page (IPTV channels). */
    val playsOnOpen: Boolean get() = false

    suspend fun inspectCertificate(): ServerCertificate?
    suspend fun home(): EmbyHome
    suspend fun children(parentId: String): List<EmbyItem>

    /** Searches the source with its own API; an empty list means nothing matched. */
    suspend fun search(query: String): List<EmbyItem>

    /**
     * One 1-based page of the search results; an empty list means there is nothing more. A source that cannot page
     * its search answers everything as page 1.
     */
    suspend fun searchPage(query: String, page: Int): List<EmbyItem> =
        if (page == 1) search(query) else emptyList()

    /** True when a library's items arrive page by page ([childrenPage]) instead of all at once by [children]. */
    val pagedChildren: Boolean get() = false

    /** One 1-based page of a library; an empty list means there is nothing more. Only used when [pagedChildren]. */
    suspend fun childrenPage(parentId: String, page: Int): List<EmbyItem> =
        if (page == 1) children(parentId) else emptyList()
    suspend fun detail(id: String): EmbyDetail?
    suspend fun firstPlayable(item: EmbyItem): EmbyItem?
    fun imageUrl(item: EmbyItem, type: EmbyImageType, maxWidth: Int = 640): String?
    suspend fun imageBytes(url: String): ByteArray?
    fun immediatePlaybackUrl(item: EmbyItem): String?
    suspend fun playbackUrl(item: EmbyItem): String

    /**
     * True when the resolved stream [url] of this source is a song, so that it opens the music player and joins
     * its queue instead of playing as a video. Cheap and synchronous: it looks at the address / the source only.
     */
    fun isAudioUrl(url: String): Boolean = false
}
