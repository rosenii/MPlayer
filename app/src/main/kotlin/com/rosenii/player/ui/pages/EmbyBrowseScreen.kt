package com.rosenii.player.ui.pages

import android.app.Activity
import com.rosenii.player.ui.AppGlass
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.delay
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filter

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.rosenii.player.R
import com.rosenii.player.network.CertFingerprint
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbySection
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.ServerCertificate
import com.rosenii.player.ui.EmbyImage
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.VideoPlaylist
import com.rosenii.player.ui.embyVideoPlaylist
import com.rosenii.player.ui.dominantTint
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.formatDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.ui.StarFillIcon
import com.rosenii.player.ui.StarOutlineIcon
import com.rosenii.player.network.AudioFeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.rosenii.player.network.EmbyCache
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.rosenii.player.ui.musicGlassMaterial
import com.rosenii.player.ui.musicGlassStyle
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.CollapseList
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
private val HeroHeight = 600.dp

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
    title: String,
    provider: EmbyBackend,
    sourceId: Long,
    onBack: () -> Unit,
    onOpenFolder: (itemId: String) -> Unit,
    onPlay: (itemId: String, url: String, title: String, startPositionMs: Long, playlist: VideoPlaylist?) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (String) -> Unit = {},
    /** A song of a music source: start the music player on [start] (the queue's first entry). Null = songs play as videos. */
    onPlayAudioQueue: ((queue: List<MediaEntry>, start: MediaEntry) -> Unit)? = null,
    /** Songs that follow the one just started, resolved in the background; they join the music player's queue. */
    onAppendAudio: ((List<MediaEntry>) -> Unit)? = null,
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
            title = title,
            baseProvider = provider,
            sourceId = sourceId,
            onBack = onBack,
            onOpenFolder = onOpenFolder,
            onPlay = onPlay,
            onPlayAudioQueue = onPlayAudioQueue,
            onAppendAudio = onAppendAudio,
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

/** A site of the same subscription that has the title the detail page shows: [itemId] is the title's id on that site. */
@Immutable
class DetailSiteMatch(val site: String, val itemId: String)

/**
 * The detail page's「站点」row: [find] searches the other sites of this site's subscription for the title and calls
 * `onFound` for each one that has it; [onSelect] opens the title on the chosen site in place of this page.
 */
@Immutable
class DetailSites(
    val current: String,
    val find: suspend (title: String, onFound: (DetailSiteMatch) -> Unit) -> Unit,
    val onSelect: (DetailSiteMatch) -> Unit,
    /**
     * Opens the title on another site without leaving the page: the site's provider and the title's detail there.
     * Null = not supported, [onSelect] replaces the page instead.
     */
    val open: (suspend (DetailSiteMatch) -> Pair<EmbyBackend, EmbyDetail>?)? = null,
)

/** A title for comparing across sites: lower case, letters and digits only. */
fun normalizeVodTitle(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }

/** What the home page's「更多」menu needs for「设为应用首页」: whether this page is the app's Home now, and the toggle. */
@Immutable
class AppHomeAction(val isAppHome: Boolean, val onToggle: () -> Unit)

/** Route that opening an item's page pushes; the item's card is the source of that page's expansion. */
private val LocalEmbyItemRoute = compositionLocalOf<(String) -> Route> { { id -> Route.Remote(0L, id) } }

@Composable
private fun EmbyBrowseScreenContent(
    title: String,
    baseProvider: EmbyBackend,
    sourceId: Long,
    onBack: () -> Unit,
    onOpenFolder: (itemId: String) -> Unit,
    onPlay: (itemId: String, url: String, title: String, startPositionMs: Long, playlist: VideoPlaylist?) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (String) -> Unit = {},
    onPlayAudioQueue: ((queue: List<MediaEntry>, start: MediaEntry) -> Unit)? = null,
    onAppendAudio: ((List<MediaEntry>) -> Unit)? = null,
    favoriteOf: ((EmbyItem) -> FavoriteItem)? = null,
    isFavorite: (key: String) -> Boolean = { false },
    onToggleFavorite: (FavoriteItem) -> Unit = {},
    siteSwitcher: SiteSwitcher? = null,
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    appHome: AppHomeAction? = null,
    detailSites: DetailSites? = null,
) {
    val context = LocalContext.current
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
    val switchJob = remember(page) { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val originSite = detailSites?.current.orEmpty()
    var pendingCertificate by remember { mutableStateOf<ServerCertificate?>(null) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchList = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var inspecting by remember { mutableStateOf(false) }
    val certificateReadFailed = stringResource(R.string.remote_cert_read_failed)
    val playFailed = stringResource(R.string.remote_play_failed)
    val inspectCertificate: () -> Unit = inspect@{
        if (inspecting) return@inspect
        scope.launch {
            inspecting = true
            try {
                val certificate = provider.inspectCertificate()
                if (certificate != null) {
                    pendingCertificate = certificate
                } else {
                    Toast.makeText(context, certificateReadFailed, Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, certificateReadFailed, Toast.LENGTH_SHORT).show()
            } finally {
                inspecting = false
            }
        }
    }

    LaunchedEffect(baseProvider, initialPath, reload) {
        if (initialPath.isBlank() || openedInitialPath) return@LaunchedEffect
        val id = initialPath.substringAfterLast('/')
        val source = baseProvider.cacheKey
        EmbyCache.init(context)
        fun pageFor(item: EmbyItem): EmbyPage =
            if (item.type in EMBY_LIBRARY_TYPES) EmbyPage.Library(item) else EmbyPage.Detail(item)
        // Item already known (just clicked, or seen before): open its page at once, no home page in between.
        val known = withContext(Dispatchers.IO) { EmbyCache.loadItem(source, id) }
        if (known != null) {
            openedInitialPath = true
            page = pageFor(known)
            return@LaunchedEffect
        }
        load = EmbyLoad.Loading
        try {
            val detail = baseProvider.detail(id) ?: throw RemoteException(RemoteException.Reason.NotFound)
            withContext(Dispatchers.IO) {
                EmbyCache.saveItem(source, detail.item)
                EmbyCache.saveDetail(source, detail)
            }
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
            withContext(Dispatchers.IO) { EmbyCache.clearPages(baseProvider.cacheKey) }
            com.rosenii.player.network.EmbyFeaturedPick.clear(baseProvider.cacheKey)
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
        EmbyCache.init(context)
        val forceFresh = skipCache[0]
        skipCache[0] = false
        // Show the last saved result at once (also after an app restart), then refresh in the background.
        // After the refresh button nothing is shown from the cache.
        val cached: EmbyLoad? = if (forceFresh) null else withContext(Dispatchers.IO) {
            when (current) {
                EmbyPage.Pending -> null
                EmbyPage.Home -> EmbyCache.loadHome(source)?.let { EmbyLoad.HomeData(it) }
                is EmbyPage.Library -> EmbyCache.loadChildren(source, current.item.id)?.let { EmbyLoad.Children(it) }
                is EmbyPage.Detail -> EmbyCache.loadDetail(source, current.item.id)?.let { EmbyLoad.DetailData(it) }
            }
        }
        load = cached ?: EmbyLoad.Loading
        try {
            val fresh: EmbyLoad = when (current) {
                EmbyPage.Pending -> return@LaunchedEffect
                EmbyPage.Home -> baseProvider.home().also { h ->
                    withContext(Dispatchers.IO) { EmbyCache.saveHome(source, h) }
                }.let { EmbyLoad.HomeData(it) }

                is EmbyPage.Library -> baseProvider.children(current.item.id).also { list ->
                    nextPage = 2
                    endReached = false
                    moreFailures = 0
                    withContext(Dispatchers.IO) { EmbyCache.saveChildren(source, current.item.id, list) }
                }.let { EmbyLoad.Children(it) }

                is EmbyPage.Detail -> {
                    val detail = baseProvider.detail(current.item.id)
                        ?: throw RemoteException(RemoteException.Reason.NotFound)
                    withContext(Dispatchers.IO) { EmbyCache.saveDetail(source, detail) }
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
                Toast.makeText(context, R.string.vod_switch_failed, Toast.LENGTH_SHORT).show()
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
                val opened = sites.open.invoke(match)
                if (opened == null) {
                    activeSite = previousActive
                    Toast.makeText(context, R.string.vod_switch_failed, Toast.LENGTH_SHORT).show()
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
                Toast.makeText(context, R.string.vod_switch_failed, Toast.LENGTH_SHORT).show()
            } finally {
                if (isActive) {
                    switching = false
                    siteSwitching = false
                }
            }
        }
    }

    // A song of a music source joins the music player's queue: it starts alone, and the songs after it on this page
    // are resolved in the background, a batch at a time, and queued behind it (see AudioFeed).
    val playAudio: (EmbyItem, String) -> Unit = { item, url ->
        val first = AudioFeed.entryFor(item, url, title)
        onPlayAudioQueue?.invoke(listOf(first), first)
        val following = when (val shown = load) {
            is EmbyLoad.DetailData -> shown.detail.episodes.ifEmpty { shown.detail.children }
            is EmbyLoad.Children -> shown.items
            else -> emptyList()
        }.filter { it.isPlayable }.dropWhile { it.id != item.id }.drop(1)
        if (onAppendAudio != null && following.isNotEmpty()) {
            AudioFeed.begin(provider, following, title, url)
            AudioFeed.loadNext(onAppendAudio)
        } else {
            AudioFeed.clear()
        }
    }
    val playItem: (EmbyItem) -> Unit = { item ->
        if (item.isPlayable) {
            val start = if (item.played) 0L else item.resumeMs
            // The player's playlist: the episodes of the season / play line this page shows, or the other
            // videos of the library list. IPTV channels have their own channel list.
            val playlist = if (provider.playsOnOpen) null else when (val shown = load) {
                is EmbyLoad.DetailData -> embyVideoPlaylist(
                    provider = provider,
                    sourceId = sourceId,
                    title = shown.detail.selectedSeason?.name ?: shown.detail.item.name,
                    items = shown.detail.episodes.ifEmpty { shown.detail.children },
                    current = item,
                )
                is EmbyLoad.Children -> embyVideoPlaylist(provider, sourceId, title, shown.items, item)
                else -> null
            }
            val deliver: (String) -> Unit = { url ->
                if (onPlayAudioQueue != null && provider.isAudioUrl(url)) {
                    playAudio(item, url)
                } else {
                    onPlay(item.id, url, item.displayTitle, start, playlist)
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
                        com.rosenii.player.AppLog.playbackError("Could not play ${item.displayTitle}", e)
                        Toast.makeText(context, playFailed, Toast.LENGTH_SHORT).show()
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
                        com.rosenii.player.AppLog.playback("Nothing to play in ${item.displayTitle}")
                        Toast.makeText(context, playFailed, Toast.LENGTH_SHORT).show()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    com.rosenii.player.AppLog.playbackError("Could not play ${item.displayTitle}", e)
                    Toast.makeText(context, playFailed, Toast.LENGTH_SHORT).show()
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
        EmbyCache.rememberItem(provider.cacheKey, item)
        scope.launch(Dispatchers.IO) { EmbyCache.saveItem(provider.cacheKey, item) }
        onOpenFolder(item.id)
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
            when (val current = load) {
                EmbyLoad.Loading -> EmbyStatusPage(
                    page = page,
                    title = title,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    EmbyLoading()
                }

                is EmbyLoad.Failed -> EmbyStatusPage(
                    page = page,
                    title = title,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    EmbyFailure(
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

                is EmbyLoad.Children -> EmbyCategoryView(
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
                            if (!wasFavorite) Toast.makeText(context, R.string.favorite_added, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }

        // The same glass search as the app's home page: the top bar fades out while the capsule expands.
        val searchDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        GlassSearchOverlay(
            expanded = searchExpanded,
            onDismissRequest = { searchExpanded = false },
            label = stringResource(R.string.emby_search_hint),
            scrollMaterialThreshold = SearchResultsTopGap,
            scrollOffset = {
                if (searchList.firstVisibleItemIndex > 0) {
                    Float.MAX_VALUE
                } else {
                    searchList.firstVisibleItemScrollOffset.toFloat()
                }
            },
            blurEnabled = isRuntimeShaderSupported(),
            style = AppGlass.style(searchDark),
            searchIcon = MiuixIcons.Symbol.Search.toImageVector(),
            closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
        ) { query ->
            EmbySearchResults(
                provider = provider,
                sourceId = sourceId,
                query = query,
                state = searchList,
                onOpenDetail = { item ->
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    openFolder(item)
                },
            )
        }

        val certificate = pendingCertificate
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = certificate != null,
            onDismissRequest = { pendingCertificate = null },
            backdrop = null,
            title = stringResource(R.string.remote_cert_title),
            summary = stringResource(
                if (certificateTrusted) R.string.remote_cert_changed_summary else R.string.remote_cert_summary,
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (certificate != null) {
                    Text(
                        text = stringResource(R.string.remote_cert_fingerprint),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = CertFingerprint.pretty(certificate.sha256),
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
                        Text(text = stringResource(R.string.action_cancel))
                    }
                    GlassDialogButton(
                        onClick = {
                            val trusted = certificate
                            pendingCertificate = null
                            if (trusted != null) onTrustCertificate(trusted.sha256)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.remote_trust_certificate))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmbyStatusPage(
    page: EmbyPage,
    title: String,
    contentPadding: PaddingValues,
    content: @Composable () -> Unit,
) {
    val sharedState = detail.toSharedMediaDetail(favorited)
    com.rosenii.player.ui.pages.SharedMediaDetail(
        state = sharedState,
        backdrop = rememberLayerBackdrop(),
        onBack = onBack,
        onSeason = { index -> detail.seasons.getOrNull(index)?.let(onSelectSeason) },
        onEpisode = { episode ->
            (detail.episodes + detail.children).firstOrNull { it.id == episode.id }?.let(onPlayOrResolve)
        },
        onFavorite = { onToggleFavorite?.invoke() },
        onMore = onRefresh,
    )
    return

    /* Android legacy detail renderer retained temporarily for comparison. */
    EmbyStatusBarIcons(darkBackground = false)
    Box(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        content()
    }
}

@Composable
private fun EmbyStatusBarIcons(darkBackground: Boolean) {
    val view = LocalView.current
    val themeDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val effectiveDark = darkBackground || themeDark
    if (!view.isInEditMode) {
        androidx.compose.runtime.DisposableEffect(view, effectiveDark, themeDark) {
            val window = (view.context as? Activity)?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            controller?.isAppearanceLightStatusBars = !effectiveDark
            onDispose { controller?.isAppearanceLightStatusBars = !themeDark }
        }
    }
}

@Composable
private fun EmbyHomeView(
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
    EmbyStatusBarIcons(darkBackground = false)
    val listState = rememberLazyListState()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val backdrop = rememberLayerBackdrop()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val surface = MiuixTheme.colorScheme.surface
    val pagerState = rememberPagerState(pageCount = { home.featured.size })
    // Tint of every hero cover, so the page background below the hero can continue the current cover's colour.
    val tints = remember { mutableStateMapOf<String, Color>() }
    val currentId = home.featured.getOrNull(pagerState.currentPage)?.id
    val tintTarget = currentId?.let { tints["$it:$isDark"] } ?: surface
    val tint by animateColorAsState(tintTarget, tween(300), label = "emby-home-tint")
    // The whole page, not just the area under the hero, takes the cover's colour, so nothing turns plain
    // white/black once the hero has scrolled away.
    EmbyHeroScaffold(
        backdrop = backdrop,
        listState = listState,
        background = tint,
        onBack = onBack,
        onRefresh = onRefresh,
        onSearch = onSearch,
        searchExpanded = searchExpanded,
        siteSwitcher = siteSwitcher,
        embedded = embedded,
        appHome = appHome,
    ) {
        LazyColumn(
            state = listState,
            overscrollEffect = null,
            contentPadding = PaddingValues(bottom = (if (embedded) bottomPadding else navBottom) + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (home.featured.isNotEmpty()) {
                item(key = "emby-hero") {
                    EmbyHeroPager(
                        featured = home.featured,
                        provider = provider,
                        sourceId = sourceId,
                        pagerState = pagerState,
                        onTint = { id, color -> tints["$id:$isDark"] = color },
                        onOpenDetail = onOpenDetail,
                    )
                }
            } else {
                item(key = "emby-home-top-space") {
                    Spacer(Modifier.height(statusTop + 70.dp))
                }
            }
            item(key = "emby-my-media") {
                EmbyMyMediaRow(
                    libraries = home.libraries,
                    provider = provider,
                    sourceId = sourceId,
                    onOpenLibrary = onOpenLibrary,
                )
            }
            items(home.sections, key = { "section-${it.library.id}" }) { section ->
                EmbySectionRow(
                    section = section,
                    provider = provider,
                    sourceId = sourceId,
                    onViewAll = { onOpenLibrary(section.library) },
                    onOpenDetail = onOpenDetail,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop + 100.dp)
                .background(
                    Brush.verticalGradient(
                        0f to (if (isDark) Color.Black else Color.White).copy(alpha = 0.5f),
                        1f to Color.Transparent,
                    ),
                ),
        )
    }
}

/**
 * The title logo over the cover. Logos are usually white, which vanishes on a light page; when the logo's
 * brightness would clash with the text colour of this page it is drawn as a single-colour silhouette in
 * [textColor] instead, so it is readable on both themes and never replaced by plain text.
 */
@Composable
private fun EmbyTitleLogo(
    provider: EmbyBackend,
    url: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    var logo by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var brightness by remember(url) { mutableStateOf<Float?>(null) }
    LaunchedEffect(logo) {
        val bitmap = logo ?: return@LaunchedEffect
        brightness = withContext(Dispatchers.Default) { logoBrightness(bitmap) }
    }
    val backgroundDark = textColor.luminance() > 0.5f
    val b = brightness
    val clash = b != null && ((backgroundDark && b < 0.4f) || (!backgroundDark && b > 0.6f))
    EmbyImage(
        provider = provider,
        url = url,
        modifier = modifier,
        cornerRadius = 0.dp,
        contentScale = ContentScale.Fit,
        iconSize = 0.dp,
        transparentBackground = true,
        colorFilter = if (clash) ColorFilter.tint(textColor) else null,
        onBitmap = { logo = it },
    )
}

/** Average brightness (0..1) of the visible pixels of a logo. */
private fun logoBrightness(image: ImageBitmap): Float {
    val side = 48
    val small = android.graphics.Bitmap.createScaledBitmap(image.asAndroidBitmap(), side, side, true)
    val pixels = IntArray(side * side)
    small.getPixels(pixels, 0, side, 0, 0, side, side)
    var sum = 0.0
    var weight = 0.0
    for (c in pixels) {
        val a = (c ushr 24) / 255.0
        if (a < 0.1) continue
        val r = ((c shr 16) and 0xFF) / 255.0
        val g = ((c shr 8) and 0xFF) / 255.0
        val bl = (c and 0xFF) / 255.0
        sum += a * (0.299 * r + 0.587 * g + 0.114 * bl)
        weight += a
    }
    return if (weight == 0.0) 0.5f else (sum / weight).toFloat()
}

@Composable
private fun EmbyHeroPager(
    featured: List<EmbyItem>,
    provider: EmbyBackend,
    sourceId: Long,
    pagerState: PagerState,
    onTint: (String, Color) -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    LaunchedEffect(featured.size) {
        if (featured.isNotEmpty() && pagerState.currentPage > featured.lastIndex) {
            pagerState.scrollToPage(0)
        }
    }
    val dot = MiuixTheme.colorScheme.onSurface
    Box(modifier = Modifier.fillMaxWidth().height(HeroHeight)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            EmbyHeroPage(
                item = featured[index],
                provider = provider,
                sourceId = sourceId,
                onTint = { onTint(featured[index].id, it) },
                onClick = { onOpenDetail(featured[index]) },
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            repeat(featured.size) { index ->
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (index == pagerState.currentPage) dot.copy(alpha = 0.9f)
                            else dot.copy(alpha = 0.3f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun EmbyHeroPage(
    item: EmbyItem,
    provider: EmbyBackend,
    sourceId: Long,
    onTint: (Color) -> Unit,
    onClick: () -> Unit,
) {
    val surface = MiuixTheme.colorScheme.surface
    val fg = MiuixTheme.colorScheme.onSurface
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    var coverTint by remember(item.id, isDark) { mutableStateOf(Color.Unspecified) }
    val end = if (coverTint != Color.Unspecified) coverTint else surface
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(embyDetailSource(item, sourceId))
            .clickable(onClick = onClick),
    ) {
        EmbyImage(
            provider = provider,
            url = provider.imageUrl(item, EmbyImageType.Backdrop, 960)
                ?: provider.imageUrl(item, EmbyImageType.Primary, 960),
            // A channel logo is shown whole in the clear upper part of the cover (above the title), not cropped.
            modifier = if (provider.playsOnOpen) {
                Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 96.dp, bottom = 190.dp)
            } else {
                Modifier.fillMaxSize()
            },
            cornerRadius = 0.dp,
            contentScale = ContentScale.Crop,
            iconSize = 64.dp,
            transparentBackground = provider.playsOnOpen,
            onBitmap = { bitmap ->
                val t = bitmap.dominantTint(isDark)
                if (t != Color.Unspecified) {
                    coverTint = t
                    onTint(t)
                }
            },
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = if (isDark) 0.40f else 0.15f),
                    0.22f to Color.Transparent,
                    0.38f to Color.Transparent,
                    0.62f to end.copy(alpha = 0.8f),
                    0.8f to end.copy(alpha = 0.96f),
                    1f to end,
                ),
            ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val logoUrl = provider.imageUrl(item, EmbyImageType.Logo, 640)
            if (logoUrl != null) {
                EmbyTitleLogo(
                    provider = provider,
                    url = logoUrl,
                    textColor = fg,
                    modifier = Modifier.fillMaxWidth(0.74f).height(88.dp),
                )
            } else {
                Text(
                    text = item.name,
                    color = fg,
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(14.dp))
            EmbyHeroMetaLine(item, color = fg.copy(alpha = 0.9f))
            item.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = overview,
                    color = fg.copy(alpha = 0.82f),
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.communityRating > 0f) {
                Spacer(Modifier.height(12.dp))
                EmbyHeroRating(item.communityRating, color = fg)
            }
        }
    }
}

/** "★ 8.2 | 2026 | 动画,剧情 | TV-14": one centered line, the content rating drawn as an outlined tag. */
@Composable
private fun EmbyHeroMetaLine(
    item: EmbyItem,
    color: Color = Color.White.copy(alpha = 0.9f),
    showRating: Boolean = false,
) {
    val parts = ArrayList<String>(2)
    if (item.productionYear > 0) parts += item.productionYear.toString()
    if (item.genres.isNotEmpty()) parts += item.genres.take(3).joinToString(",")
    val text = parts.joinToString("  |  ")
    val rating = item.officialRating?.takeIf { it.isNotBlank() }
    val hasRating = showRating && item.communityRating > 0f
    val sep: @Composable () -> Unit = {
        Text(text = "  |  ", color = color, fontSize = 14.sp)
    }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasRating) {
            Text(text = "\u2605", color = Color(0xFFF5C518), fontSize = 14.sp)
            Text(text = " %.1f".format(item.communityRating), color = color, fontSize = 14.sp, maxLines = 1)
        }
        if (text.isNotEmpty()) {
            if (hasRating) sep()
            Text(
                text = text,
                color = color,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (rating != null) {
            if (hasRating || text.isNotEmpty()) sep()
            Text(
                text = rating,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier
                    .border(0.8.dp, color.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun EmbyHeroRating(rating: Float, color: Color = Color.White) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "★",
            color = Color(0xFFF5C518),
            fontSize = 17.sp,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "%.1f".format(rating),
            color = color,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun EmbyMyMediaRow(
    libraries: List<EmbyItem>,
    provider: EmbyBackend,
    sourceId: Long,
    onOpenLibrary: (EmbyItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.emby_my_media),
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 8.dp, bottom = 10.dp),
        )
        if (libraries.isEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageHorizontalPadding),
            ) {
                BasicComponent(title = stringResource(R.string.library_empty_items))
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(libraries, key = { "library-${it.id}" }) { library ->
                    EmbyLibraryCard(
                        item = library,
                        provider = provider,
                        sourceId = sourceId,
                        onClick = { onOpenLibrary(library) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmbySectionRow(
    section: EmbySection,
    provider: EmbyBackend,
    sourceId: Long,
    onViewAll: () -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = section.library.name,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .then(embyCategorySource(section.library, sourceId))
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onViewAll)
                    .padding(vertical = 6.dp, horizontal = 2.dp),
            ) {
                Text(
                    text = stringResource(R.string.emby_view_all),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
                Icon(
                    imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 2.dp).size(16.dp),
                )
            }
        }
        // Same breathing room under the title as "My media" has above its cards.
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(section.items, key = { "section-item-${it.id}" }) { item ->
                EmbyPosterCell(
                    item = item,
                    provider = provider,
                    sourceId = sourceId,
                    onClick = { onOpenDetail(item) },
                    width = 104.dp,
                )
            }
        }
    }
}

@Composable
private fun EmbyCategoryView(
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
    EmbyStatusBarIcons(darkBackground = false)
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val loadingMoreState = rememberUpdatedState(loadingMore)
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    // Ask for the next page whenever the end of the list is close. The row count and the loading flag are part
    // of the snapshot, so a page that is too short to fill the screen (or a request that just finished) asks again.
    val currentHasMore by rememberUpdatedState(hasMore)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(last >= info.totalItemsCount - 4, info.totalItemsCount, loadingMoreState.value)
        }.filter { it.first && currentHasMore }.collect { currentOnLoadMore() }
    }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = searchBarAlpha.value }
            .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
        topBar = {
            GlassTopAppBar(
                contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                title = title,
                isContentScrolled = contentUnderTopBar.value,
                backdrop = backdrop,
                scrollBehavior = scrollBehavior,
                progressiveBlur = blurEnabled,
                style = style,
                navigationIcon = {
                    GlassIconButton(onClick = onBack) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                            contentDescription = stringResource(R.string.player_back),
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                },
                actions = {
                    GlassIconButton(onClick = onSearch) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                            contentDescription = stringResource(R.string.emby_search_hint),
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Spacer(Modifier.width(ActionButtonGap))
                    GlassIconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                            contentDescription = stringResource(R.string.network_refresh),
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
        },
    ) { innerPadding ->
        // The backdrop layer sits on the content (not around the Scaffold), so the top bar blurs the
        // scrolling posters instead of sampling itself.
        Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                PageList(listState, scrollBehavior, innerPadding) {
                    item(key = "emby-category-top") { Spacer(Modifier.height(6.dp)) }
                    if (entries.isEmpty()) {
                        item(key = "emby-category-empty") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PageHorizontalPadding),
                            ) {
                                BasicComponent(title = stringResource(R.string.library_empty_items))
                            }
                        }
                    } else {
                        items(entries.chunked(3), key = { row -> "category-${row.joinToString("|") { it.id }}" }) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PageHorizontalPadding)
                                    .padding(bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                row.forEach { item ->
                                    EmbyCategoryCell(
                                        item = item,
                                        provider = provider,
                                        sourceId = sourceId,
                                        onClick = { onOpenDetail(item) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(3 - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        if (hasMore) {
                            item(key = "emby-category-more") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    InfiniteProgressIndicator()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A glass capsule for the detail page's 站点 / 线路 / 季 rows. The page's own backdrop layer holds the row itself, so the
 * glass samples a small layer of its own that carries just the page colour [base] behind the capsule. The selected
 * one is tinted with the theme colour.
 */
@Composable
private fun GlassCapsuleChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    base: Color,
    modifier: Modifier = Modifier,
) {
    val height = 36.dp
    val textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val width = with(density) { measurer.measure(text, textStyle, maxLines = 1).size.width.toDp() } + 32.dp
    val layer = rememberLayerBackdrop()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = remember(isDark) { AppGlass.style(isDark) }
    val primary = MiuixTheme.colorScheme.primary
    // The selected capsule's text is the inverse of what it sits on: the theme tint laid over the page colour.
    val selectedFill = primary.copy(alpha = 0.85f)
    val onSelected = if (selectedFill.compositeOver(base).luminance() > 0.5f) Color(0xFF1B1B1F) else Color.White
    Box(modifier = modifier.width(width.coerceIn(64.dp, 220.dp)).height(height)) {
        Box(modifier = Modifier.matchParentSize().layerBackdrop(layer).background(base))
        GlassIconButton(
            onClick = onClick,
            backdrop = layer,
            inheritTopBarMaterial = false,
            style = style,
            size = height,
            fill = if (selected) selectedFill else GlassTopAppBarDefaults.buttonFill(),
            modifier = Modifier.fillMaxSize(),
            stroke = AppGlass.buttonStroke(),
            // The rows clip to their own height, so the soft shadow of the capsules showed up as a grey strip.
            shadow = null,
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape((height) / 2),
        ) {
            Text(
                text = text,
                color = if (selected) onSelected else MiuixTheme.colorScheme.onSurface,
                style = textStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun EmbyDetailView(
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
    EmbyStatusBarIcons(darkBackground = false)
    val item = detail.item
    // Other sites of the subscription that have this title; they appear one by one as their searches finish.
    val siteMatches = remember(item.name, detailSites?.current) { mutableStateListOf<DetailSiteMatch>() }
    if (detailSites != null) {
        LaunchedEffect(item.name, detailSites.current) {
            try {
                detailSites.find(item.name) { match -> if (siteMatches.none { it.site == match.site }) siteMatches.add(match) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }
    val listState = rememberLazyListState()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val cards = if (detail.episodes.isNotEmpty()) detail.episodes else detail.children
    val backdrop = rememberLayerBackdrop()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val surface = MiuixTheme.colorScheme.surface
    var coverTint by remember(item.id, isDark) { mutableStateOf<Color?>(null) }
    val tint by animateColorAsState(coverTint ?: surface, tween(300), label = "emby-detail-tint")
    EmbyHeroScaffold(
        backdrop = backdrop,
        listState = listState,
        background = tint,
        onBack = onBack,
        onRefresh = onRefresh,
        favorited = favorited,
        onToggleFavorite = onToggleFavorite,
    ) {
        LazyColumn(
            state = listState,
            overscrollEffect = null,
            contentPadding = PaddingValues(bottom = navBottom + 32.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "emby-detail-hero") {
                EmbyDetailHero(
                    item = item,
                    provider = provider,
                    tint = tint,
                    isDark = isDark,
                    onTint = { coverTint = it },
                )
            }
            item(key = "emby-detail-info") {
                var overviewExpanded by remember(item.id) { mutableStateOf(false) }
                val secondary = MiuixTheme.colorScheme.onSurfaceVariantSummary
                val subParts = ArrayList<String>(2)
                if (detail.seasons.isNotEmpty() && item.type == "Series") {
                    subParts += stringResource(R.string.emby_season_count, detail.seasons.size)
                }
                if (item.runtimeMs > 0L) subParts += formatDuration(item.runtimeMs)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EmbyHeroMetaLine(
                        item = item,
                        color = MiuixTheme.colorScheme.onSurface,
                        showRating = true,
                    )
                    if (subParts.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = subParts.joinToString(" \u00B7 "),
                            color = secondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                    }
                    if (item.isPlayable || item.isFolder) {
                        Spacer(Modifier.height(16.dp))
                        EmbyPlayButton(
                            onClick = { onPlayOrResolve(item) },
                            source = if (item.isPlayable) embyPlayerSource(item) else Modifier,
                        )
                    }
                    item.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = overview,
                            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            maxLines = if (overviewExpanded) 30 else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { overviewExpanded = !overviewExpanded },
                        )
                    }
                }
            }
            if (detailSites != null && siteMatches.isNotEmpty()) {
                item(key = "emby-detail-sites") {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 22.dp)) {
                        Text(
                            text = stringResource(R.string.network_subtab_sites),
                            color = MiuixTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // This page's site first (selected), then the others that have the title.
                            item(key = "site-current") {
                                GlassCapsuleChip(
                                    text = detailSites.current,
                                    selected = activeSite == null,
                                    onClick = { onSelectSite(null) },
                                    base = tint,
                                )
                            }
                            items(siteMatches.toList(), key = { "site-${it.site}" }) { match ->
                                GlassCapsuleChip(
                                    text = match.site,
                                    selected = activeSite == match.site,
                                    onClick = { onSelectSite(match) },
                                    base = tint,
                                )
                            }
                        }
                    }
                }
            }
            if (cards.isNotEmpty() || switching) {
                item(key = "emby-detail-cards-section") {
                    var seasonMenu by remember(item.id) { mutableStateOf(false) }
                    var range by remember(cards) { mutableIntStateOf(0) }
                    val pageSize = 10
                    val ranges = remember(cards) { cards.chunked(pageSize) }
                    val shown = ranges.getOrElse(range.coerceIn(0, (ranges.size - 1).coerceAtLeast(0))) { cards }
                    val canPickSeason = detail.seasons.size > 1
                    val sectionTitle = detail.selectedSeason?.name
                        ?: item.seriesName
                        ?: stringResource(R.string.emby_episodes)
                    val seasonTarget = detail.selectedSeason?.takeIf { it.id != item.id && provider.hasSeasonPages }
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 22.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(if (canPickSeason) Modifier.clickable { seasonMenu = !seasonMenu } else Modifier)
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = sectionTitle,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (canPickSeason) {
                                    Icon(
                                        imageVector = (
                                            if (seasonMenu) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList
                                            ).toImageVector(),
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(start = 6.dp).size(18.dp),
                                    )
                                }
                            }
                            if (seasonTarget != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .then(embyDetailSource(seasonTarget, sourceId))
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onOpenFolder(seasonTarget) }
                                        .padding(vertical = 6.dp, horizontal = 2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.emby_view_all),
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                    )
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(start = 2.dp).size(16.dp),
                                    )
                                }
                            }
                        }
                        if (canPickSeason && seasonMenu) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                items(detail.seasons, key = { "season-${it.id}" }) { season ->
                                    GlassCapsuleChip(
                                        text = season.name,
                                        selected = season.id == detail.selectedSeason?.id,
                                        onClick = { onSelectSeason(season) },
                                        base = tint,
                                        modifier = embyDetailSource(season, sourceId),
                                    )
                                }
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(top = 10.dp).alpha(if (switching) 0.35f else 1f),
                        ) {
                            items(shown, key = { "detail-card-${it.id}" }) { child ->
                                EmbyEpisodeCard(
                                    item = child,
                                    provider = provider,
                                    onClick = { if (child.isPlayable) onPlay(child) else onOpenFolder(child) },
                                )
                            }
                        }
                        if (switching && cards.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(120.dp),
                                contentAlignment = Alignment.Center,
                            ) { InfiniteProgressIndicator() }
                        }
                        if (ranges.size > 1) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 12.dp).alpha(if (switching) 0.35f else 1f),
                            ) {
                                items(ranges.size, key = { "range-$it" }) { index ->
                                    val first = index * pageSize + 1
                                    val last = first + ranges[index].size - 1
                                    val selected = index == range
                                    Text(
                                        text = "$first-$last",
                                        color = MiuixTheme.colorScheme.onSurface,
                                        fontSize = 14.sp,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(
                                                MiuixTheme.colorScheme.onSurface.copy(alpha = if (selected) 0.14f else 0f),
                                            )
                                            .border(
                                                1.dp,
                                                MiuixTheme.colorScheme.onSurface.copy(alpha = if (selected) 0.7f else 0.3f),
                                                CircleShape,
                                            )
                                            .clickable { range = index }
                                            .padding(horizontal = 16.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (item.genres.isNotEmpty()) {
                item(key = "emby-detail-genres") {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
                        Text(
                            text = stringResource(R.string.emby_genres),
                            color = MiuixTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 10.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(item.genres.take(8), key = { "genre-$it" }) { genre ->
                                Text(
                                    text = genre,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 16.sp,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                        .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.22f), CircleShape)
                                        .padding(horizontal = 22.dp, vertical = 11.dp),
                                )
                            }
                        }
                    }
                }
            }
            detail.media?.let { media ->
                item(key = "emby-detail-media") {
                    EmbyMediaInfoSection(media = media, runtimeMs = item.runtimeMs)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop + 92.dp)
                .background(
                    Brush.verticalGradient(
                        0f to (if (isDark) Color.Black else Color.White).copy(alpha = 0.5f),
                        1f to Color.Transparent,
                    ),
                ),
        )
    }
}

*/

@Composable
private fun EmbyDetailHero(
    item: EmbyItem,
    provider: EmbyBackend,
    tint: Color,
    isDark: Boolean,
    onTint: (Color) -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth().height(440.dp)) {
        EmbyImage(
            provider = provider,
            url = provider.imageUrl(item, EmbyImageType.Backdrop, 960)
                ?: provider.imageUrl(item, EmbyImageType.Primary, 960),
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 0.dp,
            contentScale = ContentScale.Crop,
            iconSize = 64.dp,
            onBitmap = { bitmap ->
                val t = bitmap.dominantTint(isDark)
                if (t != Color.Unspecified) onTint(t)
            },
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = if (isDark) 0.40f else 0.15f),
                    0.2f to Color.Transparent,
                    0.45f to Color.Transparent,
                    0.7f to tint.copy(alpha = 0.8f),
                    0.88f to tint.copy(alpha = 0.97f),
                    1f to tint,
                ),
            ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            val logoUrl = provider.imageUrl(item, EmbyImageType.Logo, 640)
            if (logoUrl != null) {
                EmbyTitleLogo(
                    provider = provider,
                    url = logoUrl,
                    textColor = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(0.72f).height(84.dp),
                )
            } else {
                Text(
                    text = item.name,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EmbyPlayButton(onClick: () -> Unit, source: Modifier) {
    val onSurface = MiuixTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .then(source)
            .clip(RoundedCornerShape(25.dp))
            .background(onSurface.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Play.toImageVector(),
            contentDescription = null,
            tint = onSurface,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.player_play),
            color = onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun EmbyCategoryCell(
    item: EmbyItem,
    provider: EmbyBackend,
    sourceId: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .then(embyDetailSource(item, sourceId))
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            EmbyImage(
                provider = provider,
                url = provider.imageUrl(item, EmbyImageType.Primary, 360),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
            EmbyRatingBadge(item.communityRating, Modifier.align(Alignment.BottomCenter))
        }
        Text(
            text = item.name,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = embyYear(item),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmbyPosterCell(
    item: EmbyItem,
    provider: EmbyBackend,
    sourceId: Long,
    onClick: () -> Unit,
    width: androidx.compose.ui.unit.Dp,
) {
    Column(
        modifier = Modifier
            .width(width)
            .then(embyDetailSource(item, sourceId))
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            EmbyImage(
                provider = provider,
                url = provider.imageUrl(item, EmbyImageType.Primary, 320),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
            EmbyRatingBadge(item.communityRating, Modifier.align(Alignment.BottomCenter))
        }
        Text(
            text = item.name,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = embyYear(item),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmbyLibraryCard(
    item: EmbyItem,
    provider: EmbyBackend,
    sourceId: Long,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(190.dp)
            .then(embyCategorySource(item, sourceId))
            .clickable(onClick = onClick),
    ) {
        EmbyImage(
            provider = provider,
            url = provider.imageUrl(item, EmbyImageType.Primary, 640),
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            cornerRadius = 12.dp,
        )
        Text(
            text = item.name,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp),
        )
    }
}

@Composable
private fun EmbyEpisodeCard(
    item: EmbyItem,
    provider: EmbyBackend,
    onClick: () -> Unit,
) {
    val progress = resumeFraction(item)
    Column(
        modifier = Modifier
            .width(208.dp)
            .then(embyCardSource(item))
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            EmbyImage(
                provider = provider,
                url = provider.imageUrl(item, EmbyImageType.Backdrop, 480)
                    ?: provider.imageUrl(item, EmbyImageType.Primary, 480),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
            if (progress != null) {
                LinearProgressIndicator(
                    progress = progress,
                    height = 2.dp,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                )
            }
        }
        val cardTitle = if (item.type == "Episode" && item.episodeNumber > 0) {
            "${item.episodeNumber}. ${item.name}"
        } else {
            item.displayTitle
        }
        Text(
            text = cardTitle,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp),
        )
        if (item.runtimeMs > 0L) {
            Text(
                text = formatDuration(item.runtimeMs),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}

@Composable
private fun EmbyRatingBadge(rating: Float, modifier: Modifier = Modifier) {
    if (rating <= 0f) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.6f),
                ),
            ),
    ) {
        Text(
            text = "%.1f".format(rating),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 5.dp),
        )
    }
}

/** Results inside the glass search overlay: the source's own search, shown as a poster grid. */
@Composable
private fun EmbySearchResults(
    provider: EmbyBackend,
    sourceId: Long,
    query: String,
    state: androidx.compose.foundation.lazy.LazyListState,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentTop = topInset + SearchResultsTopGap
    var results by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(provider, query) {
        val term = query.trim()
        if (term.isEmpty()) {
            results = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        delay(400)
        try {
            results = provider.search(term)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            results = emptyList()
        }
        loading = false
    }
    when {
        results.isNotEmpty() -> LazyColumn(
            state = state,
            contentPadding = PaddingValues(top = contentTop, bottom = navBottom + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(results.chunked(3), key = { row -> "search-${row.joinToString("|") { it.id }}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    row.forEach { item ->
                        EmbyCategoryCell(
                            item = item,
                            provider = provider,
                            sourceId = sourceId,
                            onClick = { onOpenDetail(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        loading -> Box(Modifier.fillMaxSize().padding(top = contentTop), contentAlignment = Alignment.TopCenter) {
            InfiniteProgressIndicator()
        }

        query.isNotBlank() -> Box(Modifier.fillMaxSize().padding(top = contentTop + 24.dp), contentAlignment = Alignment.TopCenter) {
            Text(
                text = stringResource(R.string.emby_search_no_result),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
            )
        }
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
    val scrollBehavior = MiuixScrollBehavior()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val contentUnderTopBar = remember(listState) { computedStateOf { listState.canScrollBackward } }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val switchAnchor = rememberGlassPopupAnchor()
    var showSwitchMenu by remember { mutableStateOf(false) }
    val moreAnchor = rememberGlassPopupAnchor()
    var showMoreMenu by remember { mutableStateOf(false) }
    // The capsule shows the name of the site this page is on.
    val switcherLabel = siteSwitcher?.let { sw ->
        sw.groups.flatMap { it.choices }.firstOrNull { it.key == sw.selectedKey }?.name ?: sw.selectedKey?.substringBefore('|')
    }
    // The menu has to share a box with its capsule's popup layer, outside the layer that holds the page content.
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                GlassTopAppBar(
                    contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                    title = "",
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!embedded) {
                                GlassIconButton(onClick = onBack) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                        contentDescription = stringResource(R.string.player_back),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                            if (siteSwitcher != null) {
                                if (!embedded) Spacer(Modifier.width(8.dp))
                                SelectSiteTopBarButton(
                                    label = switcherLabel.orEmpty(),
                                    onClick = { showSwitchMenu = true },
                                    anchor = switchAnchor,
                                )
                            }
                        }
                    },
                    actions = {
                        if (onSearch != null) GlassIconButton(onClick = onSearch) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                contentDescription = stringResource(R.string.emby_search_hint),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(Modifier.width(ActionButtonGap))
                        if (onToggleFavorite != null) {
                            GlassIconButton(onClick = onToggleFavorite) {
                                Icon(
                                    imageVector = if (favorited) StarFillIcon else StarOutlineIcon,
                                    contentDescription = stringResource(R.string.manage_favorite),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Spacer(Modifier.width(ActionButtonGap))
                        }
                        if (appHome != null) {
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
                                    contentDescription = stringResource(R.string.network_more),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp).glassPopupAnchorContent(moreAnchor),
                                )
                            }
                        } else {
                            GlassIconButton(onClick = onRefresh) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                                    contentDescription = stringResource(R.string.network_refresh),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { _ ->
            // The layer holds the page colour as well as the content, as on the category page; a layer with only the
            // list in it has holes where the bar and the buttons sample, which showed as dark blotches.
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(background)) { content() }
            }
        }
        if (appHome != null) {
            val refreshLabel = stringResource(R.string.network_refresh)
            val homeLabel = stringResource(if (appHome.isAppHome) R.string.home_page_unset else R.string.home_page_set)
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
    }
}

/** Round miuix-glass icon button; samples [backdrop] (the page content) for the blur/refraction. */
@Composable
private fun EmbyGlassButton(
    onClick: () -> Unit,
    imageVector: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    modifier: Modifier = Modifier,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    // The stock light glass re-maps the colour behind it, so text or posters passing under a floating button
    // showed up as dark / white blotches. The calmer light style with a wide blur keeps the button even.
    val style = remember(isDark) { musicGlassStyle(isDark) }
    val material = remember(isDark) { musicGlassMaterial(isDark, blurRadius = 32.dp) }
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop,
        size = 42.dp,
        style = style,
        material = material,
        shadow = AppGlass.shadow(GlassShadows.Float),
        modifier = modifier,
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((42.dp) / 2),
        ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun EmbyOverlayButton(
    onClick: () -> Unit,
    imageVector: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun EmbyLoading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        InfiniteProgressIndicator()
    }
}

@Composable
private fun EmbyFailure(
    reason: RemoteException.Reason,
    detail: String?,
    onRetry: () -> Unit,
    onTrustCertificate: (() -> Unit)?,
    trustEnabled: Boolean,
    onBack: () -> Unit,
) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(modifier = Modifier.fillMaxSize()) {
        EmbyOverlayButton(
            onClick = onBack,
            imageVector = MiuixIcons.Symbol.Back.toImageVector(),
            contentDescription = stringResource(R.string.player_back),
            modifier = Modifier.padding(top = statusTop + 8.dp, start = 16.dp),
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = PageHorizontalPadding),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(embyErrorText(reason)),
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                detail?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onTrustCertificate != null) {
                        TextButton(
                            text = stringResource(R.string.remote_trust_certificate),
                            onClick = onTrustCertificate,
                            enabled = trustEnabled,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                    TextButton(
                        text = stringResource(R.string.remote_retry),
                        onClick = onRetry,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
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

private fun resumeFraction(item: EmbyItem): Float? {
    if (item.played || item.runtimeMs <= 0L || item.resumeMs <= 0L) return null
    return (item.resumeMs.toFloat() / item.runtimeMs).coerceIn(0f, 1f)
}

/** What an item shows as its subtitle when it has no year / meta: the generic "Movie" of VOD cards reads "Media". */
private fun typeLabel(type: String): String = if (type == "Movie") "Media" else type

private fun embyMeta(item: EmbyItem): String {
    val parts = ArrayList<String>(5)
    if (item.communityRating > 0f) parts += "★ %.1f".format(item.communityRating)
    if (item.productionYear > 0) parts += item.productionYear.toString()
    if (item.genres.isNotEmpty()) parts += item.genres.take(3).joinToString(" · ")
    if (item.runtimeMs > 0L) parts += formatDuration(item.runtimeMs)
    item.officialRating?.takeIf { it.isNotBlank() }?.let(parts::add)
    item.seriesName?.takeIf { it.isNotBlank() && it != item.name }?.let { parts += it }
    return parts.joinToString(" · ").ifBlank { typeLabel(item.type) }
}

private fun embyYear(item: EmbyItem): String =
    when {
        item.productionYear > 0 -> item.productionYear.toString()
        // An IPTV channel: its group instead of "Video".
        item.type == "Video" && item.parentId == null && !item.seriesName.isNullOrBlank() -> item.seriesName
        else -> typeLabel(item.type)
    }

private fun embyErrorText(reason: RemoteException.Reason): Int = when (reason) {
    RemoteException.Reason.InvalidAddress -> R.string.remote_error_invalid_address
    RemoteException.Reason.Unauthorized -> R.string.remote_error_unauthorized
    RemoteException.Reason.Forbidden -> R.string.remote_error_forbidden
    RemoteException.Reason.NotFound -> R.string.remote_error_not_found
    RemoteException.Reason.Network -> R.string.remote_error_network
    RemoteException.Reason.Server -> R.string.remote_error_server
    RemoteException.Reason.InvalidResponse -> R.string.remote_error_response
    RemoteException.Reason.Certificate -> R.string.remote_error_certificate
    RemoteException.Reason.OtpRequired -> R.string.remote_error_otp_required
    RemoteException.Reason.PasswordRequired -> R.string.remote_error_password_required
    RemoteException.Reason.Unsupported -> R.string.remote_error_unsupported
}
