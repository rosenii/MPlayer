package com.rosenii.player.ui.pages

import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.withTimeout
import com.rosenii.player.network.DiscoverVideoBinding
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import com.rosenii.player.network.resolveBoundSites
import com.rosenii.player.ui.MusicBindSheet
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyColumn
import com.rosenii.player.ui.searchAudioMore
import com.rosenii.player.ui.searchAudio
import com.rosenii.player.ui.audioSourceResults
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.LocalMusicNetworkSearch
import com.rosenii.player.ui.MoreResults
import com.rosenii.player.ui.AudioSearch
import com.rosenii.player.ui.DiscoverFloatingBar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.async
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.rosenii.player.network.ArtistDirectory
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.PluginTag
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.NetworkInfoCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import com.rosenii.player.ui.CoverUrlImage
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One music video of the bound VOD site: [itemId] is the site's own id of the title, opened on the site's detail page. */
data class DiscoverVideo(
    val title: String,
    val author: String,
    val coverUrl: String? = null,
    val itemId: String = "",
)

/** The music-video row: one page (column of four) per category of the bound site. */
private sealed interface VideoRowState {
    data object Idle : VideoRowState
    data object Loading : VideoRowState
    data object Failed : VideoRowState
    data class Done(val pages: List<List<DiscoverVideo>>) : VideoRowState
}

/** Videos shown per page (column) of the row: the first ones of each category. */
private const val VIDEOS_PER_PAGE = 4
private const val VIDEO_LOAD_TIMEOUT_MS = 60_000L

/** One row's data. [Unsupported] rows are hidden: the plugin has no such method. */
private sealed interface SheetRow {
    data object Loading : SheetRow
    data object Unsupported : SheetRow
    data class Failed(val message: String) : SheetRow
    data class Done(val sheets: List<PluginSheet>) : SheetRow
}

/** Kept while the app runs, so coming back to the page does not ask the plugin again. */
object DiscoverCache {
    var sourceKey: String? = null
    internal val topLists = HashMap<String, List<PluginSheet>>()
    internal val sheets = HashMap<String, List<PluginSheet>>()
    internal val artists = HashMap<String, List<PluginSheet>>()
    internal val tags = HashMap<String, List<PluginTag>>()
    /** The music-video pages of a bound site, by its bind key. */
    internal val videos = HashMap<String, List<List<DiscoverVideo>>>()
    private val openedSheets = HashMap<String, PluginSheet>()

    fun open(sheet: PluginSheet) {
        openedSheets["${sheet.source.key}|${sheet.isTopList}|${sheet.isArtist}|${sheet.isAlbum}|${sheet.id}"] = sheet
    }

    fun opened(sourceKey: String, topList: Boolean, id: String, artist: Boolean = false, album: Boolean = false): PluginSheet? =
        openedSheets["$sourceKey|$topList|$artist|$album|$id"]
}

private suspend fun loadRow(
    source: AudioSource,
    cache: HashMap<String, List<PluginSheet>>,
    cacheKey: String = source.key,
    load: suspend (AudioSource) -> List<PluginSheet>?,
): SheetRow {
    cache[cacheKey]?.let { return SheetRow.Done(it) }
    return try {
        val sheets = load(source)
        if (sheets == null) {
            SheetRow.Unsupported
        } else {
            if (sheets.isNotEmpty()) cache[cacheKey] = sheets
            SheetRow.Done(sheets)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SheetRow.Failed(e.message.orEmpty())
    }
}

/** The music source chosen with the capsule in the top bar; kept in the settings file so the next visit opens it. */
private const val PREF_DISCOVER_SOURCE = "discover_source"

private val SheetRow.hasData: Boolean get() = this is SheetRow.Done && sheets.isNotEmpty()

/** "发现": charts and recommended playlists of a music source, plus the artist and music video rows. */
@Composable
fun DiscoverScreen(
    onBack: () -> Unit,
    onOpenList: (PluginSheet) -> Unit,
    onOpenArtists: () -> Unit,
    onOpenVideo: (site: VodSiteEntry, itemId: String) -> Unit = { _, _ -> },
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    // Card sizes follow the screen width, capped so landscape and tablets don't get giant cards.
    val base = minOf(LocalConfiguration.current.screenWidthDp, 480).dp
    val context = LocalContext.current

    // Music sources are subscriptions, which M Pro gates.
    val unlocked = LocalProUnlocked.current
    val sources by produceState<List<AudioSource>?>(null, unlocked) {
        value = if (unlocked) {
            withContext(Dispatchers.IO) { AudioSources.list(SubscriptionStore(context).load()) }
        } else {
            emptyList()
        }
    }
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var chosenKey by rememberSaveable {
        mutableStateOf(DiscoverCache.sourceKey ?: prefs.getString(PREF_DISCOVER_SOURCE, null))
    }
    var showSourceMenu by remember { mutableStateOf(false) }
    val sourceAnchor = rememberGlassPopupAnchor()
    var current by remember { mutableStateOf<AudioSource?>(null) }
    var picks by remember { mutableStateOf<SheetRow>(SheetRow.Loading) }
    var playlists by remember { mutableStateOf<SheetRow>(SheetRow.Loading) }
    var artists by remember { mutableStateOf<SheetRow>(SheetRow.Loading) }
    // Tags of the recommended playlists (null = the source has none); the first is the default, null chosen = default.
    var tags by remember { mutableStateOf<List<PluginTag>?>(null) }
    var chosenTag by remember { mutableStateOf<PluginTag?>(null) }
    var showTagMenu by remember { mutableStateOf(false) }
    val tagAnchor = rememberGlassPopupAnchor()
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(sources, chosenKey, attempt) {
        val all = sources ?: return@LaunchedEffect
        // Until a source is picked, take the first one that has something to show.
        val candidates = all.firstOrNull { it.key == chosenKey }?.let { listOf(it) } ?: all
        for (source in candidates) {
            current = source
            picks = SheetRow.Loading
            playlists = SheetRow.Loading
            artists = SheetRow.Loading
            chosenTag = null
            coroutineScope {
                launch { picks = loadRow(source, DiscoverCache.topLists, load = MusicPluginEngine::topLists) }
                launch { playlists = loadRow(source, DiscoverCache.sheets, load = MusicPluginEngine::recommendSheets) }
                // Popular artists are a preset list (ArtistDirectory.hot), looked up in the source for their avatars.
                launch {
                    artists = loadRow(source, DiscoverCache.artists) {
                        MusicPluginEngine.presetArtists(it, ArtistDirectory.hot)
                    }
                }
            }
            if (picks.hasData || playlists.hasData) {
                DiscoverCache.sourceKey = source.key
                break
            }
        }
    }

    // The playlist tags of the source being shown.
    LaunchedEffect(current?.key) {
        val source = current ?: return@LaunchedEffect
        tags = DiscoverCache.tags[source.key] ?: try {
            MusicPluginEngine.recommendTags(source)?.also { if (it.isNotEmpty()) DiscoverCache.tags[source.key] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    // Picking a tag reloads the playlists row only; the default tag is what the page loaded to begin with.
    LaunchedEffect(chosenTag) {
        val source = current ?: return@LaunchedEffect
        val tag = chosenTag ?: return@LaunchedEffect
        playlists = SheetRow.Loading
        playlists = loadRow(source, DiscoverCache.sheets, "${source.key}|tag:${tag.id}") {
            MusicPluginEngine.recommendSheetsByTag(it, tag)
        }
    }

    // ---- Music videos: the categories of a bound VOD site (Discover → 音乐视频 → 绑定站点) ----
    val videoBinding = remember(context) { DiscoverVideoBinding(context) }
    var videoBound by remember { mutableStateOf(videoBinding.bound()) }
    var videoActiveKey by remember { mutableStateOf(videoBinding.active()) }
    var showVideoSheet by remember { mutableStateOf(false) }
    var showVideoMenu by remember { mutableStateOf(false) }
    val videoAnchor = rememberGlassPopupAnchor()
    var videoAttempt by remember { mutableIntStateOf(0) }
    var videoState by remember { mutableStateOf<VideoRowState>(VideoRowState.Idle) }
    // Bound sites that still exist and are switched on (M Pro gates subscriptions, so a locked app has none).
    val boundSites by produceState(emptyList<VodSiteEntry>(), videoBound, unlocked) {
        value = if (unlocked) withContext(Dispatchers.IO) { resolveBoundSites(context, videoBound) } else emptyList()
    }
    val activeSite = boundSites.firstOrNull { it.bindKey == videoActiveKey } ?: boundSites.firstOrNull()
    val vodLabels = VodLabels(
        latest = stringResource(R.string.vod_latest),
        director = stringResource(R.string.vod_director),
        actor = stringResource(R.string.vod_actor),
        area = stringResource(R.string.vod_area),
    )
    LaunchedEffect(activeSite?.bindKey, videoAttempt) {
        val site = activeSite
        if (site == null) {
            videoState = VideoRowState.Idle
            return@LaunchedEffect
        }
        DiscoverCache.videos[site.bindKey]?.let {
            videoState = VideoRowState.Done(it)
            return@LaunchedEffect
        }
        videoState = VideoRowState.Loading
        videoState = try {
            val pages = withContext(Dispatchers.IO) {
                val provider = VodProvider(context, site.site, site.spider, vodLabels)
                val home = withTimeout(VIDEO_LOAD_TIMEOUT_MS) { provider.home() }
                // Every category of the site is a page; the "latest updates" shelf (c:0) is not a category.
                home.sections
                    .filter { it.library.id != "c:0" }
                    .map { section ->
                        section.items.take(VIDEOS_PER_PAGE).map { item ->
                            DiscoverVideo(
                                title = item.displayTitle,
                                author = section.library.name,
                                coverUrl = provider.imageUrl(item, EmbyImageType.Primary),
                                itemId = item.id,
                            )
                        }
                    }
                    .filter { it.isNotEmpty() }
            }
            if (pages.isNotEmpty()) DiscoverCache.videos[site.bindKey] = pages
            VideoRowState.Done(pages)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            VideoRowState.Failed
        }
    }

    // The floating bar's search: looks the query up in the music source the page is showing.
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            bottomBar = { DiscoverFloatingBar(backdrop = backdrop, onSearch = { searchExpanded = true }) },
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.discover_title),
                    contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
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
                        // Switching the music source: a capsule showing the current one, which opens a menu.
                        val all = sources
                        if (all != null && all.size > 1) {
                            val label = current?.name ?: all.firstOrNull { it.key == chosenKey }?.name ?: all.first().name
                            val labelStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            val measurer = rememberTextMeasurer()
                            val density = LocalDensity.current
                            val labelWidth = remember(label, density) {
                                with(density) { measurer.measure(label, labelStyle, maxLines = 1).size.width.toDp() }
                            }
                            val buttonSize = GlassTopAppBarDefaults.ButtonSize
                            GlassIconButton(
                                onClick = { showSourceMenu = true },
                                modifier = Modifier
                                    .width((labelWidth + 32.dp).coerceIn(buttonSize + 24.dp, 168.dp))
                                    .height(buttonSize)
                                    .glassPopupAnchor(sourceAnchor, cornerRadius = buttonSize / 2, floating = true),
                            ) {
                                Text(
                                    text = label,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 14.dp).glassPopupAnchorContent(sourceAnchor),
                                )
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        val all = sources
                        if (all != null && all.isEmpty()) {
                            item(key = "no-source") {
                                NetworkInfoCard(
                                    stringResource(if (unlocked) R.string.discover_no_source else R.string.discover_locked),
                                )
                            }
                        }
                        if (all == null || all.isNotEmpty()) {
                            if (picks == SheetRow.Unsupported && playlists == SheetRow.Unsupported) {
                                item(key = "unsupported") {
                                    NetworkInfoCard(stringResource(R.string.discover_unsupported))
                                }
                            }
                            sheetRow("picks", R.string.discover_for_you, picks, { attempt++ }) { sheet ->
                                PickCard(sheet, base * 0.6f) { onOpenList(sheet) }
                            }
                            sheetRow(
                                "playlists",
                                R.string.discover_playlists,
                                playlists,
                                { attempt++ },
                                trailing = tags?.takeIf { it.size > 1 }?.let { list ->
                                    @Composable {
                                        TagCapsule(
                                            label = (chosenTag ?: list.first()).title,
                                            anchorModifier = Modifier.glassPopupAnchor(tagAnchor, cornerRadius = 16.dp, floating = true),
                                            contentModifier = Modifier.glassPopupAnchorContent(tagAnchor),
                                            onClick = { showTagMenu = true },
                                        )
                                    }
                                },
                            ) { sheet ->
                                PlaylistCard(sheet, base * 0.37f) { onOpenList(sheet) }
                            }
                        }
                        if (all == null || all.isNotEmpty()) {
                            sheetRow("artists", R.string.discover_artists, artists, { attempt++ }, onViewAll = onOpenArtists) { artist ->
                                ArtistCard(artist, base * 0.37f) { onOpenList(artist) }
                            }
                        }
                        item(key = "videos") {
                            SectionTitle(
                                stringResource(R.string.discover_videos),
                                trailing = if (unlocked) {
                                    @Composable {
                                        TagCapsule(
                                            label = activeSite?.name ?: stringResource(R.string.discover_video_bind),
                                            anchorModifier = Modifier.glassPopupAnchor(videoAnchor, cornerRadius = 16.dp, floating = true),
                                            contentModifier = Modifier.glassPopupAnchorContent(videoAnchor),
                                            // Nothing bound yet: straight to the sheet; otherwise the menu (switch / bind).
                                            onClick = { if (activeSite == null) showVideoSheet = true else showVideoMenu = true },
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                            val shownVideos = videoState
                            when {
                                !unlocked -> NetworkInfoCard(stringResource(R.string.discover_locked))
                                activeSite == null -> Box(Modifier.clickable { showVideoSheet = true }) {
                                    NetworkInfoCard(stringResource(R.string.discover_video_unbound))
                                }
                                shownVideos is VideoRowState.Done && shownVideos.pages.isNotEmpty() -> {
                                    // Four rows per column; a swipe snaps to the next column, which peeks in from the right.
                                    val videoListState = rememberLazyListState()
                                    LazyRow(
                                        state = videoListState,
                                        flingBehavior = rememberSnapFlingBehavior(videoListState),
                                        contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.padding(bottom = 16.dp),
                                    ) {
                                        items(shownVideos.pages) { column ->
                                            Column(
                                                modifier = Modifier.width(base * 0.86f),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                column.forEach { video -> VideoRow(video) { onOpenVideo(activeSite, video.itemId) } }
                                            }
                                        }
                                    }
                                }
                                shownVideos is VideoRowState.Done -> NetworkInfoCard(stringResource(R.string.search_empty))
                                shownVideos is VideoRowState.Failed -> Box(Modifier.clickable { videoAttempt++ }) {
                                    NetworkInfoCard(stringResource(R.string.discover_failed))
                                }
                                else -> NetworkInfoCard(stringResource(R.string.discover_loading), loading = true)
                            }
                        }
                    }
                }
            }
        }

        DiscoverSearchOverlay(
            expanded = searchExpanded,
            onDismiss = { searchExpanded = false },
            source = current,
            style = style,
            blurEnabled = blurEnabled,
        )

        // The video capsule's menu: the bound sites to switch between, a divider, then the bind sheet again.
        if (unlocked && activeSite != null) {
            GlassIconDropdownMenu(
                show = showVideoMenu,
                onDismissRequest = { showVideoMenu = false },
                anchor = videoAnchor,
                anchorContent = { Text(text = activeSite.name, color = MiuixTheme.colorScheme.onSurface, fontSize = 14.sp, maxLines = 1) },
                entries = listOf(
                    DropdownEntry(
                        boundSites.map { site ->
                            DropdownItem(
                                text = site.name,
                                selected = site.bindKey == activeSite.bindKey,
                                onClick = {
                                    showVideoMenu = false
                                    videoActiveKey = site.bindKey
                                    videoBinding.save(videoBound, site.bindKey)
                                },
                            )
                        },
                    ),
                    DropdownEntry(
                        listOf(
                            DropdownItem(
                                text = stringResource(R.string.discover_video_bind),
                                selected = false,
                                onClick = {
                                    showVideoMenu = false
                                    showVideoSheet = true
                                },
                            ),
                        ),
                    ),
                ),
                backdrop = backdrop,
                collapseOnSelection = true,
            )
        }

        // The same bind sheet as the music page's: tick the VOD sites; the newly ticked one becomes the shown site.
        MusicBindSheet(
            show = showVideoSheet,
            onDismiss = { showVideoSheet = false },
            backdrop = backdrop,
            boundKeys = videoBound,
            onConfirm = { keys ->
                val active = (keys - videoBound).firstOrNull()
                    ?: videoActiveKey?.takeIf { it in keys }
                    ?: keys.firstOrNull()
                videoBound = keys
                videoActiveKey = active
                videoBinding.save(keys, active)
                showVideoSheet = false
            },
        )

        val tagList = tags?.takeIf { it.size > 1 }
        if (tagList != null) {
            val shown = chosenTag ?: tagList.first()
            GlassIconDropdownMenu(
                show = showTagMenu,
                onDismissRequest = { showTagMenu = false },
                anchor = tagAnchor,
                anchorContent = { Text(text = shown.title, color = MiuixTheme.colorScheme.onSurface, fontSize = 14.sp, maxLines = 1) },
                entries = listOf(
                    DropdownEntry(
                        tagList.take(40).map { tag ->
                            DropdownItem(
                                text = tag.title,
                                selected = tag.id == shown.id,
                                onClick = {
                                    showTagMenu = false
                                    // The first tag is the default: choosing it brings back the rows as first loaded.
                                    if (tag.id != shown.id) {
                                        if (tag.id == tagList.first().id) attempt++ else chosenTag = tag
                                    }
                                },
                            )
                        },
                    ),
                ),
                backdrop = backdrop,
                collapseOnSelection = true,
            )
        }

        val menuSources = sources?.takeIf { it.size > 1 }
        if (menuSources != null) {
            val label = current?.name ?: menuSources.firstOrNull { it.key == chosenKey }?.name ?: menuSources.first().name
            GlassIconDropdownMenu(
                show = showSourceMenu,
                onDismissRequest = { showSourceMenu = false },
                anchor = sourceAnchor,
                anchorContent = {
                    Text(
                        text = label,
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                },
                entries = listOf(
                    DropdownEntry(
                        menuSources.map { source ->
                            DropdownItem(
                                text = source.name,
                                selected = source.key == (current?.key ?: chosenKey),
                                onClick = {
                                    showSourceMenu = false
                                    chosenKey = source.key
                                    DiscoverCache.sourceKey = source.key
                                    prefs.edit().putString(PREF_DISCOVER_SOURCE, source.key).apply()
                                },
                            )
                        },
                    ),
                ),
                backdrop = backdrop,
                collapseOnSelection = true,
            )
        }
    }
}

private fun LazyListScope.sheetRow(
    key: String,
    titleRes: Int,
    row: SheetRow,
    onRetry: () -> Unit,
    onViewAll: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    card: @Composable (PluginSheet) -> Unit,
) {
    if (row == SheetRow.Unsupported) return
    item(key = key) {
        SectionTitle(stringResource(titleRes), onViewAll, trailing)
        when (row) {
            SheetRow.Loading -> NetworkInfoCard(stringResource(R.string.discover_loading), loading = true)
            is SheetRow.Failed -> Box(Modifier.clickable(onClick = onRetry)) {
                NetworkInfoCard(stringResource(R.string.discover_failed) + "\n" + row.message)
            }
            is SheetRow.Done -> if (row.sheets.isEmpty()) {
                NetworkInfoCard(stringResource(R.string.search_empty))
            } else {
                SectionRow { items(row.sheets, key = { it.id }) { card(it) } }
            }
            SheetRow.Unsupported -> Unit
        }
    }
}

@Composable
private fun SectionTitle(title: String, onViewAll: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
        if (onViewAll != null) {
            Text(
                text = stringResource(R.string.emby_view_all),
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                modifier = Modifier.clickable(onClick = onViewAll),
            )
        }
    }
}

/** A small capsule showing the chosen playlist tag; it opens the tag menu. */
@Composable
private fun TagCapsule(label: String, anchorModifier: Modifier, contentModifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(32.dp)
            .widthIn(max = 180.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .then(anchorModifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp).then(contentModifier),
        )
    }
}

@Composable
private fun SectionRow(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(bottom = 16.dp),
        content = content,
    )
}

/** A cover: a tinted placeholder until there is an address to load. */
@Composable
private fun DiscoverCover(url: String?, modifier: Modifier, cornerRadius: Dp = 0.dp) {
    if (url != null) {
        CoverUrlImage(url = url, modifier = modifier, cornerRadius = cornerRadius)
    } else {
        val primary = MiuixTheme.colorScheme.primary
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(cornerRadius))
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .background(Brush.linearGradient(listOf(primary.copy(alpha = 0.35f), primary.copy(alpha = 0.1f)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Music1.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Hairline edge that keeps dark covers apart from a black page. */
@Composable
private fun Modifier.coverEdge(radius: Dp): Modifier = this
    .clip(RoundedCornerShape(radius))
    .border(1.dp, MiuixTheme.colorScheme.onBackground.copy(alpha = 0.1f), RoundedCornerShape(radius))

@Composable
private fun PickCard(sheet: PluginSheet, width: Dp, onClick: () -> Unit) {
    // The cover is the backdrop of the title band: a bottom progressive blur (strongest at the bottom edge) instead of a grey fade.
    val coverBackdrop = rememberLayerBackdrop()
    val blurSupported = isRuntimeShaderSupported()
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(0.75f)
            .coverEdge(18.dp)
            .clickable(onClick = onClick),
    ) {
        DiscoverCover(sheet.coverUrl, Modifier.fillMaxSize().layerBackdrop(coverBackdrop))
        Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            if (blurSupported) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .progressiveTextureBlur(
                            backdrop = coverBackdrop,
                            shape = RectangleShape,
                            blurRadius = PickBlurRadius,
                            gradient = ProgressiveBlur.Bottom,
                        ),
                )
            } else {
                // Without runtime shaders there is no blur: keep the old dark fade so the title stays readable.
                Box(
                    modifier = Modifier.matchParentSize().background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.4f to Color.Black.copy(alpha = 0.4f),
                            1f to Color.Black.copy(alpha = 0.6f),
                        ),
                    ),
                )
            }
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 56.dp, bottom = 16.dp)) {
                if (sheet.group.isNotBlank()) {
                    Text(text = sheet.group, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 1)
                }
                Text(
                    text = sheet.title,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Blur radius (dp) at the bottom edge of the chart cards' title band. */
private const val PickBlurRadius = 20f

@Composable
private fun CardCaption(title: String, summary: String) {
    Text(
        text = title,
        color = MiuixTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
    Text(
        text = summary,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PlaylistCard(sheet: PluginSheet, width: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.width(width).clickable(onClick = onClick)) {
        // A playlist list carries one cover each; a collage would need every playlist's songs.
        DiscoverCover(sheet.coverUrl, Modifier.width(width).aspectRatio(1f).coverEdge(14.dp))
        val plays = if (sheet.playCount > 0) {
            if (sheet.playCount >= 10_000) "${sheet.playCount / 10_000}万" else sheet.playCount.toString()
        } else {
            null
        }
        CardCaption(sheet.title, listOfNotNull(sheet.author, plays).joinToString(" • "))
    }
}

@Composable
internal fun ArtistCard(artist: PluginSheet, width: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.width(width).clickable(onClick = onClick)) {
        DiscoverCover(artist.coverUrl, Modifier.width(width).aspectRatio(1f).coverEdge(14.dp))
        // The song count is only known when the plugin reports it; the line stays so the cards keep one height.
        val works = artist.worksNum.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        CardCaption(artist.title, if (works > 0) pluralStringResource(R.plurals.media_count_music, works, works) else " ")
    }
}

@Composable
private fun VideoRow(video: DiscoverVideo, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DiscoverCover(video.coverUrl, Modifier.width(100.dp).height(56.dp).coverEdge(10.dp))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = video.title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = video.author,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onClick) {
            Icon(
                imageVector = MiuixIcons.Symbol.More.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp).rotate(90f),
            )
        }
    }
}

/** The floating bar's search of the Discover page: the music source being shown is searched, its songs listed and played. */
@Composable
private fun DiscoverSearchOverlay(
    expanded: Boolean,
    onDismiss: () -> Unit,
    source: AudioSource?,
    style: top.yukonga.miuix.kmp.material.GlassStyle,
    blurEnabled: Boolean,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val label = source?.let { stringResource(R.string.discover_bar_search_in, it.name) } ?: stringResource(R.string.action_search)
    GlassSearchOverlay(
        expanded = expanded,
        onDismissRequest = onDismiss,
        label = label,
        scrollMaterialThreshold = SearchResultsTopGap,
        scrollOffset = {
            if (listState.firstVisibleItemIndex > 0) Float.MAX_VALUE else listState.firstVisibleItemScrollOffset.toFloat()
        },
        blurEnabled = blurEnabled,
        style = style,
        searchIcon = MiuixIcons.Symbol.Search.toImageVector(),
        closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
    ) { query ->
        val trimmed = query.trim()
        val network = LocalMusicNetworkSearch.current
        if (trimmed.isEmpty() || source == null || network == null) return@GlassSearchOverlay
        var state by remember(trimmed, source.key) { mutableStateOf<AudioSearch>(AudioSearch.Loading) }
        LaunchedEffect(trimmed, source.key) {
            state = AudioSearch.Loading
            delay(300)
            state = searchAudio(source, trimmed)
            listState.scrollToItem(0)
        }
        fun loadMore() {
            val shown = state as? AudioSearch.Done ?: return
            if (shown.more == MoreResults.Loading || shown.more == MoreResults.End) return
            state = shown.copy(more = MoreResults.Loading)
            scope.launch {
                val result = searchAudioMore(source, trimmed, shown)
                // Dropped when the query changed meanwhile.
                if ((state as? AudioSearch.Done)?.more == MoreResults.Loading) state = result
            }
        }
        // The next page is asked for as the end of the list comes into view.
        LaunchedEffect(listState, trimmed, source.key) {
            snapshotFlow {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                (state as? AudioSearch.Done)?.more == MoreResults.Idle && last >= info.totalItemsCount - 3
            }.collect { if (it) loadMore() }
        }
        val contentTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + SearchResultsTopGap
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = contentTop, bottom = 24.dp),
        ) {
            audioSourceResults(source, state, FileLayout.List, network, ::loadMore) { song, siblings ->
                network.playAudio(song, siblings)
            }
        }
    }
}
