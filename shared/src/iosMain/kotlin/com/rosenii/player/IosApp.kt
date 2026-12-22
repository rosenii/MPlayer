package com.rosenii.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.LocalRecents
import com.rosenii.player.library.pickMediaFiles
import com.rosenii.player.library.pickPhotoVideos
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.Destination
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.LocalMediaArtworkLoader
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.ThemeMode
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.pages.AboutScreen
import com.rosenii.player.ui.pages.CommonAboutLibs
import com.rosenii.player.ui.pages.BrowsePage
import com.rosenii.player.ui.pages.HomePage
import com.rosenii.player.ui.pages.LibraryScreenCore
import com.rosenii.player.ui.sortedFor
import com.rosenii.player.ui.pages.LocalSearchResults
import com.rosenii.player.ui.pages.LibraryMusicHost
import com.rosenii.player.ui.pages.GlassAppearanceScreen
import com.rosenii.player.ui.pages.ThirdPartyLicensesScreen
import com.rosenii.player.ui.pages.parseDependencyVersions
import kotlinx.coroutines.delay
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
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import androidx.compose.foundation.lazy.rememberLazyListState
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import com.rosenii.player.ui.SharedNavigationBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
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

    CompositionLocalProvider(LocalMediaArtworkLoader provides IosMediaArtworkLoader) {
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
                            onOpenGlassAppearance = { openRoute(Route.GlassAppearance) },
                            onOpenAbout = { openRoute(Route.About) },
                            onOpenPlayer = { openRoute(Route.Player) },
                            onOpenFavorites = { openRoute(Route.Favorites(0)) },
                            onOpenHistory = { openRoute(Route.ListenHistory(0)) },
                            onOpenPlaylists = { openRoute(Route.Playlists) },
                            onOpenLibrary = { kind -> openRoute(Route.Library(kind)) },
                            onOpenRemote = { source -> openRoute(Route.Remote(source.id, "")) },
                            onMore = { actionTarget = it },
                        )
                    }
                    entry<Route.Player> {
                        IosPlayerScreen(state = state, onBack = popRoute)
                    }
                    entry<Route.Library> { route ->
                        val viewPage = when (route.kind) {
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
                        val musicHost = if (route.kind == LibraryKind.Music) object : LibraryMusicHost {
                            override val boundKeyCount: Int = state.network.subscriptions.entries.sumOf { it.plugins.size }
                            override fun openBindSheet() { state.network.subscriptions.open() }
                            override fun openSubscriptionAdd() { state.network.subscriptions.open() }
                        } else null
                        LibraryScreenCore(
                            kind = route.kind,
                            initialFolderPath = route.folderPath,
                            library = sharedLibrary,
                            searchContent = { query, resultsState, _, close ->
                                val scoped = remember(sharedLibrary, route.kind, route.folderPath) {
                                    val base = sharedLibrary.scopedTo(route.kind)
                                    if (route.folderPath == null) base else base.copy(items = base.items.filter { it.folderPath == route.folderPath })
                                }
                                LocalSearchResults(query, resultsState, state.layout.layoutFor(viewPage), scoped, true) { entry ->
                                    mediaOf(entry)?.let { local ->
                                        close()
                                        state.play(local, scoped.search(query).mapNotNull(mediaOf))
                                        openRoute(Route.Player)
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
                                    openRoute(Route.Player)
                                }
                            },
                            onPlayAllNext = { entries ->
                                val tracks = entries.mapNotNull(mediaOf).map { it.toIosTrack() }
                                if (tracks.isNotEmpty()) playback.playNext(tracks)
                            },
                            loading = false,
                            hasMediaPermission = true,
                            onRequestPermission = {},
                            onRefreshLibrary = { state.reloadLibrary() },
                            onBack = popRoute,
                            onOpenFolder = { folder -> openRoute(Route.Library(route.kind, folder)) },
                            onPlay = { entry ->
                                mediaOf(entry)?.let { media ->
                                    state.play(media)
                                    openRoute(Route.Player)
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
                            onOpenFavoriteMusic = { openRoute(Route.Favorites(0)) },
                            listenHistoryCount = state.recents.size,
                            onOpenListenHistory = { openRoute(Route.ListenHistory(0)) },
                            onOpenPlaylists = { openRoute(Route.Playlists) },
                            musicHost = musicHost,
                        )
                    }
                    entry<Route.GlassAppearance> { GlassAppearanceScreen(onBack = popRoute) }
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
                    entry<Route.Favorites> {
                        IosFavoritesScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlayer = { openRoute(Route.Player) },
                            onMore = { actionTarget = it },
                        )
                    }
                    entry<Route.ListenHistory> {
                        IosHistoryScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlayer = { openRoute(Route.Player) },
                            onMore = { actionTarget = it },
                        )
                    }
                    entry<Route.Playlists> {
                        IosPlaylistsScreen(
                            state = state,
                            onBack = popRoute,
                            onOpenPlaylist = { openRoute(Route.PlaylistDetail(it)) },
                        )
                    }
                    entry<Route.PlaylistDetail> { route ->
                        IosPlaylistDetailScreen(
                            state = state,
                            playlistId = route.id,
                            onBack = popRoute,
                            onOpenPlayer = { openRoute(Route.Player) },
                            onMore = { actionTarget = it },
                        )
                    }
                    entry<Route.Remote> { route ->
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
                            IosRemoteBrowserScreen(
                                state = state,
                                source = source,
                                path = route.path,
                                onBack = popRoute,
                                onOpenFolder = { folder -> openRoute(Route.Remote(source.id, folder)) },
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
        }
    }
    }
}

/** The tabbed shell: glass top bar, current tab page, mini player and the glass navigation bar. */
@Composable
private fun IosMainShell(
    state: IosAppState,
    versionName: String,
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenLibrary: (LibraryKind) -> Unit,
    onOpenRemote: (IosNetworkSource) -> Unit,
    onMore: (LocalMedia) -> Unit,
) {
    var showImport by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    val searchList = rememberLazyListState()
    var showSort by remember { mutableStateOf(false) }
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()

    val visible = Destination.entries.filter { state.layout.navVisible(it) }
    val configuredHome = remember { IosMiscSettings.read(state.store).homePage }
    val initialDestination = when (configuredHome) {
        LibraryKind.Music.name, LibraryKind.Videos.name, LibraryKind.Folders.name -> Destination.Browse.ordinal
        else -> Destination.Home.ordinal
    }
    var selected by rememberSaveable { mutableIntStateOf(initialDestination) }
    val destination = Destination.entries[selected].takeIf { it in visible } ?: visible.first()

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
    val networkMoreAnchor = top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor()
    val networkAddAnchor = top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor()
    val sortAnchor = top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor()
    val sortPage = ViewPage.Network
    LaunchedEffect(destination) { showSort = false }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                SharedTopBar(
                    title = stringResource(destination.label),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    material = AppGlass.buttonMaterial(),
                    stroke = AppGlass.buttonStroke(),
                    buttonShadow = AppGlass.buttonShadow(),
                    buttonShape = AppGlass.buttonShape(),
                    bottomContent = {
                        if (destination == Destination.Network) {
                            val model = state.network.subscriptions
                            com.rosenii.player.ui.pages.NetworkTabs(model.tab, model.subTab, backdrop,
                                if (contentUnderTopBar.value) 1f else 0f,
                                selectTab = { model.selection.cancel(); model.tab = it; if (it == 1) model.subTab = 0 },
                                selectSubTab = { model.selection.cancel(); model.subTab = it })
                        }
                    },
                    actions = {
                        if (destination == Destination.Network) {
                            com.rosenii.player.ui.PageSortButton(sortAnchor) { showSort = true }
                            com.rosenii.player.ui.pages.NetworkAddButton(networkAddAnchor) {
                                val model = state.network.subscriptions
                                model.selection.cancel()
                                if (model.tab == 1) model.open() else model.chooseSource = true
                            }
                            com.rosenii.player.ui.pages.NetworkMoreButton(networkMoreAnchor) {
                                state.network.subscriptions.showMore = true
                            }
                        }
                    },
                )
            },
            bottomBar = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (destination == Destination.Network) {
                        com.rosenii.player.ui.pages.NetworkSelectionActions(state.network.subscriptions,
                            state.network.sources.map { it.id }, backdrop, state.network::removeAll)
                    }
                    if (state.playback.currentTrack != null) {
                        val track = state.playback.currentTrack!!
                        if (!track.isVideo) {
                            com.rosenii.player.ui.SharedMusicFloatingBar(
                                title = track.title, artist = track.artist, backdrop = backdrop,
                                onOpenPlayer = onOpenPlayer, onSearch = { showSearch = true }, onPlaylists = onOpenPlaylists,
                            )
                        } else IosMiniPlayerBar(state = state, onOpenPlayer = onOpenPlayer)
                    }
                    SharedNavigationBar(
                        items = navItems,
                        selectedIndex = visible.indexOf(destination).coerceAtLeast(0),
                        onSelect = { selected = visible[it].ordinal },
                        backdrop = backdrop,
                        style = style,
                        material = AppGlass.navMaterial(),
                        shadow = AppGlass.shadow(GlassShadows.Float),
                        shape = AppGlass.shapePercent(50),
                        stroke = AppGlass.navStroke(),
                        trailingAction = if (destination == Destination.Home || destination == Destination.Browse) ({
                            GlassIconButton(onClick = { showSearch = true }) {
                                Icon(MiuixIcons.Symbol.Search.toImageVector(), stringResource(Res.string.search_label),
                                    tint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
                            }
                        }) else null,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = com.rosenii.player.ui.navigationGutter()),
                    )
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    when (destination) {
                        Destination.Home -> HomePage(
                            state = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            layout = state.layout,
                            recent = state.sharedRecent(),
                            library = state.toSharedLibrary(),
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
                            favorites = state.sharedFavorites(),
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
                            addAnchor = networkAddAnchor,
                            moreAnchor = networkMoreAnchor,
                            state = state,
                            listState = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            backdrop = backdrop,
                            onOpenSource = onOpenRemote,
                            onOpenPlayer = onOpenPlayer,
                        )
                        Destination.Settings -> IosSettingsPage(
                            state = state,
                            listState = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            backdrop = backdrop,
                            versionName = versionName,
                            onOpenGlassAppearance = onOpenGlassAppearance,
                            onOpenAbout = onOpenAbout,
                            onClearLibrary = { state.deleteAllMedia() },
                        )
                    }
                }
                if (destination == Destination.Browse) {
                    GlassSearchOverlay(
                        expanded = showSearch,
                        onDismissRequest = { showSearch = false },
                        label = stringResource(Res.string.search_label),
                        blurEnabled = blurEnabled,
                        style = style,
                        material = AppGlass.buttonMaterial(),
                        stroke = AppGlass.buttonStroke(),
                    ) { query ->
                        com.rosenii.player.ui.pages.LocalSearchResults(
                            query = query, state = searchList,
                            layout = state.layout.layoutFor(ViewPage.Videos),
                            library = state.toSharedLibrary(), hasMediaPermission = true,
                            onPlay = { entry ->
                                state.library.firstOrNull { it.path == entry.uri }?.let { media ->
                                    showSearch = false
                                    state.play(media)
                                    onOpenPlayer()
                                }
                            },
                        )
                    }
                }
            }
        }

        MediaImportSheet(
            show = showImport,
            backdrop = backdrop,
            onDismiss = { showImport = false },
            onFiles = { pickMediaFiles { state.reloadLibrary() } },
            onPhotos = { pickPhotoVideos { state.reloadLibrary() } },
        )
        PageViewMenu(
            show = showSort && destination == Destination.Network,
            onDismissRequest = { showSort = false },
            anchor = sortAnchor,
            backdrop = backdrop,
            page = sortPage,
            effectiveLayout = state.layout.layoutFor(sortPage),
            view = state.layout.view(sortPage),
            onViewChange = { next -> state.updateLayout(state.layout.withView(sortPage, next)) },
        )
    }
}

/** The compact now-playing bar above the bottom navigation; tapping it opens the player. */
@Composable
private fun IosMiniPlayerBar(state: IosAppState, onOpenPlayer: () -> Unit) {
    val playback = state.playback
    val track = playback.currentTrack ?: return
    val playing = playback.status == PlayStatus.Playing
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding)) {
        BasicComponent(
            title = track.title,
            summary = track.artist ?: track.album ?: "",
            onClick = onOpenPlayer,
            endActions = {
                TextButton(
                    text = if (playing) "❚❚" else "▶",
                    onClick = { playback.toggle() },
                )
            },
        )
    }
}
