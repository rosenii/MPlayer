package com.rosenii.player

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
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.LocalRecents
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.library.pickMediaFiles
import com.rosenii.player.library.pickPhotoVideos
import com.rosenii.player.library.pickSubscriptionFile
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodSite
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.toggleId
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.ui.HomeSwitcherSheet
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
import com.rosenii.player.ui.ThemeMode
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.floatingBarLeft
import com.rosenii.player.ui.pages.PlaylistSearch
import com.rosenii.player.ui.pages.LocalSearchResults
import com.rosenii.player.ui.pages.NetworkAddMenu
import com.rosenii.player.ui.pages.NetworkMoreMenu
import com.rosenii.player.ui.pages.NetworkSourceEditor
import com.rosenii.player.ui.pages.AboutScreen
import com.rosenii.player.ui.pages.DebugScreen
import com.rosenii.player.ui.pages.SubscriptionSearchResults
import com.rosenii.player.ui.pages.subscriptionSearchGroups
import com.rosenii.player.ui.pages.SourceStatus
import com.rosenii.player.ui.pages.NetworkKey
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
 * pushed pages. A single PlayerController lives as long as the composition, so audio keeps going across screens.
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
        // Sniffing rules and ad hosts of the subscriptions.
        LaunchedEffect(state.network.subscriptions.entries) { applySniffSettings(state.network.subscriptions.entries) }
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
        val browseNavigation = IosBrowseNavigation(
            open = openRoute,
            pop = popRoute,
            openOrReturn = { route ->
                val index = backStack.indexOf(route)
                if (index >= 0) {
                    while (backStack.size - 1 > index) popRoute()
                } else {
                    openRoute(route)
                }
            },
            openPlayer = { openRoute(Route.Player) },
        )
        val openFailed = stringResource(Res.string.remote_play_failed)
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
        val openPrivate: () -> Unit = {
            if (!authenticating && Route.Private() !in backStack) {
                authenticating = true
                authenticateOwner(authReason) { result ->
                    authenticating = false
                    when (result) {
                        IosAuthResult.Success -> openRoute(Route.Private())
                        IosAuthResult.Cancelled -> Unit
                        IosAuthResult.Unavailable -> state.toast = IosToast(authUnavailable)
                    }
                }
            }
        }
        // The private space locks again whenever the app leaves the foreground.
        DisposableEffect(backStack) {
            val center = NSNotificationCenter.defaultCenter
            val lock = center.addObserverForName(
                UIApplicationDidEnterBackgroundNotification,
                null,
                NSOperationQueue.mainQueue,
            ) { _ ->
                val index = backStack.indexOfFirst { it is Route.Private }
                if (index >= 0) {
                    while (backStack.size > index) backStack.removeAt(backStack.lastIndex)
                }
            }
            onDispose { center.removeObserver(lock) }
        }

        // Overflow sheets of a media row are hosted above the whole navigation stack, so they also work on pushed pages.
        var actionTarget by remember { mutableStateOf<LocalMedia?>(null) }
        var playlistTarget by remember { mutableStateOf<LocalMedia?>(null) }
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
                            onOpenGestureSettings = { openRoute(Route.PlayerGestures) },
                            onOpenGlassAppearance = { openRoute(Route.GlassAppearance) },
                            onOpenAbout = { openRoute(Route.About) },
                            onOpenDebug = { openRoute(Route.Debug) },
                            onOpenPlayer = { openRoute(Route.Player) },
                            aggregateHome = { bottomPadding -> IosAggregateHome(state, browseNavigation, bottomPadding) },
                            onOpenVodTitle = { site, itemId -> openRoute(Route.Vod(site, itemId)) },
                            onOpenEmbyTitle = { sourceId, itemId -> openRoute(Route.EmbyDetail(sourceId, itemId)) },
                            onOpenFavorites = { openRoute(Route.Favorites(0)) },
                            onOpenHistory = { openRoute(Route.ListenHistory(0)) },
                            onOpenPlaylists = { openRoute(Route.Playlists) },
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
                            val path = mediaPath(media.folder, media.fileName)
                            if (path in state.hidden.files) HiddenRow(path, media.title, media.fileName, isFolder = false) else null
                        }
                        HiddenPrivatePage(
                            rows = folders + files,
                            onOpen = { row ->
                                val queue = state.privateMedia.filter { media ->
                                    if (row.isFolder) {
                                        media.folder == row.key || media.folder.startsWith("${row.key}/")
                                    } else {
                                        mediaPath(media.folder, media.fileName) == row.key
                                    }
                                }
                                queue.firstOrNull()?.let {
                                    state.play(it, queue)
                                    openRoute(Route.Player)
                                }
                            },
                            onRestore = { row ->
                                if (row.isFolder) state.unhideFolder(row.key) else state.unhideFile(row.key)
                            },
                            onBack = popRoute,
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
                            onOpenEmby = { sourceId, itemId -> openRoute(Route.EmbyDetail(sourceId, itemId)) },
                            onOpenVod = { site, itemId -> openRoute(Route.Vod(site, itemId)) },
                        )
                    }
                    entry<Route.ListenHistory>(transition = NavTransitions.Expansion) {
                        IosHistoryScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlayer = { openRoute(Route.Player) },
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
                            onHome = { while (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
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
                                )
                            } else {
                                IosEmbyPage(state, source, route.path, browseNavigation)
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
                fileName = playlistTarget?.fileName,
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
    aggregateHome: @Composable (bottomPadding: Dp) -> Unit,
    onOpenVodTitle: (site: String, itemId: String) -> Unit,
    onOpenEmbyTitle: (sourceId: Long, itemId: String) -> Unit,
    onOpenPrivate: () -> Unit,
) {
    var showImport by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var showHomeSwitcher by remember { mutableStateOf(false) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchTarget by rememberSaveable { mutableIntStateOf(Destination.Home.ordinal) }
    var searchKindName by rememberSaveable { mutableStateOf<String?>(null) }
    val searchList = rememberLazyListState()
    LaunchedEffect(searchExpanded, searchTarget) {
        if (searchExpanded && searchTarget == Destination.Network.ordinal) {
            state.network.subscriptions.probeSubscriptions(live = false)
        }
    }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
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
    // A video played as audio only does not count, as on Android.
    val musicHomeBar = homeTabIsPage && homeKind == LibraryKind.Music && nowPlaying != null && !nowPlaying.isVideo
    val musicBar = rememberShellMusicBar(musicHomeBar)
    // The 聚合 page has its own search button. The Network tab searches the subscriptions' sites (Pro).
    val networkSearch = destination == Destination.Network &&
        state.network.subscriptions.tab == 1 && state.network.subscriptions.subTab == 0 && proUnlocked
    val searchAvailable = destination == Destination.Home && !(homeTabIsPage && homeKind == LibraryKind.Aggregate) ||
        destination == Destination.Browse || networkSearch
    val coverMode = searchAvailable && nowPlaying != null && !musicHomeBar
    val openSearch: () -> Unit = {
        searchTarget = destination.ordinal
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
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                if (!homeTabIsPage) ShellTopBar(
                    destination = destination,
                    isContentScrolled = contentUnderTopBar.value,
                    contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    sortAnchor = sortAnchor,
                    onSort = if (sortPage != null) ({ showSort = true }) else null,
                    onOpenSearch = if (coverMode) openSearch else null,
                    network = ShellNetworkActions(
                        addAnchor = networkAddAnchor,
                        onAdd = {
                            val model = state.network.subscriptions
                            model.selection.cancel()
                            if (model.tab == 1) model.open() else model.chooseSource = true
                        },
                        moreAnchor = networkMoreAnchor,
                        onMore = { state.network.subscriptions.showMore = true },
                    ),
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
                ) {
                    if (destination == Destination.Network) {
                        com.rosenii.player.ui.pages.NetworkSelectionActions(
                            state.network.subscriptions,
                            state.network.sources.map { it.id },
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
                                            onToggleHome = {
                                                if (proUnlocked) state.toggleHomePage(homeKind)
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
                                libraryLoading = false,
                                hasMediaPermission = true,
                                onRequestPermission = {},
                                onOpenLibrary = onOpenLibrary,
                                onPlayRecent = { recent ->
                                    state.library.firstOrNull { it.path == recent.uri }?.let { media ->
                                        state.open(media, explicitStartMs = recent.positionMs)
                                        onOpenPlayer()
                                    }
                                },
                                onRemoveRecent = { recent ->
                                    state.library.firstOrNull { it.path == recent.uri }?.let { media ->
                                        state.localRecents.remove(media.fileName)
                                        state.updateRecents()
                                    }
                                },
                                onPlayMedia = { entry ->
                                    state.library.firstOrNull { it.path == entry.uri }?.let { media ->
                                        state.open(media)
                                        onOpenPlayer()
                                    }
                                },
                                favorites = homeFavorites,
                                onOpenFavorite = { favorite ->
                                    if (favorite.kind == FavoriteKind.VodTitle) {
                                        onOpenVodTitle(favorite.siteKey, favorite.target)
                                    } else if (favorite.kind == FavoriteKind.EmbyTitle) {
                                        onOpenEmbyTitle(favorite.sourceId, favorite.target)
                                    } else state.library.firstOrNull { it.path == favorite.target }?.let { media ->
                                        state.open(media)
                                        onOpenPlayer()
                                    } ?: if (favorite.isFolder) onOpenLibrary(LibraryKind.Folders) else Unit
                                },
                                onManageFavorite = { favorite ->
                                    state.library.firstOrNull { it.path == favorite.target }?.let(onMore)
                                },
                                onOpenAllFavorites = onOpenFavorites,
                                onOpenPlayHistory = onOpenHistory,
                                onPullDown = if (state.layout.homePullPrivate && proUnlocked) onOpenPrivate else null,
                            )
                            Destination.Browse -> BrowsePage(
                                state = listStates[page.ordinal],
                                scrollBehavior = scrolls[page.ordinal],
                                contentPadding = innerPadding,
                                library = state.toSharedLibrary(),
                                libraryLoading = false,
                                hasMediaPermission = true,
                                onRequestPermission = {},
                                onRefreshLibrary = { state.reloadLibrary() },
                                onOpenLibrary = onOpenLibrary,
                                onOpenImages = {},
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
                                editor = networkEditor,
                                deleteTarget = deletingSource,
                                onDeleteTargetChange = { deletingSource = it },
                                listState = listStates[page.ordinal],
                                scrollBehavior = scrolls[page.ordinal],
                                contentPadding = innerPadding,
                                backdrop = backdrop,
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
                                onClearLibrary = { state.deleteAllMedia() },
                            )
                        }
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
                allowSelect = true,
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
            expanded = searchExpanded,
            onDismissRequest = { searchExpanded = false },
            target = Destination.entries[searchTarget],
            kind = LibraryKind.entries.firstOrNull { it.name == searchKindName },
            list = searchList,
            blurEnabled = blurEnabled,
            tabbed = searchTarget == Destination.Network.ordinal,
        ) { query ->
            if (searchTarget == Destination.Network.ordinal) {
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
                        searchExpanded = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        onOpenVodTitle(site.name, item.id)
                    },
                )
                return@ShellSearchOverlay
            }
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
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    state.open(media, searchLibrary.search(query).mapNotNull { found -> state.library.firstOrNull { it.path == found.uri } })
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
                    state.library.firstOrNull { it.path == item.target }?.let(state::hideMedia)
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
                            state.open(local, scoped.search(query).mapNotNull(mediaOf))
                            onOpenPlayer()
                        }
                    },
                    onOpenPlayer = onOpenPlayer,
                )
            } else {
                LocalSearchResults(query, resultsState, state.layout.layoutFor(viewPage), scoped, true) { entry ->
                    mediaOf(entry)?.let { local ->
                        close()
                        state.open(local, scoped.search(query).mapNotNull(mediaOf))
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
            state.library.firstOrNull { it.path == favorite.target }?.let { media ->
                val isFavorite = state.collections.isFavorite(media.fileName)
                if (isFavorite != makeFavorite) state.collections.toggleFavorite(media.fileName)
            }
        },
        // Hidden items are not in the library at all, so no row here is ever marked private.
        privateKeys = emptySet(),
        onSetPrivate = { favorite, private -> if (private) addToPrivate(listOf(favorite)) },
        onSetPrivateMany = addToPrivate,
        favoriteMusicCount = state.library.count { !it.isVideo && state.collections.isFavorite(it.fileName) },
        onOpenFavoriteMusic = onOpenFavorites,
        listenHistoryCount = state.recents.size + state.streamHistory.entries.size,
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
