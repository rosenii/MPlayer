package com.rosenii.player.ui.pages

import com.rosenii.player.ui.MoreResults

/** What one platform search call found. [hasMore] = asking for the next page is worthwhile. */
class MusicSearchHits(val songs: List<SearchResultSong>, val hasMore: Boolean)

/**
 * The part of [MusicSearchData] both platforms have in common: listing the sources, finding the picked one, paging
 * state and handing typed results back to the player. A platform only searches, plays and draws covers.
 * Search errors are thrown on to [SharedMusicSearchResults], which turns them into the failed card.
 *
 * [Site] / [Source] are the platform's bound site and music source; [SiteSong] / [AudioSong] are what it puts into
 * [SearchResultSong.payload].
 */
abstract class PlatformMusicSearchData<Site, Source, SiteSong : Any, AudioSong : Any>(
    private val sites: List<Site>?,
    private val sources: List<Source>?,
    private val siteItem: (Site) -> SearchSourceItem,
    private val sourceItem: (Source) -> SearchSourceItem,
) : MusicSearchData {
    final override val siteSources: List<SearchSourceItem>? = sites?.map(siteItem)
    final override val audioSources: List<SearchSourceItem>? = sources?.map(sourceItem)

    protected abstract suspend fun searchSitePage(site: Site, query: String, page: Int): MusicSearchHits
    protected abstract suspend fun searchSourcePage(source: Source, query: String, page: Int): MusicSearchHits

    protected abstract fun siteSong(payload: Any?): SiteSong?
    protected abstract fun audioSong(payload: Any?): AudioSong?

    /** [siblings] are all the loaded results of the same source, [song] included. */
    protected abstract fun startSite(song: SiteSong, siblings: List<SiteSong>)
    protected abstract fun startAudio(song: AudioSong, siblings: List<AudioSong>)
    protected abstract fun queueSite(song: SiteSong)
    protected abstract fun queueAudio(song: AudioSong)

    final override suspend fun searchSite(source: SearchSourceItem, query: String, page: Int): SearchPageResult {
        val site = sites?.firstOrNull { siteItem(it).key == source.key } ?: return SearchPageResult.Failed()
        return searchSitePage(site, query, page).toResult()
    }

    final override suspend fun searchAudio(source: SearchSourceItem, query: String, page: Int): SearchPageResult {
        val picked = sources?.firstOrNull { sourceItem(it).key == source.key } ?: return SearchPageResult.Failed()
        return searchSourcePage(picked, query, page).toResult()
    }

    final override fun playSite(song: SearchResultSong, siblings: List<SearchResultSong>) {
        val picked = siteSong(song.payload) ?: return
        startSite(picked, siblings.mapNotNull { siteSong(it.payload) })
    }

    final override fun playAudio(song: SearchResultSong, siblings: List<SearchResultSong>) {
        val picked = audioSong(song.payload) ?: return
        startAudio(picked, siblings.mapNotNull { audioSong(it.payload) })
    }

    final override fun playNextSite(song: SearchResultSong) {
        siteSong(song.payload)?.let(::queueSite)
    }

    final override fun playNextAudio(song: SearchResultSong) {
        audioSong(song.payload)?.let(::queueAudio)
    }

    private fun MusicSearchHits.toResult() =
        SearchPageResult.Done(songs, if (hasMore && songs.isNotEmpty()) MoreResults.Idle else MoreResults.End)
}
