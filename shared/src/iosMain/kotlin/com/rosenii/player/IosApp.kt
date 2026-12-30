package com.rosenii.player

import androidx.compose.runtime.rememberUpdatedState
import com.rosenii.player.ui.PrivateLock
import com.rosenii.player.ui.MusicHomeState
import androidx.compose.foundation.shape.CircleShape
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.Color
import com.rosenii.player.ui.pages.HiddenRow
import com.rosenii.player.ui.pages.HiddenPrivatePage
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.mediaPath
import com.rosenii.player.ui.ShellPager
import com.rosenii.player.ui.rememberShellTabs
import com.rosenii.player.ui.rememberShellMusicBar
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import com.rosenii.player.ui.ShellTopBar
import com.rosenii.player.ui.ShellNetworkActions
import com.rosenii.player.ui.ShellSearchOverlay
import com.rosenii.player.ui.ShellBottomBar
import com.rosenii.player.network.applySniffSettings
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayStatus
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.library.pickMediaFiles
import com.rosenii.player.library.pickPhotoVideos
import com.rosenii.player.library.pickSubscriptionFile
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.ui.pages.toDiscoverFavorite
import com.rosenii.player.ui.pages.toPluginSheet
import com.rosenii.player.ui.pages.DiscoverListScreen
import com.rosenii.player.ui.pages.AppHomeAction
import com.rosenii.player.ui.pages.ArtistDirectoryScreen
import com.rosenii.player.ui.pages.DiscoverCache
import com.rosenii.player.ui.pages.DiscoverScreen
import com.rosenii.player.ui.LocalMusicNetworkSearch
import com.rosenii.player.ui.MusicNetworkSearch
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.LiveSession
import com.rosenii.player.ui.pages.VodShelfPopups
import com.rosenii.player.ui.pages.vodShelfItem
import com.rosenii.player.ui.pages.VodShelfKind
import com.rosenii.player.ui.pages.rememberVodShelf
import com.rosenii.player.ui.DiscoverFloatingBar
import com.rosenii.player.ui.LocalDiscoverBarHost
import com.rosenii.player.ui.DiscoverBarTrack
import com.rosenii.player.ui.DiscoverBarHost
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.musicAudioSourceOf
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodSite
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.toggleId
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.ui.HomeSwitcherSheet
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.AiSearchHelpSheet
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.AppFloatingBar
import com.rosenii.player.ui.FloatingBarState
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.pinyinIndexLetter
import com.rosenii.player.ui.Destination
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.LocalMediaArtworkLoader
import com.rosenii.player.ui.LocalMediaImageLoader
import com.rosenii.player.ui.LocalMediaQualityBadge
import com.rosenii.player.ui.LocalMusicCache
import com.rosenii.player.ui.LocalPlayNext
import com.rosenii.player.ui.LocalScrubThumbnailSource
import com.rosenii.player.ui.LocalRemoteImageLoader
import com.rosenii.player.ui.LocalVideoDownloads
import com.rosenii.player.ui.ImageViewerRequest
import com.rosenii.player.ui.ImageViewerScreen
import com.rosenii.player.ui.ViewerImage
import com.rosenii.player.ui.IosScrubThumbnailSource
import com.rosenii.player.ui.LocalMusicHomeBar
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.KeepPagesBelowTransition
import com.rosenii.player.ui.rememberAppRouteStack
import com.rosenii.player.ui.rememberShellSearchState
import com.rosenii.player.ui.AdaptiveNavigation
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.SharedAppRouteHost
import com.rosenii.player.ui.ThemeMode
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.floatingBarLeft
import com.rosenii.player.ui.pages.PlaylistSearch
import com.rosenii.player.ui.pages.LocalSearchResults
import com.rosenii.player.ui.pages.LocalFavoriteArtwork
import com.rosenii.player.ui.pages.NetworkAddMenu
import com.rosenii.player.ui.pages.NetworkMoreMenu
import com.rosenii.player.ui.pages.NetworkSourceEditor
import com.rosenii.player.ui.pages.AboutScreen
import com.rosenii.player.ui.pages.DebugScreen
import com.rosenii.player.ui.pages.CacheDownloadsScreen
import com.rosenii.player.ui.pages.SubscriptionSearchResults
import com.rosenii.player.ui.pages.subscriptionSearchGroups
import com.rosenii.player.ui.pages.SourceStatus
import com.rosenii.player.ui.pages.NetworkKey
import com.rosenii.player.ui.pages.CommonAboutLibs
import com.rosenii.player.ui.pages.BrowsePage
import com.rosenii.player.ui.pages.HomePage
import com.rosenii.player.ui.pages.HomeSearchResults
import com.rosenii.player.ui.pages.LibraryScreenCore
import com.rosenii.player.ui.pages.LibraryMusicHost
import com.rosenii.player.ui.pages.MusicSiteBindSheet
import com.rosenii.player.ui.pages.SubscriptionOverlays
import com.rosenii.player.ui.sortedFor
import com.rosenii.player.ui.pages.GlassAppearanceScreen
import com.rosenii.player.ui.pages.ThirdPartyLicensesScreen
import com.rosenii.player.ui.pages.parseDependencyVersions
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSBundle
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * The player page expands and collapses like Android's, on a shorter curve: every frame redraws its glass layers, and
 * the default 500 ms felt slow on iOS.
 */
private val IosPlayerRouteTransition = NavTransitions.expansion(
    motion = NavMotion(
        commit = NavSettleSpec.Spring(stiffness = 500f),
        programmatic = NavSettleSpec.Tween(durationMillis = 340, easing = FastOutSlowInEasing),
    ),
)

/** What the About page shows: the bundle's version and the versions :shared was built with (generated into SharedBuildInfo). */
private fun bundleAppInfo(): AppInfo {
    val info = NSBundle.mainBundle.infoDictionary
    return AppInfo(
        versionName = info?.get("CFBundleShortVersionString") as? String ?: "-",
        buildNumber = info?.get("CFBundleVersion") as? String ?: "-",
        dependencyVersions = parseDependencyVersions(SharedBuildInfo.DEPENDENCY_VERSIONS),
    )
}

/** Writes the current Emby item's position back to the server, so Continue Watching and played state stay in sync. */
@Composable
private fun EmbyProgressReporter(state: IosAppState) {
    val playback = state.playback
    val track = playback.currentTrack
    LaunchedEffect(track?.id, track?.embySourceId, track?.embyItemId) {
        val activeTrack = track ?: return@LaunchedEffect
        val itemId = activeTrack.embyItemId ?: return@LaunchedEffect
        if (activeTrack.embySourceId <= 0L) return@LaunchedEffect
        val source = state.network.sources.firstOrNull { it.id == activeTrack.embySourceId } ?: return@LaunchedEffect
        val sessionId = "ios-${activeTrack.id.hashCode()}-${nowMs()}"
        var started = false
        var lastPosition = 0L
        try {
            while (isActive) {
                val current = playback.currentTrack
                if (current?.id != activeTrack.id) break
                val position = playback.positionMs.coerceAtLeast(0L)
                lastPosition = position
                val status = playback.status
                if (!started && status != PlayStatus.Loading && status != PlayStatus.Idle) {
                    runCatching { reportEmbyPlaying(source, itemId, position, sessionId) }
                    started = true
                } else if (started) {
                    runCatching {
                        reportEmbyProgress(source, itemId, position, status != PlayStatus.Playing, sessionId)
                    }
                }
                if (status == PlayStatus.Ended) {
                    if (started) runCatching { reportEmbyStopped(source, itemId, position, sessionId) }
                    started = false
                    break
                }
                delay(5_000L)
            }
        } finally {
            if (started) {
                withContext(NonCancellable) {
                    runCatching { reportEmbyStopped(source, itemId, lastPosition, sessionId) }
                }
            }
        }
    }
}

/**
 * The iOS app: theme, glass navigation shell, local library, player queue, network sources, settings and their
 * pushed pages. A single PlayerController lives as long as the composition, so audio keeps going across screens.
 */
@Composable
fun IosApp() {
    val store = rememberSettingsStore()
    val playback = rememberIosPlaybackManager()
    val collections = remember(store) { createIosCollections(store) }
    val routes = rememberAppRouteStack()
    val state = remember(store, playback, collections, routes) { IosAppState(store, playback, collections, routes) }
    val musicCatalog = remember(state) { com.rosenii.player.network.PluginMusicCatalogApi(state.network.musicClient) }
    androidx.compose.runtime.SideEffect { MusicCatalog.api = musicCatalog }
    val info = remember { bundleAppInfo() }
    val controller = com.rosenii.player.ui.rememberThemeController(state.themeMode)
    // The shared media-library state: scan on the background once the first frame is out (also after imports/deletes
    // and when the "filter short audio" setting changes).
    LaunchedEffect(state.mediaLibrary.generation, state.playbackSettings.filterShortAudio) {
        state.mediaLibrary.filterShortAudio = state.playbackSettings.filterShortAudio
        state.mediaLibrary.awaitStartup()
        state.mediaLibrary.load()
    }

    EmbyProgressReporter(state)
    // A live stream that drops or ends is reconnected a few times, cycling the channel's other sources (as on Android).
    LaunchedEffect(state.playback) {
        val jobScope = this
        var attempts = 0
        var channelKey = -1
        var retryJob: Job? = null
        fun retry() {
            val session = state.playback.currentTrack?.live ?: return
            val channel = session.channel ?: return
            if (session.index != channelKey) {
                channelKey = session.index
                attempts = 0
            }
            if (retryJob?.isActive == true || attempts >= 6) return
            attempts++
            val round = attempts
            retryJob = jobScope.launch {
                delay(minOf(2_000L * round, 8_000L))
                val now = state.playback.currentTrack?.live ?: return@launch
                if (now.index != session.index) return@launch
                val next = if (channel.urls.size > 1) (now.sourceIndex + 1) % channel.urls.size else now.sourceIndex
                val url = channel.urls.getOrNull(next) ?: return@launch
                state.toast = IosToast(getString(Res.string.live_retrying, round, 6))
                val updated = now.copy(sourceIndex = next)
                val track = state.playback.currentTrack?.copy(url = url, id = url, live = updated) ?: return@launch
                state.playback.playMode = com.rosenii.player.player.QueueMode.Sequential
                state.playback.playTrack(track, 0L)
            }
        }
        try {
            while (isActive) {
                delay(500L)
                if (state.playback.currentTrack?.live == null) {
                    attempts = 0
                    continue
                }
                when (state.playback.status) {
                    PlayStatus.Playing -> attempts = 0
                    PlayStatus.Failed, PlayStatus.Ended -> retry()
                    else -> Unit
                }
            }
        } finally {
            retryJob?.cancel()
        }
    }

    // Video stops in background unless the user enabled background playback; coming back re-scans Files imports.
    DisposableEffect(playback) {
        val center = NSNotificationCenter.defaultCenter
        val background = center.addObserverForName(
            UIApplicationDidEnterBackgroundNotification,
            null,
            NSOperationQueue.mainQueue,
        ) { _ ->
            val track = playback.currentTrack
            if (track?.isVideo == true && !state.audioOnly && !state.playbackSettings.backgroundPlayback) {
                playback.pause()
            }
        }
        val active = center.addObserverForName(
            UIApplicationDidBecomeActiveNotification,
            null,
            NSOperationQueue.mainQueue,
        ) { _ -> state.reloadLibrary() }
        onDispose {
            center.removeObserver(background)
            center.removeObserver(active)
        }
    }
    // "Listen only" belongs to one video on Android; a new queue item returns to the picture.
    LaunchedEffect(playback.currentTrack?.id) {
        if (state.audioOnly) state.audioOnly = false
    }

    val backStack = routes.backStack
    val openRoute: (Route) -> Unit = routes::open
    // What the picture viewer shows; set right before Route.ImageViewer is pushed.
    var imageViewerRequest by remember { mutableStateOf<ImageViewerRequest?>(null) }
    val openImageViewer: (List<ViewerImage>, Int) -> Unit = { images, index ->
        if (images.isNotEmpty()) {
            imageViewerRequest = ImageViewerRequest(images, index)
            openRoute(Route.ImageViewer)
        }
    }
    val musicNetworkSearch = remember(state, state.boundSiteKeys) {
        MusicNetworkSearch(
            boundKeys = state.boundSiteKeys,
            setBound = state::updateBoundSites,
            resolveSites = { state.boundSites() },
            providerFor = { entry ->
                VodProvider(IosSourcePlatform, entry.site, entry.spider, VodLabels("最新", "导演", "演员", "地区"))
            },
            play = { _, _ -> },
            playNext = { },
            playAudio = { song, siblings ->
                val list = siblings.ifEmpty { listOf(song) }
                val tracks = list.map { state.audioSongTrack(it.source, it) }
                val index = list.indexOfFirst { it === song }.coerceAtLeast(0)
                state.playQueue(tracks, index)
                openRoute(Route.Player)
            },
            playNextAudio = { song -> state.playback.playNext(listOf(state.audioSongTrack(song.source, song))) },
            playAllAudio = { songs, _ ->
                val tracks = songs.map { state.audioSongTrack(it.source, it) }
                state.playQueue(tracks, 0, restart = true)
                openRoute(Route.Player)
            },
            queueAllAudio = { songs ->
                val tracks = songs.map { state.audioSongTrack(it.source, it) }
                state.playQueue(tracks, 0, restart = true)
            },
        )
    }

    val discoverBarHost = remember(state) {
        DiscoverBarHost(
            track = {
                val track = state.playback.currentTrack
                if (track == null || state.playback.status == PlayStatus.Idle) {
                    null
                } else {
                    DiscoverBarTrack(
                        title = track.title,
                        artist = track.artist,
                        coverUri = track.iosCoverUri,
                        playing = state.playback.status == PlayStatus.Playing,
                        positionMs = state.playback.positionMs,
                        mediaUri = track.url,
                    )
                }
            },
            lyrics = { shown ->
                // The player's own loading and session cache; a video that shows its picture has no lyrics here.
                state.playback.currentTrack?.takeIf { shown != null }?.let {
                    rememberIosLyrics(state, it, enabled = !it.isVideo || state.audioOnly)
                }
            },
            onHome = routes::returnToMusicHome,
            onOpenPlayer = { openRoute(Route.Player) },
            onPlayPause = { state.playback.toggle() },
        )
    }

    SideEffect { IosMediaArtworkLoader.version = state.songMetaVersion }

    CompositionLocalProvider(
        com.rosenii.player.ui.pages.LocalOpenBackup provides { openRoute(Route.Backup) },
        LocalMediaArtworkLoader provides IosMediaArtworkLoader,
        LocalMediaImageLoader provides IosMediaImageLoader,
        LocalVideoDownloads provides IosVideoDownloads,
        LocalMusicCache provides IosMusicCache,
        LocalScrubThumbnailSource provides IosScrubThumbnailSource,
        LocalMusicNetworkSearch provides musicNetworkSearch,
        LocalDiscoverBarHost provides discoverBarHost,
        LocalRemoteImageLoader provides IosRemoteImageLoader,
        LocalFavoriteArtwork provides IosFavoriteArtwork,
        LocalMediaQualityBadge provides { entry, onClick, modifier ->
            IosAudioQualityBadge(entry, onClick, modifier)
        },
        LocalPlayNext provides { entry ->
            state.playback.playNext(listOf(entry.toIosTrack()))
        },
        LocalProUnlocked provides state.proUnlocked,
    ) {
    MiuixTheme(controller = controller) {
        // Sniffing rules and ad hosts of the subscriptions.
        LaunchedEffect(state.network.subscriptions.entries) { applySniffSettings(state.network.subscriptions.entries) }
        // Leaving a video pauses it; a streamed video is also stopped and unloaded, so it cannot keep buffering /
        // playing in the background once the video page is closed (same rule as Android's stopVideoOnExit).
        val stopVideoOnExit: () -> Unit = {
            val c = state.playback
            val track = c.currentTrack
            if (track?.isVideo == true) {
                c.pause()
                val streamed = track.localPath == null && !track.url.startsWith("file:", ignoreCase = true)
                if (streamed) {
                    c.stop()
                    c.clearQueue()
                }
            }
        }
        val popRoute: () -> Unit = {
            if (backStack.lastOrNull() is Route.Player) stopVideoOnExit()
            routes.pop()
        }
        val browseNavigation = IosBrowseNavigation(
            open = openRoute,
            pop = popRoute,
            openOrReturn = routes::openOrReturn,
            openPlayer = { openRoute(Route.Player) },
        )
        val openFailed = stringResource(Res.string.remote_play_failed)
        val discoverFailed = stringResource(Res.string.discover_failed)
        val discoverAlbumMissing = stringResource(Res.string.discover_album_missing)
        val sourceMissing = stringResource(Res.string.favorite_source_missing)
        val proLocked = stringResource(Res.string.pro_locked_toast)
        val homeSetToast = stringResource(Res.string.home_page_set_toast)
        val homeUnsetToast = stringResource(Res.string.home_page_unset_toast)
        val favoriteScope = rememberCoroutineScope()
        // The same destinations as Android's openFavorite: local files/folders, Emby/VOD titles, sites,
        // IPTV lists, Discover pages, music-source songs and remote files all go through this one place.
        fun openFavorite(item: FavoriteItem) {
            when (item.kind) {
                FavoriteKind.LocalMedia -> {
                    val media = state.library.firstOrNull { it.uri == item.target }
                    if (media != null) {
                        state.open(media)
                        openRoute(Route.Player)
                    } else {
                        state.toast = IosToast(sourceMissing)
                    }
                }
                FavoriteKind.LocalFolder -> openRoute(Route.Library(LibraryKind.Folders, item.target))
                FavoriteKind.NetworkSong -> if (!state.proUnlocked) {
                    state.toast = IosToast(proLocked)
                } else {
                    val track = state.networkFavoriteTrack(item)
                    if (track != null) {
                        state.playQueue(listOf(track), 0)
                        openRoute(Route.Player)
                    } else {
                        state.toast = IosToast(sourceMissing)
                    }
                }
                FavoriteKind.DiscoverSheet, FavoriteKind.DiscoverArtist -> if (!state.proUnlocked) {
                    state.toast = IosToast(proLocked)
                } else {
                    val source = AudioSources.list(state.network.subscriptions.entries)
                        .firstOrNull { it.key == item.siteKey }
                    if (source == null) {
                        state.toast = IosToast(sourceMissing)
                    } else {
                        val sheet = item.toPluginSheet(source)
                        DiscoverCache.open(sheet)
                        openRoute(Route.DiscoverList(source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum))
                    }
                }
                FavoriteKind.VodSite -> if (!state.proUnlocked) {
                    state.toast = IosToast(proLocked)
                } else if (VodAggregate.sites(state.network.subscriptions.entries).none { it.name == item.target }) {
                    state.toast = IosToast(sourceMissing)
                } else {
                    openRoute(Route.Vod(item.target, ""))
                }
                FavoriteKind.VodLive -> if (!state.proUnlocked) {
                    state.toast = IosToast(proLocked)
                } else {
                    val entry = VodAggregate.lives(state.network.subscriptions.entries)
                        .firstOrNull { it.live.url == item.target && it.name == item.name }
                    if (entry == null) {
                        state.toast = IosToast(sourceMissing)
                    } else {
                        openRoute(Route.Iptv("${entry.name}|${entry.live.url}", ""))
                    }
                }
                FavoriteKind.VodTitle -> if (!state.proUnlocked) {
                    state.toast = IosToast(proLocked)
                } else if (VodAggregate.sites(state.network.subscriptions.entries).none { it.name == item.siteKey }) {
                    state.toast = IosToast(sourceMissing)
                } else {
                    openRoute(Route.Vod(item.siteKey, item.target))
                }
                FavoriteKind.EmbyTitle -> {
                    val source = state.network.sources.firstOrNull {
                        it.id == item.sourceId && it.type == IosNetworkType.Emby
                    }
                    if (source == null) {
                        state.toast = IosToast(sourceMissing)
                    } else {
                        openRoute(Route.EmbyDetail(item.sourceId, item.target))
                    }
                }
                FavoriteKind.RemoteFolder -> {
                    val source = state.network.sources.firstOrNull { it.id == item.sourceId }
                    if (source == null) {
                        state.toast = IosToast(sourceMissing)
                    } else {
                        openRoute(Route.Remote(source.id, item.target))
                    }
                }
                FavoriteKind.RemoteFile -> {
                    val source = state.network.sources.firstOrNull { it.id == item.sourceId }
                    if (source == null) {
                        state.toast = IosToast(sourceMissing)
                    } else {
                        favoriteScope.launch {
                            val track = try {
                                iosRemoteFavoriteTrack(source, item)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            if (track != null) {
                                state.playQueue(listOf(track), 0)
                                openRoute(Route.Player)
                            } else {
                                state.toast = IosToast(openFailed)
                            }
                        }
                    }
                }
            }
        }
        // 设为应用首页 from an Emby source's home page: only one Emby source is the Home at a time.
        fun toggleEmbyHome(sourceId: Long) {
            if (state.activeHome == LibraryKind.Emby && state.homeEmbySource != sourceId) {
                state.updateHomeEmbySource(sourceId)
                state.toast = IosToast(homeSetToast)
            } else if (!state.proUnlocked && state.activeHome != LibraryKind.Emby) {
                state.toast = IosToast(proLocked)
            } else {
                if (state.activeHome != LibraryKind.Emby) state.updateHomeEmbySource(sourceId)
                state.toggleHomePage(LibraryKind.Emby)
                state.toast = IosToast(if (state.activeHome == LibraryKind.Emby) homeSetToast else homeUnsetToast)
            }
        }
        fun toggleHome(kind: LibraryKind) {
            if (!state.proUnlocked && state.activeHome != kind) {
                state.toast = IosToast(proLocked)
            } else {
                state.toggleHomePage(kind)
                state.toast = IosToast(if (state.activeHome == kind) homeSetToast else homeUnsetToast)
            }
        }
        val external = IosExternalOpen.pending
        LaunchedEffect(external) {
            val request = external ?: return@LaunchedEffect
            IosExternalOpen.consume()
            val first = request.items.firstOrNull() ?: return@LaunchedEffect
            val url = NSURL.URLWithString(first.uri) ?: return@LaunchedEffect
            if (url.scheme == "file") {
                val scoped = url.startAccessingSecurityScopedResource()
                val imported = MediaStorage.importFile(url, move = false)
                if (scoped) url.stopAccessingSecurityScopedResource()
                if (imported) {
                    state.reloadLibrary()
                    val name = url.lastPathComponent
                    state.library.firstOrNull { it.fileName == name }?.let { media ->
                        state.open(media)
                        openRoute(Route.Player)
                    }
                } else {
                    state.toast = IosToast(openFailed)
                }
            } else if (url.scheme == "http" || url.scheme == "https") {
                val name = url.lastPathComponent?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Stream"
                state.playStream(first.uri, first.title ?: name, isVideo = first.mime?.startsWith("video", ignoreCase = true) == true)
                openRoute(Route.Player)
            }
        }

        val authReason = stringResource(Res.string.private_auth_subtitle)
        val authUnavailable = stringResource(Res.string.private_auth_unavailable)
        var authenticating by remember { mutableStateOf(false) }
        var privateLocked by remember { mutableStateOf(false) }
        var promptOnReturn by remember { mutableStateOf(false) }
        // Verified: unlock the space that is already open, or open it.
        val verifyPrivate: () -> Unit = {
            if (!authenticating) {
                authenticating = true
                authenticateOwner(authReason) { result ->
                    authenticating = false
                    when (result) {
                        IosAuthResult.Success -> if (privateLocked) privateLocked = false else openRoute(Route.Private())
                        IosAuthResult.Cancelled -> Unit
                        IosAuthResult.Unavailable -> state.toast = IosToast(authUnavailable)
                    }
                }
            }
        }
        val openPrivate: () -> Unit = {
            if (Route.Private() !in backStack) verifyPrivate()
        }
        val verifyNow by rememberUpdatedState(verifyPrivate)
        // The private space locks again whenever the app leaves the foreground: it stays where it was, covered.
        DisposableEffect(backStack) {
            val center = NSNotificationCenter.defaultCenter
            val lock = center.addObserverForName(
                UIApplicationDidEnterBackgroundNotification,
                null,
                NSOperationQueue.mainQueue,
            ) { _ ->
                if (backStack.any { it is Route.Private }) {
                    privateLocked = true
                    promptOnReturn = true
                    if (state.playback.currentTrack?.isVideo == true) state.playback.pause()
                }
            }
            val active = center.addObserverForName(
                UIApplicationDidBecomeActiveNotification,
                null,
                NSOperationQueue.mainQueue,
            ) { _ ->
                if (promptOnReturn) {
                    promptOnReturn = false
                    verifyNow()
                }
            }
            onDispose {
                center.removeObserver(lock)
                center.removeObserver(active)
            }
        }
        val privateLock = if (privateLocked && backStack.any { it is Route.Private }) {
            PrivateLock(
                canBlur = backStack.lastOrNull() !is Route.Player,
                onUnlock = verifyPrivate,
                onExit = {
                    val index = backStack.indexOfFirst { it is Route.Private }
                    if (index >= 0) while (backStack.size > index) backStack.removeAt(backStack.lastIndex)
                    privateLocked = false
                },
            )
        } else {
            null
        }

        // Overflow sheets of a media row are hosted above the whole navigation stack, so they also work on pushed pages.
        var actionTarget by remember { mutableStateOf<MediaEntry?>(null) }
        var playlistTarget by remember { mutableStateOf<MediaEntry?>(null) }
        var deleteTarget by remember { mutableStateOf<MediaEntry?>(null) }
        val rootBackdrop = rememberLayerBackdrop()

        SharedAppRouteHost(
            backStack = backStack,
            onBack = popRoute,
            lock = privateLock,
            modifier = Modifier.layerBackdrop(rootBackdrop),
            // iOS already rounds the window; clipping to a second system radius left black strips at the edges.
            cornerClipRadius = 0.dp,
            overlays = {
                IosMediaManageDialog(
                    state = state,
                    target = actionTarget,
                    backdrop = rootBackdrop,
                    onDismiss = { actionTarget = null },
                    onAddToPlaylist = { playlistTarget = it },
                    onDelete = { deleteTarget = it },
                )
                IosAddToPlaylist(
                    state = state,
                    song = playlistTarget?.let {
                        state.collections.localFavoriteItem(it.fileName, it.title, it.isVideo)
                    },
                    backdrop = rootBackdrop,
                    onDismiss = { playlistTarget = null },
                )
                MediaDeleteSheet(
                    target = deleteTarget,
                    backdrop = rootBackdrop,
                    onDismiss = { deleteTarget = null },
                    onConfirm = { media ->
                        deleteTarget = null
                        state.deleteMedia(media)
                    },
                )
                IosToastHost(state)
            },
        ) {
                    entry<Route.Main> {
                        IosMainShell(
                            state = state,
                            versionName = info.versionName,
                            onOpenPro = { openRoute(Route.ProConfig) },
                            onOpenGestureSettings = { openRoute(Route.PlayerGestures) },
                            onOpenGlassAppearance = { openRoute(Route.GlassAppearance) },
                            onOpenAbout = { openRoute(Route.About) },
                            onOpenDebug = { openRoute(Route.Debug) },
                            onOpenMpvConfig = { openRoute(Route.MpvConfig) },
                            onOpenPlayer = { openRoute(Route.Player) },
                            onToggleHome = { toggleHome(it) },
                            aggregateHome = { bottomPadding -> IosAggregateHome(state, browseNavigation, bottomPadding) },
                            embyHome = { bottomPadding ->
                                val embySources = state.network.sources.filter { it.type == IosNetworkType.Emby }
                                val source = embySources.firstOrNull { it.id == state.homeEmbySource }
                                    ?: embySources.firstOrNull()
                                if (source != null) {
                                    IosEmbyPage(
                                        state,
                                        source,
                                        "",
                                        browseNavigation,
                                        embedded = true,
                                        bottomPadding = bottomPadding,
                                        appHome = AppHomeAction(
                                            isAppHome = state.activeHome == LibraryKind.Emby &&
                                                state.homeEmbySource == source.id,
                                            onToggle = { toggleEmbyHome(source.id) },
                                        ),
                                    )
                                } else {
                                    Box(modifier = Modifier.fillMaxSize().padding(bottom = bottomPadding), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = stringResource(Res.string.settings_custom_home_no_emby),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                            },
                            onOpenVodTitle = { site, itemId -> openRoute(Route.Vod(site, itemId)) },
                            onOpenEmbyTitle = { sourceId, itemId -> openRoute(Route.EmbyDetail(sourceId, itemId)) },
                            onOpenFavorite = { openFavorite(it) },
                            onOpenFavorites = { openRoute(Route.Favorites(0)) },
                            onOpenHistory = { openRoute(Route.ListenHistory(0)) },
                            onOpenPlaylists = { openRoute(Route.Playlists) },
                            onOpenDiscover = { openRoute(Route.Discover) },
                            onOpenImages = { openRoute(Route.Images) },
                            onOpenCacheDownloads = { openRoute(Route.CacheDownloads()) },
                            onOpenImage = openImageViewer,
                            onOpenLibrary = { kind -> openRoute(Route.Library(kind)) },
                            onOpenLibraryFolder = { kind, folder -> openRoute(Route.Library(kind, folder)) },
                            onOpenRemote = { source -> openRoute(Route.Remote(source.id, "")) },
                            onOpenVodSite = { site ->
                                // Sites of the same name in two subscriptions are told apart by a suffix.
                                val name = VodAggregate.sites(state.network.subscriptions.entries)
                                    .firstOrNull { it.site == site }?.name ?: site.name
                                openRoute(Route.Vod(name, ""))
                            },
                            onOpenLive = { live -> openRoute(Route.Iptv("${live.name}|${live.url}", "")) },
                            onMore = { actionTarget = it },
                            onOpenPrivate = openPrivate,
                        )
                    }
                    entry<Route.Private>(transition = NavTransitions.Expansion) {
                        val folders = state.hidden.folders.sorted().map { folder ->
                            HiddenRow(folder, folder.substringAfterLast('/'), folder, isFolder = true)
                        }
                        // Files inside a hidden folder are reached through the folder's row.
                        val files = state.privateMedia.mapNotNull { media ->
                            val path = mediaPath(media.folderPath, media.fileName)
                            if (path in state.hidden.files) HiddenRow(path, media.title, media.fileName, isFolder = false) else null
                        }
                        val photos = remember(state.hiddenPhotos) {
                            if (state.hiddenPhotos.isEmpty()) {
                                emptyList()
                            } else {
                                IosPhotos.loadImages().filter { it.uri in state.hiddenPhotos }.map {
                                    HiddenRow(it.uri, it.title, it.fileName, isFolder = false)
                                }
                            }
                        }
                        HiddenPrivatePage(
                            rows = folders + files + photos,
                            onOpen = { row ->
                                if (row.key.startsWith("ph://")) {
                                    imageViewerRequest = ImageViewerRequest(listOf(ViewerImage(row.title, row.key)), 0)
                                    openRoute(Route.ImageViewer)
                                } else {
                                    val queue = state.privateMedia.filter { media ->
                                        if (row.isFolder) {
                                            media.folderPath == row.key || media.folderPath.startsWith("${row.key}/")
                                        } else {
                                            // The other private files of the same type make up the queue.
                                            mediaPath(media.folderPath, media.fileName) in state.hidden.files &&
                                                LocalMediaTypes.isVideo(media.fileName) == LocalMediaTypes.isVideo(row.key.substringAfterLast('/'))
                                        }
                                    }
                                    val tapped = if (row.isFolder) null else queue.firstOrNull {
                                        mediaPath(it.folderPath, it.fileName) == row.key
                                    }
                                    (tapped ?: queue.firstOrNull())?.let {
                                        state.play(it, queue)
                                        openRoute(Route.Player)
                                    }
                                }
                            },
                            onRestore = { row ->
                                when {
                                    row.key.startsWith("ph://") -> state.setPhotoHidden(row.key, false)
                                    row.isFolder -> state.unhideFolder(row.key)
                                    else -> state.unhideFile(row.key)
                                }
                            },
                            onBack = popRoute,
                        )
                    }
                    entry<Route.Player>(transition = IosPlayerRouteTransition) {
                        DisposableEffect(Unit) {
                            onDispose {
                                // System back pops the route without popRoute; a page opened on top of the player
                                // disposes this entry too and must not stop the video.
                                if (Route.Player !in backStack) {
                                    stopVideoOnExit()
                                } else if (state.playback.currentTrack?.isVideo == true) {
                                    state.playback.pause()
                                }
                            }
                        }
                        // Bottom sheets are shown by a Scaffold; without one the player's buttons seem dead.
                        // Transparent: the page below shows through while the player is dragged down.
                        // A video shrinks back as a plain black page: its native view does not follow the transition,
                        // and a streamed one is already unloaded at this point.
                        if (Route.Player !in backStack && state.playback.currentTrack?.isVideo != false) {
                            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                        } else {
                            Scaffold(containerColor = Color.Transparent) { _ ->
                                IosPlayerScreen(
                                    state = state,
                                    onBack = popRoute,
                                    leaving = Route.Player !in backStack,
                                    onOpenArtist = { route ->
                                        val source = AudioSources.list(state.network.subscriptions.entries)
                                            .firstOrNull { it.key == route.sourceKey }
                                        if (source == null) {
                                            state.toast = IosToast(discoverFailed)
                                        } else {
                                            DiscoverCache.open(MusicCatalog.namedArtistSheet(source, route.id))
                                            openRoute(route)
                                        }
                                    },
                                    onOpenAlbum = { album, artist ->
                                        val siteKey = state.playback.currentTrack?.pluginSiteKey
                                        val source = siteKey?.let {
                                            musicAudioSourceOf(it, AudioSources.list(state.network.subscriptions.entries))
                                        }
                                        if (source == null) {
                                            state.toast = IosToast(discoverFailed)
                                        } else {
                                            favoriteScope.launch {
                                                val sheet = try {
                                                    MusicCatalog.albumSheet(source, album, artist)
                                                } catch (e: kotlinx.coroutines.CancellationException) {
                                                    throw e
                                                } catch (_: Exception) {
                                                    null
                                                }
                                                if (sheet == null) {
                                                    state.toast = IosToast(discoverAlbumMissing)
                                                } else {
                                                    DiscoverCache.open(sheet)
                                                    openRoute(
                                                        Route.DiscoverList(
                                                            source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                    entry<Route.Library>(transition = NavTransitions.Expansion) { route ->
                        if (route.kind == LibraryKind.Images) {
                            IosImagesScreen(
                                state = state,
                                embedded = false,
                                bottomPadding = 0.dp,
                                onBack = popRoute,
                                onOpenImage = openImageViewer,
                            )
                            return@entry
                        }
                        IosLibraryContent(
                            state = state,
                            kind = route.kind,
                            folderPath = route.folderPath,
                            embedded = false,
                            bottomPadding = 0.dp,
                            showSearchButton = true,
                            onOpenSearch = null,
                            onBack = popRoute,
                            onOpenFolder = { folder -> openRoute(Route.Library(route.kind, folder)) },
                            onOpenPlayer = { openRoute(Route.Player) },
                            onOpenFavorites = { openRoute(Route.Favorites(0)) },
                            onOpenHistory = { openRoute(Route.ListenHistory(0)) },
                            onOpenPlaylists = { openRoute(Route.Playlists) },
                            onOpenDiscover = { openRoute(Route.Discover) },
                            onToggleHome = if (route.folderPath == null && route.kind in IosSettingsCapabilities.homeKinds) {
                                { toggleHome(route.kind) }
                            } else {
                                null
                            },
                        )
                    }
                    entry<Route.Images>(transition = NavTransitions.Expansion) {
                        IosImagesScreen(
                            state = state,
                            embedded = false,
                            bottomPadding = 0.dp,
                            onBack = popRoute,
                            onOpenImage = openImageViewer,
                        )
                    }
                    entry<Route.ImageViewer>(transition = NavTransitions.Expansion) {
                        imageViewerRequest?.let { ImageViewerScreen(it, onBack = popRoute) }
                    }
                    entry<Route.CacheDownloads>(transition = NavTransitions.Expansion) { route ->
                        // Retries of files need their source's login, also after a restart.
                        IosVideoDownloads.sourceById = { id -> state.network.sources.firstOrNull { it.id == id } }
                        CacheDownloadsScreen(
                            onPlayAudio = { uri, title ->
                                state.playStream(uri, title, isVideo = false)
                                openRoute(Route.Player)
                            },
                            onOpenFile = { uri, _ -> shareDownloadedFile(uri) },
                            initialTab = route.tab,
                            onBack = popRoute,
                            onPlayDownload = { uri, title ->
                                state.playStream(uri, title, isVideo = true)
                                openRoute(Route.Player)
                            },
                            onPlayCached = { song ->
                                song.streamUrl?.let { url ->
                                    state.playStream(url, song.title, isVideo = false)
                                    openRoute(Route.Player)
                                }
                            },
                        )
                    }
                    entry<Route.GlassAppearance> { GlassAppearanceScreen(onBack = popRoute) }
                    entry<Route.PlayerGestures> {
                        var gestures by remember { mutableStateOf(com.rosenii.player.ui.GestureSettings.read(state.store)) }
                        com.rosenii.player.ui.pages.GestureSettingsScreen(
                            settings = gestures,
                            onChange = {
                                gestures = it
                                com.rosenii.player.ui.GestureSettings.write(state.store, it)
                            },
                            onBack = popRoute,
                        )
                    }
                    entry<Route.Backup> {
                        val platform = remember { IosBackupPlatform() }
                        com.rosenii.player.ui.pages.BackupScreen(platform, onBack = popRoute)
                    }
                    entry<Route.MpvConfig> {
                        com.rosenii.player.ui.pages.MpvConfigScreen(onBack = popRoute)
                    }
                    entry<Route.Debug> {
                        val copied = stringResource(Res.string.debug_copied)
                        DebugScreen(
                            onBack = popRoute,
                            onCopy = { text ->
                                platform.UIKit.UIPasteboard.generalPasteboard.string = text
                                state.toast = IosToast(copied)
                            },
                        )
                    }
                    entry<Route.ProConfig> {
                        IosProScreen(
                            settings = state.misc,
                            onChange = state::updateMisc,
                            onBack = popRoute,
                        )
                    }
                    entry<Route.About> {
                        AboutScreen(
                            info = info,
                            onBack = popRoute,
                            onOpenThirdParty = { openRoute(Route.ThirdPartyLicenses) },
                        )
                    }
                    entry<Route.ThirdPartyLicenses> {
                        ThirdPartyLicensesScreen(libs = CommonAboutLibs, versions = info.dependencyVersions, onBack = popRoute)
                    }
                    entry<Route.Favorites>(transition = NavTransitions.Expansion) {
                        IosFavoritesScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlayer = { openRoute(Route.Player) },
                            onOpenFavorite = { openFavorite(it) },
                        )
                    }
                    entry<Route.ListenHistory>(transition = NavTransitions.Expansion) {
                        IosHistoryScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlayer = { openRoute(Route.Player) },
                        )
                    }
                    entry<Route.Discover>(transition = NavTransitions.Expansion) {
                        val platform = IosSourcePlatform
                        val message: (String) -> Unit = { state.toast = IosToast(it) }
                        val subscriptions: suspend () -> List<com.rosenii.player.network.Subscription> = {
                            state.network.subscriptions.entries
                        }
                        val videoShelf = rememberVodShelf(
                            VodShelfKind.Videos,
                            state.proUnlocked,
                            remember(state) { IosShelfBinding(state.store, VodShelfKind.Videos.prefsName) },
                            platform,
                            subscriptions,
                            message,
                        )
                        val radioShelf = rememberVodShelf(
                            VodShelfKind.Radio,
                            state.proUnlocked,
                            remember(state) { IosShelfBinding(state.store, VodShelfKind.Radio.prefsName) },
                            platform,
                            subscriptions,
                            message,
                        )
                        val screenWidth = with(LocalDensity.current) {
                            LocalWindowInfo.current.containerSize.width.toDp()
                        }
                        val base = minOf(screenWidth, 480.dp)
                        val openList: (PluginSheet) -> Unit = { sheet ->
                            DiscoverCache.open(sheet)
                            openRoute(Route.DiscoverList(sheet.source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum))
                        }
                        val playShelfAudio: (com.rosenii.player.network.AudioSong, List<com.rosenii.player.network.AudioSong>) -> Unit = { song, siblings ->
                            val list = siblings.ifEmpty { listOf(song) }
                            val tracks = list.map { state.audioSongTrack(it.source, it) }
                            val index = list.indexOfFirst { it === song }.coerceAtLeast(0)
                            state.playQueue(tracks, index)
                            openRoute(Route.Player)
                        }
                        DiscoverScreen(
                            onBack = popRoute,
                            onOpenPlaylists = { openRoute(Route.Playlists) },
                            onOpenArtists = { openRoute(Route.DiscoverArtists) },
                            onOpenList = openList,
                            onOpenVod = { site, path -> openRoute(Route.Vod(site.name, path)) },
                            isFavorite = { state.collections.isFavoriteKey(it) },
                            onToggleFavorite = { item -> state.collections.setItem(item, !state.collections.isFavoriteKey(item.key)) },
                            onOpenIptv = { entry, path -> openRoute(Route.Iptv("${entry.name}|${entry.live.url}", path)) },
                            onPlayAudio = playShelfAudio,
                            loadSources = { AudioSources.list(state.network.subscriptions.entries) },
                            bottomBar = { backdrop, onSearch, onPlaylists ->
                                DiscoverFloatingBar(backdrop = backdrop, onSearch = onSearch, onPlaylists = onPlaylists)
                            },
                            vodRows = {
                                vodShelfItem(
                                    videoShelf, "videos", com.rosenii.player.resources.Res.string.discover_videos, state.proUnlocked,
                                    base * 0.86f,
                                    { state.collections.isFavoriteKey(it) },
                                    { item -> state.collections.setItem(item, !state.collections.isFavoriteKey(item.key)) },
                                    { site, path -> openRoute(Route.Vod(site.name, path)) },
                                )
                                vodShelfItem(
                                    radioShelf, "radio", com.rosenii.player.resources.Res.string.discover_radio, state.proUnlocked,
                                    base * 0.86f,
                                    { state.collections.isFavoriteKey(it) },
                                    { item -> state.collections.setItem(item, !state.collections.isFavoriteKey(item.key)) },
                                    { site, path -> openRoute(Route.Vod(site.name, path)) },
                                    { entry, path -> openRoute(Route.Iptv("${entry.name}|${entry.live.url}", path)) },
                                    { listEntry, provider, itemId ->
                                        if (!state.proUnlocked) {
                                            state.toast = IosToast(proLocked)
                                        } else {
                                            favoriteScope.launch {
                                                val channels = try {
                                                    provider.channels()
                                                } catch (e: kotlinx.coroutines.CancellationException) {
                                                    throw e
                                                } catch (_: Exception) {
                                                    emptyList()
                                                }
                                                val index = itemId.removePrefix("ch:").toIntOrNull() ?: -1
                                                if (index !in channels.indices || channels[index].urls.none { it.isNotBlank() }) {
                                                    state.toast = IosToast(openFailed)
                                                } else {
                                                    val session = LiveSession(listEntry.name, channels, index)
                                                    val tracks = channels.mapIndexedNotNull { i, channel ->
                                                        channel.urls.firstOrNull { it.isNotBlank() }?.let { url ->
                                                            remoteIosTrack(url, channel.name, isVideo = true)
                                                                .copy(live = session.copy(index = i, sourceIndex = 0))
                                                        }
                                                    }
                                                    val start = tracks.indexOfFirst { it.live?.index == index }.coerceAtLeast(0)
                                                    state.playQueue(tracks, start)
                                                    openRoute(Route.Player)
                                                }
                                            }
                                        }
                                    },
                                    playShelfAudio,
                                    openList,
                                )
                            },
                            vodOverlays = { backdrop ->
                                VodShelfPopups(videoShelf, state.proUnlocked, backdrop, subscriptions, message)
                                VodShelfPopups(radioShelf, state.proUnlocked, backdrop, subscriptions, message)
                            },
                        )
                    }
                    entry<Route.DiscoverArtists>(transition = NavTransitions.Expansion) {
                        ArtistDirectoryScreen(
                            onBack = popRoute,
                            onOpenArtist = { sheet ->
                                DiscoverCache.open(sheet)
                                openRoute(Route.DiscoverList(sheet.source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum))
                            },
                            loadSources = { AudioSources.list(state.network.subscriptions.entries) },
                            bottomBar = { backdrop, onSearch ->
                                DiscoverFloatingBar(backdrop = backdrop, onSearch = onSearch)
                            },
                        )
                    }
                    entry<Route.DiscoverList>(transition = NavTransitions.Expansion) { route ->
                        DiscoverListScreen(
                            sheet = DiscoverCache.opened(route.sourceKey, route.topList, route.id, route.artist, route.album),
                            recoverSheet = {
                                val source = AudioSources.list(state.network.subscriptions.entries)
                                    .firstOrNull { it.key == route.sourceKey } ?: return@DiscoverListScreen null
                                if (route.artist) {
                                    MusicCatalog.namedArtistSheet(source, route.id)
                                } else if (route.topList) {
                                    MusicCatalog.topLists(source)?.firstOrNull { it.id == route.id }
                                } else {
                                    MusicCatalog.recommendSheets(source)?.firstOrNull { it.id == route.id }
                                }
                            },
                            onBack = popRoute,
                            isFavorite = { shown -> state.collections.isFavoriteKey(shown.toDiscoverFavorite().key) },
                            onSetFavorite = { shown, favorite -> state.collections.setItem(shown.toDiscoverFavorite(), favorite) },
                            onMessage = { state.toast = IosToast(it) },
                            bottomBar = { backdrop, onSearch, search ->
                                DiscoverFloatingBar(backdrop = backdrop, onSearch = onSearch, inlineSearch = search)
                            },
                        )
                    }
                    entry<Route.Playlists>(transition = NavTransitions.Expansion) {
                        IosPlaylistsScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlaylist = { openRoute(Route.PlaylistDetail(it)) },
                            onOpenFavoriteSheet = { openFavorite(it) },
                        )
                    }
                    entry<Route.PlaylistDetail>(transition = NavTransitions.Expansion) { route ->
                        IosPlaylistDetailScreen(
                            state = state,
                            playlistId = route.id,
                            onBack = popRoute,
                            onHome = routes::returnToMusicHome,
                            onOpenPlayer = { openRoute(Route.Player) },
                        )
                    }
                    entry<Route.Remote>(transition = NavTransitions.Expansion) { route ->
                        val source = state.network.sources.firstOrNull { it.id == route.sourceId }
                        if (source == null) {
                            IosSubPage(title = stringResource(Res.string.ios_server_sources), onBack = popRoute) { padding, _, listState, scrollBehavior ->
                                PageList(listState, scrollBehavior, padding) {
                                    item(key = "missing-source") {
                                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                                            BasicComponent(title = stringResource(Res.string.favorite_source_missing))
                                        }
                                    }
                                }
                            }
                        } else {
                            if (source.type != IosNetworkType.Emby) {
                                IosRemoteBrowserScreen(
                                    state = state,
                                    source = source,
                                    path = route.path,
                                    onBack = popRoute,
                                    onOpenFolder = { folder -> openRoute(Route.Remote(source.id, folder)) },
                                    onOpenPlayer = { openRoute(Route.Player) },
                                    onViewImages = openImageViewer,
                                )
                            } else {
                                IosEmbyPage(
                                    state,
                                    source,
                                    route.path,
                                    browseNavigation,
                                    appHome = if (route.path.isBlank()) {
                                        AppHomeAction(
                                            isAppHome = state.activeHome == LibraryKind.Emby &&
                                                state.homeEmbySource == source.id,
                                            onToggle = { toggleEmbyHome(source.id) },
                                        )
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                    entry<Route.EmbyDetail>(transition = NavTransitions.Expansion) { route ->
                        val source = state.network.sources.firstOrNull { it.id == route.sourceId }
                        if (source == null) {
                            IosSubPage(title = stringResource(Res.string.ios_server_sources), onBack = popRoute) { padding, _, listState, scrollBehavior ->
                                PageList(listState, scrollBehavior, padding) {
                                    item(key = "missing-emby-source") {
                                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                                            BasicComponent(title = stringResource(Res.string.favorite_source_missing))
                                        }
                                    }
                                }
                            }
                        } else {
                            IosEmbyPage(state, source, route.itemId, browseNavigation)
                        }
                    }
                    entry<Route.Vod>(transition = NavTransitions.Expansion) { route ->
                        IosVodPage(state, route, browseNavigation)
                    }
                    entry<Route.Iptv>(transition = NavTransitions.Expansion) { route ->
                        IosIptvPage(state, route, browseNavigation)
                    }
                }
    }
    }
}

/** The tabbed shell: glass top bar, current tab page, floating player bar and the glass navigation bar. */
@Composable
private fun IosMainShell(
    state: IosAppState,
    versionName: String,
    onOpenPro: () -> Unit,
    onOpenGestureSettings: () -> Unit,
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenMpvConfig: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenImages: () -> Unit,
    onOpenCacheDownloads: () -> Unit,
    onOpenImage: (List<ViewerImage>, Int) -> Unit,
    onOpenLibrary: (LibraryKind) -> Unit,
    onOpenLibraryFolder: (LibraryKind, String) -> Unit,
    onOpenRemote: (IosNetworkSource) -> Unit,
    onOpenVodSite: (VodSite) -> Unit,
    onOpenLive: (VodLive) -> Unit,
    onOpenFavorite: (FavoriteItem) -> Unit,
    onMore: (MediaEntry) -> Unit,
    aggregateHome: @Composable (bottomPadding: Dp) -> Unit,
    embyHome: @Composable (bottomPadding: Dp) -> Unit,
    onOpenVodTitle: (site: String, itemId: String) -> Unit,
    onOpenEmbyTitle: (sourceId: Long, itemId: String) -> Unit,
    onOpenPrivate: () -> Unit,
    onToggleHome: (LibraryKind) -> Unit,
) {
    var showImport by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var showHomeSwitcher by remember { mutableStateOf(false) }
    var showAiSearchHelp by remember { mutableStateOf(false) }
    var managingFavorite by remember { mutableStateOf<FavoriteItem?>(null) }
    // A site / IPTV card long-pressed on the Network page.
    var managingSource by remember { mutableStateOf<FavoriteItem?>(null) }
    val aiSearchCopied = stringResource(Res.string.ai_search_copied)
    val proLocked = stringResource(Res.string.pro_locked_toast)
    val search = rememberShellSearchState()
    val searchList = rememberLazyListState()
    LaunchedEffect(search.expanded, search.target) {
        if (search.expanded && search.target == Destination.Network) {
            state.network.subscriptions.probeSubscriptions(live = false)
        }
    }
    val searchBarAlpha = rememberGlassSearchBarAlpha(search.expanded)
    // The result list stays composed while a result opens, but the keyboard must go away.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()

    val proUnlocked = state.proUnlocked
    val homePages = state.homePages
    val homeKind = homePages.active?.takeIf { proUnlocked && it in IosSettingsCapabilities.homeKinds }
    val visible = Destination.entries.filter { state.layout.navVisible(it) }
    val tabs = rememberShellTabs(visible)
    val destination = tabs.destination

    val listStates = listOf(
        rememberLazyListState(),
        rememberLazyListState(),
        rememberLazyListState(),
        rememberLazyListState(),
    )
    val scrolls = listOf(
        MiuixScrollBehavior(),
        MiuixScrollBehavior(),
        MiuixScrollBehavior(),
        MiuixScrollBehavior(),
    )
    val listState = listStates[destination.ordinal]
    val scrollBehavior = scrolls[destination.ordinal]
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val sortAnchor = rememberGlassPopupAnchor()
    val networkScope = rememberCoroutineScope()
    val networkState = rememberIosNetworkPageState(state, networkScope)

    val homeTabIsPage = destination == Destination.Home && homeKind != null
    SideEffect { MusicHomeState.onMainShell = homeTabIsPage && homeKind == LibraryKind.Music }
    val sortPage: ViewPage? = when {
        homeTabIsPage -> null
        destination == Destination.Home -> ViewPage.Home
        destination == Destination.Network -> ViewPage.Network
        else -> null
    }
    LaunchedEffect(destination) {
        showSort = false
        if (destination != Destination.Network) {
            networkState.showAddMenu = false
            networkState.showMoreMenu = false
        }
    }

    val nowPlaying = state.playbackState.nowPlaying(state.audioOnly)?.let { playing ->
        val track = state.playback.currentTrack
        if (playing.artwork != null || track == null || track.localPath != null) {
            playing
        } else {
            playing.copy(uri = track.iosCoverUri)
        }
    }
    // A video played as audio only does not count, as on Android.
    val musicHomeBar = homeTabIsPage && homeKind == LibraryKind.Music && nowPlaying != null && !nowPlaying.isVideo
    val musicBar = rememberShellMusicBar(musicHomeBar)
    // The 聚合 page has its own search button. The Network tab searches the subscriptions' sites (Pro).
    val networkSearch = destination == Destination.Network &&
        networkState.tab == 1 && networkState.subTab == 0 && proUnlocked
    val searchAvailable = destination == Destination.Home &&
        !(homeTabIsPage && (homeKind == LibraryKind.Aggregate || homeKind == LibraryKind.Emby || homeKind == LibraryKind.Images)) ||
        destination == Destination.Browse || networkSearch
    val coverMode = searchAvailable && nowPlaying != null && !musicHomeBar
    val openSearch: () -> Unit = {
        search.open(destination, if (homeTabIsPage) homeKind else null)
    }

    // Home's sections follow its own sort / layout choice, like Android's MainShell.
    val homeView = state.layout.homeView
    val openedAt = remember(state.history.entries, state.library) {
        state.history.entries.associate { recent ->
            (state.library.firstOrNull { it.fileName == recent.uri }?.uri ?: recent.uri) to recent.updatedAt
        }
    }
    val addedAt = remember(state.library) { state.library.associate { it.uri to it.dateAddedMs } }
    val homeRecent = remember(state.history.entries, state.library, homeView) {
        state.sharedRecent().sortedFor(
            homeView,
            opened = { openedAt[it.uri] ?: 0L },
            added = { addedAt[it.uri] ?: 0L },
            name = { it.title },
        )
    }
    val homeFavorites = state.sharedFavorites().sortedFor(
        homeView,
        opened = { openedAt[it.target] ?: 0L },
        added = { it.addedAt },
        name = { it.name },
    )
    val homeLibrary = remember(state.library, homeView) {
        state.toSharedLibrary().copy(
            items = state.toSharedLibrary().items.sortedFor(
                homeView,
                opened = { openedAt[it.uri] ?: 0L },
                added = { it.dateAddedMs },
                name = { it.title },
            ),
        )
    }
    val homeLayout = state.layout.copy(fileLayout = state.layout.layoutFor(ViewPage.Home))

    ShellHost(modifier = Modifier.fillMaxSize()) {
        AdaptiveNavigation(visible, destination, tabs::select, backdrop) {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = searchBarAlpha.value }
                    .then(if (search.expanded) Modifier.clearAndSetSemantics { } else Modifier),
                topBar = {
                    if (!homeTabIsPage) ShellTopBar(
                        destination = destination,
                        isContentScrolled = contentUnderTopBar.value,
                        contentModifier = Modifier.glassSearchBarTransition(search.expanded, blurEnabled) { 1f },
                        backdrop = backdrop,
                        scrollBehavior = scrollBehavior,
                        progressiveBlur = blurEnabled,
                        sortAnchor = sortAnchor,
                        onSort = if (sortPage != null) ({ showSort = true }) else null,
                        onOpenSearch = if (coverMode) openSearch else null,
                        network = ShellNetworkActions(
                            addAnchor = networkState.addAnchor,
                            onAdd = {
                                networkState.selection.cancel()
                                if (networkState.tab == 1) networkState.openSubscriptionAdd() else networkState.showAddMenu = true
                            },
                            moreAnchor = networkState.moreAnchor,
                            onMore = { networkState.showMoreMenu = true },
                        ),
                        onNetworkHelp = { showAiSearchHelp = true },
                        bottomContent = {
                            if (destination == Destination.Network) {
                                com.rosenii.player.ui.pages.NetworkTabs(
                                    networkState.tab, networkState.subTab, backdrop,
                                    if (contentUnderTopBar.value) 1f else 0f,
                                    selectTab = {
                                        networkState.selection.cancel()
                                        networkState.tab = it
                                        if (it == 1) networkState.subTab = 0
                                    },
                                    selectSubTab = {
                                        networkState.selection.cancel()
                                        networkState.subTab = it
                                    },
                                )
                            }
                        },
                    )
                },
                bottomBar = {
                    ShellBottomBar(
                        backdrop = backdrop,
                        destinations = visible,
                        selected = destination,
                        onSelect = tabs::select,
                        nowPlaying = nowPlaying,
                        searchAvailable = searchAvailable,
                        showTrailing = musicBar.coverInNavBar,
                        onOpenPlayer = onOpenPlayer,
                        onOpenSearch = openSearch,
                        homeSwitchEnabled = proUnlocked && homePages.pages.isNotEmpty(),
                        onSwitchHome = { showHomeSwitcher = true },
                        // The player expands out of the round cover and shrinks back into it, as on Android.
                        coverModifier = {
                            Modifier.navTransitionSource(
                                route = Route.Player,
                                cornerRadius = GlassNavigationBarDefaults.Height * 0.5f,
                                containerColor = MiuixTheme.colorScheme.surfaceContainer,
                                shape = CircleShape,
                                sourceKey = "now-playing-cover",
                            )
                        },
                    ) {
                        if (destination == Destination.Network) {
                            com.rosenii.player.ui.pages.NetworkSelectionActions(
                                networkState.subscriptionController,
                                networkState.sources.map { it.id },
                                backdrop,
                                { ids ->
                                    state.network.removeAll(ids)
                                    state.collections.removeSources(ids)
                                },
                            )
                        }
                        if (musicHomeBar && homeKind != null) {
                            Box(modifier = musicBar.barModifier) {
                                IosPlayerFloatingBar(
                                    state = state,
                                    backdrop = backdrop,
                                    onSearch = openSearch,
                                    onPlaylists = onOpenPlaylists,
                                    onOpenPlayer = onOpenPlayer,
                                    stacked = true,
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().then(musicBar.contentModifier).layerBackdrop(backdrop)) {
                    Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                        ShellPager(tabs) { page ->
                            when (page) {
                                Destination.Home -> if (homeKind != null) {
                                    if (homeKind == LibraryKind.Aggregate) {
                                        aggregateHome(innerPadding.calculateBottomPadding())
                                    } else if (homeKind == LibraryKind.Emby) {
                                        embyHome(innerPadding.calculateBottomPadding())
                                    } else if (homeKind == LibraryKind.Images) {
                                        IosImagesScreen(
                                            state = state,
                                            embedded = true,
                                            bottomPadding = innerPadding.calculateBottomPadding(),
                                            onBack = {},
                                            onOpenImage = onOpenImage,
                                        )
                                    } else {
                                        CompositionLocalProvider(LocalMusicHomeBar provides musicHomeBar) {
                                            IosLibraryContent(
                                                state = state,
                                                kind = homeKind,
                                                folderPath = null,
                                                embedded = true,
                                                bottomPadding = innerPadding.calculateBottomPadding(),
                                                showSearchButton = coverMode,
                                                onOpenSearch = openSearch,
                                                onBack = {},
                                                onOpenFolder = { folder -> onOpenLibraryFolder(homeKind, folder) },
                                                onOpenPlayer = onOpenPlayer,
                                                onOpenFavorites = onOpenFavorites,
                                                onOpenHistory = onOpenHistory,
                                                onOpenPlaylists = onOpenPlaylists,
                                                onOpenDiscover = onOpenDiscover,
                                                onToggleHome = {
                                                    onToggleHome(homeKind)
                                                },
                                            )
                                        }
                                    }
                                } else HomePage(
                                    state = listStates[page.ordinal],
                                    scrollBehavior = scrolls[page.ordinal],
                                    contentPadding = innerPadding,
                                    layout = homeLayout,
                                    recent = homeRecent,
                                    library = homeLibrary,
                                    libraryLoading = state.libraryLoading,
                                    hasMediaPermission = true,
                                    onRequestPermission = {},
                                    onOpenLibrary = onOpenLibrary,
                                    onPlayRecent = { recent ->
                                        state.library.firstOrNull { it.uri == recent.uri }?.let { media ->
                                            state.open(media, explicitStartMs = recent.positionMs)
                                            onOpenPlayer()
                                        }
                                    },
                                    onRemoveRecent = { recent ->
                                        state.library.firstOrNull { it.uri == recent.uri }?.let { media ->
                                            state.history.removeLocal(media.fileName)
                                        }
                                    },
                                    onPlayMedia = { entry ->
                                        state.library.firstOrNull { it.uri == entry.uri }?.let { media ->
                                            state.open(media)
                                            onOpenPlayer()
                                        }
                                    },
                                    favorites = homeFavorites,
                                    onOpenFavorite = onOpenFavorite,
                                    onManageFavorite = { managingFavorite = it },
                                    onOpenAllFavorites = onOpenFavorites,
                                    onOpenPlayHistory = onOpenHistory,
                                    onPullDown = if (state.layout.homePullPrivate && proUnlocked) onOpenPrivate else null,
                                )
                                Destination.Browse -> BrowsePage(
                                    state = listStates[page.ordinal],
                                    scrollBehavior = scrolls[page.ordinal],
                                    contentPadding = innerPadding,
                                    library = state.toSharedLibrary(),
                                    libraryLoading = state.libraryLoading,
                                    hasMediaPermission = true,
                                    onRequestPermission = {},
                                    onRefreshLibrary = { state.reloadLibrary() },
                                    onOpenLibrary = onOpenLibrary,
                                    onOpenImages = onOpenImages,
                                    onPullDown = if (state.layout.homePullPrivate && proUnlocked) onOpenPrivate else null,
                                    onOpenFile = { showImport = true },
                                    onPlayStream = { url ->
                                        val name = url.substringBefore('?').substringAfterLast('/').ifBlank { "Stream" }
                                        state.playStream(url, name, isVideo = LocalMediaTypes.isVideo(name) != false)
                                        onOpenPlayer()
                                    },
                                )
                                Destination.Network -> IosNetworkPage(
                                    state = state,
                                    network = networkState,
                                    listState = listStates[page.ordinal],
                                    scrollBehavior = scrolls[page.ordinal],
                                    contentPadding = innerPadding,
                                    onManage = { managingSource = it },
                                    onOpenSource = onOpenRemote,
                                    onOpenVodSite = onOpenVodSite,
                                    onOpenLive = onOpenLive,
                                    onOpenPlayer = onOpenPlayer,
                                )
                                Destination.Settings -> IosSettingsPage(
                                    state = state,
                                    listState = listStates[page.ordinal],
                                    scrollBehavior = scrolls[page.ordinal],
                                    contentPadding = innerPadding,
                                    backdrop = backdrop,
                                    versionName = versionName,
                                    onOpenPro = onOpenPro,
                                    onOpenGestureSettings = onOpenGestureSettings,
                                    onOpenGlassAppearance = onOpenGlassAppearance,
                                    onOpenAbout = onOpenAbout,
                                    onOpenDebug = onOpenDebug,
                                    onOpenMpvConfig = onOpenMpvConfig,
                                    onOpenCacheDownloads = onOpenCacheDownloads,
                                    onClearLibrary = { state.deleteAllMedia() },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (destination == Destination.Network) {
            IosNetworkPageOverlays(
                state = state,
                network = networkState,
                backdrop = backdrop,
                managing = managingSource,
                onDismissManage = { managingSource = null },
            )
            NetworkMoreMenu(
                networkState.moreAnchor, backdrop, networkState.showMoreMenu, networkState.tab,
                networkState.selectionMode, networkState.hideInvalid, networkState.groupSites,
                networkState.hideNonMedia, { networkState.showMoreMenu = false },
                networkState::toggleHideInvalid, networkState::toggleGroupSites, networkState::toggleHideNonMedia,
                toggleSelectionMode = networkState::toggleSelectionMode,
                allowSelect = true,
                refresh = networkState::refresh,
            )
            NetworkAddMenu(
                networkState.addAnchor, backdrop, networkState.showAddMenu, NetworkSourceType.entries,
                onDismiss = { networkState.showAddMenu = false },
                onChoose = {
                    networkState.showAddMenu = false
                    networkState.openConfig(it)
                },
                onScan = {
                    networkState.showAddMenu = false
                    networkState.showDiscovery = true
                },
            )
        }

        MediaImportSheet(
            show = showImport,
            backdrop = backdrop,
            onDismiss = { showImport = false },
            onFiles = { pickMediaFiles { state.reloadLibrary() } },
            onPhotos = { pickPhotoVideos { state.reloadLibrary() } },
        )

        AiSearchHelpSheet(
            show = showAiSearchHelp,
            onDismiss = { showAiSearchHelp = false },
            backdrop = backdrop,
            onCopy = { prompt ->
                platform.UIKit.UIPasteboard.generalPasteboard.string = prompt
                state.toast = IosToast(aiSearchCopied)
            },
        )

        val managedFavorite = managingFavorite
        ManageDialog(
            show = managedFavorite != null,
            onDismissRequest = { managingFavorite = null },
            backdrop = backdrop,
            name = managedFavorite?.name,
            favorite = managedFavorite != null &&
                state.sharedFavorites().any { it.key == managedFavorite.key },
            onFavoriteChange = { checked ->
                if (managedFavorite != null) {
                    if (managedFavorite.kind == FavoriteKind.LocalMedia) {
                        state.library.firstOrNull { it.uri == managedFavorite.target }?.let { media ->
                            if (state.collections.isFavorite(media.fileName) != checked) state.toggleFavorite(media)
                        }
                    } else {
                        state.collections.setItem(managedFavorite, checked)
                    }
                }
            },
            privateSpace = false,
            onPrivateChange = if (managedFavorite?.kind == FavoriteKind.LocalMedia ||
                managedFavorite?.kind == FavoriteKind.LocalFolder
            ) {
                { checked ->
                    val item = managedFavorite
                    if (checked && item != null) {
                        if (!state.proUnlocked) {
                            state.toast = IosToast(proLocked)
                        } else if (item.kind == FavoriteKind.LocalFolder) {
                            state.hideFolder(item.target)
                        } else {
                            state.library.firstOrNull { it.uri == item.target }?.let(state::hideMedia)
                        }
                        managingFavorite = null
                    }
                }
            } else {
                null
            },
        )

        if (sortPage != null) {
            PageViewMenu(
                show = showSort,
                onDismissRequest = { showSort = false },
                anchor = sortAnchor,
                backdrop = backdrop,
                page = sortPage,
                effectiveLayout = state.layout.layoutFor(sortPage),
                view = state.layout.view(sortPage),
                onViewChange = { next -> state.updateLayout(state.layout.withView(sortPage, next)) },
            )
        }

        HomeSwitcherSheet(
                show = showHomeSwitcher,
                onDismissRequest = { showHomeSwitcher = false },
                backdrop = backdrop,
                pages = homePages.pages,
                current = homeKind,
                onSelect = { kind ->
                    showHomeSwitcher = false
                    state.selectHomePage(kind)
                    tabs.select(Destination.Home)
                },
            )

        ShellSearchOverlay(
            expanded = search.expanded,
            onDismissRequest = search::close,
            target = search.target,
            kind = search.kind,
            list = searchList,
            blurEnabled = blurEnabled,
            tabbed = search.target == Destination.Network || (search.target == Destination.Home && search.kind == LibraryKind.Music),
        ) { query ->
            if (search.target == Destination.Network) {
                val model = state.network.subscriptions
                val groups = subscriptionSearchGroups(
                    subscriptions = model.entries,
                    siteStatus = { site ->
                        model.siteHealth[NetworkKey(site.subscriptionId, site.site.toggleId)]?.let { status ->
                            when (status) {
                                SourceStatus.Connected -> VodSiteStatus.Available
                                SourceStatus.Failed -> VodSiteStatus.Unavailable
                            }
                        }
                    },
                    privateKeys = emptySet(),
                )
                SubscriptionSearchResults(
                    query = query,
                    state = searchList,
                    groups = groups,
                    providerFor = { site, labels ->
                        com.rosenii.player.network.VodProvider(
                            com.rosenii.player.IosSourcePlatform,
                            site.site,
                            site.spider,
                            labels,
                        )
                    },
                    onOpen = { site, item ->
                        search.close()
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        onOpenVodTitle(site.name, item.id)
                    },
                )
                return@ShellSearchOverlay
            }
            if (search.target == Destination.Home && search.kind == LibraryKind.Music) {
                val musicLibrary = remember(query, state.library) {
                    state.toSharedLibrary().scopedTo(LibraryKind.Music)
                }
                IosMusicSearchResults(
                    state = state,
                    query = query,
                    listState = searchList,
                    layout = state.layout.layoutFor(ViewPage.Music),
                    library = musicLibrary,
                    onPlayLocal = { entry ->
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        state.library.firstOrNull { it.uri == entry.uri }?.let { media ->
                            state.open(media)
                            onOpenPlayer()
                        }
                    },
                    onOpenPlayer = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        onOpenPlayer()
                    },
                )
                return@ShellSearchOverlay
            }
            if (search.target == Destination.Home && search.kind == null) {
                HomeSearchResults(
                    query = query,
                    state = searchList,
                    layout = homeLayout,
                    library = homeLibrary,
                    recent = homeRecent,
                    favorites = homeFavorites,
                    hasMediaPermission = true,
                    onPlayRecent = { recent ->
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        state.library.firstOrNull { it.uri == recent.uri }?.let { media ->
                            state.open(media, explicitStartMs = recent.positionMs)
                            onOpenPlayer()
                        }
                    },
                    onRemoveRecent = { recent ->
                        state.library.firstOrNull { it.uri == recent.uri }?.let { media ->
                            state.history.removeLocal(media.fileName)
                        }
                    },
                    onOpenFavorite = { favorite ->
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        onOpenFavorite(favorite)
                    },
                    onPlayMedia = { entry ->
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        state.library.firstOrNull { it.uri == entry.uri }?.let { media ->
                            state.open(media)
                            onOpenPlayer()
                        }
                    },
                )
                return@ShellSearchOverlay
            }
            val searchKind = search.kind
            val searchLibrary = if (searchKind != null) state.toSharedLibrary().scopedTo(searchKind) else state.toSharedLibrary()
            val searchLayout = if (searchKind != null) {
                state.layout.layoutFor(
                    when (searchKind) {
                        LibraryKind.Music -> ViewPage.Music
                        LibraryKind.Folders -> ViewPage.Folders
                        else -> ViewPage.Videos
                    },
                )
            } else {
                state.layout.fileLayout
            }
            LocalSearchResults(query, searchList, searchLayout, searchLibrary, true) { entry ->
                state.library.firstOrNull { it.uri == entry.uri }?.let { media ->
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    state.open(media)
                    onOpenPlayer()
                }
            }
        }
    }
}

/** Shared library page host for both the pushed media pages and a page set as the app's Home. */
@Composable
private fun IosLibraryContent(
    state: IosAppState,
    kind: LibraryKind,
    folderPath: String?,
    embedded: Boolean,
    bottomPadding: Dp,
    showSearchButton: Boolean,
    onOpenSearch: (() -> Unit)?,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenDiscover: (() -> Unit)? = null,
    onToggleHome: (() -> Unit)? = null,
) {
    val viewPage = when (kind) {
        LibraryKind.Music -> ViewPage.Music
        LibraryKind.Folders -> ViewPage.Folders
        else -> ViewPage.Videos
    }
    val currentView = state.layout.view(viewPage)
    val sharedLibrary = remember(state.library, state.layout, state.history.entries) {
        state.toSharedLibrary().sortedFor(
            state.layout.view(ViewPage.Videos), state.layout.view(ViewPage.Music),
            state.layout.view(ViewPage.Folders), state.history.entries.associate { recent ->
                (state.library.firstOrNull { it.fileName == recent.uri }?.uri ?: recent.uri) to recent.updatedAt
            },
        )
    }
    val files = remember(state.library) { state.library.associateBy { it.uri } }
    val mediaOf: (MediaEntry) -> MediaEntry? = { files[it.uri] }
    val musicModel = state.network.subscriptions
    var showMusicBind by remember { mutableStateOf(false) }
    val musicSubscriptionScope = rememberCoroutineScope()
    val musicHost = if (kind == LibraryKind.Music) {
        object : LibraryMusicHost {
            override val boundKeyCount: Int get() = state.boundSiteKeys.size
            override fun openBindSheet() { showMusicBind = true }
            override fun openSubscriptionAdd() {
                musicModel.subTab = 2
                musicModel.open()
            }
        }
    } else {
        null
    }
    val renameFailed = stringResource(Res.string.ios_rename_failed)
    val proLocked = stringResource(Res.string.pro_locked_toast)
    val addToPrivate: (List<FavoriteItem>) -> Unit = { items ->
        if (!state.proUnlocked) {
            state.toast = IosToast(proLocked)
        } else {
            items.forEach { item ->
                if (item.kind == FavoriteKind.LocalFolder) {
                    state.hideFolder(item.target)
                } else {
                    state.library.firstOrNull { it.uri == item.target }?.let(state::hideMedia)
                }
            }
        }
    }
    LibraryScreenCore(
        kind = kind,
        initialFolderPath = folderPath,
        library = sharedLibrary,
        searchContent = { query, resultsState, _, close ->
            val scoped = remember(sharedLibrary, kind, folderPath) {
                val base = sharedLibrary.scopedTo(kind)
                if (folderPath == null) base else base.copy(items = base.items.filter { it.folderPath == folderPath })
            }
            if (kind == LibraryKind.Music) {
                IosMusicSearchResults(
                    state = state,
                    query = query,
                    listState = resultsState,
                    layout = state.layout.layoutFor(viewPage),
                    library = scoped,
                    onPlayLocal = { entry ->
                        mediaOf(entry)?.let { local ->
                            close()
                            state.open(local)
                            onOpenPlayer()
                        }
                    },
                    onOpenPlayer = onOpenPlayer,
                )
            } else {
                LocalSearchResults(query, resultsState, state.layout.layoutFor(viewPage), scoped, true) { entry ->
                    mediaOf(entry)?.let { local ->
                        close()
                        state.open(local)
                        onOpenPlayer()
                    }
                }
            }
        },
        fileLayout = state.layout.layoutFor(viewPage),
        view = currentView,
        onViewChange = { next -> state.updateLayout(state.layout.withView(viewPage, next)) },
        onPlayAll = { entries ->
            val media = entries.mapNotNull(mediaOf)
            media.firstOrNull()?.let { first ->
                state.play(first, media, fromStart = true)
                onOpenPlayer()
            }
        },
        onPlayAllNext = { entries ->
            val tracks = entries.mapNotNull(mediaOf).map { it.toIosTrack() }
            if (tracks.isNotEmpty()) state.playback.playNext(tracks)
        },
        loading = state.libraryLoading,
        hasMediaPermission = true,
        onRequestPermission = {},
        onRefreshLibrary = { state.reloadLibrary() },
        onBack = onBack,
        onOpenFolder = onOpenFolder,
        onPlay = { entry ->
            mediaOf(entry)?.let { media ->
                state.open(media)
                onOpenPlayer()
            }
        },
        onRenameMedia = { entry, newName ->
            mediaOf(entry)?.let { media ->
                if (state.renameMedia(media, newName) == null) state.toast = IosToast(renameFailed)
            }
        },
        onDeleteMedia = { entry -> mediaOf(entry)?.let { state.deleteMedia(it) } },
        onDeleteMediaMany = { entries -> entries.forEach { entry -> mediaOf(entry)?.let { state.deleteMedia(it) } } },
        favorites = state.sharedFavorites(),
        onSetFavorite = { favorite, makeFavorite ->
            state.library.firstOrNull { it.uri == favorite.target }?.let { media ->
                val isFavorite = state.collections.isFavorite(media.fileName)
                if (isFavorite != makeFavorite) state.collections.toggleFavorite(media.fileName)
            }
        },
        // Hidden items are not in the library at all, so no row here is ever marked private.
        privateKeys = emptySet(),
        onSetPrivate = { favorite, private -> if (private) addToPrivate(listOf(favorite)) },
        onSetPrivateMany = addToPrivate,
        favoriteMusicCount = state.sharedFavorites().count { !it.isFolder && !it.isVideo },
        onOpenFavoriteMusic = onOpenFavorites,
        listenHistoryCount = state.history.entries.count { !it.isVideo } + state.history.streamEntries.count { !it.isVideo },
        onOpenListenHistory = onOpenHistory,
        onOpenPlaylists = onOpenPlaylists,
        onOpenDiscover = onOpenDiscover,
        embedded = embedded,
        bottomPadding = bottomPadding,
        isHomePage = state.activeHome == kind,
        onToggleHomePage = onToggleHome,
        showSearchButton = showSearchButton,
        onOpenSearch = onOpenSearch,
        onProLocked = { state.toast = IosToast(proLocked) },
        letterOf = ::pinyinIndexLetter,
        musicHost = musicHost,
        overlays = { overlayBackdrop ->
            if (kind == LibraryKind.Music) {
                SubscriptionOverlays(musicModel, overlayBackdrop, musicSubscriptionScope, ::pickSubscriptionFile)
                MusicSiteBindSheet(
                    show = showMusicBind,
                    backdrop = overlayBackdrop,
                    groups = state.musicBindGroups(),
                    boundKeys = state.boundSiteKeys,
                    onDismiss = { showMusicBind = false },
                    onConfirm = { keys ->
                        state.updateBoundSites(keys)
                        showMusicBind = false
                    },
                )
            }
        },
        floatingBar = if (!embedded && kind == LibraryKind.Music) {
            { pageBackdrop, openPageSearch ->
                IosPlayerFloatingBar(
                    state = state,
                    backdrop = pageBackdrop,
                    onSearch = openPageSearch,
                    onPlaylists = onOpenPlaylists,
                    onOpenPlayer = onOpenPlayer,
                    stacked = false,
                )
            }
        } else {
            null
        },
    )
}

/** Shared Android floating player bar, filled from the iOS playback state. */
@Composable
internal fun IosPlayerFloatingBar(
    state: IosAppState,
    backdrop: Backdrop,
    onSearch: () -> Unit,
    onPlaylists: (() -> Unit)?,
    onOpenPlayer: () -> Unit,
    stacked: Boolean,
    onHome: () -> Unit = {},
    search: PlaylistSearch? = null,
) {
    val track = state.playback.currentTrack
    val playing = state.playback.status == PlayStatus.Playing
    val barState = track?.let {
        FloatingBarState(
            title = it.title,
            artist = it.artist ?: it.album,
            coverUri = it.iosCoverUri,
            isVideo = it.isVideo && state.audioOnly,
            playing = playing,
        )
    }
    val (leftIcon, leftDescription) = floatingBarLeft(onPlaylists != null)
    AppFloatingBar(
        backdrop = backdrop,
        state = barState,
        leftIcon = leftIcon,
        leftDescription = leftDescription,
        leftRoute = if (onPlaylists != null) Route.Playlists else null,
        leftSourceKey = "discover-bar-playlists",
        onLeft = { if (onPlaylists != null) onPlaylists() else onHome() },
        onOpenPlayer = onOpenPlayer,
        onPlayPause = { state.playback.toggle() },
        onSearch = onSearch,
        stacked = stacked,
        searching = search?.active == true,
        searchQuery = search?.query.orEmpty(),
        searchHint = search?.hint.orEmpty(),
        onSearchQueryChange = { search?.onQueryChange?.invoke(it) },
        onCloseSearch = { search?.onClose?.invoke() },
    )
}

@Composable
private fun BoxScope.IosToastHost(state: IosAppState) {
    val failed = stringResource(Res.string.remote_play_failed)
    DisposableEffect(state, failed) {
        state.playback.onResolveFailed = { message -> state.toast = IosToast(message?.takeIf { it.isNotBlank() } ?: failed) }
        onDispose { state.playback.onResolveFailed = null }
    }
    val toast = state.toast ?: return
    LaunchedEffect(toast) {
        delay(2_500L)
        if (state.toast === toast) state.toast = null
    }
    Card(modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 32.dp).padding(bottom = 96.dp)) {
        Text(text = toast.text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}
