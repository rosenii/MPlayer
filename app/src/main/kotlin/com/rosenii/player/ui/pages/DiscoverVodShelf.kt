package com.rosenii.player.ui.pages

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.DiscoverVideoBinding
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import com.rosenii.player.network.resolveBoundSites
import com.rosenii.player.ui.MusicBindSheet
import com.rosenii.player.ui.NetworkInfoCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.StarFillIcon
import com.rosenii.player.ui.StarOutlineIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
)

sealed interface ShelfState {
    data object Idle : ShelfState
    data object Loading : ShelfState
    data object Failed : ShelfState
    data class Done(val pages: List<VodShelfPage>) : ShelfState
}

/** Pages of a site, by its bind key; shared by the rows, which read the very same site data. */
internal object VodShelfCache {
    val pages = HashMap<String, List<VodShelfPage>>()
}

private const val TITLES_PER_PAGE = 4
private const val MORE_COVERS = 4
private const val SHELF_LOAD_TIMEOUT_MS = 60_000L

/** State of one VOD row: its bound sites, the shown one, the sheet / menu being open and what has been loaded. */
@Stable
class VodShelf internal constructor(
    val kind: VodShelfKind,
    private val binding: DiscoverVideoBinding,
    val anchor: GlassPopupAnchor,
) {
    var bound by mutableStateOf(binding.bound())
    var activeKey by mutableStateOf(binding.active())
    var showSheet by mutableStateOf(false)
    var showMenu by mutableStateOf(false)
    var attempt by mutableIntStateOf(0)
    var state by mutableStateOf<ShelfState>(ShelfState.Idle)
    /** The bound sites that still exist and are on. */
    var sites by mutableStateOf<List<VodSiteEntry>>(emptyList())

    val active: VodSiteEntry? get() = sites.firstOrNull { it.bindKey == activeKey } ?: sites.firstOrNull()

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
fun rememberVodShelf(kind: VodShelfKind, unlocked: Boolean): VodShelf {
    val context = LocalContext.current
    val anchor = rememberGlassPopupAnchor()
    val shelf = remember(kind) { VodShelf(kind, DiscoverVideoBinding(context, kind.prefsName), anchor) }
    val labels = VodLabels(
        latest = stringResource(R.string.vod_latest),
        director = stringResource(R.string.vod_director),
        actor = stringResource(R.string.vod_actor),
        area = stringResource(R.string.vod_area),
    )
    // Bound sites that still exist and are switched on (M Pro gates subscriptions, so a locked app has none).
    LaunchedEffect(shelf.bound, unlocked) {
        shelf.sites = if (unlocked) withContext(Dispatchers.IO) { resolveBoundSites(context, shelf.bound) } else emptyList()
    }
    val site = shelf.active
    LaunchedEffect(site?.bindKey, shelf.attempt) {
        if (site == null) {
            shelf.state = ShelfState.Idle
            return@LaunchedEffect
        }
        VodShelfCache.pages[site.bindKey]?.let {
            shelf.state = ShelfState.Done(it)
            return@LaunchedEffect
        }
        shelf.state = ShelfState.Loading
        shelf.state = try {
            val pages = withContext(Dispatchers.IO) {
                val provider = VodProvider(context, site.site, site.spider, labels)
                val home = withTimeout(SHELF_LOAD_TIMEOUT_MS) { provider.home() }
                val coverOf = { item: EmbyItem -> provider.imageUrl(item, EmbyImageType.Primary) }
                // Every category of the site is a page; the "latest updates" shelf (c:0) is not a category.
                home.sections
                    .filter { it.library.id != "c:0" }
                    .map { section ->
                        VodShelfPage(
                            categoryId = section.library.id,
                            category = section.library.name,
                            videos = section.items.take(TITLES_PER_PAGE).map { item ->
                                DiscoverVideo(item.displayTitle, section.library.name, coverOf(item), item.id)
                            },
                            moreCovers = section.items.drop(TITLES_PER_PAGE).take(MORE_COVERS).map(coverOf),
                        )
                    }
                    .filter { it.videos.isNotEmpty() }
            }
            if (pages.isNotEmpty()) VodShelfCache.pages[site.bindKey] = pages
            ShelfState.Done(pages)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ShelfState.Failed
        }
    }
    return shelf
}

/**
 * A row of the Discover page: a title with the site capsule, then one column per category of the shown site. A column
 * holds the first four titles (the star on the right saves one) and a "查看更多" row whose cover collages the
 * covers of the next four; it opens the category page of the site.
 */
internal fun LazyListScope.vodShelfItem(
    shelf: VodShelf,
    key: String,
    titleRes: Int,
    unlocked: Boolean,
    columnWidth: Dp,
    isFavorite: (key: String) -> Boolean,
    onToggleFavorite: (FavoriteItem) -> Unit,
    onOpenVod: (site: VodSiteEntry, path: String) -> Unit,
) {
    item(key = key) {
        val site = shelf.active
        SectionTitle(
            stringResource(titleRes),
            trailing = if (unlocked) {
                @Composable {
                    TagCapsule(
                        label = site?.name ?: stringResource(R.string.discover_video_bind),
                        anchorModifier = Modifier.glassPopupAnchor(shelf.anchor, cornerRadius = 16.dp, floating = true),
                        contentModifier = Modifier.glassPopupAnchorContent(shelf.anchor),
                        // Nothing bound yet: straight to the sheet; otherwise the menu (switch / bind).
                        onClick = { if (site == null) shelf.showSheet = true else shelf.showMenu = true },
                    )
                }
            } else {
                null
            },
        )
        val shown = shelf.state
        when {
            !unlocked -> NetworkInfoCard(stringResource(R.string.discover_locked))
            site == null -> Box(Modifier.clickable { shelf.showSheet = true }) {
                NetworkInfoCard(stringResource(R.string.discover_video_unbound))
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
                                val favorite = FavoriteItem(
                                    kind = FavoriteKind.VodTitle,
                                    name = video.title,
                                    target = video.itemId,
                                    siteKey = site.name,
                                    isVideo = true,
                                    thumbnailUri = video.coverUrl,
                                )
                                VodShelfRow(
                                    title = video.title,
                                    subtitle = video.author,
                                    cover = { DiscoverCover(video.coverUrl, Modifier.width(100.dp).height(56.dp).coverEdge(10.dp)) },
                                    onClick = { onOpenVod(site, video.itemId) },
                                    trailing = {
                                        val saved = isFavorite(favorite.key)
                                        IconButton(onClick = { onToggleFavorite(favorite) }) {
                                            Icon(
                                                imageVector = if (saved) StarFillIcon else StarOutlineIcon,
                                                contentDescription = stringResource(R.string.manage_favorite),
                                                tint = if (saved) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    },
                                )
                            }
                            VodShelfRow(
                                title = stringResource(R.string.discover_more),
                                subtitle = page.category,
                                cover = { CollageCover(page.moreCovers, Modifier.width(100.dp).height(56.dp)) },
                                onClick = { onOpenVod(site, page.categoryId) },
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
            shown is ShelfState.Done -> NetworkInfoCard(stringResource(R.string.search_empty))
            shown is ShelfState.Failed -> Box(Modifier.clickable { shelf.attempt++ }) {
                NetworkInfoCard(stringResource(R.string.discover_failed))
            }
            else -> NetworkInfoCard(stringResource(R.string.discover_loading), loading = true)
        }
    }
}

/** The capsule's menu (the bound sites to switch between, a divider, then the bind sheet again) and the bind sheet itself. */
@Composable
internal fun BoxScope.VodShelfPopups(shelf: VodShelf, unlocked: Boolean, backdrop: Backdrop) {
    val site = shelf.active
    if (unlocked && site != null) {
        GlassIconDropdownMenu(
            show = shelf.showMenu,
            onDismissRequest = { shelf.showMenu = false },
            anchor = shelf.anchor,
            anchorContent = { Text(text = site.name, color = MiuixTheme.colorScheme.onSurface, fontSize = 14.sp, maxLines = 1) },
            entries = listOf(
                DropdownEntry(
                    shelf.sites.map { entry ->
                        DropdownItem(
                            text = entry.name,
                            selected = entry.bindKey == site.bindKey,
                            onClick = {
                                shelf.showMenu = false
                                shelf.select(entry.bindKey)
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
    // The same bind sheet as the music page's.
    MusicBindSheet(
        show = shelf.showSheet,
        onDismiss = { shelf.showSheet = false },
        backdrop = backdrop,
        boundKeys = shelf.bound,
        onConfirm = shelf::confirm,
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
