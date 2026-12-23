package com.rosenii.player.ui

import androidx.compose.runtime.Immutable
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey

/**
 * One search result of a bound music site, dressed as a local music entry so that it goes through the very same
 * cards. [entry] only carries what a card shows; its uri is a unique list key (the real stream is resolved when the
 * song is played), [item] is the site's own result.
 */
@Immutable
data class NetworkSong(
    val site: VodSiteEntry,
    val item: EmbyItem,
    val entry: MediaEntry,
    val coverUrl: String?,
)

/** One page of [site]'s search, read through its [provider]. */
suspend fun siteSongs(provider: EmbyBackend, site: VodSiteEntry, query: String, page: Int): List<NetworkSong> =
    provider.searchPage(query, page).map { songOf(site, provider, it) }.distinctBy { it.entry.uri }

/** What a site's result shows as its artist: the remarks, else the first genre. */
fun siteArtistOf(item: EmbyItem): String? =
    item.officialRating?.takeIf { it.isNotBlank() } ?: item.genres.firstOrNull()?.takeIf { it.isNotBlank() }

private fun songOf(site: VodSiteEntry, provider: EmbyBackend, item: EmbyItem) = NetworkSong(
    site = site,
    item = item,
    entry = MediaEntry(
        id = item.id.hashCode().toLong(),
        uri = "netsearch:${site.bindKey}:${item.id}",
        fileName = item.name,
        title = item.name,
        artist = siteArtistOf(item),
        album = null,
        durationMs = item.runtimeMs,
        dateAddedMs = 0L,
        sizeBytes = 0L,
        mimeType = null,
        folderPath = site.name,
        folderName = site.name,
        isVideo = false,
    ),
    coverUrl = provider.imageUrl(item, EmbyImageType.Primary),
)
