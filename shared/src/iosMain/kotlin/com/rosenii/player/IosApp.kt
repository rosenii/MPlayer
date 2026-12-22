package com.rosenii.player

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.LocalRecents
import com.rosenii.player.library.pickMediaFiles
import com.rosenii.player.library.pickPhotoVideos
import com.rosenii.player.library.pickSubscriptionFile
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodSite
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.AppFloatingBar
import com.rosenii.player.ui.FloatingBarState
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.Destination
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.LocalMediaArtworkLoader
import com.rosenii.player.ui.LocalMusicHomeBar
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.NowPlaying
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.SpinningCover
import com.rosenii.player.ui.ThemeMode
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.floatingBarLeft
import com.rosenii.player.ui.navFirstItemLongPress
import com.rosenii.player.ui.navigationGutter
import com.rosenii.player.ui.pages.LocalSearchResults
import com.rosenii.player.ui.pages.NetworkAddMenu
import com.rosenii.player.ui.pages.NetworkMoreMenu
import com.rosenii.player.ui.pages.NetworkSourceEditor
import com.rosenii.player.ui.pages.SearchResultsTopGap
import com.rosenii.player.ui.pages.AboutScreen
import com.rosenii.player.ui.pages.CommonAboutLibs
import com.rosenii.player.ui.pages.BrowsePage
import com.rosenii.player.ui.pages.HomePage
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSBundle
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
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
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.material.GlassShadows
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

/** What the About page shows: the bundle's version and the versions :shared was built with (generated into SharedBuildInfo). */
private fun bundleAppInfo(): AppInfo {
    val info = NSBundle.mainBundle.infoDictionary
    return AppInfo(
        versionName = info?.get("CFBundleShortVersionString") as? String ?: "-",
        buildNumber = info?.get("CFBundleVersion") as? String ?: "-",
        dependencyVersions = parseDependencyVersions(SharedBuildInfo.DEPENDENCY_VERSIONS),
    )
}

private val keepPagesBelowTransition: NavTransition = object : NavTransition by NavTransitions.MiuixDefault {
    override val opaqueDepth: Float = 2f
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
 * pushed pages. A single IosPlaybackManager lives as long as the composition, so audio keeps going across screens.
 */
@Composable
fun IosApp() {
    val store = rememberSettingsStore()
    val playback = rememberIosPlaybackManager()
    val collections = remember(store) { IosCollections(store) }
    val state = remember(store, playback, collections) { IosAppState(store, playback, collections) }
    val info = remember { bundleAppInfo() }
    val controller = remember(state.themeMode) {
        ThemeController(
            when (state.themeMode) {
                ThemeMode.Light -> ColorSchemeMode.Light
                ThemeMode.Dark -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.System
            },
        )
    }

    // Read AVPlayer a few times a second so progress, ended state and failed state reach every screen.
    LaunchedEffect(playback) {
        while (true) {
            playback.refresh()
            delay(200L)
        }
    }

    // Sleep timer: runs above the navigation stack so leaving the player page does not cancel it.
    val timer = state.sleepTimer
    LaunchedEffect(timer) {
        state.remainingMinutes = timer?.minutes ?: 0
        if (timer == null) return@LaunchedEffect
        while (state.sleepTimer === timer) {
            val left = timer.remainingMs
            state.remainingMinutes = ((left + 59_999L) / 60_000L).toInt()
            if (left == 0L) {
                state.sleepTimer = null
                playback.pause()
                break
            }
            delay(minOf(left, 1_000L))
        }
    }
    EmbyProgressReporter(state)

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

    CompositionLocalProvider(
        LocalMediaArtworkLoader provides IosMediaArtworkLoader,
        LocalProUnlocked provides state.proUnlocked,
    ) {
    MiuixTheme(controller = controller) {
        val backStack = remember { navBackStackOf(Route.Main) }
        val openRoute: (Route) -> Unit = { route -> if (route !in backStack) backStack.add(route) }
        val popRoute: () -> Unit = {
            if (backStack.lastOrNull() is Route.Player) {
                val track = playback.currentTrack
                if (track?.isVideo == true && !state.audioOnly && !state.playbackSettings.backgroundPlayback) {
                    playback.pause()
                }
            }
            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        }

        // Overflow sheets of a media row are hosted above the whole navigation stack, so they also work on pushed pages.
        var actionTarget by remember { mutableStateOf<LocalMedia?>(null) }
        var playlistTarget by remember { mutableStateOf<LocalMedia?>(null) }
        var createTarget by remember { mutableStateOf<LocalMedia?>(null) }
        var renameTarget by remember { mutableStateOf<LocalMedia?>(null) }
        var deleteTarget by remember { mutableStateOf<LocalMedia?>(null) }
        val rootBackdrop = rememberLayerBackdrop()

        Box(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(rootBackdrop)) {
                NavDisplay(
                    backStack = backStack,
                    modifier = Modifier.fillMaxSize(),
                    onBack = popRoute,
                    transition = keepPagesBelowTransition,
                    effects = NavDisplayEffects(
                        // iOS already rounds the window; clipping to a second system radius left black strips at the edges.
                        cornerClipRadius = 0.dp,
                        backdropColor = MiuixTheme.colorScheme.surface,
                    ),
                ) {
                    entry<Route.Main> {
                        IosMainShell(
                            state = state,
                            versionName = info.versionName,
                            onOpenPro = { openRoute(Route.ProConfig) },
                            onOpenGlassAppearance = { openRoute(Route.GlassAppearance) },
                            onOpenAbout = { openRoute(Route.About) },
                            onOpenPlayer = { openRoute(Route.Player) },
                            onOpenFavorites = { openRoute(Route.Favorites(0)) },
                            onOpenHistory = { openRoute(Route.ListenHistory(0)) },
                            onOpenPlaylists = { openRoute(Route.Playlists) },
                            onOpenLibrary = { kind -> openRoute(Route.Library(kind)) },
                            onOpenLibraryFolder = { kind, folder -> openRoute(Route.Library(kind, folder)) },
                            onOpenRemote = { source -> openRoute(Route.Remote(source.id, "")) },
                            onOpenVodSite = { site -> openRoute(Route.Vod(site.name, "")) },
                            onOpenLive = { live -> openRoute(Route.Iptv(live.url.ifBlank { live.name }, "")) },
                            onMore = { actionTarget = it },
                        )
                    }
                    entry<Route.Player>(transition = NavTransitions.Expansion) {
                        // Bottom sheets are shown by a Scaffold; without one the player's buttons seem dead.
                        Scaffold { _ -> IosPlayerScreen(state = state, onBack = popRoute) }
                    }
                    entry<Route.Library>(transition = NavTransitions.Expansion) { route ->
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
                            onToggleHome = if (route.folderPath == null && route.kind in IosSettingsCapabilities.homeKinds) {
                                { if (state.proUnlocked) state.toggleHomePage(route.kind) }
                            } else {
                                null
                            },
                        )
                    }
                    entry<Route.GlassAppearance> { GlassAppearanceScreen(onBack = popRoute) }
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
                            onMore = { actionTarget = it },
                            onOpenEmby = { sourceId, itemId -> openRoute(Route.EmbyDetail(sourceId, itemId)) },
                        )
                    }
                    entry<Route.ListenHistory>(transition = NavTransitions.Expansion) {
                        IosHistoryScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlayer = { openRoute(Route.Player) },
                            onMore = { actionTarget = it },
                        )
                    }
                    entry<Route.Playlists>(transition = NavTransitions.Expansion) {
                        IosPlaylistsScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlaylist = { openRoute(Route.PlaylistDetail(it)) },
                        )
                    }
                    entry<Route.PlaylistDetail>(transition = NavTransitions.Expansion) { route ->
                        IosPlaylistDetailScreen(
                            state = state,
                            playlistId = route.id,
                            onBack = popRoute,
                            onOpenPlayer = { openRoute(Route.Player) },
                            onMore = { actionTarget = it },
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
                                )
                            } else if (route.path.isEmpty()) {
                                IosEmbyHomeScreen(
                                    source = source,
                                    onBack = popRoute,
                                    onOpenLibrary = { openRoute(Route.Remote(source.id, it)) },
                                    onOpenDetail = { openRoute(Route.EmbyDetail(source.id, it)) },
                                )
                            } else {
                                IosEmbyCategoryScreen(
                                    source = source,
                                    parentId = route.path,
                                    onBack = popRoute,
                                    onOpenDetail = { openRoute(Route.EmbyDetail(source.id, it)) },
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
                            IosEmbyDetailScreen(
                                state = state,
                                source = source,
                                itemId = route.itemId,
                                onBack = popRoute,
                                onOpenFolder = { itemId -> openRoute(Route.Remote(source.id, itemId)) },
                                onOpenDetail = { itemId -> openRoute(Route.EmbyDetail(source.id, itemId)) },
                                onOpenPlayer = { openRoute(Route.Player) },
                            )
                        }
                    }
                    entry<Route.Vod>(transition = NavTransitions.Expansion) { route ->
                        val site = state.network.subscriptions.entries
                            .filter { it.enabled }
                            .flatMap { it.sites }
                            .firstOrNull { it.name == route.site }
                        if (site == null) {
                            IosSubPage(title = route.site, onBack = popRoute) { padding, _, listState, scrollBehavior ->
                                PageList(listState, scrollBehavior, padding) {
                                    item(key = "missing-site") {
                                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                                            BasicComponent(title = stringResource(Res.string.favorite_source_missing))
                                        }
                                    }
                                }
                            }
                        } else {
                            IosVodScreen(
                                state = state,
                                site = site,
                                onBack = popRoute,
                                onOpenPlayer = { openRoute(Route.Player) },
                            )
                        }
                    }
                    entry<Route.Iptv>(transition = NavTransitions.Expansion) { route ->
                        val live = state.network.subscriptions.entries
                            .filter { it.enabled }
                            .flatMap { it.lives }
                            .firstOrNull { it.url.ifBlank { it.name } == route.key }
                        if (live == null) {
                            IosSubPage(title = stringResource(Res.string.network_tab_subscriptions), onBack = popRoute) { padding, _, listState, scrollBehavior ->
                                PageList(listState, scrollBehavior, padding) {
                                    item(key = "missing-live") {
                                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                                            BasicComponent(title = stringResource(Res.string.favorite_source_missing))
                                        }
                                    }
                                }
                            }
                        } else {
                            IosIptvScreen(
                                state = state,
                                live = live,
                                onBack = popRoute,
                                onOpenPlayer = { openRoute(Route.Player) },
                            )
                        }
                    }
                }
            }

            IosMediaActionsSheet(
                target = actionTarget,
                backdrop = rootBackdrop,
                favorite = actionTarget?.let { state.collections.isFavorite(it.fileName) } == true,
                onDismiss = { actionTarget = null },
                onPlayNext = { media ->
                    playback.playNext(listOf(media.toIosTrack()))
                    actionTarget = null
                },
                onAddToPlaylist = { media ->
                    actionTarget = null
                    playlistTarget = media
                },
                onToggleFavorite = { media ->
                    state.toggleFavorite(media)
                    actionTarget = null
                },
                onRename = { media ->
                    actionTarget = null
                    renameTarget = media
                },
                onDelete = { media ->
                    actionTarget = null
                    deleteTarget = media
                },
            )
            IosPlaylistPickerSheet(
                show = playlistTarget != null,
                playlists = state.collections.playlists,
                backdrop = rootBackdrop,
                onDismiss = { playlistTarget = null },
                onPick = { playlist ->
                    playlistTarget?.let { media ->
                        state.collections.addToPlaylist(playlist.id, listOf(media.fileName), nowMs())
                    }
                    playlistTarget = null
                },
                onCreate = {
                    createTarget = playlistTarget
                    playlistTarget = null
                },
            )
            IosPlaylistNameDialog(
                show = createTarget != null,
                title = stringResource(Res.string.playlists_create),
                initial = "",
                confirmText = stringResource(Res.string.playlists_create_confirm),
                backdrop = rootBackdrop,
                onDismiss = { createTarget = null },
                onConfirm = { name ->
                    val media = createTarget
                    if (media != null) {
                        val playlist = state.collections.createPlaylist(name, nowMs())
                        state.collections.addToPlaylist(playlist.id, listOf(media.fileName), nowMs())
                    }
                    createTarget = null
                },
            )
            IosRenameDialog(
                target = renameTarget,
                backdrop = rootBackdrop,
                onDismiss = { renameTarget = null },
                onRename = { media, name -> state.renameMedia(media, name) != null },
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
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenLibrary: (LibraryKind) -> Unit,
    onOpenLibraryFolder: (LibraryKind, String) -> Unit,
    onOpenRemote: (IosNetworkSource) -> Unit,
    onOpenVodSite: (VodSite) -> Unit,
    onOpenLive: (VodLive) -> Unit,
    onMore: (LocalMedia) -> Unit,
) {
    var showImport by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var showHomeSwitcher by remember { mutableStateOf(false) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchTarget by rememberSaveable { mutableIntStateOf(Destination.Home.ordinal) }
    var searchKindName by rememberSaveable { mutableStateOf<String?>(null) }
    val searchList = rememberLazyListState()
    val searchIcon = MiuixIcons.Symbol.Search.toImageVector()
    val closeIcon = MiuixIcons.Symbol.Close1.toImageVector()

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()

    val proUnlocked = state.proUnlocked
    val homePages = state.homePages
    val homeKind = homePages.active?.takeIf { proUnlocked && it in IosSettingsCapabilities.homeKinds }
    val visible = Destination.entries.filter { state.layout.navVisible(it) }
    var selected by rememberSaveable { mutableIntStateOf(Destination.Home.ordinal) }
    val destination = Destination.entries[selected].takeIf { it in visible } ?: visible.first()
    LaunchedEffect(visible, selected) {
        if (destination !in visible) selected = visible.first().ordinal
    }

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
    val navLabels = visible.map { stringResource(it.label) }
    val navItems = remember(navLabels, visible) {
        visible.mapIndexed { index, destinationItem -> GlassNavigationItem(destinationItem.icon, navLabels[index]) }
    }

    val networkMoreAnchor = rememberGlassPopupAnchor()
    val networkAddAnchor = rememberGlassPopupAnchor()
    val sortAnchor = rememberGlassPopupAnchor()
    val networkEditor = remember { NetworkSourceEditor() }
    var deletingSource by remember { mutableStateOf<IosNetworkSource?>(null) }
    val networkScope = rememberCoroutineScope()

    val homeTabIsPage = destination == Destination.Home && homeKind != null
    val sortPage: ViewPage? = when {
        homeTabIsPage -> null
        destination == Destination.Home -> ViewPage.Home
        destination == Destination.Network -> ViewPage.Network
        else -> null
    }
    LaunchedEffect(destination) {
        showSort = false
        if (destination != Destination.Network) {
            state.network.subscriptions.chooseSource = false
            state.network.subscriptions.showMore = false
        }
    }

    val currentTrack = state.playback.currentTrack
    val audioTrack = currentTrack?.takeIf { !it.isVideo || state.audioOnly }
    val nowPlaying = audioTrack?.let {
        NowPlaying(
            uri = it.localPath ?: it.url,
            isVideo = it.isVideo,
            spinning = state.playback.status == PlayStatus.Playing,
        )
    }
    val musicHomeBar = homeTabIsPage && homeKind == LibraryKind.Music && nowPlaying != null
    val searchAvailable = destination == Destination.Home || destination == Destination.Browse
    val coverMode = searchAvailable && nowPlaying != null && !musicHomeBar
    val coverInNavBar = !musicHomeBar
    val openSearch: () -> Unit = {
        searchTarget = selected
        searchKindName = if (homeTabIsPage) homeKind?.name else null
        searchExpanded = true
    }

    // Home's sections follow its own sort / layout choice, like Android's MainShell.
    val homeView = state.layout.homeView
    val openedAt = remember(state.recents, state.library) {
        state.recents.associate { recent ->
            (state.library.firstOrNull { it.fileName == recent.fileName }?.path ?: recent.fileName) to recent.playedAtMs
        }
    }
    val addedAt = remember(state.library) { state.library.associate { it.path to it.addedAtMs } }
    val homeRecent = remember(state.recents, state.library, homeView) {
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
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                if (!homeTabIsPage) GlassTopAppBar(
                    title = stringResource(destination.label),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    bottomContent = {
                        if (destination == Destination.Network) {
                            val model = state.network.subscriptions
                            com.rosenii.player.ui.pages.NetworkTabs(
                                model.tab, model.subTab, backdrop,
                                if (contentUnderTopBar.value) 1f else 0f,
                                selectTab = {
                                    model.selection.cancel()
                                    model.tab = it
                                    if (it == 1) model.subTab = 0
                                },
                                selectSubTab = {
                                    model.selection.cancel()
                                    model.subTab = it
                                },
                            )
                        }
                    },
                    actions = {
                        if (sortPage != null) {
                            com.rosenii.player.ui.PageSortButton(sortAnchor) { showSort = true }
                            if (destination == Destination.Network) Spacer(Modifier.width(4.dp))
                        }
                        if (coverMode) {
                            GlassIconButton(onClick = openSearch, backdrop = backdrop) {
                                Icon(
                                    imageVector = searchIcon,
                                    contentDescription = stringResource(Res.string.action_search),
                                    modifier = Modifier.size(28.dp),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        if (destination == Destination.Network) {
                            com.rosenii.player.ui.pages.NetworkAddButton(networkAddAnchor) {
                                val model = state.network.subscriptions
                                model.selection.cancel()
                                if (model.tab == 1) model.open() else model.chooseSource = true
                            }
                            Spacer(Modifier.width(4.dp))
                            com.rosenii.player.ui.pages.NetworkMoreButton(networkMoreAnchor) {
                                state.network.subscriptions.showMore = true
                            }
                        }
                    },
                    material = AppGlass.buttonMaterial(),
                    stroke = AppGlass.buttonStroke(),
                    buttonShadow = AppGlass.buttonShadow(),
                    buttonShape = AppGlass.buttonShape(),
                )
            },
            bottomBar = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = navigationGutter()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (destination == Destination.Network) {
                        com.rosenii.player.ui.pages.NetworkSelectionActions(
                            state.network.subscriptions,
                            state.network.sources.map { it.id },
                            backdrop,
                            state.network::removeAll,
                        )
                    }
                    if (musicHomeBar && homeKind != null) {
                        IosPlayerFloatingBar(
                            state = state,
                            backdrop = backdrop,
                            onSearch = openSearch,
                            onPlaylists = onOpenPlaylists,
                            onOpenPlayer = onOpenPlayer,
                            stacked = true,
                        )
                    }
                    val trailingAction: (@Composable () -> Unit)? = when {
                        !coverInNavBar -> null
                        nowPlaying != null -> {
                            val np = nowPlaying
                            {
                                GlassIconButton(
                                    onClick = onOpenPlayer,
                                    backdrop = backdrop,
                                    size = GlassNavigationBarDefaults.Height,
                                    style = style,
                                    shadow = AppGlass.shadow(GlassShadows.Float),
                                    stroke = AppGlass.buttonStroke(),
                                    material = AppGlass.buttonMaterial(),
                                    shape = AppGlass.shape(GlassNavigationBarDefaults.Height / 2),
                                ) {
                                    SpinningCover(
                                        nowPlaying = np,
                                        size = GlassNavigationBarDefaults.Height - 14.dp,
                                        contentDescription = stringResource(Res.string.now_playing_open),
                                    )
                                }
                            }
                        }
                        searchAvailable -> {
                            {
                                GlassIconButton(
                                    onClick = openSearch,
                                    backdrop = backdrop,
                                    size = GlassNavigationBarDefaults.Height,
                                    style = style,
                                    shadow = AppGlass.shadow(GlassShadows.Float),
                                    stroke = AppGlass.buttonStroke(),
                                    material = AppGlass.buttonMaterial(),
                                    shape = AppGlass.shape(GlassNavigationBarDefaults.Height / 2),
                                ) {
                                    Icon(
                                        imageVector = searchIcon,
                                        contentDescription = stringResource(Res.string.action_search),
                                        modifier = Modifier.size(28.dp),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        else -> null
                    }
                    GlassNavigationBar(
                        items = navItems,
                        selectedIndex = visible.indexOf(destination).coerceAtLeast(0),
                        onSelect = { selected = visible[it].ordinal },
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth().navFirstItemLongPress(
                            enabled = proUnlocked && homePages.pages.isNotEmpty() && visible.firstOrNull() == Destination.Home,
                            itemCount = navItems.size,
                            hasTrailingAction = coverInNavBar && (nowPlaying != null || searchAvailable),
                            onLongPress = { showHomeSwitcher = true },
                        ),
                        style = style,
                        trailingAction = trailingAction,
                        stroke = AppGlass.navStroke(),
                        shadow = AppGlass.shadow(GlassShadows.Float),
                        material = AppGlass.navMaterial(),
                        shape = AppGlass.shapePercent(50),
                    )
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    if (homeTabIsPage && homeKind != null) {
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
                                onToggleHome = {
                                    if (proUnlocked) state.toggleHomePage(homeKind)
                                },
                            )
                        }
                    } else when (destination) {
                        Destination.Home -> HomePage(
                            state = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            layout = homeLayout,
                            recent = homeRecent,
                            library = homeLibrary,
                            libraryLoading = false,
                            hasMediaPermission = true,
                            onRequestPermission = {},
                            onOpenLibrary = onOpenLibrary,
                            onPlayRecent = { recent ->
                                state.library.firstOrNull { it.path == recent.uri }?.let { media ->
                                    state.play(media, explicitStartMs = recent.positionMs)
                                    onOpenPlayer()
                                }
                            },
                            onRemoveRecent = { recent ->
                                state.library.firstOrNull { it.path == recent.uri }?.let { media ->
                                    LocalRecents.remove(state.store, media.fileName)
                                    state.updateRecents()
                                }
                            },
                            onPlayMedia = { entry ->
                                state.library.firstOrNull { it.path == entry.uri }?.let { media ->
                                    state.play(media)
                                    onOpenPlayer()
                                }
                            },
                            favorites = homeFavorites,
                            onOpenFavorite = { favorite ->
                                state.library.firstOrNull { it.path == favorite.target }?.let { media ->
                                    state.play(media)
                                    onOpenPlayer()
                                } ?: if (favorite.isFolder) onOpenLibrary(LibraryKind.Folders) else Unit
                            },
                            onManageFavorite = { favorite ->
                                state.library.firstOrNull { it.path == favorite.target }?.let(onMore)
                            },
                            onOpenAllFavorites = onOpenFavorites,
                            onOpenPlayHistory = onOpenHistory,
                        )
                        Destination.Browse -> BrowsePage(
                            state = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            library = state.toSharedLibrary(),
                            libraryLoading = false,
                            hasMediaPermission = true,
                            onRequestPermission = {},
                            onRefreshLibrary = { state.reloadLibrary() },
                            onOpenLibrary = onOpenLibrary,
                            onOpenImages = {},
                            onOpenFile = { showImport = true },
                            onPlayStream = { url ->
                                val name = url.substringBefore('?').substringAfterLast('/').ifBlank { "Stream" }
                                state.playStream(url, name, isVideo = LocalMediaTypes.isVideo(name) != false)
                                onOpenPlayer()
                            },
                        )
                        Destination.Network -> IosNetworkPage(
                            state = state,
                            editor = networkEditor,
                            deleteTarget = deletingSource,
                            onDeleteTargetChange = { deletingSource = it },
                            listState = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            backdrop = backdrop,
                            onOpenSource = onOpenRemote,
                            onOpenVodSite = onOpenVodSite,
                            onOpenLive = onOpenLive,
                            onOpenPlayer = onOpenPlayer,
                        )
                        Destination.Settings -> IosSettingsPage(
                            state = state,
                            listState = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            backdrop = backdrop,
                            versionName = versionName,
                            onOpenPro = onOpenPro,
                            onOpenGlassAppearance = onOpenGlassAppearance,
                            onOpenAbout = onOpenAbout,
                            onClearLibrary = { state.deleteAllMedia() },
                        )
                    }
                }
            }
        }

        if (destination == Destination.Network) {
            val model = state.network.subscriptions
            NetworkMoreMenu(
                networkMoreAnchor, backdrop, model.showMore, model.tab, model.selection.active,
                model.hideInvalid, model.groupSites, model.hideNonMedia, { model.showMore = false },
                { model.hideInvalid = !model.hideInvalid; model.persistView() },
                { model.groupSites = !model.groupSites; model.persistView() },
                { model.hideNonMedia = !model.hideNonMedia; model.persistView() },
                toggleSelectionMode = model.selection::toggleMode,
                allowSelect = model.tab == 0 || model.subTab != 0 || model.cms.site == null,
                refresh = {
                    model.showMore = false
                    if (model.tab == 0 || model.subTab != 2) model.refreshVersion++
                    else model.entries.filter { it.enabled }.forEach { model.reload(networkScope, it) }
                },
            )
            NetworkAddMenu(
                networkAddAnchor, backdrop, model.chooseSource, NetworkSourceType.entries,
                onDismiss = { model.chooseSource = false },
                onChoose = {
                    model.chooseSource = false
                    networkEditor.openConfig(it)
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

        if (showHomeSwitcher) {
            GlassBottomSheet(
                material = AppGlass.sheetMaterial(),
                stroke = AppGlass.sheetStroke(),
                show = true,
                onDismissRequest = { showHomeSwitcher = false },
                backdrop = backdrop,
                title = stringResource(Res.string.home_switch_title),
            ) {
                val choose: (LibraryKind?) -> Unit = { kind ->
                    showHomeSwitcher = false
                    state.selectHomePage(kind)
                    selected = Destination.Home.ordinal
                }
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                    Card {
                        IosHomeChoiceRow(
                            title = stringResource(Res.string.home_default),
                            selected = homeKind == null,
                            onClick = { choose(null) },
                        )
                        homePages.pages.forEach { kind ->
                            IosHomeChoiceRow(
                                title = iosHomeKindLabel(kind),
                                selected = homeKind == kind,
                                onClick = { choose(kind) },
                            )
                        }
                    }
                }
            }
        }

        if (searchExpanded) {
            GlassSearchOverlay(
                expanded = true,
                onDismissRequest = { searchExpanded = false },
                label = stringResource(
                    when {
                        searchTarget != Destination.Home.ordinal -> Res.string.search_label
                        searchKindName == LibraryKind.Videos.name -> Res.string.search_label_videos
                        searchKindName == LibraryKind.Music.name -> Res.string.search_label_music
                        searchKindName != null -> Res.string.search_label
                        else -> Res.string.search_label_home
                    },
                ),
                scrollMaterialThreshold = SearchResultsTopGap,
                scrollOffset = {
                    if (searchList.firstVisibleItemIndex > 0) Float.MAX_VALUE else searchList.firstVisibleItemScrollOffset.toFloat()
                },
                blurEnabled = blurEnabled,
                style = style,
                searchIcon = searchIcon,
                closeIcon = closeIcon,
            ) { query ->
                val searchKind = LibraryKind.entries.firstOrNull { it.name == searchKindName }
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
                    state.library.firstOrNull { it.path == entry.uri }?.let { media ->
                        searchExpanded = false
                        state.play(media, searchLibrary.search(query).mapNotNull { found -> state.library.firstOrNull { it.path == found.uri } })
                        onOpenPlayer()
                    }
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
    onToggleHome: (() -> Unit)? = null,
) {
    val viewPage = when (kind) {
        LibraryKind.Music -> ViewPage.Music
        LibraryKind.Folders -> ViewPage.Folders
        else -> ViewPage.Videos
    }
    val currentView = state.layout.view(viewPage)
    val sharedLibrary = remember(state.library, state.layout, state.recents) {
        state.toSharedLibrary().sortedFor(
            state.layout.view(ViewPage.Videos), state.layout.view(ViewPage.Music),
            state.layout.view(ViewPage.Folders), state.recents.associate { recent ->
                (state.library.firstOrNull { it.fileName == recent.fileName }?.path ?: recent.fileName) to recent.playedAtMs
            },
        )
    }
    val files = remember(state.library) { state.library.associateBy { it.path } }
    val mediaOf: (com.rosenii.player.library.MediaEntry) -> LocalMedia? = { files[it.uri] }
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
                            state.play(local, scoped.search(query).mapNotNull(mediaOf))
                            onOpenPlayer()
                        }
                    },
                    onOpenPlayer = onOpenPlayer,
                )
            } else {
                LocalSearchResults(query, resultsState, state.layout.layoutFor(viewPage), scoped, true) { entry ->
                    mediaOf(entry)?.let { local ->
                        close()
                        state.play(local, scoped.search(query).mapNotNull(mediaOf))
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
        loading = false,
        hasMediaPermission = true,
        onRequestPermission = {},
        onRefreshLibrary = { state.reloadLibrary() },
        onBack = onBack,
        onOpenFolder = onOpenFolder,
        onPlay = { entry ->
            mediaOf(entry)?.let { media ->
                state.play(media)
                onOpenPlayer()
            }
        },
        onRenameMedia = { entry, newName ->
            mediaOf(entry)?.let { media -> state.renameMedia(media, newName) }
        },
        onDeleteMedia = { entry -> mediaOf(entry)?.let { state.deleteMedia(it) } },
        onDeleteMediaMany = { entries -> entries.forEach { entry -> mediaOf(entry)?.let { state.deleteMedia(it) } } },
        favorites = state.sharedFavorites(),
        onSetFavorite = { favorite, makeFavorite ->
            state.library.firstOrNull { it.path == favorite.target }?.let { media ->
                val isFavorite = state.collections.isFavorite(media.fileName)
                if (isFavorite != makeFavorite) state.collections.toggleFavorite(media.fileName, nowMs())
            }
        },
        privateKeys = emptySet(),
        onSetPrivate = { _, _ -> },
        onSetPrivateMany = {},
        favoriteMusicCount = state.library.count { !it.isVideo && state.collections.isFavorite(it.fileName) },
        onOpenFavoriteMusic = onOpenFavorites,
        listenHistoryCount = state.recents.size,
        onOpenListenHistory = onOpenHistory,
        onOpenPlaylists = onOpenPlaylists,
        embedded = embedded,
        bottomPadding = bottomPadding,
        isHomePage = kind in state.homePages.pages,
        onToggleHomePage = onToggleHome,
        showSearchButton = showSearchButton,
        onOpenSearch = onOpenSearch,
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

/** Shared Android floating player bar, filled from the iOS AVPlayer state. */
@Composable
private fun IosPlayerFloatingBar(
    state: IosAppState,
    backdrop: Backdrop,
    onSearch: () -> Unit,
    onPlaylists: (() -> Unit)?,
    onOpenPlayer: () -> Unit,
    stacked: Boolean,
) {
    val track = state.playback.currentTrack
    val playing = state.playback.status == PlayStatus.Playing
    val barState = track?.let {
        FloatingBarState(
            title = it.title,
            artist = it.artist ?: it.album,
            coverUri = it.localPath ?: it.url,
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
        onLeft = { onPlaylists?.invoke() },
        onOpenPlayer = onOpenPlayer,
        onPlayPause = { state.playback.toggle() },
        onSearch = onSearch,
        stacked = stacked,
    )
}

@Composable
private fun iosHomeKindLabel(kind: LibraryKind): String = when (kind) {
    LibraryKind.Videos -> stringResource(Res.string.browse_videos)
    LibraryKind.Music -> stringResource(Res.string.browse_music)
    LibraryKind.Folders -> stringResource(Res.string.browse_folders)
    LibraryKind.Images -> stringResource(Res.string.browse_images)
    LibraryKind.Aggregate -> stringResource(Res.string.aggregate_title)
    LibraryKind.Emby -> "Emby"
}

@Composable
private fun IosHomeChoiceRow(title: String, selected: Boolean, onClick: () -> Unit) {
    BasicComponent(
        title = title,
        onClick = onClick,
        endActions = {
            if (selected) {
                Text(
                    text = "\u2713",
                    color = MiuixTheme.colorScheme.primary,
                    fontSize = MiuixTheme.textStyles.body1.fontSize,
                )
            }
        },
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
