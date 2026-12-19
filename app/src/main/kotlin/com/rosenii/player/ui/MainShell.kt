package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.core.Animatable
import top.yukonga.miuix.kmp.glass.GlassMotion
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.rosenii.player.ui.pages.BrowsePage
import com.rosenii.player.ui.pages.HomePage
import com.rosenii.player.ui.pages.NetworkPage
import com.rosenii.player.ui.pages.NetworkPageOverlays
import com.rosenii.player.ui.pages.rememberNetworkPageState
import com.rosenii.player.ui.pages.HomeSearchResults
import com.rosenii.player.ui.pages.SearchResults
import com.rosenii.player.ui.pages.SUBTAB_SITES
import com.rosenii.player.ui.pages.SearchResultsTopGap
import com.rosenii.player.ui.pages.SubscriptionSearchResults
import com.rosenii.player.ui.pages.subscriptionSearchGroups
import com.rosenii.player.ui.pages.SettingsPage
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import kotlinx.coroutines.launch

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
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()

    // Records the page content so the glass bars can sample it.
    val backdrop = rememberLayerBackdrop()

    // Item long-pressed on Home or in the 订阅源 lists; its "Manage" dialog toggles favorite / private space.
    var managingFavorite by remember { mutableStateOf<FavoriteItem?>(null) }

    // Bottom bar tabs: Home / Media / Network can be hidden in Settings, Settings itself always stays.
    val visibleDestinations = remember(layout.navHomeVisible, layout.navBrowseVisible, layout.navNetworkVisible) {
        Destination.entries.filter { layout.navVisible(it) }
    }
    var selected by rememberSaveable { mutableIntStateOf(visibleDestinations.first().ordinal) }
    // Tabs are pages of a pager so a bottom-bar switch slides left/right with miuix's pager spring.
    // `selected` moves immediately (bar highlight, title), the pager catches up with the spring.
    val pagerState = rememberPagerState(initialPage = selected, pageCount = { Destination.entries.size })
    val pagerScope = rememberCoroutineScope()
    val selectTab: (Int) -> Unit = { index ->
        if (index != selected) {
            selected = index
            pagerScope.launch { pagerState.springAnimateToPage(index) }
        }
    }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    // Navigation keeps the result list composed for the expansion, but the keyboard must go away.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissSearchInput: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    // The search overlay searches whatever the tab it was opened from shows.
    var searchTarget by rememberSaveable { mutableIntStateOf(Destination.Home.ordinal) }
    // A page set as Home searches its own scope (videos, music, everything) instead of the regular Home's sections.
    var searchKindName by rememberSaveable { mutableStateOf<String?>(null) }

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

    val destination = Destination.entries[selected]
    // A tab hidden while selected (e.g. a restored state) falls back to the first visible one.
    LaunchedEffect(visibleDestinations, selected) {
        if (destination !in visibleDestinations) selectTab(visibleDestinations.first().ordinal)
    }
    // A page (Music, ...) set as Home replaces the Home tab: it brings its own top bar, and has no search.
    // M Pro feature: without Pro the regular Home shows and the long-press menu stays closed.
    val homeKind = homePages.active.takeIf { proUnlocked }
    val homeTabIsPage = destination == Destination.Home && homeKind != null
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
    // Browsing down the list folds that bar into the spinning cover beside the navigation bar; scrolling back restores it.
    var barCollapsed by remember { mutableStateOf(false) }
    LaunchedEffect(musicHomeBar) { if (!musicHomeBar) barCollapsed = false }
    val coverInNavBar = !musicHomeBar || barCollapsed
    // The navigation bar animates its trailing button with this same spring, so the two move as one.
    val barCollapse = animateFloatAsState(
        targetValue = if (musicHomeBar && barCollapsed) 1f else 0f,
        animationSpec = GlassMotion.navShowHide(),
        label = "musicBarCollapse",
    )
    val collapseThreshold = with(LocalDensity.current) { 24.dp.toPx() }
    val barScrollConnection = remember(collapseThreshold) {
        object : NestedScrollConnection {
            // Distance dragged in one direction; turning around starts over, so a jittery finger does not flicker.
            private var travel = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Only what the list really scrolled under the finger: not flings, not pulls past an edge.
                if (source == NestedScrollSource.UserInput && consumed.y != 0f) {
                    if (travel * consumed.y < 0f) travel = 0f
                    travel += consumed.y
                    if (travel <= -collapseThreshold) barCollapsed = true
                    if (travel >= collapseThreshold) barCollapsed = false
                }
                return Offset.Zero
            }
        }
    }
    val openSearch: () -> Unit = {
        searchTarget = selected
        searchKindName = if (homeTabIsPage) homeKind?.name else null
        searchExpanded = true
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

    val navLabels = visibleDestinations.map { stringResource(it.label) }
    val navItems = remember(navLabels, visibleDestinations) {
        visibleDestinations.mapIndexed { i, d -> GlassNavigationItem(d.icon, navLabels[i]) }
    }
    val searchDescription = stringResource(R.string.action_search)
    val nowPlayingDescription = stringResource(R.string.now_playing_open)
    val searchIcon = MiuixIcons.Symbol.Search.toImageVector()

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                if (!homeTabIsPage) GlassTopAppBar(
                    title = stringResource(destination.label),
                    isContentScrolled = contentUnderTopBar.value,
                    contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = true,
                    style = style,
                    // On the Network page the search button that audio playback displaced sits at the top left.
                    // The Help button (AI search prompts for 订阅源) is always there on the Network page.
                    navigationIcon = {
                        if (destination == Destination.Network) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconButton(onClick = { showAiSearchHelp = true }) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Help.toImageVector(),
                                        contentDescription = stringResource(R.string.network_help),
                                        modifier = Modifier.size(28.dp),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                                if (coverMode) {
                                    Spacer(Modifier.width(4.dp))
                                    GlassIconButton(onClick = openSearch) {
                                        Icon(
                                            imageVector = searchIcon,
                                            contentDescription = searchDescription,
                                            modifier = Modifier.size(28.dp),
                                            tint = MiuixTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    },
                    actions = {
                        val showSort = viewPage != null
                        if (showSort) {
                            GlassIconButton(
                                onClick = { showSortMenu = true },
                                modifier = Modifier.glassPopupAnchor(
                                    anchor = sortAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                    floating = true,
                                ),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Sort1.toImageVector(),
                                    contentDescription = stringResource(R.string.sort_title),
                                    modifier = Modifier
                                        .size(28.dp)
                                        .glassPopupAnchorContent(sortAnchor),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            if (destination == Destination.Network) Spacer(Modifier.width(4.dp))
                        }
                        if (coverMode && destination != Destination.Network) {
                            if (showSort) Spacer(Modifier.width(4.dp))
                            GlassIconButton(onClick = openSearch) {
                                Icon(
                                    imageVector = searchIcon,
                                    contentDescription = searchDescription,
                                    modifier = Modifier.size(28.dp),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        if (destination == Destination.Network) {
                            GlassIconButton(
                                onClick = {
                                    // On the subscription tab "+" opens the add-subscription dialog directly.
                                    if (networkState.tab == 1) networkState.openSubscriptionAdd() else networkState.showAddMenu = true
                                },
                                modifier = Modifier.glassPopupAnchor(
                                    anchor = networkState.addAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                    floating = true,
                                ),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                                    contentDescription = stringResource(R.string.network_add),
                                    modifier = Modifier
                                        .size(28.dp)
                                        .glassPopupAnchorContent(networkState.addAnchor),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            GlassIconButton(
                                onClick = { networkState.showMoreMenu = true },
                                modifier = Modifier.glassPopupAnchor(
                                    anchor = networkState.moreAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                    floating = true,
                                ),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.More.toImageVector(),
                                    contentDescription = stringResource(R.string.network_more),
                                    modifier = Modifier
                                        .size(28.dp)
                                        .glassPopupAnchorContent(networkState.moreAnchor),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                    bottomContent = {
                        if (destination == Destination.Network) {
                            val tabSurface = if (contentUnderTopBar.value) 1f else 0f
                            Column(
                                modifier = Modifier
                                    .padding(horizontal = PageHorizontalPadding)
                                    .padding(top = 6.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                GlassSegmentedTabRow(
                                    tabs = listOf(
                                        stringResource(R.string.network_tab_sources),
                                        stringResource(R.string.network_tab_subscriptions),
                                    ),
                                    selectedIndex = networkState.tab,
                                    onSelect = {
                                        if (it == 1 && !proUnlocked) shellContext.toastProLocked() else networkState.selectTab(it)
                                    },
                                    backdrop = backdrop,
                                    surfaceAlpha = tabSurface,
                                )
                                // Second row under 订阅源: 站点 / IPTV / 订阅.
                                if (networkState.tab == 1) {
                                    GlassTabRow(
                                        tabs = listOf(
                                            stringResource(R.string.network_subtab_sites),
                                            stringResource(R.string.network_subtab_iptv),
                                            stringResource(R.string.network_subtab_subscriptions),
                                        ),
                                        selectedIndex = networkState.subTab,
                                        onSelect = { networkState.subTab = it },
                                        backdrop = backdrop,
                                        surfaceAlpha = tabSurface,
                                        height = GlassTabRowDefaults.NeutralHeight,
                                        colors = GlassTabRowDefaults.neutralColors(),
                                    )
                                }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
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
                            modifier = Modifier.collapseIntoCover { barCollapse.value },
                        )
                    }
                    GlassNavigationBar(
                        items = navItems,
                        selectedIndex = visibleDestinations.indexOf(destination).coerceAtLeast(0),
                        onSelect = { selectTab(visibleDestinations[it].ordinal) },
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth().navFirstItemLongPress(
                            // Only once a page was set as Home: without one there is nothing to switch between.
                            enabled = proUnlocked && homePages.pages.isNotEmpty() && visibleDestinations.first() == Destination.Home,
                            itemCount = navItems.size,
                            hasTrailingAction = coverInNavBar && (nowPlaying != null || searchAvailable),
                            onLongPress = { showHomeSwitcher = true },
                        ),
                        style = style,
                        // The spinning cover is always available while audio plays, including Network / Settings.
                        trailingAction = if (!coverInNavBar) null else if (nowPlaying != null) ({
                            GlassIconButton(
                                onClick = onOpenPlayer,
                                backdrop = backdrop,
                                size = GlassNavigationBarDefaults.Height,
                                style = style,
                                shadow = AppGlass.shadow(GlassShadows.Float),
                                modifier = Modifier.navTransitionSource(
                                    route = Route.Player,
                                    cornerRadius = GlassNavigationBarDefaults.Height * 0.5f,
                                    containerColor = MiuixTheme.colorScheme.surfaceContainer,
                                    shape = CircleShape,
                                    sourceKey = "now-playing-cover",
                                ),
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape((GlassNavigationBarDefaults.Height) / 2),
        ) {
                                SpinningCover(
                                    nowPlaying = nowPlaying,
                                    size = GlassNavigationBarDefaults.Height - 14.dp,
                                    contentDescription = nowPlayingDescription,
                                )
                            }
                        }) else if (searchAvailable) ({
                            GlassIconButton(
                                onClick = openSearch,
                                backdrop = backdrop,
                                size = GlassNavigationBarDefaults.Height,
                                style = style,
                                shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape((GlassNavigationBarDefaults.Height) / 2),
        ) {
                                Icon(
                                    imageVector = searchIcon,
                                    contentDescription = searchDescription,
                                    modifier = Modifier.size(28.dp),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }) else null,
            stroke = AppGlass.navStroke(),
            shadow = AppGlass.shadow(top.yukonga.miuix.kmp.material.GlassShadows.Float),
            material = AppGlass.navMaterial(),
            shape = AppGlass.shapePercent(50),
        )
                }
            },
        ) { innerPadding ->
            val barScroll = if (musicHomeBar) Modifier.nestedScroll(barScrollConnection) else Modifier
            Box(modifier = Modifier.fillMaxSize().then(barScroll).layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        // Switching is driven by the bottom bar only; no swipe between tabs.
                        userScrollEnabled = false,
                        verticalAlignment = Alignment.Top,
                        flingBehavior = PagerDefaults.flingBehavior(
                            state = pagerState,
                            snapAnimationSpec = PagerNavigationSpringSpec,
                        ),
                        key = { it },
                    ) { page ->
                        when (Destination.entries[page]) {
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
        )

        GlassBottomSheet(
            material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
            show = showHomeSwitcher,
            onDismissRequest = { showHomeSwitcher = false },
            backdrop = backdrop,
            title = stringResource(R.string.home_switch_title),
        ) {
            val choose: (LibraryKind?) -> Unit = { kind ->
                showHomeSwitcher = false
                onSelectHomePage(kind)
                selectTab(Destination.Home.ordinal)
            }
            Column(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
                Card {
                    HomeChoiceRow(
                        title = stringResource(R.string.home_default),
                        selected = homeKind == null,
                        onClick = { choose(null) },
                    )
                    homePages.pages.forEach { kind ->
                        HomeChoiceRow(
                            title = if (kind == LibraryKind.Emby) "Emby" else stringResource(
                                when (kind) {
                                    LibraryKind.Videos -> R.string.browse_videos
                                    LibraryKind.Music -> R.string.browse_music
                                    LibraryKind.Folders, LibraryKind.Emby -> R.string.browse_folders
                                    LibraryKind.Images -> R.string.browse_images
                                    LibraryKind.Aggregate -> R.string.aggregate_title
                                },
                            ),
                            selected = homeKind == kind,
                            onClick = { choose(kind) },
                        )
                    }
                }
            }
        }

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
        val homeMusicSearch = if (searchTarget == Destination.Home.ordinal && searchKindName == LibraryKind.Music.name) {
            LocalMusicNetworkSearch.current
        } else {
            null
        }
        // The 订阅源 search has the same tabbed header.
        val subscriptionSearch = searchTarget == Destination.Network.ordinal
        val tabbedSearch = homeMusicSearch != null || subscriptionSearch
        GlassSearchOverlay(
            expanded = searchExpanded,
            onDismissRequest = { searchExpanded = false },
            label = stringResource(
                when {
                    subscriptionSearch -> R.string.subscription_search_label
                    searchTarget != Destination.Home.ordinal -> R.string.search_label
                    searchKindName == LibraryKind.Videos.name -> R.string.search_label_videos
                    searchKindName == LibraryKind.Music.name -> R.string.search_label_music
                    searchKindName != null -> R.string.search_label
                    else -> R.string.search_label_home
                },
            ),
            scrollMaterialThreshold = if (tabbedSearch) Dp.Unspecified else SearchResultsTopGap,
            scrollOffset = {
                if (tabbedSearch) {
                    0f
                } else if (searchList.firstVisibleItemIndex > 0) {
                    Float.MAX_VALUE
                } else {
                    searchList.firstVisibleItemScrollOffset.toFloat()
                }
            },
            blurEnabled = blurEnabled,
            style = style,
            searchIcon = searchIcon,
            closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
        ) { query ->
            val searchKind = LibraryKind.entries.firstOrNull { it.name == searchKindName }
            if (subscriptionSearch) {
                SubscriptionSearchResults(
                    query = query,
                    state = searchList,
                    groups = subscriptionSearchGroups(networkState, privateKeys),
                    onOpen = { site, item ->
                        dismissSearchInput()
                        onOpenVodResult(site, item.id)
                    },
                )
            } else if (searchTarget == Destination.Home.ordinal && searchKind == null) {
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
                        library = if (searchTarget == Destination.Home.ordinal && searchKind != null) library.scopedTo(searchKind) else library,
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
                    SearchResultsWithFloatingBar(onClose = { dismissSearchInput(); searchExpanded = false }, content = results)
                } else {
                    results()
                }
            }
        }
    }
}

/** Outer Scaffold keeps the popup host outside the page that the glass bars record. */
@Composable
fun ShellHost(
    modifier: Modifier = Modifier,
    containerColor: Color = MiuixTheme.colorScheme.surface,
    content: @Composable BoxScope.() -> Unit,
) {
    Scaffold(modifier = modifier, containerColor = containerColor, contentWindowInsets = WindowInsets(0)) {
        Box(modifier = Modifier.fillMaxSize(), content = content)
    }
}

/** What the bottom bar needs to know about the audio that is currently playing. */
data class NowPlaying(
    val uri: String?,
    /** Cover address of a streamed song (its stream has no tags to read); null for local files. */
    val artwork: String? = null,
    /** True for a video played as audio only: its cover is a video frame instead of embedded artwork. */
    val isVideo: Boolean,
    /** False while paused: the cover keeps its angle but stops turning. */
    val spinning: Boolean,
)

/**
 * Shrinks the floating player bar into the spot of the cover button at the right end of the navigation bar below it
 * ([progress] 0 = shown, 1 = gone). The bar keeps its layout height, so the list above never jumps; once gone it is
 * not placed, so it takes no touches.
 */
private fun Modifier.collapseIntoCover(progress: () -> Float): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (progress() < 0.99f) placeable.place(0, 0)
        }
    }
    .graphicsLayer {
        val p = progress().coerceIn(0f, 1f)
        val coverRadius = GlassNavigationBarDefaults.Height.toPx() / 2f
        transformOrigin = TransformOrigin(if (size.width > 0f) 1f - coverRadius / size.width else 1f, 0.5f)
        scaleX = 1f - 0.84f * p
        scaleY = scaleX
        // From this bar's centre to the cover's: half this bar, the 12 dp gap, half the navigation bar.
        translationY = p * (size.height / 2f + 12.dp.toPx() + coverRadius)
        alpha = (1f - 1.25f * p).coerceAtLeast(0f)
        // Keeps the glass buttons' shadows from being clipped by an offscreen layer while fading.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }

/** Round cover of the playing audio. Turns clockwise at a constant speed while [NowPlaying.spinning]. */
@Composable
private fun SpinningCover(
    nowPlaying: NowPlaying,
    size: androidx.compose.ui.unit.Dp,
    contentDescription: String,
) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(nowPlaying.spinning) {
        if (nowPlaying.spinning) {
            while (isActive) {
                angle.animateTo(angle.value + 360f, tween(durationMillis = 12_000, easing = LinearEasing))
                // Keep the value small; 360 degrees is the same picture as 0.
                angle.snapTo(angle.value % 360f)
            }
        }
    }
    MediaArtwork(
        uri = nowPlaying.artwork ?: nowPlaying.uri,
        isVideo = nowPlaying.isVideo,
        modifier = Modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription }
            .graphicsLayer { rotationZ = angle.value },
        cornerRadius = size / 2,
        iconSize = size * 0.45f,
    )
}

/** One choice of the bottom bar's switch-Home sheet; a check mark shows the one the Home tab shows now. */
@Composable
private fun HomeChoiceRow(title: String, selected: Boolean, onClick: () -> Unit) {
    BasicComponent(
        title = title,
        onClick = onClick,
        endActions = {
            if (selected) {
                Text(text = "\u2713", color = MiuixTheme.colorScheme.primary, fontSize = MiuixTheme.textStyles.body1.fontSize)
            }
        },
    )
}
