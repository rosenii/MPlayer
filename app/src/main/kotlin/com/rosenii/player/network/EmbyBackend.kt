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

    suspend fun inspectCertificate(): ServerCertificate?
    suspend fun home(): EmbyHome
    suspend fun children(parentId: String): List<EmbyItem>
    suspend fun detail(id: String): EmbyDetail?
    suspend fun firstPlayable(item: EmbyItem): EmbyItem?
    fun imageUrl(item: EmbyItem, type: EmbyImageType, maxWidth: Int = 640): String?
    suspend fun imageBytes(url: String): ByteArray?
    fun immediatePlaybackUrl(item: EmbyItem): String?
    suspend fun playbackUrl(item: EmbyItem): String
}
