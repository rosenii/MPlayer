package com.rosenii.player.ui

import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.isActive
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.AppLanguage
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.RecentPlay
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.ui.HomeSwitcherSheet
import com.rosenii.player.ui.pages.BrowsePage
import com.rosenii.player.ui.pages.HomePage
import com.rosenii.player.ui.pages.NetworkPage
import com.rosenii.player.ui.pages.NetworkPageOverlays
import com.rosenii.player.ui.pages.rememberNetworkPageState
import com.rosenii.player.ui.pages.HomeSearchResults
import com.rosenii.player.ui.pages.SearchResults
import com.rosenii.player.ui.pages.SUBTAB_SITES
import com.rosenii.player.ui.pages.SubscriptionSearchResults
import com.rosenii.player.ui.pages.subscriptionSearchGroups
import com.rosenii.player.ui.pages.SettingsPage
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Main shell: glass top bar + page content + floating glass navigation bar with a round search
 * button, and the full-screen glass search overlay.
 */
@Composable
fun MainShell(
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    renderMode: Int,
    onRenderModeChange: (Int) -> Unit,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    resumePlayback: Boolean,
    onResumePlaybackChange: (Boolean) -> Unit,
    backgroundPlayback: Boolean,
    onBackgroundPlaybackChange: (Boolean) -> Unit,
    filterShortAudio: Boolean,
    onFilterShortAudioChange: (Boolean) -> Unit,
    onOpenGestureSettings: () -> Unit,
    onOpenGlassAppearance: () -> Unit,
    media3Enabled: Boolean,
    onOpenMedia3Settings: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    proUnlocked: Boolean,
    onOpenPro: () -> Unit,
    onOpenMpvConfig: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenCacheDownloads: () -> Unit,
    onOpenAbout: () -> Unit,
    /** Pages made the app's Home from their More menu; [HomePages.active] replaces the regular Home tab. */
    homePages: HomePages,
    onSelectHomePage: (LibraryKind?) -> Unit,
    /** 设置-布局-自定义首页: makes [LibraryKind] (null = regular Home) the Home tab. */
    onPickAppHome: (LibraryKind?) -> Unit = {},
    /** Opens the playlists page (歌单). */
    onOpenPlaylists: () -> Unit = {},
    /** The Home tab's content for a page set as Home: the library page without back button, above [Dp] of bottom bar. */
    homePageContent: @Composable (LibraryKind, Dp, Boolean, () -> Unit) -> Unit,
    library: MediaLibrary,
    recent: List<RecentPlay>,
    libraryLoading: Boolean,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onOpenLibrary: (LibraryKind) -> Unit,
    onOpenImages: () -> Unit = {},
    onPlayMedia: (MediaEntry) -> Unit,
    onPlayRecent: (RecentPlay) -> Unit,
    onRemoveRecent: (RecentPlay) -> Unit,
    onOpenFile: () -> Unit,
    onPlayStream: (String) -> Unit,
    onOpenNetworkSource: (NetworkSource) -> Unit,
    onOpenVodSite: (VodSiteEntry) -> Unit = {},
    /** A result of the 订阅源 search: opens the site's page of that title. */
    onOpenVodResult: (site: VodSiteEntry, itemId: String) -> Unit = { _, _ -> },
    onOpenLive: (VodLiveEntry) -> Unit = {},
    favorites: List<FavoriteItem>,
    onOpenFavorite: (FavoriteItem) -> Unit,
    onOpenAllFavorites: () -> Unit,
    onOpenPlayHistory: () -> Unit,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    privateKeys: Set<String>,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
    onPullDownHome: (() -> Unit)?,
    nowPlaying: NowPlaying?,
    /** Opens the player page; the button itself is the expansion source. */
    onOpenPlayer: () -> Unit,
) {
    val blurEnabled = isRuntimeShaderSupported()

    // Records the page content so the glass bars can sample it.
    val backdrop = rememberLayerBackdrop()

    // Item long-pressed on Home or in the 订阅源 lists; its "Manage" dialog toggles favorite / private space.
    var managingFavorite by remember { mutableStateOf<FavoriteItem?>(null) }

    // Bottom bar tabs: Home / Media / Network can be hidden in Settings, Settings itself always stays.
    val visibleDestinations = remember(layout.navHomeVisible, layout.navBrowseVisible, layout.navNetworkVisible) {
        Destination.entries.filter { layout.navVisible(it) }
    }
    val tabs = rememberShellTabs(visibleDestinations)
    val search = rememberShellSearchState()
    val searchBarAlpha = rememberGlassSearchBarAlpha(search.expanded)
    // Navigation keeps the result list composed for the expansion, but the keyboard must go away.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissSearchInput: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    // One scroll behavior + list state per tab so scroll position survives tab switches.
    val homeScroll = MiuixScrollBehavior()
    val browseScroll = MiuixScrollBehavior()
    val settingsScroll = MiuixScrollBehavior()
    val homeList = rememberLazyListState()
    val browseList = rememberLazyListState()
    val settingsList = rememberLazyListState()
    val networkList = rememberLazyListState()
    val searchList = rememberLazyListState()
    val networkState = rememberNetworkPageState()
    val proUnlocked = LocalProUnlocked.current
    val shellContext = androidx.compose.ui.platform.LocalContext.current
    // 订阅源 is Pro only: a saved or stale tab selection falls back to 网络源 while locked.
    LaunchedEffect(proUnlocked, networkState.tab) {
        if (!proUnlocked && networkState.tab == 1) networkState.selectTab(0)
    }

    val destination = tabs.destination
    // A page (Music, ...) set as Home replaces the Home tab: it brings its own top bar, and has no search.
    // M Pro feature: without Pro the regular Home shows and the long-press menu stays closed.
    val homeKind = homePages.active.takeIf { proUnlocked }
    val homeTabIsPage = destination == Destination.Home && homeKind != null
    SideEffect { MusicHomeState.onMainShell = homeTabIsPage && homeKind == LibraryKind.Music }
    var showHomeSwitcher by remember { mutableStateOf(false) }
    var showAiSearchHelp by remember { mutableStateOf(false) }
    // Home / Network have a top-bar sort + view menu; Media and Settings have none.
    val viewPage: ViewPage? = when (destination) {
        Destination.Home -> ViewPage.Home
        // The Media page has no sort button; its sort / layout is chosen inside the lists it opens.
        Destination.Browse -> null
        Destination.Network -> ViewPage.Network
        Destination.Settings -> null
    }
    val sortAnchor = rememberGlassPopupAnchor()
    var showSortMenu by remember { mutableStateOf(false) }
    LaunchedEffect(destination) { showSortMenu = false }
    // Search exists on Home (its three sections, or the scope of the page set as Home) and Media (the device library).
    // The Network tab has it on 订阅源 → 站点 (Pro): it searches the subscriptions' sites.
    val networkSearch = destination == Destination.Network && networkState.tab == 1 &&
        networkState.subTab == SUBTAB_SITES && proUnlocked
    // The Images page has no search of its own, so as the Home tab it offers none either; the 聚合 page has its own search button.
    val searchAvailable = (destination == Destination.Home && homeKind != LibraryKind.Images && homeKind != LibraryKind.Aggregate && homeKind != LibraryKind.Emby) ||
        destination == Destination.Browse || networkSearch
    // While audio plays (music, or a video played as audio only) the bottom search button turns into a
    // spinning cover that reopens the player, and search moves to the top bar.
    // The Music page as the Home tab shows the floating player bar above the navigation bar, but only while music plays
    // (a video played as audio does not count). The bar has the 歌单 and search buttons, so the top bar and the
    // navigation bar's round button give theirs up.
    val musicHomeBar = homeTabIsPage && homeKind == LibraryKind.Music && nowPlaying != null && !nowPlaying.isVideo
    val coverMode = searchAvailable && nowPlaying != null && !musicHomeBar
    // Browsing down the list folds that bar into the spinning cover beside the navigation bar.
    val musicBar = rememberShellMusicBar(musicHomeBar)
    val openSearch: () -> Unit = {
        search.open(destination, if (homeTabIsPage) homeKind else null)
    }
    val networkScroll = MiuixScrollBehavior()
    val scrollBehavior = when (destination) {
        Destination.Home -> homeScroll
        Destination.Browse -> browseScroll
        Destination.Network -> networkScroll
        Destination.Settings -> settingsScroll
    }
    val listState = when (destination) {
        Destination.Home -> homeList
        Destination.Browse -> browseList
        Destination.Network -> networkList
        Destination.Settings -> settingsList
    }

    LaunchedEffect(destination) {
        if (destination != Destination.Network) {
            networkState.showAddMenu = false
            networkState.showMoreMenu = false
        }
    }
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    // Home content ordered by the Home page's own sort choice.
    val homeView = layout.homeView
    val openedAt = remember(recent) { recent.associate { it.uri to it.updatedAt } }
    val addedAt = remember(library) { library.items.associate { it.uri to it.dateAddedMs } }
    val homeRecent = remember(recent, homeView, addedAt) {
        recent.sortedFor(homeView, opened = { it.updatedAt }, added = { addedAt[it.uri] ?: 0L }, name = { it.title })
    }
    val homeFavorites = remember(favorites, homeView, openedAt) {
        favorites.sortedFor(homeView, opened = { openedAt[it.target] ?: 0L }, added = { it.addedAt }, name = { it.name })
    }
    val homeLibrary = remember(library, homeView, openedAt) {
        library.copy(
            items = library.items.sortedFor(
                homeView,
                opened = { openedAt[it.uri] ?: 0L },
                added = { it.dateAddedMs },
                name = { it.title },
            ),
        )
    }
    val homeLayout = remember(layout) { layout.copy(fileLayout = layout.layoutFor(ViewPage.Home)) }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        AdaptiveNavigation(visibleDestinations, destination, tabs::select, backdrop) {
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
                        progressiveBlur = true,
                        sortAnchor = sortAnchor,
                        onSort = if (viewPage != null) ({ showSortMenu = true }) else null,
                        onOpenSearch = if (coverMode) openSearch else null,
                        network = ShellNetworkActions(
                            addAnchor = networkState.addAnchor,
                            onAdd = {
                                if (networkState.tab == 1) networkState.openSubscriptionAdd() else networkState.showAddMenu = true
                            },
                            moreAnchor = networkState.moreAnchor,
                            onMore = { networkState.showMoreMenu = true },
                        ),
                        // The Help button (AI search prompts for 订阅源) is always there on the Network page.
                        onNetworkHelp = { showAiSearchHelp = true },
                        bottomContent = {
                            if (destination == Destination.Network) {
                                val tabSurface = if (contentUnderTopBar.value) 1f else 0f
                                com.rosenii.player.ui.pages.NetworkTabs(networkState.tab, networkState.subTab, backdrop, tabSurface,
                                    selectTab = {
                                        if (it == 1 && !proUnlocked) shellContext.toastProLocked() else networkState.selectTab(it)
                                    }, selectSubTab = { networkState.subTab = it })
                            }
                        },
                    )
                },
                bottomBar = {
                    ShellBottomBar(
                        backdrop = backdrop,
                        destinations = visibleDestinations,
                        selected = destination,
                        onSelect = tabs::select,
                        // The spinning cover is always available while audio plays, including Network / Settings.
                        nowPlaying = nowPlaying,
                        searchAvailable = searchAvailable,
                        showTrailing = musicBar.coverInNavBar,
                        onOpenPlayer = onOpenPlayer,
                        onOpenSearch = openSearch,
                        // Only once a page was set as Home: without one there is nothing to switch between.
                        homeSwitchEnabled = proUnlocked && homePages.pages.isNotEmpty(),
                        onSwitchHome = { showHomeSwitcher = true },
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
                        // Select mode of the Network page: the action capsules float right above the navigation bar. The
                        // list's bottom padding follows this bar's height, so its last rows stay reachable.
                        if (destination == Destination.Network && networkState.selectionMode) {
                            SelectionActionBar(
                                visible = true,
                                backdrop = backdrop,
                                selectedCount = networkState.selectedCount,
                                deleteText = stringResource(
                                    if (networkState.selectionDisables) R.string.selection_disable_all else R.string.selection_delete_all,
                                ),
                                onSelectAll = networkState::selectAll,
                                onInvert = networkState::invertSelection,
                                onDelete = networkState::requestDeleteSelected,
                                onCancel = networkState::toggleSelectionMode,
                                // On the 订阅 list the last capsule switches the selected subscriptions off instead of cancelling.
                                endText = if (networkState.selectionOnSubscriptions) stringResource(R.string.selection_disable_all) else null,
                                onEnd = if (networkState.selectionOnSubscriptions) networkState::disableSelectedSubscriptions else null,
                                horizontalPadding = 0.dp,
                            )
                        }
                        if (musicHomeBar) {
                            DiscoverFloatingBar(
                                backdrop = backdrop,
                                onSearch = openSearch,
                                onPlaylists = onOpenPlaylists,
                                stacked = true,
                                modifier = musicBar.barModifier,
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().then(musicBar.contentModifier).layerBackdrop(backdrop)) {
                    Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                        ShellPager(tabs) { page ->
                            when (page) {
                                Destination.Home -> if (homeKind != null) {
                                    // The page's own top bar carries the search button only while the bottom one is the cover button.
                                    androidx.compose.runtime.CompositionLocalProvider(LocalMusicHomeBar provides musicHomeBar) {
                                        homePageContent(homeKind, innerPadding.calculateBottomPadding(), coverMode, openSearch)
                                    }
                                } else HomePage(
                                    state = homeList,
                                    scrollBehavior = homeScroll,
                                    contentPadding = innerPadding,
                                    layout = homeLayout,
                                    recent = homeRecent,
                                    library = homeLibrary,
                                    libraryLoading = libraryLoading,
                                    hasMediaPermission = hasMediaPermission,
                                    onRequestPermission = onRequestMediaPermission,
                                    onOpenLibrary = onOpenLibrary,
                                    onPlayRecent = onPlayRecent,
                                    onRemoveRecent = onRemoveRecent,
                                    onPlayMedia = onPlayMedia,
                                    favorites = homeFavorites,
                                    onOpenFavorite = onOpenFavorite,
                                    onManageFavorite = { managingFavorite = it },
                                    onOpenAllFavorites = onOpenAllFavorites,
                                    onOpenPlayHistory = onOpenPlayHistory,
                                    onPullDown = onPullDownHome,
                                )

                                Destination.Browse -> BrowsePage(
                                    state = browseList,
                                    scrollBehavior = browseScroll,
                                    contentPadding = innerPadding,
                                    library = library,
                                    libraryLoading = libraryLoading,
                                    hasMediaPermission = hasMediaPermission,
                                    onRequestPermission = onRequestMediaPermission,
                                    onRefreshLibrary = onRefreshLibrary,
                                    onOpenLibrary = onOpenLibrary,
                                    onOpenImages = onOpenImages,
                                    onOpenFile = onOpenFile,
                                    onPlayStream = onPlayStream,
                                    onPullDown = onPullDownHome,
                                )

                                Destination.Network -> NetworkPage(
                                    state = networkState,
                                    layout = layout.layoutFor(ViewPage.Network),
                                    view = layout.networkView,
                                    listState = networkList,
                                    scrollBehavior = networkScroll,
                                    contentPadding = innerPadding,
                                    onOpenSource = onOpenNetworkSource,
                                    onOpenSite = onOpenVodSite,
                                    onOpenLive = onOpenLive,
                                    privateKeys = privateKeys,
                                    onManage = { managingFavorite = it },
                                )

                                Destination.Settings -> SettingsPage(
                                    state = settingsList,
                                    scrollBehavior = settingsScroll,
                                    contentPadding = innerPadding,
                                    backdrop = backdrop,
                                    layout = layout,
                                    onLayoutChange = onLayoutChange,
                                    themeMode = themeMode,
                                    onThemeModeChange = onThemeModeChange,
                                    language = language,
                                    onLanguageChange = onLanguageChange,
                                    renderMode = renderMode,
                                    onRenderModeChange = onRenderModeChange,
                                    resumePlayback = resumePlayback,
                                    onResumePlaybackChange = onResumePlaybackChange,
                                    backgroundPlayback = backgroundPlayback,
                                    onBackgroundPlaybackChange = onBackgroundPlaybackChange,
                                    filterShortAudio = filterShortAudio,
                                    onFilterShortAudioChange = onFilterShortAudioChange,
                                    onOpenGestureSettings = onOpenGestureSettings,
                                    onOpenGlassAppearance = onOpenGlassAppearance,
                                    media3Enabled = media3Enabled,
                                    onOpenMedia3Settings = onOpenMedia3Settings,
                                    onOpenAudioOutput = onOpenAudioOutput,
                                    proUnlocked = proUnlocked,
                                    onOpenPro = onOpenPro,
                                    onOpenDebug = onOpenDebug,
                                    onOpenMpvConfig = onOpenMpvConfig,
                                    onOpenCacheDownloads = onOpenCacheDownloads,
                                    onOpenAbout = onOpenAbout,
                                    homePages = homePages,
                                    onPickAppHome = onPickAppHome,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (destination == Destination.Network) {
            NetworkPageOverlays(state = networkState, backdrop = backdrop)
        }

        if (viewPage != null) {
            val pageView = layout.view(viewPage)
            PageViewMenu(
                show = showSortMenu,
                onDismissRequest = { showSortMenu = false },
                anchor = sortAnchor,
                backdrop = backdrop,
                page = viewPage,
                effectiveLayout = layout.layoutFor(viewPage),
                view = pageView,
                onViewChange = { onLayoutChange(layout.withView(viewPage, it)) },
            )
        }

        AiSearchHelpSheet(
            show = showAiSearchHelp,
            onDismiss = { showAiSearchHelp = false },
            backdrop = backdrop,
            onCopy = { prompt ->
                val clipboard = shellContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                    as? android.content.ClipboardManager
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("MPlayer", prompt))
                android.widget.Toast.makeText(
                    shellContext,
                    shellContext.getString(R.string.ai_search_copied),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            },
        )

        HomeSwitcherSheet(
            show = showHomeSwitcher,
            onDismissRequest = { showHomeSwitcher = false },
            backdrop = backdrop,
            pages = homePages.pages,
            current = homeKind,
            onSelect = { kind ->
                showHomeSwitcher = false
                onSelectHomePage(kind)
                tabs.select(Destination.Home)
            },
        )

        val manageFavorite = managingFavorite
        ManageDialog(
            show = manageFavorite != null,
            onDismissRequest = { managingFavorite = null },
            backdrop = backdrop,
            name = manageFavorite?.name,
            favorite = manageFavorite != null && favorites.any { it.key == manageFavorite.key },
            onFavoriteChange = { checked ->
                if (manageFavorite != null) onSetFavorite(manageFavorite, checked)
            },
            privateSpace = manageFavorite != null && manageFavorite.key in privateKeys,
            onPrivateChange = { checked ->
                if (manageFavorite != null) onSetPrivate(manageFavorite, checked)
            },
            // 订阅源 站点 / IPTV cards only. They are listed only while enabled, so the switch always starts off; turning it
            // on switches the card off in its subscription and closes the dialog.
            onDisabledChange = if (manageFavorite != null && destination == Destination.Network && networkState.canDisable(manageFavorite)) {
                { on ->
                    if (on) {
                        networkState.disableManaged(manageFavorite)
                        managingFavorite = null
                    }
                }
            } else {
                null
            },
        )

        // The Music page as the Home tab: its tabbed search brings its own header blur (down to its tabs), so the
        // overlay's shorter band is kept off (a zero scroll offset, and glass pills at all times).
        val homeMusicSearch = if (search.target == Destination.Home && search.kind == LibraryKind.Music) {
            LocalMusicNetworkSearch.current
        } else {
            null
        }
        // The 订阅源 search has the same tabbed header.
        val subscriptionSearch = search.target == Destination.Network
        val tabbedSearch = homeMusicSearch != null || subscriptionSearch
        ShellSearchOverlay(
            expanded = search.expanded,
            onDismissRequest = search::close,
            target = search.target,
            kind = search.kind,
            list = searchList,
            blurEnabled = blurEnabled,
            tabbed = tabbedSearch,
        ) { query ->
            val searchKind = search.kind
            if (subscriptionSearch) {
                SubscriptionSearchResults(
                    query = query,
                    state = searchList,
                    groups = subscriptionSearchGroups(networkState.subscriptions, networkState::siteStatus, privateKeys),
                    providerFor = { site, labels ->
                        com.rosenii.player.network.VodProvider(shellContext, site.site, site.spider, labels)
                    },
                    onOpen = { site, item ->
                        dismissSearchInput()
                        onOpenVodResult(site, item.id)
                    },
                )
            } else if (search.target == Destination.Home && searchKind == null) {
                HomeSearchResults(
                    query = query,
                    state = searchList,
                    layout = homeLayout,
                    library = homeLibrary,
                    recent = homeRecent,
                    favorites = homeFavorites,
                    hasMediaPermission = hasMediaPermission,
                    // Keep the search results composed under the pushed page: it expands from the
                    // pressed card and closing it returns to exactly these results.
                    onPlayRecent = {
                        dismissSearchInput()
                        onPlayRecent(it)
                    },
                    onRemoveRecent = onRemoveRecent,
                    onOpenFavorite = {
                        dismissSearchInput()
                        onOpenFavorite(it)
                    },
                    onPlayMedia = {
                        dismissSearchInput()
                        onPlayMedia(it)
                    },
                )
            } else {
                val results: @Composable () -> Unit = {
                    SearchResults(
                        query = query,
                        state = searchList,
                        layout = layout.fileLayout,
                        library = if (search.target == Destination.Home && searchKind != null) library.scopedTo(searchKind) else library,
                        hasMediaPermission = hasMediaPermission,
                        // The Music page as the Home tab searches its bound sites too.
                        network = homeMusicSearch,
                        bottomPadding = if (homeMusicSearch != null) FloatingBarClearance else 24.dp,
                    ) { entry ->
                        dismissSearchInput()
                        onPlayMedia(entry)
                    }
                }
                // The music search carries the floating player bar, like the other music pages.
                if (homeMusicSearch != null) {
                    SearchResultsWithFloatingBar(onClose = { dismissSearchInput(); search.close() }, content = results)
                } else {
                    results()
                }
            }
        }
    }
}
