package com.rosenii.player.desktop

import androidx.compose.foundation.layout.Box
import com.rosenii.player.resources.aggregate_none
import com.rosenii.player.ui.pages.SiteSwitcher
import com.rosenii.player.ui.pages.resolve
import com.rosenii.player.ui.pages.AggregateSelection
import com.rosenii.player.ui.pages.AggregateKind
import androidx.compose.runtime.key
import androidx.compose.ui.unit.Dp
import com.rosenii.player.ui.pages.AppHomeAction
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.DesktopStore
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.network.*
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.resources.*
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.pages.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import java.text.DateFormat
import java.util.Date

/** What the browse pages need from the app. */
internal class BrowseActions(
    val open: (Route) -> Unit,
    val back: () -> Unit,
    val play: (tracks: List<PlayerItem>, start: Int, startMs: Long) -> Unit,
)

@Composable
internal fun DesktopBrowsePage(
    route: Route,
    network: DesktopNetwork,
    state: NetworkPageState,
    favorites: FavoritesStore,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    actions: BrowseActions,
    /** For an Emby source's home page: its「设为应用首页」menu entry. */
    embyHomeAction: ((sourceId: Long) -> AppHomeAction)? = null,
    aggregateHomeAction: AppHomeAction? = null,
) {
    when (route) {
        is Route.Remote -> {
            val source = state.sources.firstOrNull { it.id == route.sourceId }
            val provider = source?.let { network.provider(it) }
            when {
                source == null || provider == null -> MissingSource(actions.back)
                provider is EmbyProvider -> EmbyPage(
                    source, provider, route.path, network, favorites, actions,
                    appHome = if (route.path.isEmpty()) embyHomeAction?.invoke(source.id) else null,
                )
                else -> RemotePage(source, provider, route.path, network, state, favorites, layout, onLayoutChange, actions)
            }
        }
        is Route.Vod -> VodPage(
            route, network, state, favorites, actions,
            appHome = if (route.path.isBlank()) aggregateHomeAction else null,
        )
        is Route.Iptv -> IptvPage(route, network, state, actions)
        else -> MissingSource(actions.back)
    }
}

@Composable
private fun MissingSource(onBack: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(Res.string.favorite_source_missing))
        TextButton(text = "←", onClick = onBack)
    }
}

private fun remoteTrack(source: NetworkSource, provider: RemoteProvider, entry: RemoteEntry, url: String?): PlayerItem {
    val video = entry.mediaKind == RemoteMediaKind.Video
    val id = "${source.id}:${entry.path}"
    return PlayerItem(
        id = url ?: id,
        url = url ?: "lazy:$id",
        title = entry.name.substringBeforeLast('.', entry.name),
        isVideo = video,
        sizeBytes = entry.sizeBytes,
        remote = true,
        // Songs are kept in the music cache.
        cacheKey = if (video) null else id,
        resolve = if (url != null) null else ({ provider.playbackUrl(entry) }),
    )
}

/** Resolves a favorited remote file through its source again (the link may be temporary). */
internal suspend fun favoriteTrack(network: DesktopNetwork, source: NetworkSource, item: FavoriteItem): PlayerItem? {
    val provider = network.provider(source) ?: return null
    val entry = provider.list(item.target.substringBeforeLast('/', "")).firstOrNull { it.path == item.target }
        ?: return null
    return remoteTrack(source, provider, entry, provider.playbackUrl(entry))
}

@Composable
private fun RemotePage(
    source: NetworkSource,
    provider: RemoteProvider,
    path: String,
    network: DesktopNetwork,
    state: NetworkPageState,
    favorites: FavoritesStore,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    actions: BrowseActions,
) {
    val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    RemoteBrowserPage(
        title = source.name,
        sourceId = source.id,
        provider = provider,
        fileLayout = layout.layoutFor(ViewPage.Remote),
        onBack = actions.back,
        onOpenFolder = { actions.open(Route.Remote(source.id, it)) },
        favorites = favorites.items,
        onSetFavorite = favorites::setFavorite,
        onPlay = { file, url, files, _ ->
            // Videos queue with the folder's videos, songs with its songs.
            val queue = files.filter { it.mediaKind == file.mediaKind }
            val tracks = queue.map {
                remoteTrack(source, provider, it, if (it.path == file.path) url else provider.immediatePlaybackUrl(it))
            }
            actions.play(tracks, queue.indexOfFirst { it.path == file.path }.coerceAtLeast(0), 0L)
        },
        onMessage = { message, _ -> network.message = message },
        formatSize = ::formatFileSize,
        formatDate = { dates.format(Date(it)) },
        initialPath = path,
        certificateTrusted = source.trustedCertSha256.isNotEmpty(),
        onTrustCertificate = { network.trustCertificate(source.id, it) },
        hideNonMedia = state.hideNonMedia,
        view = layout.view(ViewPage.Remote),
        onViewChange = { onLayoutChange(layout.withView(ViewPage.Remote, it)) },
        uploads = { onUploaded -> rememberDesktopUploads(provider, path, onUploaded) },
    )
}

@Composable
private fun EmbyPage(
    source: NetworkSource,
    provider: EmbyProvider,
    path: String,
    network: DesktopNetwork,
    favorites: FavoritesStore,
    actions: BrowseActions,
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    appHome: AppHomeAction? = null,
) {
    val scope = rememberCoroutineScope()
    val host = remember(network) { DesktopBrowseHost(network) }
    val playFailed = stringResource(Res.string.remote_play_failed)

    fun favorite(item: EmbyItem) = FavoriteItem(
        kind = FavoriteKind.EmbyTitle,
        name = item.displayTitle,
        target = item.id,
        sourceId = source.id,
        isVideo = true,
        thumbnailUri = provider.imageUrl(item, EmbyImageType.Primary),
    )

    fun track(item: EmbyItem, url: String?, video: Boolean) = PlayerItem(
        id = url ?: "${source.id}:${item.id}",
        url = url ?: "lazy:${source.id}:${item.id}",
        title = item.displayTitle,
        isVideo = video,
        remote = true,
        embySourceId = source.id,
        embyItemId = item.id,
        artworkUrl = if (video) null else provider.imageUrl(item, EmbyImageType.Primary),
        resolve = if (url != null) null else ({ provider.playbackUrl(item) }),
    )

    fun start(itemId: String, url: String, title: String, startMs: Long, queue: List<EmbyItem>, video: Boolean) {
        scope.launch {
            try {
                // Intro / credits of the episode that was tapped, for 跳过片头片尾.
                val markers = if (video) EmbySkipMarkers.fetch(url) else null
                val index = queue.indexOfFirst { it.id == itemId }
                val tapped = PlayerItem(
                    id = url,
                    url = url,
                    title = title,
                    isVideo = video,
                    remote = true,
                    embySourceId = source.id,
                    embyItemId = itemId,
                    skipIntroStartMs = markers?.introStartMs,
                    skipIntroEndMs = markers?.introEndMs,
                    creditsStartMs = markers?.creditsStartMs,
                )
                if (index < 0) {
                    actions.play(listOf(tapped), 0, startMs)
                } else {
                    actions.play(
                        queue.mapIndexed { i, item ->
                            if (i == index) tapped else track(item, provider.immediatePlaybackUrl(item), video)
                        },
                        index,
                        startMs,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                host.toast(playFailed)
            }
        }
    }

    EmbyBrowseScreen(
        host = host,
        title = source.name,
        provider = provider,
        sourceId = source.id,
        certificateTrusted = source.trustedCertSha256.isNotEmpty(),
        onTrustCertificate = { network.trustCertificate(source.id, it) },
        onBack = actions.back,
        onOpenFolder = { actions.open(Route.Remote(source.id, it)) },
        onPlay = { itemId, url, title, startMs, queue ->
            start(itemId, url, title, startMs, queue?.items?.filter { it.isPlayable }.orEmpty(), video = true)
        },
        initialPath = path,
        onPlayAudio = { _, item, url, following, title ->
            start(item.id, url, title, 0L, listOf(item) + following, video = false)
        },
        favoriteOf = ::favorite,
        isFavorite = favorites::isFavorite,
        onToggleFavorite = { favorites.setFavorite(it, !favorites.isFavorite(it.key)) },
        embedded = embedded,
        bottomPadding = bottomPadding,
        appHome = appHome,
    )
}

/** An Emby source's home page as the Home tab. */
@Composable
internal fun DesktopEmbyHome(
    source: NetworkSource,
    network: DesktopNetwork,
    favorites: FavoritesStore,
    actions: BrowseActions,
    bottomPadding: Dp,
    appHome: AppHomeAction,
) {
    val provider = network.provider(source) as? EmbyProvider
    if (provider == null) {
        MissingSource(actions.back)
        return
    }
    key(source.id) {
        EmbyPage(source, provider, "", network, favorites, actions, true, bottomPadding, appHome)
    }
}

/** 聚合 as the Home tab: the home page of the site the 聚合 card shows. */
@Composable
internal fun DesktopAggregateHome(
    network: DesktopNetwork,
    state: NetworkPageState,
    favorites: FavoritesStore,
    actions: BrowseActions,
    bottomPadding: Dp,
    appHome: AppHomeAction,
) {
    val groups = aggregateGroups(state.subscriptionController, live = false)
    val choice = groups.resolve(AggregateSelection.get(DesktopStore, AggregateKind.Site))
    if (choice == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(Res.string.aggregate_none))
        }
    } else {
        key(choice.key) {
            VodPage(Route.Vod(choice.key), network, state, favorites, actions, true, bottomPadding, appHome)
        }
    }
}

@Composable
private fun VodPage(
    route: Route.Vod,
    network: DesktopNetwork,
    state: NetworkPageState,
    favorites: FavoritesStore,
    actions: BrowseActions,
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    appHome: AppHomeAction? = null,
) {
    val entry = remember(state.subscriptions, route.site) {
        VodAggregate.sites(state.subscriptions).firstOrNull { it.name == route.site }
    }
    if (entry == null) {
        MissingSource(actions.back)
        return
    }
    val labels = VodLabels(
        latest = stringResource(Res.string.vod_latest),
        director = stringResource(Res.string.vod_director),
        actor = stringResource(Res.string.vod_actor),
        area = stringResource(Res.string.vod_area),
    )
    val provider = remember(entry.site, entry.spider, labels) {
        VodProvider(DesktopSourcePlatform, entry.site, entry.spider, labels)
    }
    val host = remember(network) { DesktopBrowseHost(network) }

    fun play(
        backend: EmbyBackend,
        itemId: String,
        url: String,
        title: String,
        startMs: Long,
        queue: List<EmbyItem>,
        video: Boolean,
    ) {
        fun resumeKey(id: String) = "vod:${backend.cacheKey}:$id"
        fun track(id: String, address: String?, name: String, item: EmbyItem?) = PlayerItem(
            id = address ?: resumeKey(id),
            url = address ?: "lazy:${resumeKey(id)}",
            title = name,
            isVideo = video,
            remote = true,
            resumeKey = resumeKey(id),
            resolve = if (address != null || item == null) null else ({ backend.playbackUrl(item) }),
        )
        val index = queue.indexOfFirst { it.id == itemId }
        val tracks = if (index < 0) {
            listOf(track(itemId, url, title, null))
        } else {
            queue.mapIndexed { i, item ->
                if (i == index) track(itemId, url, title, item)
                else track(item.id, backend.immediatePlaybackUrl(item), item.displayTitle, item)
            }
        }
        // Positions of VOD titles are kept by item, since the stream address changes.
        val saved = DesktopStore.getLong(resumeKey(itemId), 0L)
        actions.play(tracks, index.coerceAtLeast(0), if (saved > 0L) saved else startMs)
    }

    val siteSwitcher = if (route.path.isBlank()) {
        SiteSwitcher(aggregateGroups(state.subscriptionController, live = false), entry.name) { choice ->
            AggregateSelection.set(DesktopStore, AggregateKind.Site, choice.key)
            // The Home tab follows the saved choice by itself; a pushed page is replaced by the new site's.
            if (choice.key != entry.name && !embedded) {
                actions.back()
                actions.open(Route.Vod(choice.key))
            }
        }
    } else {
        null
    }

    EmbyBrowseScreen(
        siteSwitcher = siteSwitcher,
        embedded = embedded,
        bottomPadding = bottomPadding,
        appHome = appHome,
        host = host,
        title = entry.name,
        provider = provider,
        sourceId = entry.name.hashCode().toLong(),
        onBack = actions.back,
        onOpenFolder = { actions.open(Route.Vod(entry.name, it)) },
        onPlay = { itemId, url, title, startMs, queue ->
            play(queue?.provider ?: provider, itemId, url, title, startMs, queue?.items?.filter { it.isPlayable }.orEmpty(), true)
        },
        initialPath = route.path,
        onPlayAudio = { backend, item, url, following, title ->
            play(backend, item.id, url, title, 0L, listOf(item) + following, false)
        },
        routeOf = { Route.Vod(entry.name, it) },
        favoriteOf = { vodFavorite(it, entry.name, provider) },
        isFavorite = favorites::isFavorite,
        onToggleFavorite = { favorites.setFavorite(it, !favorites.isFavorite(it.key)) },
    )
}

@Composable
private fun IptvPage(route: Route.Iptv, network: DesktopNetwork, state: NetworkPageState, actions: BrowseActions) {
    val entry = remember(state.subscriptions, route.key) {
        VodAggregate.lives(state.subscriptions).firstOrNull { it.listKey == route.key }
    }
    if (entry == null) {
        MissingSource(actions.back)
        return
    }
    val ungrouped = stringResource(Res.string.iptv_ungrouped)
    val provider = remember(entry.live, ungrouped) { IptvProvider(DesktopSourcePlatform, entry.live, ungrouped) }
    val scope = rememberCoroutineScope()
    val playFailed = stringResource(Res.string.remote_play_failed)
    val host = remember(network) { DesktopBrowseHost(network) }

    EmbyBrowseScreen(
        host = host,
        title = entry.name,
        provider = provider,
        sourceId = route.key.hashCode().toLong(),
        onBack = actions.back,
        onOpenFolder = { actions.open(Route.Iptv(route.key, it)) },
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
                val queue = liveQueue(entry.name, channels, index)
                if (queue == null) {
                    host.toast(playFailed)
                    return@launch
                }
                actions.play(queue.first, queue.second, 0L)
            }
        },
        initialPath = route.path,
        routeOf = { Route.Iptv(route.key, it) },
    )
}
