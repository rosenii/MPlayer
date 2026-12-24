package com.rosenii.player.ui.pages

import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.StringResource
import com.rosenii.player.resources.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.ShelfBinding
import com.rosenii.player.network.SourcePlatform
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.EmbySection
import com.rosenii.player.network.IptvProvider
import com.rosenii.player.network.MusicPluginException
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.ShelfSource
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.allShelfSources
import com.rosenii.player.ui.MusicBindSheet
import com.rosenii.player.ui.NetworkInfoCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.StarFillIcon
import com.rosenii.player.ui.StarOutlineIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The two VOD-fed rows of the Discover page. Each has its own bound sites (one prefs file each) and shows the
 * categories of the shown site the same way.
 */
enum class VodShelfKind(val prefsName: String) {
    Videos("discover_video_binding"),
    Radio("discover_radio_binding"),
}

/** One title of a category: [itemId] is the site's own id of it, opened on the site's detail page. */
data class DiscoverVideo(
    val title: String,
    val author: String,
    val coverUrl: String? = null,
    val itemId: String = "",
    /** Set for a music source's song. */
    val song: AudioSong? = null,
)

/**
 * One page (column) of a row: a category of the site. [videos] are its first titles; [moreCovers] are the covers of
 * the ones after them, collaged on the "查看更多" row that opens the category ([categoryId] is the site's `c:<id>`).
 */
data class VodShelfPage(
    val categoryId: String,
    val category: String,
    val videos: List<DiscoverVideo>,
    val moreCovers: List<String?>,
    /** Set for a music source: the chart / playlist this column shows. */
    val sheet: PluginSheet? = null,
)

sealed interface ShelfState {
    data object Idle : ShelfState
    data object Loading : ShelfState
    data object Failed : ShelfState
    data class Done(val pages: List<VodShelfPage>) : ShelfState
}

/** Pages of a bound source, by its key; shared by the rows, which read the very same site data. */
internal object VodShelfCache {
    val pages = HashMap<String, List<VodShelfPage>>()
    /** Kept so a channel tap reuses the list that was already downloaded. */
    val iptv = HashMap<String, IptvProvider>()
}

private const val TITLES_PER_PAGE = 4
private const val MORE_COVERS = 4
private const val AUDIO_PAGES = 6
private const val SHELF_LOAD_TIMEOUT_MS = 60_000L

/** State of one VOD row: its bound sites, the shown one, the sheet / menu being open and what has been loaded. */
@Stable
class VodShelf internal constructor(
    val kind: VodShelfKind,
    private val binding: ShelfBinding,
    val platform: SourcePlatform,
    val anchor: GlassPopupAnchor,
) {
    var bound by mutableStateOf(binding.bound())
    var activeKey by mutableStateOf(binding.active())
    var showSheet by mutableStateOf(false)
    var showMenu by mutableStateOf(false)
    var attempt by mutableIntStateOf(0)
    var state by mutableStateOf<ShelfState>(ShelfState.Idle)
    /** The bound sites / IPTV lists / music sources that still exist and are on. */
    var sources by mutableStateOf<List<ShelfSource>>(emptyList())

    val active: ShelfSource? get() = sources.firstOrNull { it.key == activeKey } ?: sources.firstOrNull()

    val bindLabel: StringResource
        get() = if (kind == VodShelfKind.Radio) Res.string.discover_radio_bind else Res.string.discover_video_bind

    fun select(key: String) {
        activeKey = key
        binding.save(bound, key)
    }

    /** The newly ticked site becomes the shown one. */
    fun confirm(keys: Set<String>) {
        val next = (keys - bound).firstOrNull() ?: activeKey?.takeIf { it in keys } ?: keys.firstOrNull()
        bound = keys
        activeKey = next
        binding.save(keys, next)
        showSheet = false
    }
}

@Composable
fun rememberVodShelf(
    kind: VodShelfKind,
    unlocked: Boolean,
    binding: ShelfBinding,
    platform: SourcePlatform,
    subscriptions: suspend () -> List<Subscription>,
    onMessage: (String) -> Unit = {},
): VodShelf {
    val anchor = rememberGlassPopupAnchor()
    val shelf = remember(kind, binding, platform) { VodShelf(kind, binding, platform, anchor) }
    val labels = VodLabels(
        latest = stringResource(Res.string.vod_latest),
        director = stringResource(Res.string.vod_director),
        actor = stringResource(Res.string.vod_actor),
        area = stringResource(Res.string.vod_area),
    )
    val ungrouped = stringResource(Res.string.iptv_ungrouped)
    // Bound sources that still exist and are switched on (M Pro gates subscriptions, so a locked app has none).
    LaunchedEffect(shelf.bound, unlocked) {
        shelf.sources = if (unlocked) {
            withContext(Dispatchers.Default) { allShelfSources(subscriptions()).filter { it.key in shelf.bound } }
        } else {
            emptyList()
        }
    }
    val source = shelf.active
    LaunchedEffect(source?.key, shelf.attempt) {
        if (source == null) {
            shelf.state = ShelfState.Idle
            return@LaunchedEffect
        }
        VodShelfCache.pages[source.key]?.let {
            shelf.state = ShelfState.Done(it)
            return@LaunchedEffect
        }
        shelf.state = ShelfState.Loading
        shelf.state = try {
            val pages = withContext(Dispatchers.Default) {
                when (source) {
                    is ShelfSource.Site -> sitePages(shelf.platform, source.entry, labels)
                    is ShelfSource.Iptv -> iptvPages(shelf.platform, source, ungrouped)
                    is ShelfSource.Audio -> audioPages(source.source)
                }
            }
            if (pages.isNotEmpty()) VodShelfCache.pages[source.key] = pages
            ShelfState.Done(pages)
        } catch (e: TimeoutCancellationException) {
            ShelfState.Failed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ShelfState.Failed
        }
    }
    return shelf
}

private suspend fun sitePages(platform: SourcePlatform, site: VodSiteEntry, labels: VodLabels): List<VodShelfPage> {
    val provider = VodProvider(platform, site.site, site.spider, labels)
    val home = withTimeout(SHELF_LOAD_TIMEOUT_MS) { provider.home() }
    // Every category of the site is a page; the "latest updates" shelf (c:0) is not a category.
    return columns(home.sections.filter { it.library.id != "c:0" }) { provider.imageUrl(it, EmbyImageType.Primary) }
}

/** Every group of the IPTV list is a column of its channels. */
private suspend fun iptvPages(platform: SourcePlatform, source: ShelfSource.Iptv, ungrouped: String): List<VodShelfPage> {
    val provider = IptvProvider(platform, source.entry.live, ungrouped)
    val home = withTimeout(SHELF_LOAD_TIMEOUT_MS) { provider.home() }
    VodShelfCache.iptv[source.key] = provider
    return columns(home.sections) { provider.imageUrl(it, EmbyImageType.Primary) }
}

private fun columns(sections: List<EmbySection>, coverOf: (EmbyItem) -> String?): List<VodShelfPage> =
    sections.map { section ->
        VodShelfPage(
            categoryId = section.library.id,
            category = section.library.name,
            videos = section.items.take(TITLES_PER_PAGE).map { item ->
                DiscoverVideo(item.displayTitle, section.library.name, coverOf(item), item.id)
            },
            moreCovers = section.items.drop(TITLES_PER_PAGE).take(MORE_COVERS).map(coverOf),
        )
    }.filter { it.videos.isNotEmpty() }

/** A music source: its first charts (or, without charts, its recommended playlists) are the columns. */
private suspend fun audioPages(source: AudioSource): List<VodShelfPage> = withTimeout(SHELF_LOAD_TIMEOUT_MS) {
    val sheets = MusicCatalog.topLists(source)?.takeIf { it.isNotEmpty() }
        ?: MusicCatalog.recommendSheets(source).orEmpty()
    var failed = 0
    val pages = sheets.take(AUDIO_PAGES).mapNotNull { sheet ->
        val songs = try {
            MusicCatalog.sheetSongs(sheet, 1).songs
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed++
            return@mapNotNull null
        }
        if (songs.isEmpty()) return@mapNotNull null
        VodShelfPage(
            categoryId = sheet.id,
            category = sheet.title,
            videos = songs.take(TITLES_PER_PAGE).map { song ->
                DiscoverVideo(song.title, song.artist ?: sheet.title, song.coverUrl, song.id, song)
            },
            moreCovers = songs.drop(TITLES_PER_PAGE).take(MORE_COVERS).map { it.coverUrl },
            sheet = sheet,
        )
    }
    // Nothing but errors: offer a retry instead of "no results".
    if (pages.isEmpty() && failed > 0) throw MusicPluginException("")
    pages
}

/**
 * A row of the Discover page: a title with the site capsule, then one column per category of the shown site. A column
 * holds the first four titles (the star on the right saves one) and a "查看更多" row whose cover collages the
 * covers of the next four; it opens the category page of the site.
 */
fun LazyListScope.vodShelfItem(
    shelf: VodShelf,
    key: String,
    titleRes: StringResource,
    unlocked: Boolean,
    columnWidth: Dp,
    isFavorite: (key: String) -> Boolean,
    onToggleFavorite: (FavoriteItem) -> Unit,
    onOpenVod: (site: VodSiteEntry, path: String) -> Unit,
    onOpenIptv: (entry: VodLiveEntry, path: String) -> Unit = { _, _ -> },
    onPlayChannel: (entry: VodLiveEntry, provider: IptvProvider, itemId: String) -> Unit = { _, _, _ -> },
    onPlayAudio: (AudioSong, List<AudioSong>) -> Unit = { _, _ -> },
    onOpenList: (PluginSheet) -> Unit = {},
) {
    item(key = key) {
        val source = shelf.active
        val ungrouped = stringResource(Res.string.iptv_ungrouped)
        SectionTitle(
            stringResource(titleRes),
            trailing = if (unlocked) {
                @Composable {
                    TagCapsule(
                        label = source?.name ?: stringResource(shelf.bindLabel),
                        anchorModifier = Modifier.glassPopupAnchor(shelf.anchor, cornerRadius = 16.dp, floating = true),
                        contentModifier = Modifier.glassPopupAnchorContent(shelf.anchor),
                        // Nothing bound yet: straight to the sheet; otherwise the menu (switch / bind).
                        onClick = { if (source == null) shelf.showSheet = true else shelf.showMenu = true },
                    )
                }
            } else {
                null
            },
        )
        val shown = shelf.state
        when {
            !unlocked -> NetworkInfoCard(stringResource(Res.string.discover_locked))
            source == null -> Box(Modifier.clickable { shelf.showSheet = true }) {
                NetworkInfoCard(
                    stringResource(
                        if (shelf.kind == VodShelfKind.Radio) Res.string.discover_radio_unbound else Res.string.discover_video_unbound,
                    ),
                )
            }
            shown is ShelfState.Done && shown.pages.isNotEmpty() -> {
                // Five rows per column; a swipe snaps to the next column, which peeks in from the right.
                val listState = rememberLazyListState()
                LazyRow(
                    state = listState,
                    flingBehavior = rememberSnapFlingBehavior(listState),
                    contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(bottom = 16.dp),
                ) {
                    items(shown.pages) { page ->
                        Column(
                            modifier = Modifier.width(columnWidth),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            page.videos.forEach { video ->
                                // Only a VOD site's titles can be saved from here.
                                val favorite = (source as? ShelfSource.Site)?.let { site ->
                                    FavoriteItem(
                                        kind = FavoriteKind.VodTitle,
                                        name = video.title,
                                        target = video.itemId,
                                        siteKey = site.name,
                                        isVideo = true,
                                        thumbnailUri = video.coverUrl,
                                    )
                                }
                                VodShelfRow(
                                    title = video.title,
                                    subtitle = video.author,
                                    cover = { DiscoverCover(video.coverUrl, Modifier.width(100.dp).height(56.dp).coverEdge(10.dp)) },
                                    onClick = {
                                        when (source) {
                                            is ShelfSource.Site -> onOpenVod(source.entry, video.itemId)
                                            is ShelfSource.Iptv -> {
                                                val provider = VodShelfCache.iptv.getOrPut(source.key) {
                                                    IptvProvider(shelf.platform, source.entry.live, ungrouped)
                                                }
                                                onPlayChannel(source.entry, provider, video.itemId)
                                            }
                                            is ShelfSource.Audio -> video.song?.let { song ->
                                                onPlayAudio(song, page.videos.mapNotNull { it.song })
                                            }
                                        }
                                    },
                                    trailing = trailing@{
                                        if (favorite == null) return@trailing
                                        val saved = isFavorite(favorite.key)
                                        IconButton(onClick = { onToggleFavorite(favorite) }) {
                                            Icon(
                                                imageVector = if (saved) StarFillIcon else StarOutlineIcon,
                                                contentDescription = stringResource(Res.string.manage_favorite),
                                                tint = if (saved) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    },
                                )
                            }
                            VodShelfRow(
                                title = stringResource(Res.string.discover_more),
                                subtitle = page.category,
                                cover = { CollageCover(page.moreCovers, Modifier.width(100.dp).height(56.dp)) },
                                onClick = {
                                    when (source) {
                                        is ShelfSource.Site -> onOpenVod(source.entry, page.categoryId)
                                        is ShelfSource.Iptv -> onOpenIptv(source.entry, page.categoryId)
                                        is ShelfSource.Audio -> page.sheet?.let(onOpenList)
                                    }
                                },
                                trailing = {
                                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                                            contentDescription = null,
                                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
            shown is ShelfState.Done -> NetworkInfoCard(stringResource(Res.string.search_empty))
            shown is ShelfState.Failed -> Box(Modifier.clickable { shelf.attempt++ }) {
                NetworkInfoCard(stringResource(Res.string.discover_failed))
            }
            else -> NetworkInfoCard(stringResource(Res.string.discover_loading), loading = true)
        }
    }
}

/** The capsule's menu (the bound sites to switch between, a divider, then the bind sheet again) and the bind sheet itself. */
@Composable
fun BoxScope.VodShelfPopups(shelf: VodShelf, unlocked: Boolean, backdrop: Backdrop, subscriptions: suspend () -> List<Subscription> = { emptyList() }, onMessage: (String) -> Unit = {}) {
    val source = shelf.active
    if (unlocked && source != null) {
        GlassIconDropdownMenu(
            visuals = AppGlass.popupVisuals(),
            show = shelf.showMenu,
            onDismissRequest = { shelf.showMenu = false },
            anchor = shelf.anchor,
            anchorContent = { Text(text = source.name, color = MiuixTheme.colorScheme.onSurface, fontSize = 14.sp, maxLines = 1) },
            entries = listOf(
                DropdownEntry(
                    shelf.sources.map { entry ->
                        DropdownItem(
                            text = entry.name,
                            selected = entry.key == source.key,
                            onClick = {
                                shelf.showMenu = false
                                shelf.select(entry.key)
                            },
                        )
                    },
                ),
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = stringResource(shelf.bindLabel),
                            selected = false,
                            onClick = {
                                shelf.showMenu = false
                                shelf.showSheet = true
                            },
                        ),
                    ),
                ),
            ),
            backdrop = backdrop,
            collapseOnSelection = true,
        )
    }
    // The music page's bind sheet; 广播电台 gets the 订阅源 / 音源 tabs.
    MusicBindSheet(
        show = shelf.showSheet,
        onDismiss = { shelf.showSheet = false },
        backdrop = backdrop,
        boundKeys = shelf.bound,
        onConfirm = shelf::confirm,
        radio = shelf.kind == VodShelfKind.Radio,
        subscriptions = subscriptions,
        onMessage = onMessage,
    )
}

@Composable
private fun VodShelfRow(
    title: String,
    subtitle: String,
    cover: @Composable () -> Unit,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover()
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

/** Four covers in a 2 × 2 grid; a single tinted placeholder when there are none. */
@Composable
private fun CollageCover(covers: List<String?>, modifier: Modifier) {
    if (covers.none { it != null }) {
        DiscoverCover(null, modifier.coverEdge(10.dp))
        return
    }
    Column(modifier = modifier.coverEdge(10.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        for (row in 0..1) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                for (column in 0..1) {
                    DiscoverCover(covers.getOrNull(row * 2 + column), Modifier.weight(1f).fillMaxHeight(), iconSize = 14.dp)
                }
            }
        }
    }
}
