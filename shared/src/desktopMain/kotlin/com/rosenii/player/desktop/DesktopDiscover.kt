package com.rosenii.player.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.rosenii.player.DesktopStore
import com.rosenii.player.backup.BackupSlot
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.audioSiteKeyOf
import com.rosenii.player.player.PlayerController
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.discover_radio
import com.rosenii.player.resources.discover_videos
import com.rosenii.player.resources.remote_play_failed
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.QueueMode
import com.rosenii.player.ui.DiscoverBarHost
import com.rosenii.player.ui.DiscoverFloatingBar
import com.rosenii.player.ui.LocalDiscoverBarHost
import com.rosenii.player.ui.LocalMusicNetworkSearch
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.MusicNetworkSearch
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.pages.ArtistDirectoryScreen
import com.rosenii.player.ui.pages.DiscoverListScreen
import com.rosenii.player.ui.pages.DiscoverScreen
import com.rosenii.player.ui.pages.VodShelfKind
import com.rosenii.player.ui.pages.VodShelfPopups
import com.rosenii.player.ui.pages.rememberVodShelf
import com.rosenii.player.ui.pages.vodShelfItem
import com.rosenii.player.ui.pages.toDiscoverFavorite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

/** Stops a plugin that never says its list has ended. */
private const val QUEUE_MAX_PAGES = 100

/** Which Discover page is shown. Held by the app, so it survives a visit to the playlists or a video site. */
internal class DesktopDiscoverNav {
    var artists by mutableStateOf(false)
    var sheet by mutableStateOf<PluginSheet?>(null)

    /** Fetches the rest of the playlist that was last played; goes on after the page is left. */
    var queueJob: Job? = null

    /** Where closing the sheet leads when it was opened from another page (a favorite); else [Page.Shell]. */
    var exitTo by mutableStateOf(Page.Shell)
    private var direct by mutableStateOf(false)

    fun reset() {
        artists = false
        sheet = null
        direct = false
        exitTo = Page.Library
    }

    fun open(sheet: PluginSheet, exitTo: Page) {
        reset()
        this.sheet = sheet
        this.exitTo = exitTo
        direct = true
    }

    /** True when there is no Discover page behind the closed sheet. */
    fun closeSheet(): Boolean {
        if (direct) return true
        sheet = null
        return false
    }
}

/** 发现: the shared charts, playlists and artists pages, played through the Windows player. */
@Composable
internal fun DesktopDiscover(
    nav: DesktopDiscoverNav,
    barHost: DiscoverBarHost,
    player: PlayerController,
    favorites: FavoritesStore,
    scope: CoroutineScope,
    subscriptions: () -> List<Subscription>,
    play: (List<PlayerItem>, Int) -> Unit,
    openRoute: (Route) -> Unit,
    openPlaylists: () -> Unit,
    onMessage: (String) -> Unit,
    onExit: () -> Unit,
) {
    // The callbacks change with every recomposition of the app; the pages keep one set that calls the latest.
    val latestPlay by rememberUpdatedState(play)
    val latestSubscriptions by rememberUpdatedState(subscriptions)
    val network = remember(player) {
        fun track(song: AudioSong): PlayerItem = onlineTrack(
            FavoriteItem(
                kind = FavoriteKind.NetworkSong,
                name = song.title,
                target = song.id,
                thumbnailUri = song.coverUrl,
                siteKey = audioSiteKeyOf(song.source),
                artist = song.artist,
                extra = song.raw,
            ),
        ) { latestSubscriptions() }
        fun playAll(songs: List<AudioSong>, shuffle: Boolean) {
            if (songs.isEmpty()) return
            nav.queueJob?.cancel()
            latestPlay((if (shuffle) songs.shuffled() else songs).map(::track), 0)
            // Starting a queue loads the saved play mode, so shuffle is switched on afterwards.
            if (shuffle) {
                player.playMode = QueueMode.Shuffle
                player.savePlayMode(DesktopStore, music = true)
            }
        }
        fun queueRemaining(sheet: PluginSheet, loadedPage: Int, played: List<AudioSong>) {
            val anchor = played.firstOrNull()?.let { track(it).id } ?: return
            nav.queueJob?.cancel()
            nav.queueJob = scope.launch {
                val known = played.mapTo(HashSet()) { it.id }
                var page = loadedPage
                while (page < QUEUE_MAX_PAGES) {
                    page++
                    val next = try {
                        MusicCatalog.sheetSongs(sheet, page)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        break
                    }
                    // Another queue was started meanwhile: these songs are not part of it.
                    if (player.queue.none { it.id == anchor }) break
                    // A page with nothing new ends the list (some plugins ignore the page number).
                    val fresh = next.songs.filter { known.add(it.id) }
                    if (fresh.isNotEmpty()) player.append(fresh.map(::track))
                    if (next.isEnd || fresh.isEmpty()) break
                }
            }
        }
        MusicNetworkSearch(
            // Binding video sites to the music search is not available on Windows yet.
            boundKeys = emptySet(),
            setBound = {},
            resolveSites = { emptyList() },
            providerFor = { error("No bound sites on Windows") },
            play = { _, _ -> },
            playNext = {},
            playAudio = { song, siblings ->
                val list = siblings.ifEmpty { listOf(song) }
                latestPlay(list.map(::track), list.indexOf(song).coerceAtLeast(0))
            },
            playNextAudio = { player.playNext(listOf(track(it))) },
            playAllAudio = ::playAll,
            queueAllAudio = { playAll(it, shuffle = false) },
            queueRemainingPages = ::queueRemaining,
        )
    }
    val loadSources = suspend { AudioSources.list(subscriptions()) }
    CompositionLocalProvider(
        LocalMusicNetworkSearch provides network,
        LocalDiscoverBarHost provides barHost,
    ) {
        val sheet = nav.sheet
        if (sheet != null) {
            key(sheet) {
                DiscoverListScreen(
                    sheet = sheet,
                    onBack = { if (nav.closeSheet()) onExit() },
                    isFavorite = { favorites.isFavorite(it.toDiscoverFavorite().key) },
                    onSetFavorite = { shown, favorite -> favorites.setFavorite(shown.toDiscoverFavorite(), favorite) },
                    onMessage = onMessage,
                    bottomBar = { backdrop, onSearch, search ->
                        DiscoverFloatingBar(backdrop = backdrop, onSearch = onSearch, inlineSearch = search)
                    },
                )
            }
        } else if (nav.artists) {
            ArtistDirectoryScreen(
                onBack = { nav.artists = false },
                onOpenArtist = { nav.sheet = it },
                loadSources = loadSources,
                bottomBar = { backdrop, onSearch -> DiscoverFloatingBar(backdrop = backdrop, onSearch = onSearch) },
            )
        } else {
            val unlocked = LocalProUnlocked.current
            // Lives as long as the page, so a channel still loading is dropped when the page is left.
            val pageScope = rememberCoroutineScope()
            val storedSubscriptions: suspend () -> List<Subscription> = { latestSubscriptions() }
            val videoShelf = rememberVodShelf(
                VodShelfKind.Videos, unlocked, remember { DesktopShelfBinding(BackupSlot.VideoBinding) },
                DesktopSourcePlatform, storedSubscriptions, onMessage,
            )
            val radioShelf = rememberVodShelf(
                VodShelfKind.Radio, unlocked, remember { DesktopShelfBinding(BackupSlot.RadioBinding) },
                DesktopSourcePlatform, storedSubscriptions, onMessage,
            )
            // The phones' widest column; a desktop window shows several side by side.
            val columnWidth = 480.dp * 0.86f
            val toggleFavorite: (FavoriteItem) -> Unit = { favorites.setFavorite(it, !favorites.isFavorite(it.key)) }
            DiscoverScreen(
                onBack = onExit,
                onOpenPlaylists = openPlaylists,
                onOpenList = { nav.sheet = it },
                onOpenArtists = { nav.artists = true },
                onOpenVod = { site, path -> openRoute(Route.Vod(site.name, path)) },
                isFavorite = favorites::isFavorite,
                onToggleFavorite = toggleFavorite,
                onOpenIptv = { entry, path -> openRoute(Route.Iptv(entry.listKey, path)) },
                onPlayAudio = { song, siblings -> network.playAudio(song, siblings) },
                loadSources = loadSources,
                bottomBar = { backdrop, onSearch, onPlaylists ->
                    DiscoverFloatingBar(backdrop = backdrop, onSearch = onSearch, onPlaylists = onPlaylists)
                },
                vodRows = {
                    vodShelfItem(
                        videoShelf, "videos", Res.string.discover_videos, unlocked, columnWidth,
                        favorites::isFavorite, toggleFavorite,
                        { site, path -> openRoute(Route.Vod(site.name, path)) },
                    )
                    vodShelfItem(
                        radioShelf, "radio", Res.string.discover_radio, unlocked, columnWidth,
                        favorites::isFavorite, toggleFavorite,
                        { site, path -> openRoute(Route.Vod(site.name, path)) },
                        { entry, path -> openRoute(Route.Iptv(entry.listKey, path)) },
                        { entry, provider, itemId ->
                            pageScope.launch {
                                val channels = try {
                                    provider.channels()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    emptyList()
                                }
                                val index = itemId.removePrefix("ch:").toIntOrNull() ?: -1
                                val queue = liveQueue(entry.name, channels, index)
                                if (queue == null) {
                                    onMessage(getString(Res.string.remote_play_failed))
                                } else {
                                    latestPlay(queue.first, queue.second)
                                }
                            }
                        },
                        { song, siblings -> network.playAudio(song, siblings) },
                        { nav.sheet = it },
                    )
                },
                vodOverlays = { backdrop ->
                    VodShelfPopups(videoShelf, unlocked, backdrop, storedSubscriptions, onMessage)
                    VodShelfPopups(radioShelf, unlocked, backdrop, storedSubscriptions, onMessage)
                },
            )
        }
    }
}
