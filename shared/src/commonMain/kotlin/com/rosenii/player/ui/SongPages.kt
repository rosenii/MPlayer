package com.rosenii.player.ui

import com.rosenii.player.network.AUDIO_SITE_PREFIX
import com.rosenii.player.network.pluginArtistNames

/** The artist pages a music-source song leads to. */
class SongPages(private val sourceKey: String, val artists: List<String>) {
    /** The first of "A、B": whom a tap on the artist line opens. */
    val firstArtist: String? get() = artists.firstOrNull()

    fun artistRoute(name: String): Route.DiscoverList =
        Route.DiscoverList(sourceKey = sourceKey, topList = false, id = name, artist = true)
}

/** Null unless [siteKey] names a music source: local files and site songs keep plain text. */
fun songPages(siteKey: String?, artist: String?): SongPages? =
    siteKey?.takeIf { it.startsWith(AUDIO_SITE_PREFIX) }
        ?.let { SongPages(it.removePrefix(AUDIO_SITE_PREFIX), pluginArtistNames(artist)) }
