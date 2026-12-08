package com.rosenii.player.network

import java.net.URI
import java.util.Collections

/**
 * What the music player knows about a song that came from a bound music site's search results: which site and
 * which of its titles it is (so it can be favorited and played again later), its cover and display data.
 */
data class SearchSongInfo(
    val siteKey: String,
    val siteName: String,
    val itemId: String,
    val title: String,
    val artist: String?,
    val coverUrl: String?,
    val durationMs: Long,
    /** A music-source song's own item (JSON), handed back to its plugin to resolve the stream again; blank for site songs. */
    val extra: String = "",
    /**
     * The quality level this stream was asked for (Settings default, or the one the player menu switched to): with the
     * site and the song it is the song's identity in the network music cache, because a resolved address changes on every
     * play but the same song at the same level is the same file. Blank for songs that are not from a music source.
     */
    val quality: String = "",
)

/**
 * Registry of the songs started from the music page's site search, keyed by the stream URL the player got.
 * The music screen asks it whether the playing song is one of them, which is what shows its download and
 * favorite buttons. In memory only: it is filled whenever such a song is resolved for playing / queueing.
 */
object SearchSongs {
    private const val MAX = 400

    private val byUrl: MutableMap<String, SearchSongInfo> = Collections.synchronizedMap(
        object : LinkedHashMap<String, SearchSongInfo>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SearchSongInfo>?): Boolean = size > MAX
        },
    )

    /** Signed streams change their query between plays, so the host and path identify the song. */
    internal fun keyOf(url: String): String =
        runCatching {
            val uri = URI(url)
            "${uri.host.orEmpty()}${uri.rawPath.orEmpty()}".ifEmpty { url }
        }.getOrDefault(url)

    fun register(url: String, info: SearchSongInfo) {
        byUrl[keyOf(url)] = info
    }

    fun find(url: String?): SearchSongInfo? = url?.let { byUrl[keyOf(it)] }

    /** The artist line shown for a search result (same choice as the result cards). */
    fun artistOf(item: EmbyItem): String? =
        item.officialRating?.takeIf { it.isNotBlank() } ?: item.genres.firstOrNull()?.takeIf { it.isNotBlank() }
}
