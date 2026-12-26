package com.rosenii.player

import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoriteItem
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.basic.Text
import com.rosenii.player.ui.pages.vodFavorite
import com.rosenii.player.ui.siteArtistOf
import com.rosenii.player.ui.pages.resolve
import com.rosenii.player.ui.pages.rememberAggregateCover
import com.rosenii.player.ui.pages.loadSiteCover
import com.rosenii.player.ui.pages.loadLiveCover
import com.rosenii.player.ui.pages.SubscriptionController
import com.rosenii.player.ui.pages.AppHomeAction
import com.rosenii.player.ui.pages.AggregateSelection
import com.rosenii.player.ui.pages.AggregateKind
import com.rosenii.player.ui.pages.AggregateCard
import com.rosenii.player.network.VodSite
import com.rosenii.player.network.VodLive
import com.rosenii.player.library.LibraryKind
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.IptvProvider
import com.rosenii.player.network.LiveSession
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.toggleId
import com.rosenii.player.network.bindKey
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.resources.*
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.pages.AggregateChoice
import com.rosenii.player.ui.pages.AggregateGroup
import com.rosenii.player.ui.pages.EmbyBrowseScreen
import com.rosenii.player.ui.pages.NetworkKey
import com.rosenii.player.ui.pages.SiteSwitcher
import com.rosenii.player.ui.pages.vodDetailSites
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card

/** What the browse pages need from the navigation stack. */
internal class IosBrowseNavigation(
    val open: (Route) -> Unit,
    val pop: () -> Unit,
    /** Goes back to [Route] when it is already open, otherwise pushes it. */
    val openOrReturn: (Route) -> Unit,
    val openPlayer: () -> Unit,
)

/** Negative, so it never matches a configured network source's id (the same ids as on Android). */
private fun browseSourceId(key: String): Long = -1L - (key.hashCode().toLong() and 0x7fffffffL)

/** A VOD site's pages (its home, and what it opens), drawn by the same screen as on Android. */
@Composable
internal fun IosVodPage(
    state: IosAppState,
    route: Route.Vod,
    navigation: IosBrowseNavigation,
    /** Set when the site's home is the Home tab (聚合), above [bottomPadding] of bottom bar. */
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
) {
    val store = rememberSettingsStore()
    val model = state.network.subscriptions
    val sites = remember(model.entries) { VodAggregate.sites(model.entries) }
    val entry = sites.firstOrNull { it.name == route.site }
    if (entry == null) {
        IosMissingSource(route.site, navigation.pop)
        return
    }
    val labels = VodLabels(
        latest = stringResource(Res.string.vod_latest),
        director = stringResource(Res.string.vod_director),
        actor = stringResource(Res.string.vod_actor),
        area = stringResource(Res.string.vod_area),
    )
    fun providerFor(site: VodSiteEntry) = VodProvider(IosSourcePlatform, site.site, site.spider, labels)
    val provider = remember(entry.site, entry.spider, labels) { providerFor(entry) }
    val sourceId = browseSourceId(entry.name)
    val host = remember(state) { IosBrowseHost(state) }

    val siteSwitcher = if (route.path.isBlank()) {
        SiteSwitcher(iosAggregateGroups(model, live = false), entry.name) { choice ->
            AggregateSelection.set(store, AggregateKind.Site, choice.key)
            // The Home tab follows the saved choice by itself; a pushed page is replaced by the new site's.
            if (choice.key != entry.name && !embedded) {
                navigation.pop()
                navigation.open(Route.Vod(choice.key))
            }
        }
    } else {
        null
    }
    // A title's detail page offers the other sites of the same subscription that have the title.
    val detailSites = if (route.path.isNotBlank()) {
        remember(entry.name, sites, labels) {
            vodDetailSites(
                current = entry.name,
                siblings = { sites.filter { it.subscriptionId == entry.subscriptionId } },
                providerFor = { providerFor(it) },
                onFound = {},
                onSelect = { match ->
                    navigation.pop()
                    navigation.open(Route.Vod(match.site, match.itemId))
                },
            )
        }
    } else {
        null
    }

    EmbyBrowseScreen(
        host = host,
        siteSwitcher = siteSwitcher,
        title = entry.name,
        provider = provider,
        sourceId = sourceId,
        onBack = navigation.pop,
        onOpenFolder = { itemId -> navigation.openOrReturn(Route.Vod(entry.name, itemId)) },
        onPlay = { itemId, url, title, startMs, queue ->
            val site = (queue?.provider ?: provider).cacheKey
            fun resumeKey(id: String) = "vod:$site:$id"
            val start = state.vodPosition(resumeKey(itemId)).takeIf { it > 0L } ?: startMs
            val others = queue?.items?.filter { it.isPlayable }.orEmpty()
            val index = others.indexOfFirst { it.id == itemId }
            val videoFavorite = FavoriteItem(
                kind = FavoriteKind.VodTitle,
                name = title,
                target = itemId,
                siteKey = entry.name,
                isVideo = true,
                thumbnailUri = others.firstOrNull { it.id == itemId }?.let {
                    (queue?.provider ?: provider).imageUrl(it, EmbyImageType.Primary)
                },
            )
            if (queue == null || index < 0) {
                state.playQueue(
                    listOf(remoteIosTrack(url, title, isVideo = true).copy(resumeKey = resumeKey(itemId), favoriteItem = videoFavorite)),
                    0,
                    start,
                )
            } else {
                val tracks = others.mapIndexed { i, item ->
                    if (i == index) {
                        remoteIosTrack(url, title, isVideo = true).copy(resumeKey = resumeKey(itemId), favoriteItem = videoFavorite)
                    } else {
                        browseTrack(queue.provider, item, isVideo = true, artist = queue.title, favorite = vodFavorite(item, entry.name, queue.provider))
                            .copy(resumeKey = resumeKey(item.id))
                    }
                }
                state.playQueue(tracks, index, start)
            }
            navigation.openPlayer()
        },
        // Songs of a music site: the songs after the tapped one join its queue.
        onPlayAudio = { source, item, url, following, _ ->
            fun audioFavorite(other: EmbyItem) = FavoriteItem(
                kind = FavoriteKind.NetworkSong,
                name = other.displayTitle,
                target = other.id,
                thumbnailUri = source.imageUrl(other, EmbyImageType.Primary),
                siteKey = entry.bindKey,
                artist = siteArtistOf(other),
            )
            val tracks = listOf(
                remoteIosTrack(url, item.displayTitle, isVideo = false, siteArtistOf(item))
                    .copy(
                        favoriteItem = audioFavorite(item),
                        artworkUrl = source.imageUrl(item, EmbyImageType.Primary),
                    ),
            ) + following.map { other ->
                browseTrack(source, other, isVideo = false, artist = siteArtistOf(other), favorite = audioFavorite(other))
            }
            state.playQueue(tracks, 0)
            navigation.openPlayer()
        },
        initialPath = route.path,
        routeOf = { itemId -> Route.Vod(entry.name, itemId) },
        detailSites = detailSites,
        favoriteOf = { item -> vodFavorite(item, entry.name, provider) },
        isFavorite = state.collections::isFavoriteKey,
        onToggleFavorite = { state.collections.setItem(it, !state.collections.isFavoriteKey(it.key)) },
        embedded = embedded,
        bottomPadding = bottomPadding,
        appHome = if (route.path.isBlank()) {
            AppHomeAction(
                isAppHome = state.activeHome == LibraryKind.Aggregate,
                onToggle = { if (state.proUnlocked) state.toggleHomePage(LibraryKind.Aggregate) },
            )
        } else {
            null
        },
    )
}

/** The sites or IPTV lists that are shown, grouped by subscription, for the 聚合 menus. */
internal fun iosAggregateGroups(model: SubscriptionController, live: Boolean): List<AggregateGroup> {
    val choices = if (live) {
        VodAggregate.lives(model.entries)
            .filter { model.visible(NetworkKey(it.subscriptionId, it.live.toggleId), live = true) }
            .map { Triple(it.subscriptionId, it.source, AggregateChoice(it.listKey, it.name)) }
    } else {
        VodAggregate.sites(model.entries)
            .filter { model.visible(NetworkKey(it.subscriptionId, it.site.toggleId), live = false) }
            .map { Triple(it.subscriptionId, it.source, AggregateChoice(it.name, it.name)) }
    }
    return choices.groupBy { it.first }.map { (id, list) -> AggregateGroup(id, list.first().second, list.map { it.third }) }
}

/** 聚合 as the app's Home tab: the home page of the site the 聚合 card shows. */
@Composable
internal fun IosAggregateHome(state: IosAppState, navigation: IosBrowseNavigation, bottomPadding: Dp) {
    val store = rememberSettingsStore()
    val groups = iosAggregateGroups(state.network.subscriptions, live = false)
    val choice = groups.resolve(AggregateSelection.get(store, AggregateKind.Site))
    if (choice == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(Res.string.aggregate_none), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    } else {
        key(choice.key) {
            IosVodPage(state, Route.Vod(choice.key), navigation, embedded = true, bottomPadding = bottomPadding)
        }
    }
}

/** The 聚合 card at the top of 订阅源 → 站点 / IPTV. */
@Composable
internal fun IosAggregateCard(
    state: IosAppState,
    live: Boolean,
    anchor: GlassPopupAnchor,
    onPick: () -> Unit,
    onOpenSite: (VodSite) -> Unit,
    onOpenLive: (VodLive) -> Unit,
) {
    val model = state.network.subscriptions
    val store = rememberSettingsStore()
    val groups = iosAggregateGroups(model, live)
    if (groups.isEmpty() && model.entries.isNotEmpty()) return
    val kind = if (live) AggregateKind.Iptv else AggregateKind.Site
    val choice = groups.resolve(AggregateSelection.get(store, kind))
    val site = if (live) null else VodAggregate.sites(model.entries).firstOrNull { it.name == choice?.key }
    val list = if (live) VodAggregate.lives(model.entries).firstOrNull { it.listKey == choice?.key } else null
    val ungrouped = stringResource(Res.string.iptv_ungrouped)
    val coverKey = site?.let { "site|${it.name}|${it.site.raw.hashCode()}" } ?: list?.let { "live|${it.listKey}" }
    val cover by rememberAggregateCover(coverKey) {
        if (site != null) {
            loadSiteCover(VodProvider(IosSourcePlatform, site.site, site.spider, VodLabels("", "", "", "")))
        } else {
            list?.let { loadLiveCover(IptvProvider(IosSourcePlatform, it.live, ungrouped)) }
        }
    }
    AggregateCard(
        siteName = choice?.name,
        groupName = groups.firstOrNull { group -> group.choices.any { it.key == choice?.key } }?.name,
        cover = cover,
        onClick = {
            site?.let { onOpenSite(it.site) }
            list?.let { onOpenLive(it.live) }
        },
        onPick = onPick,
        anchor = anchor,
        noSubscription = model.entries.isEmpty(),
        onAddSubscription = { model.open() },
        sourceRoute = site?.let { Route.Vod(it.name) } ?: list?.let { Route.Iptv(it.listKey) },
        sourceKey = if (live) "aggregate-iptv" else "aggregate-site",
    )
}

/** A queue entry whose address may only be known after asking the site. */
private fun browseTrack(
    provider: EmbyBackend,
    item: EmbyItem,
    isVideo: Boolean,
    artist: String? = null,
    favorite: FavoriteItem? = null,
): PlayerItem {
    val immediate = provider.immediatePlaybackUrl(item)
    val cover = (if (!isVideo) provider.imageUrl(item, EmbyImageType.Primary) else null)?.takeIf { it.isNotBlank() }
    return if (immediate != null) {
        remoteIosTrack(immediate, item.displayTitle, isVideo, artist).copy(favoriteItem = favorite, artworkUrl = cover)
    } else {
        remoteIosTrack("lazy:${provider.cacheKey}:${item.id}", item.displayTitle, isVideo, artist)
            .copy(resolve = { provider.playbackUrl(item) }, favoriteItem = favorite, artworkUrl = cover)
    }
}

/** An IPTV list, grouped into libraries by the shared provider and drawn by the same screen as on Android. */
@Composable
internal fun IosIptvPage(state: IosAppState, route: Route.Iptv, navigation: IosBrowseNavigation) {
    val model = state.network.subscriptions
    val lists = remember(model.entries) { VodAggregate.lives(model.entries) }
    val entry = lists.firstOrNull { it.listKey == route.key }
    if (entry == null) {
        IosMissingSource(stringResource(Res.string.network_tab_subscriptions), navigation.pop)
        return
    }
    val ungrouped = stringResource(Res.string.iptv_ungrouped)
    val provider = remember(entry.live, ungrouped) { IptvProvider(IosSourcePlatform, entry.live, ungrouped) }
    val scope = rememberCoroutineScope()
    val playFailed = stringResource(Res.string.remote_play_failed)
    val host = remember(state) { IosBrowseHost(state) }

    val siteSwitcher = if (route.path.isBlank()) {
        val groups = lists
            .filter { model.visible(NetworkKey(it.subscriptionId, it.live.toggleId), live = true) }
            .groupBy { it.subscriptionId }
            .map { (id, list) -> AggregateGroup(id, list.first().source, list.map { AggregateChoice(it.listKey, it.name) }) }
        SiteSwitcher(groups, route.key) { choice ->
            if (choice.key != route.key) {
                navigation.pop()
                navigation.open(Route.Iptv(choice.key))
            }
        }
    } else {
        null
    }

    EmbyBrowseScreen(
        host = host,
        siteSwitcher = siteSwitcher,
        title = entry.name,
        provider = provider,
        sourceId = browseSourceId(route.key),
        onBack = navigation.pop,
        onOpenFolder = { itemId -> navigation.openOrReturn(Route.Iptv(route.key, itemId)) },
        onPlay = { itemId, _, _, _, _ ->
            scope.launch {
                val channels = try {
                    provider.channels()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                val index = itemId.removePrefix("ch:").toIntOrNull() ?: -1
                if (index !in channels.indices) {
                    host.toast(playFailed)
                    return@launch
                }
                val session = LiveSession(entry.name, channels, index)
                val tracks = channels.mapIndexed { i, channel ->
                    remoteIosTrack(channel.urls.first(), channel.name, isVideo = true)
                        .copy(live = session.copy(index = i, sourceIndex = 0))
                }
                state.playQueue(tracks, index)
                navigation.openPlayer()
            }
        },
        initialPath = route.path,
        routeOf = { itemId -> Route.Iptv(route.key, itemId) },
    )
}

@Composable
private fun IosMissingSource(title: String, onBack: () -> Unit) {
    IosSubPage(title = title, onBack = onBack) { padding, _, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            item(key = "missing-source") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                    BasicComponent(title = stringResource(Res.string.favorite_source_missing))
                }
            }
        }
    }
}

/** An Emby server's pages (home, library, detail), drawn by the same screen as on Android. */
@Composable
internal fun IosEmbyPage(
    state: IosAppState,
    source: IosNetworkSource,
    path: String,
    navigation: IosBrowseNavigation,
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    appHome: AppHomeAction? = null,
) {
    val provider = remember(source) { embyBackend(source) }
    val host = remember(state) { IosBrowseHost(state) }
    val scope = rememberCoroutineScope()

    /** A queue entry that reports its progress back to the server. */
    fun embyTrack(provider: EmbyBackend, item: EmbyItem, url: String?, isVideo: Boolean, artist: String? = null): PlayerItem {
        val favorite = FavoriteItem(
            kind = FavoriteKind.EmbyTitle,
            name = item.displayTitle,
            target = item.id,
            sourceId = source.id,
            isVideo = isVideo,
            thumbnailUri = provider.imageUrl(item, EmbyImageType.Primary),
        )
        return (if (url != null) remoteIosTrack(url, item.displayTitle, isVideo, artist) else browseTrack(provider, item, isVideo, artist))
            .copy(
                embySourceId = source.id,
                embyItemId = item.id,
                favoriteItem = favorite,
                artworkUrl = if (!isVideo) provider.imageUrl(item, EmbyImageType.Primary) else null,
            )
    }

    EmbyBrowseScreen(
        host = host,
        title = source.name,
        provider = provider,
        sourceId = source.id,
        certificateTrusted = source.trustedCertSha256.isNotEmpty(),
        onTrustCertificate = { state.network.trustCertificate(source.id, it) },
        onBack = if (embedded) ({}) else navigation.pop,
        onOpenFolder = { itemId -> navigation.openOrReturn(Route.Remote(source.id, itemId)) },
        onPlay = { itemId, url, title, startMs, queue ->
            scope.launch {
                val markers = try {
                    embySkipMarkers(source, itemId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                val others = queue?.items?.filter { it.isPlayable }.orEmpty()
                val at = others.indexOfFirst { it.id == itemId }
                val tracks = if (queue == null || at < 0) {
                    listOf(
                        remoteIosTrack(url, title, isVideo = true).copy(
                            embySourceId = source.id,
                            embyItemId = itemId,
                            favoriteItem = FavoriteItem(
                                kind = FavoriteKind.EmbyTitle,
                                name = title,
                                target = itemId,
                                sourceId = source.id,
                                isVideo = true,
                            ),
                        ),
                    )
                } else {
                    others.mapIndexed { i, item ->
                        embyTrack(queue.provider, item, url.takeIf { i == at }, isVideo = true, artist = queue.title)
                    }
                }
                val index = at.coerceAtLeast(0).coerceAtMost(tracks.lastIndex)
                val marked = tracks.mapIndexed { i, track ->
                    if (i != index || markers == null) {
                        track
                    } else {
                        track.copy(
                            skipIntroStartMs = markers.introStartMs,
                            skipIntroEndMs = markers.introEndMs,
                            creditsStartMs = markers.creditsStartMs,
                        )
                    }
                }
                state.playQueue(marked, index, if (state.playbackSettings.resumePlayback) startMs else 0L)
                navigation.openPlayer()
            }
        },
        onPlayAudio = { backend, item, url, following, _ ->
            val tracks = listOf(embyTrack(backend, item, url, isVideo = false)) +
                following.map { embyTrack(backend, it, null, isVideo = false) }
            state.playQueue(tracks, 0)
            navigation.openPlayer()
        },
        initialPath = path,
        favoriteOf = { item ->
            FavoriteItem(
                kind = FavoriteKind.EmbyTitle,
                name = item.displayTitle,
                target = item.id,
                sourceId = source.id,
                isVideo = true,
                thumbnailUri = provider.imageUrl(item, EmbyImageType.Primary),
            )
        },
        isFavorite = state.collections::isFavoriteKey,
        onToggleFavorite = { state.collections.setItem(it, !state.collections.isFavoriteKey(it.key)) },
        embedded = embedded,
        bottomPadding = bottomPadding,
        appHome = appHome,
    )
}
