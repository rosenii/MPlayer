@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import com.rosenii.player.network.SONG_MATCH_STEP_TIMEOUT_MS
import com.rosenii.player.network.SONG_MATCH_MAX_CANDIDATES
import com.rosenii.player.network.SONG_MATCH_MAX_SOURCES
import com.rosenii.player.network.attemptWithin
import com.rosenii.player.network.searchMatchingSongs
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.resources.Res
import org.jetbrains.compose.resources.stringResource
import com.rosenii.player.resources.remote_play_failed
import com.rosenii.player.network.SongNameMatch
import com.rosenii.player.ui.pages.MusicSearchHits
import com.rosenii.player.ui.pages.PlatformMusicSearchData
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.rosenii.player.ui.ArtworkMemoryCache
import com.rosenii.player.ui.MediaArtwork
import com.rosenii.player.ui.decodeCardArtwork
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.MusicFreeClient
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.audioSongs
import com.rosenii.player.network.audioSiteKeyOf
import com.rosenii.player.ui.NetworkSong
import com.rosenii.player.ui.siteSongs
import com.rosenii.player.resources.vod_actor
import com.rosenii.player.resources.vod_area
import com.rosenii.player.resources.vod_director
import com.rosenii.player.resources.vod_latest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import com.rosenii.player.network.SubscriptionContent
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.pages.BindSiteGroup
import com.rosenii.player.ui.pages.toBindGroups
import com.rosenii.player.ui.pages.toBindRow
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import com.rosenii.player.ui.pages.SearchResultSong
import com.rosenii.player.ui.pages.SearchSourceItem
import com.rosenii.player.ui.pages.SharedMusicSearchResults
import kotlinx.coroutines.launch

/** Spider (`csp_`) sites run only on Android, so they can be neither bound nor searched here. */
private val VodSiteEntry.searchableOnIos: Boolean
    get() = site.api.isNotBlank() && !site.api.startsWith("csp_", true)

/** All usable VOD sites for the bind sheet, grouped by subscription. */
fun IosAppState.musicBindGroups(): List<BindSiteGroup> =
    VodAggregate.sites(network.subscriptions.entries).filter { it.searchableOnIos }.map { it.toBindRow() }.toBindGroups()

/** The bound sites that still exist and are switched on. */
fun IosAppState.boundSites(): List<VodSiteEntry> =
    VodAggregate.bound(network.subscriptions.entries, boundSiteKeys).filter { it.searchableOnIos }

private data class IosAudioPayload(val source: MusicFreeClient.Source, val song: AudioSong) {
    val item get() = Json.parseToJsonElement(song.raw).jsonObject
}

/** The music page search bound to the shared Android search UI and logic (本地 / 音源 / 站点 tabs). */
@Composable
fun IosMusicSearchResults(
    state: IosAppState,
    query: String,
    listState: LazyListState,
    layout: FileLayout,
    library: MediaLibrary,
    onPlayLocal: (MediaEntry) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val sites = remember(state.boundSiteKeys, state.network.subscriptions.entries) { state.boundSites() }
    val plugins = remember(state.network.subscriptions.entries) { AudioSources.list(state.network.subscriptions.entries) }
    val labels = VodLabels(
        latest = stringResource(Res.string.vod_latest),
        director = stringResource(Res.string.vod_director),
        actor = stringResource(Res.string.vod_actor),
        area = stringResource(Res.string.vod_area),
    )
    val providers = remember(labels) { HashMap<String, EmbyBackend>() }
    fun providerFor(site: VodSiteEntry): EmbyBackend =
        providers.getOrPut(site.bindKey + "|" + site.site.api) { VodProvider(IosSourcePlatform, site.site, site.spider, labels) }
    val scope = rememberCoroutineScope()
    val failed = stringResource(Res.string.remote_play_failed)
    // Lyrics of a site song come from the music sources (as Android's "get cover & lyrics automatically").
    val lyricPlugins = if (state.misc.autoFetchSongMeta) plugins.take(SONG_MATCH_MAX_SOURCES) else emptyList()
    fun report(message: String? = null) {
        state.toast = IosToast(message?.takeIf { it.isNotBlank() } ?: failed)
    }
    // As on Android, a result is a title: its first play line is the song, asked for only when it is played.
    suspend fun siteStream(song: NetworkSong): Pair<EmbyBackend, String>? {
        val provider = providerFor(song.site)
        val target = provider.firstPlayable(song.item) ?: return null
        return provider to (provider.immediatePlaybackUrl(target) ?: provider.playbackUrl(target))
    }
    fun siteTrack(song: NetworkSong, url: String): PlayerItem {
        val title = song.item.displayTitle
        val favorite = FavoriteItem(
            kind = FavoriteKind.NetworkSong,
            name = title,
            target = song.item.id,
            thumbnailUri = coverAddress(song.coverUrl),
            siteKey = song.site.bindKey,
            artist = song.entry.artist,
        )
        return remoteIosTrack(url, title, false, song.entry.artist).copy(
            // The same identity resolved or not, so a queued song is moved rather than added twice.
            id = song.entry.uri,
            favoriteItem = favorite,
            durationMs = song.entry.durationMs,
            artworkUrl = coverAddress(song.coverUrl),
            metaKey = "net:${song.entry.uri}",
            pluginLyric = if (lyricPlugins.isEmpty()) {
                null
            } else {
                { findSiteLyric(state, lyricPlugins, title, song.entry.artist) }
            },
        )
    }
    // Queued behind the tapped one without asking the site yet.
    fun lazySiteTrack(song: NetworkSong): PlayerItem = siteTrack(song, song.entry.uri).copy(
        resolve = {
            val (provider, url) = siteStream(song) ?: error(failed)
            if (!provider.isAudioUrl(url)) error(failed)
            url
        },
    )
    // A plugin song; its stream address is asked for when it is played.
    fun audioTrack(payload: IosAudioPayload): PlayerItem {
        val entry = payload.song.entry
        val siteKey = audioSiteKeyOf(payload.song.source)
        val favorite = FavoriteItem(
            kind = FavoriteKind.NetworkSong,
            name = entry.title,
            target = payload.song.id,
            thumbnailUri = coverAddress(payload.song.coverUrl),
            siteKey = siteKey,
            artist = entry.artist,
            extra = payload.song.raw,
        )
        val loadComments: suspend (Int) -> com.rosenii.player.network.CommentPage? = { page ->
            try {
                state.network.musicClient.comments(payload.source, payload.item, page)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val loadArtist: suspend (String) -> com.rosenii.player.network.PluginSheet? = { name ->
            try {
                com.rosenii.player.network.MusicCatalog.artistSheet(payload.song.source, name)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        fun withQuality(item: PlayerItem): PlayerItem = item.copy(
            resolveQuality = { level ->
                val cacheKey = IosMusicCache.keyOf(siteKey, payload.song.id, level)
                val cached = IosMusicCache.cachedUrl(cacheKey)
                val media = if (cached == null) {
                    state.network.musicClient.media(payload.source, payload.item, listOf(level))
                } else {
                    null
                }
                if (cached == null && media == null) {
                    null
                } else {
                    if (media != null) {
                        IosMusicCache.startCaching(
                            cacheKey, entry.title, entry.artist, media, siteKey, payload.song.id, level,
                            payload.song.raw, payload.song.coverUrl,
                        )
                    }
                    withQuality(
                        remoteIosTrack(entry.uri, entry.title, false, entry.artist).copy(
                            url = cached ?: media!!.url,
                            favoriteItem = favorite,
                            headers = media?.headers?.map { "${it.key}: ${it.value}" }.orEmpty(),
                            album = entry.album,
                            durationMs = entry.durationMs,
                            artworkUrl = coverAddress(payload.song.coverUrl),
                            metaKey = "net:${entry.uri}",
                            pluginSiteKey = siteKey,
                            pluginLyric = { state.network.musicClient.lyric(payload.source, payload.item) },
                            pluginComments = loadComments,
                            pluginArtist = loadArtist,
                            resolve = null,
                        ),
                    )
                }
            },
        )
        return withQuality(remoteIosTrack(entry.uri, entry.title, false, entry.artist).copy(
            favoriteItem = favorite,
            album = entry.album,
            durationMs = entry.durationMs,
            artworkUrl = coverAddress(payload.song.coverUrl),
            metaKey = "net:${entry.uri}",
            pluginSiteKey = siteKey,
            pluginLyric = { state.network.musicClient.lyric(payload.source, payload.item) },
            pluginComments = loadComments,
            pluginArtist = loadArtist,
            resolve = {
                val quality = SettingsKeys.qualityAt(state.misc.netMusicQuality)
                val cacheKey = IosMusicCache.keyOf(siteKey, payload.song.id, quality)
                IosMusicCache.cachedUrl(cacheKey) ?: run {
                    val media = state.network.musicClient.media(
                        payload.source,
                        payload.item,
                        SettingsKeys.qualityFallbackOrder(quality),
                    )
                    if (media == null) {
                        state.network.musicClient.resolve(payload.source, payload.item)
                    } else {
                        IosMusicCache.startCaching(
                            cacheKey, entry.title, entry.artist, media, siteKey, payload.song.id, quality,
                            payload.song.raw, payload.song.coverUrl,
                        )
                        media.url
                    }
                }
            },
        ))
    }
    // Resolves the tapped one first, so a failure leaves the queue as it was.
    suspend fun resolved(track: PlayerItem): PlayerItem? = try {
        val address = track.resolve?.invoke()
        if (address == null) track else track.copy(url = address, resolve = null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        report(e.message)
        null
    }
    // The other loaded results: the ones after the tapped one first, then those before it.
    fun <T : Any> others(song: T, siblings: List<T>): List<T> {
        val at = siblings.indexOfFirst { it === song }.coerceAtLeast(0)
        return siblings.drop(at + 1) + siblings.take(at)
    }
    val data = remember(sites, plugins, scope, failed, lyricPlugins.size, providers) {
        object : PlatformMusicSearchData<VodSiteEntry, AudioSource, NetworkSong, IosAudioPayload>(
            sites = sites,
            sources = plugins,
            siteItem = { SearchSourceItem(it.bindKey, it.name) },
            sourceItem = { SearchSourceItem(it.key, it.name) },
        ) {
            override suspend fun searchSitePage(site: VodSiteEntry, query: String, page: Int): MusicSearchHits {
                val songs = siteSongs(providerFor(site), site, query, page)
                return MusicSearchHits(songs.map { SearchResultSong(it.entry, it.coverUrl, it) }, hasMore = true)
            }

            override suspend fun searchSourcePage(source: AudioSource, query: String, page: Int): MusicSearchHits {
                val loaded = state.network.musicClient.load(source)
                val result = state.network.musicClient.search(loaded, query, page)
                val songs = result.audioSongs(source).map { song ->
                    SearchResultSong(song.entry, song.coverUrl, IosAudioPayload(loaded, song))
                }
                return MusicSearchHits(songs, hasMore = !result.end)
            }

            override fun siteSong(payload: Any?) = payload as? NetworkSong
            override fun audioSong(payload: Any?) = payload as? IosAudioPayload

            override fun startSite(song: NetworkSong, siblings: List<NetworkSong>) {
                val followers = others(song, siblings)
                state.searchPlayJob?.cancel()
                state.searchPlayJob = scope.launch {
                    try {
                        val (provider, url) = siteStream(song) ?: return@launch report()
                        if (provider.isAudioUrl(url)) {
                            state.playSearchResult(siteTrack(song, url), followers.map(::lazySiteTrack))
                        } else {
                            // Not a music site after all: whatever it hands out plays like any other video.
                            state.playStream(url, song.item.name, isVideo = true)
                        }
                        onOpenPlayer()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        report(e.message)
                    }
                }
            }

            override fun startAudio(song: IosAudioPayload, siblings: List<IosAudioPayload>) {
                val followers = others(song, siblings).map(::audioTrack)
                state.searchPlayJob?.cancel()
                state.searchPlayJob = null
                // Open the player at once, as Android does: the player's own loading state shows the song while
                // PlayerController resolves its stream, instead of keeping the user on the results page.
                state.playSearchResult(audioTrack(song), followers)
                onOpenPlayer()
            }

            override fun queueSite(song: NetworkSong) {
                scope.launch {
                    try {
                        val (provider, url) = siteStream(song) ?: return@launch report()
                        if (provider.isAudioUrl(url)) state.playback.playNext(listOf(siteTrack(song, url))) else report()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        report(e.message)
                    }
                }
            }

            override fun queueAudio(song: IosAudioPayload) {
                scope.launch { resolved(audioTrack(song))?.let { state.playback.playNext(listOf(it)) } }
            }

            @Composable
            override fun Artwork(source: SearchSourceItem, song: SearchResultSong, modifier: Modifier, cornerRadius: Dp, iconSize: Dp) {
                IosCoverImage(state, song.coverUrl, modifier, cornerRadius, iconSize)
            }
        }
    }
    SharedMusicSearchResults(
        query = query,
        state = listState,
        layout = layout,
        library = library,
        hasMediaPermission = true,
        data = data,
        onPlayLocal = onPlayLocal,
    )
}

/** The lyrics of the best matching song of the music sources; null when none matches. */
private suspend fun findSiteLyric(
    state: IosAppState,
    plugins: List<AudioSource>,
    title: String,
    artist: String?,
): String? {
    val client = state.network.musicClient
    val candidates = searchMatchingSongs(
        plugins,
        title,
        artist,
        search = { plugin, query ->
            val source = client.load(plugin)
            client.search(source, query, 1).songs.map { source to it }
        },
        score = { guesses, (_, song) ->
            SongNameMatch.score(guesses, song.entry.title, song.entry.artist, song.entry.durationMs, 0L)
        },
    )
    for ((source, song) in candidates.take(SONG_MATCH_MAX_CANDIDATES)) {
        val text = attemptWithin(SONG_MATCH_STEP_TIMEOUT_MS) { client.lyric(source, song) }
        if (text != null && text.trim().length >= 10) return text
    }
    return null
}

private fun coverAddress(raw: String?): String? = raw?.trim()
    ?.let { if (it.startsWith("//")) "https:$it" else it }
    ?.takeIf { SubscriptionContent.remote(it) }

/** A cover from a plain address, sharing the in-memory cache of the other cards. */
@Composable
private fun IosCoverImage(state: IosAppState, url: String?, modifier: Modifier, cornerRadius: Dp, iconSize: Dp) {
    var image by remember(url) { mutableStateOf(url?.let { ArtworkMemoryCache.get(it) }) }
    LaunchedEffect(url) {
        if (url == null || image != null) return@LaunchedEffect
        val loaded = runCatching {
            state.network.fetchData(url)?.let { decodeCardArtwork(it.toByteArray()) }
        }.getOrElse { if (it is CancellationException) throw it; null } ?: return@LaunchedEffect
        ArtworkMemoryCache.put(url, loaded)
        image = loaded
    }
    val bitmap = image
    if (bitmap == null) {
        MediaArtwork(uri = null, isVideo = false, modifier = modifier, cornerRadius = cornerRadius, iconSize = iconSize)
    } else {
        Image(bitmap, null, modifier.clip(RoundedCornerShape(cornerRadius)), contentScale = ContentScale.Crop)
    }
}
