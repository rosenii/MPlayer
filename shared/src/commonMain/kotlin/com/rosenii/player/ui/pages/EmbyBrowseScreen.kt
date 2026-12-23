package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.ServerCertificate
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.EmbyCategoryContent
import com.rosenii.player.ui.EmbyDetailContent
import com.rosenii.player.ui.EmbyHeroChrome
import com.rosenii.player.ui.EmbyHomeContent
import com.rosenii.player.ui.EmbySearchOverlay
import com.rosenii.player.ui.FailureView
import com.rosenii.player.ui.LoadingView
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ShellHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The saved pages of the sources: what is shown at once while a page is fetched again. */
interface BrowseCache {
    suspend fun loadItem(source: String, id: String): EmbyItem?
    suspend fun saveItem(source: String, item: EmbyItem)

    /** Memory only and instant: called right before navigating to an item. */
    fun rememberItem(source: String, item: EmbyItem)
    suspend fun loadHome(source: String): EmbyHome?
    suspend fun saveHome(source: String, home: EmbyHome)
    suspend fun loadChildren(source: String, parentId: String): List<EmbyItem>?
    suspend fun saveChildren(source: String, parentId: String, items: List<EmbyItem>)
    suspend fun loadDetail(source: String, id: String): EmbyDetail?
    suspend fun saveDetail(source: String, detail: EmbyDetail)

    /** Forgets every saved page of [source] (the refresh button). */
    suspend fun clearPages(source: String)
}

/** What [EmbyBrowseScreen] needs from the platform. */
interface BrowseHost {
    val cache: BrowseCache
    fun toast(message: String)

    /** Keeps the status bar icons readable over the page. */
    @Composable
    fun StatusBarIcons(darkBackground: Boolean)

    fun logPlaybackError(title: String, error: Exception?) {}
}

/** The videos next to the one being started (episodes of a play line, or the videos of a library). */
class BrowseQueue(
    val title: String,
    val items: List<EmbyItem>,
    val current: EmbyItem,
    /** The source that resolves them: another site than the page's own once one was picked. */
    val provider: EmbyBackend,
)

private sealed interface EmbyPage {
    data object Home : EmbyPage

    /** Opened for a specific item (initialPath) whose page type is not known yet; shows loading, never the home page. */
    data object Pending : EmbyPage
    data class Library(val item: EmbyItem) : EmbyPage
    data class Detail(val item: EmbyItem) : EmbyPage
}

private sealed interface EmbyLoad {
    data object Loading : EmbyLoad
    data class Failed(val reason: RemoteException.Reason, val detail: String?) : EmbyLoad
    data class HomeData(val home: EmbyHome) : EmbyLoad
    data class Children(val items: List<EmbyItem>) : EmbyLoad
    data class DetailData(val detail: EmbyDetail) : EmbyLoad
}

private val EMBY_LIBRARY_TYPES = setOf("CollectionFolder", "UserView")

/** Gap between the buttons in the top bar's action slot (the same 4 dp the app's other top bars use). */
private val ActionButtonGap = 4.dp

/**
 * Emby with its own full-bleed home and detail pages: the home has a backdrop carousel, a media row and
 * one shelf per library; the library is a three-column poster grid; the detail page is a backdrop hero
 * with seasons and episodes. TopAppBar is intentionally absent on home/detail; the content starts under
 * the status bar and the overlay buttons provide navigation.
 */
@Composable
fun EmbyBrowseScreen(
    host: BrowseHost,
    title: String,
    provider: EmbyBackend,
    sourceId: Long,
    onBack: () -> Unit,
    onOpenFolder: (itemId: String) -> Unit,
    onPlay: (itemId: String, url: String, title: String, startPositionMs: Long, queue: BrowseQueue?) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (String) -> Unit = {},
    /**
     * A song of a music source: start the music player on it; [following] are the songs after it on this page.
     * Null = songs play as videos.
     */
    onPlayAudio: ((provider: EmbyBackend, item: EmbyItem, url: String, following: List<EmbyItem>, title: String) -> Unit)? = null,
    /** The route [onOpenFolder] pushes for an item; the cards expand into it. Defaults to the source's own page. */
    routeOf: ((itemId: String) -> Route)? = null,
    /** The favorite a detail page stands for; null = the page has no favorite button. */
    favoriteOf: ((EmbyItem) -> FavoriteItem)? = null,
    isFavorite: (key: String) -> Boolean = { false },
    onToggleFavorite: (FavoriteItem) -> Unit = {},
    /** A site's home page: the「选择站点」capsule right of the back button, to switch to another site. Null = none. */
    siteSwitcher: SiteSwitcher? = null,
    /**
     * A site's home page as the app's Home tab: no back button, and the content stays above [bottomPadding] of bottom
     * bar (which already includes the system navigation bar).
     */
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    /** Home pages only: adds a「更多」button (刷新 / 设为应用首页) to the top bar. Null = the plain refresh button. */
    appHome: AppHomeAction? = null,
    /** A VOD title's detail page: the other sites of the same subscription that have this title (shown above the lines). */
    detailSites: DetailSites? = null,
) {
    CompositionLocalProvider(LocalEmbyItemRoute provides (routeOf ?: { id -> Route.Remote(sourceId, id) })) {
        EmbyBrowseScreenContent(
            host = host,
            title = title,
            baseProvider = provider,
            sourceId = sourceId,
            onBack = onBack,
            onOpenFolder = onOpenFolder,
            onPlay = onPlay,
            onPlayAudio = onPlayAudio,
            initialPath = initialPath,
            certificateTrusted = certificateTrusted,
            onTrustCertificate = onTrustCertificate,
            favoriteOf = favoriteOf,
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
            siteSwitcher = siteSwitcher,
            embedded = embedded,
            bottomPadding = bottomPadding,
            appHome = appHome,
            detailSites = detailSites,
        )
    }
}

/** A title for comparing across sites: lower case, letters and digits only. */
fun normalizeVodTitle(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }

/** What the home page's「更多」menu needs for「设为应用首页」: whether this page is the app's Home now, and the toggle. */
@Immutable
class AppHomeAction(val isAppHome: Boolean, val onToggle: () -> Unit)

/** Route that opening an item's page pushes; the item's card is the source of that page's expansion. */
private val LocalEmbyItemRoute = compositionLocalOf<(String) -> Route> { { id -> Route.Remote(0L, id) } }

@Composable
private fun EmbyBrowseScreenContent(
    host: BrowseHost,
    title: String,
    baseProvider: EmbyBackend,
    sourceId: Long,
    onBack: () -> Unit,
    onOpenFolder: (itemId: String) -> Unit,
    onPlay: (itemId: String, url: String, title: String, startPositionMs: Long, queue: BrowseQueue?) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (String) -> Unit = {},
    onPlayAudio: ((provider: EmbyBackend, item: EmbyItem, url: String, following: List<EmbyItem>, title: String) -> Unit)? = null,
    favoriteOf: ((EmbyItem) -> FavoriteItem)? = null,
    isFavorite: (key: String) -> Boolean = { false },
    onToggleFavorite: (FavoriteItem) -> Unit = {},
    siteSwitcher: SiteSwitcher? = null,
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    appHome: AppHomeAction? = null,
    detailSites: DetailSites? = null,
) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<EmbyPage>(if (initialPath.isBlank()) EmbyPage.Home else EmbyPage.Pending) }
    var openedInitialPath by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var load by remember(page) { mutableStateOf<EmbyLoad>(EmbyLoad.Loading) }
    // Paged libraries (VOD): the next page to ask for, whether the end was reached, and a request in flight.
    var nextPage by remember(page) { mutableIntStateOf(2) }
    var endReached by remember(page) { mutableStateOf(false) }
    var loadingMore by remember(page) { mutableStateOf(false) }
    var moreFailures by remember(page) { mutableIntStateOf(0) }
    // Detail pages: switching the site / play line / season only swaps the lists below the title, the page itself
    // stays. [provider] is the one of the site whose lines are shown ([baseProvider] unless another site was picked).
    var overrideProvider by remember(page) { mutableStateOf<EmbyBackend?>(null) }
    val provider: EmbyBackend = overrideProvider ?: baseProvider
    // The site the row highlights (null = this page's own site) and the site whose data is on screen right now.
    var activeSite by remember(page) { mutableStateOf<String?>(null) }
    var dataSite by remember(page) { mutableStateOf<String?>(null) }
    var switching by remember(page) { mutableStateOf(false) }
    var siteSwitching by remember(page) { mutableStateOf(false) }
    val siteDetails = remember(page) { HashMap<String, EmbyDetail>() }
    val siteProviders = remember(page) { HashMap<String, EmbyBackend>() }
    val lineEpisodes = remember(page) { HashMap<String, List<EmbyItem>>() }
    val switchJob = remember(page) { arrayOfNulls<Job>(1) }
    val originSite = detailSites?.current.orEmpty()
    var pendingCertificate by remember { mutableStateOf<ServerCertificate?>(null) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchList = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var inspecting by remember { mutableStateOf(false) }
    val certificateReadFailed = stringResource(Res.string.remote_cert_read_failed)
    val playFailed = stringResource(Res.string.remote_play_failed)
    val switchFailed = stringResource(Res.string.vod_switch_failed)
    val favoriteAdded = stringResource(Res.string.favorite_added)
    val inspectCertificate: () -> Unit = inspect@{
        if (inspecting) return@inspect
        scope.launch {
            inspecting = true
            try {
                val certificate = provider.inspectCertificate()
                if (certificate != null) {
                    pendingCertificate = certificate
                } else {
                    host.toast(certificateReadFailed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                host.toast(certificateReadFailed)
            } finally {
                inspecting = false
            }
        }
    }

    LaunchedEffect(baseProvider, initialPath, reload) {
        if (initialPath.isBlank() || openedInitialPath) return@LaunchedEffect
        val id = initialPath.substringAfterLast('/')
        val source = baseProvider.cacheKey
        fun pageFor(item: EmbyItem): EmbyPage =
            if (item.type in EMBY_LIBRARY_TYPES) EmbyPage.Library(item) else EmbyPage.Detail(item)
        // Item already known (just clicked, or seen before): open its page at once, no home page in between.
        val known = host.cache.loadItem(source, id)
        if (known != null) {
            openedInitialPath = true
            page = pageFor(known)
            return@LaunchedEffect
        }
        load = EmbyLoad.Loading
        try {
            val detail = baseProvider.detail(id) ?: throw RemoteException(RemoteException.Reason.NotFound)
            host.cache.saveItem(source, detail.item)
            host.cache.saveDetail(source, detail)
            openedInitialPath = true
            page = pageFor(detail.item)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            load = EmbyLoad.Failed(e.reason, e.message)
        } catch (e: Exception) {
            load = EmbyLoad.Failed(RemoteException.Reason.Server, e.message)
        }
    }
    // Set by the refresh button: the next load ignores the saved pages and fetches everything again.
    val skipCache = remember { booleanArrayOf(false) }
    val refresh: () -> Unit = {
        scope.launch {
            host.cache.clearPages(baseProvider.cacheKey)
            skipCache[0] = true
            switchJob[0]?.cancel()
            overrideProvider = null
            activeSite = null
            dataSite = null
            switching = false
            siteSwitching = false
            siteDetails.clear()
            siteProviders.clear()
            lineEpisodes.clear()
            load = EmbyLoad.Loading
            reload++
        }
    }
    LaunchedEffect(baseProvider, page, reload) {
        val current = page
        if (current == EmbyPage.Pending) return@LaunchedEffect
        val source = baseProvider.cacheKey
        val forceFresh = skipCache[0]
        skipCache[0] = false
        // Show the last saved result at once (also after an app restart), then refresh in the background.
        // After the refresh button nothing is shown from the cache.
        val cached: EmbyLoad? = if (forceFresh) null else when (current) {
            EmbyPage.Pending -> null
            EmbyPage.Home -> host.cache.loadHome(source)?.let { EmbyLoad.HomeData(it) }
            is EmbyPage.Library -> host.cache.loadChildren(source, current.item.id)?.let { EmbyLoad.Children(it) }
            is EmbyPage.Detail -> host.cache.loadDetail(source, current.item.id)?.let { EmbyLoad.DetailData(it) }
        }
        load = cached ?: EmbyLoad.Loading
        try {
            val fresh: EmbyLoad = when (current) {
                EmbyPage.Pending -> return@LaunchedEffect
                EmbyPage.Home -> baseProvider.home().also { h -> host.cache.saveHome(source, h) }.let { EmbyLoad.HomeData(it) }

                is EmbyPage.Library -> baseProvider.children(current.item.id).also { list ->
                    nextPage = 2
                    endReached = false
                    moreFailures = 0
                    host.cache.saveChildren(source, current.item.id, list)
                }.let { EmbyLoad.Children(it) }

                is EmbyPage.Detail -> {
                    val detail = baseProvider.detail(current.item.id)
                        ?: throw RemoteException(RemoteException.Reason.NotFound)
                    host.cache.saveDetail(source, detail)
                    EmbyLoad.DetailData(detail)
                }
            }
            // A site picked on the detail page owns the screen; the page's own site is kept for switching back.
            if (dataSite == null && activeSite == null) {
                load = fresh
            } else if (fresh is EmbyLoad.DetailData) {
                siteDetails[originSite] = fresh.detail
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            if (cached == null) load = EmbyLoad.Failed(e.reason, e.message)
        } catch (e: Exception) {
            if (cached == null) load = EmbyLoad.Failed(RemoteException.Reason.Server, e.message)
        }
    }

    // 线路 / 季: only the episode list is replaced, the rest of the page stays as it is.
    val selectSeason: (EmbyItem) -> Unit = select@{ season ->
        val shown = (load as? EmbyLoad.DetailData)?.detail ?: return@select
        if (siteSwitching || season.id == shown.selectedSeason?.id) return@select
        switchJob[0]?.cancel()
        val chosen = shown.seasons.firstOrNull { it.id == season.id } ?: season
        val key = "${dataSite.orEmpty()}|${season.id}"
        val known = lineEpisodes[key]
        if (known != null) {
            switching = false
            load = EmbyLoad.DetailData(shown.copy(episodes = known, selectedSeason = chosen))
            return@select
        }
        // The new line is highlighted at once, its episodes replace the old ones when they arrive.
        load = EmbyLoad.DetailData(shown.copy(selectedSeason = chosen))
        switching = true
        val backend = provider
        switchJob[0] = scope.launch {
            try {
                val fresh = backend.detail(season.id)
                val list = fresh?.let { it.episodes.ifEmpty { it.children } }.orEmpty()
                val now = (load as? EmbyLoad.DetailData)?.detail
                if (now != null && now.selectedSeason?.id == chosen.id) {
                    lineEpisodes[key] = list
                    load = EmbyLoad.DetailData(now.copy(episodes = list))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                host.toast(switchFailed)
            } finally {
                if (isActive) switching = false
            }
        }
    }
    // 站点: the lines and episodes of the title on another site replace the ones shown.
    val selectSite: (DetailSiteMatch?) -> Unit = select@{ match ->
        val sites = detailSites ?: return@select
        if (sites.open == null) {
            match?.let(sites.onSelect)
            return@select
        }
        val target = match?.site
        if (target == activeSite && !siteSwitching) return@select
        val shown = (load as? EmbyLoad.DetailData)?.detail ?: return@select
        switchJob[0]?.cancel()
        siteDetails[dataSite ?: originSite] = shown
        val previousActive = activeSite
        activeSite = target
        val applyDetail: (String?, EmbyBackend?, EmbyDetail) -> Unit = { site, backend, detail ->
            overrideProvider = backend
            dataSite = site
            load = EmbyLoad.DetailData(detail)
        }
        val cached = siteDetails[target ?: originSite]
        if (cached != null) {
            switching = false
            siteSwitching = false
            applyDetail(target, target?.let { siteProviders[it] }, cached)
            return@select
        }
        if (match == null) return@select
        switching = true
        siteSwitching = true
        switchJob[0] = scope.launch {
            try {
                val opened = sites.open!!.invoke(match)
                if (opened == null) {
                    activeSite = previousActive
                    host.toast(switchFailed)
                } else {
                    val (backend, other) = opened
                    val hero = (siteDetails[originSite] ?: shown).item
                    val merged = other.copy(
                        // The title's cover and text stay; only what plays comes from the other site.
                        item = hero.copy(isFolder = other.item.isFolder, mediaType = other.item.mediaType, playUrl = other.item.playUrl),
                        episodes = other.episodes.ifEmpty { if (other.item.isPlayable) listOf(other.item) else other.children },
                    )
                    siteProviders[match.site] = backend
                    siteDetails[match.site] = merged
                    applyDetail(match.site, backend, merged)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                activeSite = previousActive
                host.toast(switchFailed)
            } finally {
                if (isActive) {
                    switching = false
                    siteSwitching = false
                }
            }
        }
    }

    // A song of a music source joins the music player's queue: it starts alone, and the platform queues the songs
    // after it on this page behind it.
    val playAudio: (EmbyItem, String) -> Unit = { item, url ->
        val following = when (val shown = load) {
            is EmbyLoad.DetailData -> shown.detail.episodes.ifEmpty { shown.detail.children }
            is EmbyLoad.Children -> shown.items
            else -> emptyList()
        }.filter { it.isPlayable }.dropWhile { it.id != item.id }.drop(1)
        onPlayAudio?.invoke(provider, item, url, following, title)
    }
    val playItem: (EmbyItem) -> Unit = { item ->
        if (item.isPlayable) {
            val start = if (item.played) 0L else item.resumeMs
            // The player's playlist: the episodes of the season / play line this page shows, or the other
            // videos of the library list. IPTV channels have their own channel list.
            val queue = if (provider.playsOnOpen) null else when (val shown = load) {
                is EmbyLoad.DetailData -> BrowseQueue(
                    title = shown.detail.selectedSeason?.name ?: shown.detail.item.name,
                    items = shown.detail.episodes.ifEmpty { shown.detail.children },
                    current = item,
                    provider = provider,
                )

                is EmbyLoad.Children -> BrowseQueue(title, shown.items, item, provider)
                else -> null
            }
            val deliver: (String) -> Unit = { url ->
                if (onPlayAudio != null && provider.isAudioUrl(url)) {
                    playAudio(item, url)
                } else {
                    onPlay(item.id, url, item.displayTitle, start, queue)
                }
            }
            val immediate = provider.immediatePlaybackUrl(item)
            if (immediate != null) {
                deliver(immediate)
            } else {
                scope.launch {
                    try {
                        deliver(provider.playbackUrl(item))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        host.logPlaybackError("Could not play ${item.displayTitle}", e)
                        host.toast(playFailed)
                    }
                }
            }
        }
    }
    val playOrResolve: (EmbyItem) -> Unit = { item ->
        // The detail page's own button plays the line the page shows (VOD: the line picked in the line menu).
        val shownEpisode = (load as? EmbyLoad.DetailData)?.detail
            ?.takeIf { provider.playsShownSeason && it.item.id == item.id }
            ?.episodes?.firstOrNull()
        if (item.isPlayable) {
            playItem(item)
        } else if (shownEpisode != null) {
            playItem(shownEpisode)
        } else {
            scope.launch {
                try {
                    val target = provider.firstPlayable(item)
                    if (target != null) {
                        playItem(target)
                    } else {
                        host.logPlaybackError("Nothing to play in ${item.displayTitle}", null)
                        host.toast(playFailed)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    host.logPlaybackError("Could not play ${item.displayTitle}", e)
                    host.toast(playFailed)
                }
            }
        }
    }
    val loadMore: () -> Unit = more@{
        val library = page as? EmbyPage.Library ?: return@more
        if (!provider.pagedChildren || loadingMore || endReached || load !is EmbyLoad.Children) return@more
        loadingMore = true
        scope.launch {
            try {
                val list = provider.childrenPage(library.item.id, nextPage)
                // The user may have left this page (or refreshed it) while the request ran.
                val shown = load as? EmbyLoad.Children
                if (page != library || shown == null) return@launch
                val known = shown.items.mapTo(HashSet()) { it.id }
                val fresh = list.filter { known.add(it.id) }
                if (fresh.isEmpty()) {
                    endReached = true
                } else {
                    nextPage++
                    moreFailures = 0
                    load = EmbyLoad.Children(shown.items + fresh)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A few retries (the next scroll or the loop below asks again), then stop.
                if (++moreFailures >= 3) endReached = true
            } finally {
                loadingMore = false
            }
        }
    }
    val openFolder: (EmbyItem) -> Unit = open@{ item ->
        // IPTV channels play straight from the card.
        if (provider.playsOnOpen && item.isPlayable) {
            playItem(item)
            return@open
        }
        // Tell the next page what this item is, so it opens straight on its own page instead of the home page.
        val source = provider.cacheKey
        host.cache.rememberItem(source, item)
        scope.launch { host.cache.saveItem(source, item) }
        onOpenFolder(item.id)
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
            when (val current = load) {
                EmbyLoad.Loading -> EmbyStatusPage(
                    host = host,
                    page = page,
                    title = title,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    LoadingView()
                }

                is EmbyLoad.Failed -> EmbyStatusPage(
                    host = host,
                    page = page,
                    title = title,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    FailureView(
                        reason = current.reason,
                        detail = current.detail,
                        onRetry = { reload++ },
                        onTrustCertificate = if (current.reason == RemoteException.Reason.Certificate) {
                            inspectCertificate
                        } else {
                            null
                        },
                        trustEnabled = !inspecting,
                        onBack = onBack,
                    )
                }

                is EmbyLoad.HomeData -> EmbyHomeView(
                    host = host,
                    title = title,
                    home = current.home,
                    provider = provider,
                    sourceId = sourceId,
                    onBack = onBack,
                    onRefresh = refresh,
                    onOpenLibrary = openFolder,
                    onOpenDetail = openFolder,
                    onSearch = { searchExpanded = true },
                    searchExpanded = searchExpanded,
                    siteSwitcher = siteSwitcher,
                    embedded = embedded,
                    bottomPadding = bottomPadding,
                    appHome = appHome,
                )

                is EmbyLoad.Children -> EmbyCategoryScreen(
                    host = host,
                    title = (page as? EmbyPage.Library)?.item?.name ?: title,
                    entries = current.items,
                    provider = provider,
                    sourceId = sourceId,
                    onBack = onBack,
                    onRefresh = refresh,
                    onOpenDetail = openFolder,
                    onSearch = { searchExpanded = true },
                    searchExpanded = searchExpanded,
                    hasMore = provider.pagedChildren && !endReached,
                    loadingMore = loadingMore,
                    onLoadMore = loadMore,
                )

                is EmbyLoad.DetailData -> EmbyDetailView(
                    host = host,
                    detail = current.detail,
                    provider = provider,
                    sourceId = sourceId,
                    onBack = onBack,
                    onRefresh = refresh,
                    onOpenFolder = openFolder,
                    onPlay = playItem,
                    onPlayOrResolve = playOrResolve,
                    detailSites = detailSites,
                    activeSite = activeSite,
                    switching = switching,
                    onSelectSeason = selectSeason,
                    onSelectSite = selectSite,
                    favorited = favoriteOf?.invoke(current.detail.item)?.let { isFavorite(it.key) } ?: false,
                    onToggleFavorite = favoriteOf?.let { make ->
                        {
                            val favorite = make(current.detail.item)
                            val wasFavorite = isFavorite(favorite.key)
                            onToggleFavorite(favorite)
                            if (!wasFavorite) host.toast(favoriteAdded)
                        }
                    },
                )
            }
        }

        // The same glass search as the app's home page: the top bar fades out while the capsule expands.
        EmbySearchOverlay(
            expanded = searchExpanded,
            onDismiss = { searchExpanded = false },
            provider = provider,
            searchList = searchList,
            detailSource = { embyDetailSource(it, sourceId) },
            onOpenDetail = { item ->
                focusManager.clearFocus()
                keyboardController?.hide()
                openFolder(item)
            },
        )

        val certificate = pendingCertificate
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = certificate != null,
            onDismissRequest = { pendingCertificate = null },
            backdrop = null,
            title = stringResource(Res.string.remote_cert_title),
            summary = stringResource(
                if (certificateTrusted) Res.string.remote_cert_changed_summary else Res.string.remote_cert_summary,
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (certificate != null) {
                    Text(
                        text = stringResource(Res.string.remote_cert_fingerprint),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = certificate.sha256.chunked(2).joinToString(":"),
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButton(
                        onClick = { pendingCertificate = null },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(Res.string.action_cancel))
                    }
                    GlassDialogButton(
                        onClick = {
                            val trusted = certificate
                            pendingCertificate = null
                            if (trusted != null) onTrustCertificate(trusted.sha256)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(Res.string.remote_trust_certificate))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmbyStatusPage(
    host: BrowseHost,
    page: EmbyPage,
    title: String,
    contentPadding: PaddingValues,
    content: @Composable () -> Unit,
) {
    host.StatusBarIcons(darkBackground = false)
    Box(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        content()
    }
}

@Composable
private fun EmbyHomeView(
    host: BrowseHost,
    title: String,
    home: EmbyHome,
    provider: EmbyBackend,
    sourceId: Long,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenLibrary: (EmbyItem) -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
    onSearch: () -> Unit,
    searchExpanded: Boolean,
    siteSwitcher: SiteSwitcher? = null,
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    appHome: AppHomeAction? = null,
) {
    host.StatusBarIcons(darkBackground = false)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val backdrop = rememberLayerBackdrop()
    EmbyHomeContent(
        home = home,
        provider = provider,
        bottomPadding = if (embedded) bottomPadding else navBottom,
        onOpenLibrary = onOpenLibrary,
        onOpenDetail = onOpenDetail,
        detailSource = { embyDetailSource(it, sourceId) },
        librarySource = { embyCategorySource(it, sourceId) },
    ) { listState, background, content ->
        EmbyHeroScaffold(
            backdrop = backdrop,
            listState = listState,
            background = background,
            onBack = onBack,
            onRefresh = onRefresh,
            onSearch = onSearch,
            searchExpanded = searchExpanded,
            siteSwitcher = siteSwitcher,
            embedded = embedded,
            appHome = appHome,
            content = content,
        )
    }
}

@Composable
private fun EmbyCategoryScreen(
    host: BrowseHost,
    title: String,
    entries: List<EmbyItem>,
    provider: EmbyBackend,
    sourceId: Long,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
    onSearch: () -> Unit = {},
    searchExpanded: Boolean = false,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
) {
    host.StatusBarIcons(darkBackground = false)
    EmbyCategoryContent(
        title = title,
        entries = entries,
        provider = provider,
        detailSource = { embyDetailSource(it, sourceId) },
        onBack = onBack,
        onRefresh = onRefresh,
        onOpenDetail = onOpenDetail,
        onSearch = onSearch,
        searchExpanded = searchExpanded,
        hasMore = hasMore,
        loadingMore = loadingMore,
        onLoadMore = onLoadMore,
    )
}

@Composable
private fun EmbyDetailView(
    host: BrowseHost,
    detail: EmbyDetail,
    provider: EmbyBackend,
    sourceId: Long,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenFolder: (EmbyItem) -> Unit,
    onPlay: (EmbyItem) -> Unit,
    onPlayOrResolve: (EmbyItem) -> Unit,
    detailSites: DetailSites? = null,
    /** The site the 站点 row highlights; null = the page's own site. */
    activeSite: String? = null,
    /** A line / season / site is loading: the episode list below is dimmed until it is replaced. */
    switching: Boolean = false,
    onSelectSeason: (EmbyItem) -> Unit = {},
    onSelectSite: (DetailSiteMatch?) -> Unit = {},
    favorited: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
) {
    host.StatusBarIcons(darkBackground = false)
    val backdrop = rememberLayerBackdrop()
    EmbyDetailContent(
        detail = detail,
        provider = provider,
        onOpenFolder = onOpenFolder,
        onPlay = onPlay,
        onPlayOrResolve = onPlayOrResolve,
        detailSites = detailSites,
        activeSite = activeSite,
        switching = switching,
        onSelectSeason = onSelectSeason,
        onSelectSite = onSelectSite,
        detailSource = { embyDetailSource(it, sourceId) },
        playerSource = { embyPlayerSource(it) },
        cardSource = { embyCardSource(it) },
    ) { listState, background, content ->
        EmbyHeroScaffold(
            backdrop = backdrop,
            listState = listState,
            background = background,
            onBack = onBack,
            onRefresh = onRefresh,
            favorited = favorited,
            onToggleFavorite = onToggleFavorite,
            content = content,
        )
    }
}

/**
 * Page frame of the home and detail pages: the regular top app bar (back and refresh, no title) over a
 * full-bleed cover. The bar is transparent at the top, so the cover reaches the status bar, and turns into the
 * progressive-blur glass bar once the content scrolls under it. The content ignores the bar's inset.
 */
@Composable
private fun EmbyHeroScaffold(
    backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop,
    listState: androidx.compose.foundation.lazy.LazyListState,
    background: Color,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSearch: (() -> Unit)? = null,
    searchExpanded: Boolean = false,
    favorited: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    /** Home pages only:「选择站点」capsule right of the back button. */
    siteSwitcher: SiteSwitcher? = null,
    /** Home page as the app's Home tab: no back button. */
    embedded: Boolean = false,
    /** Home pages only: the top bar's「更多」button (刷新 / 设为应用首页) replaces the plain refresh button. */
    appHome: AppHomeAction? = null,
    content: @Composable () -> Unit,
) {
    val switchAnchor = rememberGlassPopupAnchor()
    var showSwitchMenu by remember { mutableStateOf(false) }
    val moreAnchor = rememberGlassPopupAnchor()
    var showMoreMenu by remember { mutableStateOf(false) }
    // The capsule shows the name of the site this page is on.
    val switcherLabel = siteSwitcher?.let { sw ->
        sw.groups.flatMap { it.choices }.firstOrNull { it.key == sw.selectedKey }?.name ?: sw.selectedKey?.substringBefore('|')
    }
    EmbyHeroChrome(
        backdrop = backdrop, listState = listState, background = background, onBack = onBack,
        onRefresh = onRefresh, onSearch = onSearch, searchExpanded = searchExpanded,
        favorited = favorited, onToggleFavorite = onToggleFavorite, embedded = embedded,
        navigationExtra = {
                            if (siteSwitcher != null) {
                                if (!embedded) Spacer(Modifier.width(8.dp))
                                SelectSiteTopBarButton(
                                    label = switcherLabel.orEmpty(),
                                    onClick = { showSwitchMenu = true },
                                    anchor = switchAnchor,
                                )
                            }
        },
        moreButton = if (appHome == null) null else ({
                            GlassIconButton(
                                onClick = { showMoreMenu = true },
                                modifier = Modifier.glassPopupAnchor(
                                    anchor = moreAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                    floating = true,
                                ),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.More.toImageVector(),
                                    contentDescription = stringResource(Res.string.network_more),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp).glassPopupAnchorContent(moreAnchor),
                                )
                            }
        }),
        menus = {
        if (appHome != null) {
            val refreshLabel = stringResource(Res.string.network_refresh)
            val homeLabel = stringResource(if (appHome.isAppHome) Res.string.home_page_unset else Res.string.home_page_set)
            val onRefreshNow by rememberUpdatedState(onRefresh)
            val onToggleHome by rememberUpdatedState(appHome.onToggle)
            val entries = remember(refreshLabel, homeLabel) {
                listOf(
                    DropdownEntry(
                        listOf(
                            DropdownItem(text = refreshLabel, onClick = { showMoreMenu = false; onRefreshNow() }),
                            DropdownItem(text = homeLabel, onClick = { showMoreMenu = false; onToggleHome() }),
                        ),
                    ),
                )
            }
            GlassIconDropdownMenu(
                visuals = AppGlass.popupVisuals(),
                show = showMoreMenu,
                onDismissRequest = { showMoreMenu = false },
                anchor = moreAnchor,
                anchorContent = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.More.toImageVector(),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp),
                    )
                },
                entries = entries,
                backdrop = backdrop,
            )
        }
        if (siteSwitcher != null) {
            AggregateMenu(
                show = showSwitchMenu,
                onDismissRequest = { showSwitchMenu = false },
                anchor = switchAnchor,
                backdrop = backdrop,
                groups = siteSwitcher.groups,
                selectedKey = siteSwitcher.selectedKey,
                onSelect = siteSwitcher.onSelect,
                label = switcherLabel,
            )
        }
        },
        content = content,
    )
}

@Composable
private fun embyCategorySource(item: EmbyItem, sourceId: Long): Modifier =
    Modifier.navTransitionSource(
        route = LocalEmbyItemRoute.current(item.id),
        cornerRadius = 14.dp,
        // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
        shape = RoundedCornerShape(14.dp),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "emby-category-${item.id}",
    )

@Composable
private fun embyDetailSource(item: EmbyItem, sourceId: Long): Modifier =
    Modifier.navTransitionSource(
        route = LocalEmbyItemRoute.current(item.id),
        cornerRadius = 12.dp,
        // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
        shape = RoundedCornerShape(12.dp),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "emby-detail-${item.id}",
    )

@Composable
private fun embyCardSource(item: EmbyItem): Modifier =
    if (item.isPlayable) {
        embyPlayerSource(item)
    } else {
        Modifier
    }

@Composable
private fun embyPlayerSource(item: EmbyItem): Modifier =
    Modifier.navTransitionSource(
        route = Route.Player,
        cornerRadius = 12.dp,
        // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
        shape = RoundedCornerShape(12.dp),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "emby-play-${item.id}",
    )
