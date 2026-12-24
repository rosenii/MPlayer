package com.rosenii.player.ui.pages

import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.*
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.ui.EmbyImage
import com.rosenii.player.ui.MoreResults
import com.rosenii.player.ui.NetworkInfoCard
import com.rosenii.player.ui.PageHorizontalPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One enabled subscription of the 订阅源 tab with the sites of it that can be searched ([sites] are the valid ones,
 * in the order of the 站点 tab). Subscriptions without a valid site are not a group.
 */
@Immutable
data class SearchSiteGroup(val id: Long, val name: String, val sites: List<VodSiteEntry>)

/** Typing pauses this long before the sites are asked (a spider call per keystroke would be wasteful). */
private const val DEBOUNCE_MS = 450L

/** One site's answer to one page of a search; a slow site is given up on. */
private const val SITE_TIMEOUT_MS = 25_000L

/** How many sites of a group are asked at the same time. */
private const val PARALLEL_SITES = 6

private const val GRID_COLUMNS = 3

private enum class SiteStatus { Loading, Done, Failed }

/** Where the search of one site stands. */
@Stable
private class SiteProgress {
    var status by mutableStateOf(SiteStatus.Loading)
    var more by mutableStateOf(MoreResults.Idle)

    /** The last page that arrived (1-based). */
    var page = 1
}

@Immutable
private class VodHit(val site: VodSiteEntry, val item: EmbyItem) {
    val key: String = "${site.order}|${item.id}"
}

/**
 * The search of one group for one query. [hits] is every result in the order it arrived, so that results never
 * jump while slower sites answer; the 全部 tab lists all of it, a site's tab the hits of that site.
 */
@Stable
private class GroupSearch(val query: String, val group: SearchSiteGroup) {
    val hits = mutableStateListOf<VodHit>()
    val progress: Map<Long, SiteProgress> = group.sites.associate { it.order to SiteProgress() }

    /** Set once the group's first pages were requested. */
    var started = false
    private val seen = HashSet<String>()
    private val gate = Semaphore(PARALLEL_SITES)

    /** Asks [site] for [page]; never throws (except cancellation). Call it on the main dispatcher. */
    suspend fun load(site: VodSiteEntry, provider: EmbyBackend, page: Int) {
        val state = progress[site.order] ?: return
        val items = try {
            gate.withPermit {
                withTimeoutOrNull(SITE_TIMEOUT_MS) {
                    withContext(Dispatchers.Default) { provider.searchPage(query, page) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (items == null) {
            if (page == 1) {
                state.status = SiteStatus.Failed
                state.more = MoreResults.End
            } else {
                state.more = MoreResults.Failed
            }
            return
        }
        val fresh = items.map { VodHit(site, it) }.filter { seen.add(it.key) }
        if (fresh.isNotEmpty()) hits.addAll(fresh)
        state.page = page
        state.status = SiteStatus.Done
        // A page with nothing new ends the list (some sites ignore the page number).
        state.more = if (fresh.isEmpty()) MoreResults.End else MoreResults.Idle
    }
}

/**
 * The 订阅源 search, laid out like the music search: two scrollable tab rows kept under the search bar while the
 * results scroll beneath them. The first row is the groups (enabled subscriptions), the second the valid sites of
 * the picked group with 全部 in front. Opening a group asks all its sites at once (debounced) and the 全部 tab
 * gathers what arrives; a site's tab lists that site's results. Results come page by page: the next page of the
 * picked tab is asked for when the end of the list comes close.
 */
@Composable
fun SubscriptionSearchResults(
    query: String,
    state: LazyListState,
    groups: List<SearchSiteGroup>,
    providerFor: (site: VodSiteEntry, labels: VodLabels) -> EmbyBackend,
    onOpen: (site: VodSiteEntry, item: EmbyItem) -> Unit,
) {
    if (query.isBlank()) return
    val labels = VodLabels(
        latest = stringResource(Res.string.vod_latest),
        director = stringResource(Res.string.vod_director),
        actor = stringResource(Res.string.vod_actor),
        area = stringResource(Res.string.vod_area),
    )
    val providers = remember(labels, providerFor) { HashMap<String, EmbyBackend>() }
    val providerOf: (VodSiteEntry) -> EmbyBackend = { site ->
        providers.getOrPut(site.name + "|" + site.site.api) { providerFor(site, labels) }
    }

    var groupIndex by rememberSaveable { mutableIntStateOf(0) }
    // 0 = 全部, n = the n-th site of the group.
    var siteIndex by rememberSaveable { mutableIntStateOf(0) }
    val groupSelected = groupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0))
    val group = groups.getOrNull(groupSelected)
    val siteSelected = siteIndex.coerceIn(0, group?.sites?.size ?: 0)

    // Requests that outlive switching tabs but not the query.
    val jobScope = remember(query) { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    DisposableEffect(jobScope) { onDispose { jobScope.cancel() } }
    val searches = remember(query) { mutableStateMapOf<Long, GroupSearch>() }

    // The picked group is searched as soon as the query settles; a group opened later is searched then, and
    // finished searches are kept for the query, so switching back shows them at once.
    LaunchedEffect(query, group) {
        if (group == null) return@LaunchedEffect
        val current = searches[group.id]?.takeIf { it.group == group }
            ?: GroupSearch(query, group).also { searches[group.id] = it }
        if (current.started) return@LaunchedEffect
        delay(DEBOUNCE_MS)
        if (current.started) return@LaunchedEffect
        current.started = true
        group.sites.forEach { site -> jobScope.launch { current.load(site, providerOf(site), 1) } }
    }

    val search = group?.let { searches[it.id] }?.takeIf { it.group == group }
    val scopeSites = when {
        group == null -> emptyList()
        siteSelected == 0 -> group.sites
        else -> listOf(group.sites[siteSelected - 1])
    }
    val shown = if (search == null) {
        emptyList()
    } else if (siteSelected == 0) {
        search.hits.toList()
    } else {
        val only = group!!.sites[siteSelected - 1].order
        search.hits.filter { it.site.order == only }
    }
    val progresses = scopeSites.mapNotNull { search?.progress?.get(it.order) }
    val anyLoading = progresses.any { it.status == SiteStatus.Loading || it.more == MoreResults.Loading }
    val anyFailedMore = progresses.any { it.more == MoreResults.Failed }
    val anyIdle = progresses.any { it.status == SiteStatus.Done && it.more == MoreResults.Idle }
    val allFailed = progresses.isNotEmpty() && progresses.all { it.status == SiteStatus.Failed }

    fun loadMore(retry: Boolean) {
        val current = search ?: return
        scopeSites.forEach { site ->
            val p = current.progress[site.order] ?: return@forEach
            val wanted = p.status == SiteStatus.Done && (p.more == MoreResults.Idle || (retry && p.more == MoreResults.Failed))
            if (!wanted) return@forEach
            p.more = MoreResults.Loading
            jobScope.launch { current.load(site, providerOf(site), p.page + 1) }
        }
    }

    // The next page is asked for when the end of the list comes close (also when the list is too short to scroll).
    val wanted = if (anyIdle) shown.size else -1
    LaunchedEffect(state, search, siteSelected, wanted) {
        if (wanted < 0) return@LaunchedEffect
        // Let the list lay out what it was just given, or the old layout would still read as "at the end".
        withFrameNanos { }
        withFrameNanos { }
        snapshotFlow {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 3
        }.first { it }
        loadMore(retry = false)
    }

    // Only touch the list state while the result list is attached; a new query or tab starts at the top.
    LaunchedEffect(query, groupSelected, siteSelected) { state.scrollToItem(0) }

    val density = LocalDensity.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var barHeight by remember { mutableStateOf(topInset + SearchResultsTopGap + GlassTabRowDefaults.NeutralHeight) }
    // Records the results only: the bar and its tabs sample it, so they must not be part of it.
    val listBackdrop = rememberLayerBackdrop()
    val contentScrolled by remember(state) { derivedStateOf { state.canScrollBackward } }
    val tabSurface = if (contentScrolled) 1f else 0f
    val allLabel = stringResource(Res.string.subscription_search_all)

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(listBackdrop)
                .background(MiuixTheme.colorScheme.surface),
            contentPadding = PaddingValues(top = barHeight, bottom = 24.dp),
        ) {
            when {
                group == null -> item(key = "sub-none") {
                    NetworkInfoCard(stringResource(Res.string.subscription_search_no_sites))
                }

                shown.isEmpty() -> item(key = "sub-status") {
                    when {
                        search == null || anyLoading ->
                            NetworkInfoCard(stringResource(Res.string.music_search_searching), loading = true)

                        allFailed -> NetworkInfoCard(stringResource(Res.string.music_search_failed))
                        else -> NetworkInfoCard(stringResource(Res.string.search_empty))
                    }
                }

                else -> {
                    items(
                        items = shown.chunked(GRID_COLUMNS),
                        key = { row -> "sub-row-" + row.joinToString("|") { it.key } },
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PageHorizontalPadding)
                                .padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            row.forEach { hit ->
                                SearchPosterCell(
                                    hit = hit,
                                    provider = providerOf(hit.site),
                                    showSite = siteSelected == 0,
                                    onClick = { onOpen(hit.site, hit.item) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (anyFailedMore) {
                        item(key = "sub-more-failed") {
                            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                BasicComponent(
                                    title = stringResource(Res.string.music_search_more_failed),
                                    onClick = { loadMore(retry = true) },
                                )
                            }
                        }
                    } else if (anyLoading || anyIdle) {
                        item(key = "sub-more") {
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
        // The bar's title row is left empty: the search overlay draws its input there (same 52dp height).
        GlassTopAppBar(
            title = "",
            isContentScrolled = contentScrolled,
            modifier = Modifier
                .align(Alignment.TopStart)
                .onSizeChanged { barHeight = with(density) { it.height.toDp() } },
            expandable = false,
            progressiveBlur = isRuntimeShaderSupported(),
            backdrop = listBackdrop,
            bottomContent = {
                if (group != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PageHorizontalPadding)
                            .padding(top = 6.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // First row: the groups, which are the enabled subscriptions.
                        GlassScrollableTabRow(
                            tabs = groups.map { it.name },
                            selectedIndex = groupSelected,
                            onSelect = {
                                if (it != groupSelected) {
                                    groupIndex = it
                                    siteIndex = 0
                                }
                            },
                            backdrop = listBackdrop,
                            modifier = Modifier.fillMaxWidth(),
                            surfaceAlpha = tabSurface,
                        )
                        // Second row: 全部, then every valid site of the picked group.
                        GlassScrollableTabRow(
                            tabs = listOf(allLabel) + group.sites.map { it.name },
                            selectedIndex = siteSelected,
                            onSelect = { siteIndex = it },
                            backdrop = listBackdrop,
                            modifier = Modifier.fillMaxWidth(),
                            surfaceAlpha = tabSurface,
                        )
                    }
                }
            },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
    }
}

/** A result as a poster; the 全部 tab names the site it came from. */
@Composable
private fun SearchPosterCell(
    hit: VodHit,
    provider: EmbyBackend,
    showSite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = hit.item
    val meta = listOfNotNull(
        item.productionYear.takeIf { it > 0 }?.toString(),
        item.officialRating?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Column(modifier = modifier.clickable(onClick = onClick)) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            EmbyImage(
                provider = provider,
                url = provider.imageUrl(item, EmbyImageType.Primary, 360),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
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
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showSite) {
            Text(
                text = hit.site.name,
                color = MiuixTheme.colorScheme.primary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


fun siteFavorite(entry: VodSiteEntry): FavoriteItem =
    FavoriteItem(kind = FavoriteKind.VodSite, name = entry.name, target = entry.name)

/**
 * The groups of the 订阅源 search: the enabled subscriptions in their saved order, each with its valid sites (a green
 * dot; private sites are left out). A subscription without a valid site is not a group.
 */
fun subscriptionSearchGroups(
    subscriptions: List<Subscription>,
    siteStatus: (VodSiteEntry) -> VodSiteStatus?,
    privateKeys: Set<String>,
): List<SearchSiteGroup> {
    val valid = VodAggregate.sites(subscriptions)
        .filter { siteFavorite(it).key !in privateKeys && siteStatus(it) == VodSiteStatus.Available }
        .sortedBy { it.order }
        .groupBy { it.subscriptionId }
    return subscriptions.mapNotNull { sub -> valid[sub.id]?.let { SearchSiteGroup(sub.id, sub.name, it) } }
}
