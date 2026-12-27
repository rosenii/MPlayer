package com.rosenii.player

import com.rosenii.player.ui.pages.resolve
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.ui.pages.AggregateSelection
import com.rosenii.player.ui.pages.AggregateMenu
import com.rosenii.player.ui.pages.AggregateKind
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import com.rosenii.player.ui.pages.SharedNetworkPage
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.pages.subscriptionList
import com.rosenii.player.ui.pages.ControllerListState
import com.rosenii.player.ui.pages.rememberSiteGroupDrag
import com.rosenii.player.ui.sortedFor
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.toggleId
import com.rosenii.player.ui.pages.SubscriptionOverlays
import com.rosenii.player.ui.pages.NetworkPageState
import com.rosenii.player.ui.pages.SUBTAB_SUBSCRIPTIONS
import com.rosenii.player.library.pickSubscriptionFile
import androidx.compose.runtime.rememberCoroutineScope
import com.rosenii.player.ui.pages.NetworkKey
import androidx.compose.foundation.layout.BoxScope
import com.rosenii.player.ui.pages.NetworkSourceDialog
import com.rosenii.player.ui.pages.DeleteSourceDialog
import top.yukonga.miuix.kmp.blur.Backdrop
import com.rosenii.player.ui.pages.RemoteBrowserPage
import com.rosenii.player.ui.ImageThumb
import com.rosenii.player.ui.ViewerImage
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.pages.siteFavorite
import com.rosenii.player.network.RemoteMediaKind
import com.rosenii.player.network.RemoteEntry
import com.rosenii.player.network.mediaKind
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.dateWithTimeIntervalSince1970

/** Platform bindings for shared source and subscription sections. */
@Composable
fun IosNetworkPage(
    state: IosAppState,
    network: NetworkPageState,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onManage: (FavoriteItem) -> Unit,
    onOpenSource: (IosNetworkSource) -> Unit,
    onOpenVodSite: (com.rosenii.player.network.VodSite) -> Unit,
    onOpenLive: (com.rosenii.player.network.VodLive) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val model = network.subscriptionController
    LaunchedEffect(network.sources, network.refreshGeneration) { network.checkConnections() }
    LaunchedEffect(network.tab, network.subTab, network.subscriptions, network.refreshGeneration, network.hideInvalid) {
        network.ensureHealth()
    }
    LaunchedEffect(network.tab, network.subTab) { listState.scrollToItem(0) }
    val columns = com.rosenii.player.ui.windowGridColumns()
    val live = network.subTab == 1
    val groupDrag = rememberSiteGroupDrag(network, listState)
    val view = state.layout.view(ViewPage.Network)
    val shownSites = network.shownSites(view, emptySet())
    val shownLives = network.shownLives(view, emptySet())
    SharedNetworkPage(listState, scrollBehavior, contentPadding, network.tab, network.sources,
        view, state.layout.layoutFor(ViewPage.Network),
        openSource = { item ->
            if (network.selectionMode) network.toggleSelection(item.id) else onOpenSource(item)
        },
        openEdit = { if (network.selectionMode) network.toggleSelection(it.id) else network.openEdit(it) },
        refreshing = network.refreshing, statuses = network.statuses, selectionMode = network.selectionMode,
        selectedIds = network.selectedIds,
        toggleSelection = { network.toggleSelection(it) },
    ) {
        if (network.tab == 1) {
            item(key = "subscription-title") {
                SmallTitle(
                    text = stringResource(
                        when (network.subTab) {
                            0 -> Res.string.network_subtab_sites
                            1 -> Res.string.network_subtab_iptv
                            else -> Res.string.network_subtab_subscriptions
                        },
                    ),
                )
            }
            val result = model.collectionResult
            if (network.subTab == SUBTAB_SUBSCRIPTIONS && result != null) {
                item(key = "collection-result") {
                    SmallTitle(text = stringResource(Res.string.subscription_collection_added, result.first, result.second))
                }
            }
        }
        if (network.tab == 1 && network.subTab != SUBTAB_SUBSCRIPTIONS && !network.selectionMode) {
            item(key = "aggregate-${network.subTab}") {
                IosAggregateCard(
                    state,
                    live,
                    network.aggregateAnchor,
                    { network.aggregateMenu = if (live) AggregateKind.Iptv else AggregateKind.Site },
                    onOpenVodSite,
                    onOpenLive,
                )
            }
        }
        if (network.tab == 1) {
            subscriptionList(
                network, groupDrag, shownSites, shownLives, view,
                grid = state.layout.layoutFor(ViewPage.Network) == com.rosenii.player.ui.FileLayout.Grid,
                columns = columns,
                onOpenSite = { onOpenVodSite(it.site) },
                onOpenLive = { onOpenLive(it.live) },
                onLongPressSite = { entry -> onManage(siteFavorite(entry)) },
                onLongPressLive = { entry ->
                    onManage(FavoriteItem(kind = FavoriteKind.VodLive, name = entry.name, target = entry.live.url))
                },
            )
        }
    }
}

/**
 * The page's dialogs and menus. They are glass that samples the page, so (as Android's NetworkPageOverlays) they sit
 * above the shell and never inside the layer they sample: there they are not drawn, and the capsule the menu unfolds
 * from stays hidden.
 */
@Composable
fun BoxScope.IosNetworkPageOverlays(
    state: IosAppState,
    network: NetworkPageState,
    backdrop: Backdrop,
    managing: FavoriteItem?,
    onDismissManage: () -> Unit,
) {
    val model = network.subscriptionController
    val subscriptionScope = rememberCoroutineScope()
    val store = rememberSettingsStore()
    SubscriptionOverlays(model, backdrop, subscriptionScope, ::pickSubscriptionFile)
    val managed = managing
    ManageDialog(
        show = managed != null,
        onDismissRequest = onDismissManage,
        backdrop = backdrop,
        name = managed?.name,
        favorite = managed != null && state.collections.isFavoriteKey(managed.key),
        onFavoriteChange = { checked ->
            if (managed != null) state.collections.setItem(managed, checked)
        },
        // 站点 / IPTV cards can be switched off in their subscription, as on Android.
        onDisabledChange = if (managed != null && (managed.kind == FavoriteKind.VodSite || managed.kind == FavoriteKind.VodLive)) {
            { disabled ->
                if (disabled) {
                    when (managed.kind) {
                        FavoriteKind.VodSite ->
                            VodAggregate.sites(network.subscriptions)
                                .firstOrNull { it.name == managed.target }
                                ?.let { network.setSiteEnabled(it.subscriptionId, it.site, false) }
                        FavoriteKind.VodLive ->
                            VodAggregate.lives(network.subscriptions)
                                .firstOrNull { it.live.url == managed.target }
                                ?.let { network.setLiveEnabled(it.subscriptionId, it.live, false) }
                        else -> Unit
                    }
                    onDismissManage()
                }
            }
        } else {
            null
        },
    )
    // The kind is kept while the menu folds away, so its rows do not change mid-animation.
    var kind by remember { mutableStateOf(AggregateKind.Site) }
    network.aggregateMenu?.let { kind = it }
    val groups = iosAggregateGroups(model, kind == AggregateKind.Iptv)
    val chosen = groups.resolve(AggregateSelection.get(store, kind))
    AggregateMenu(
        show = network.aggregateMenu != null,
        onDismissRequest = { network.aggregateMenu = null },
        anchor = network.aggregateAnchor,
        backdrop = backdrop,
        groups = groups,
        selectedKey = chosen?.key,
        onSelect = { AggregateSelection.set(store, kind, it.key) },
        label = chosen?.name,
    )
    NetworkSourceDialog(network, backdrop,
        onDelete = { network.requestDelete() },
        onSave = { network.saveConfig() },
    )
    DeleteSourceDialog(network.deletingSource?.name, backdrop, { network.cancelDelete() }) {
        network.confirmDelete()
    }
}

/** One playable remote entry as a queue item, with the authentication / range-request details its source needs. */
internal fun iosRemoteTrack(source: IosNetworkSource, entry: RemoteEntry, url: String): PlayerItem {
    val track = remoteIosTrack(url, entry.name.substringBeforeLast('.', entry.name), entry.mediaKind == RemoteMediaKind.Video)
    return when {
        source.type == IosNetworkType.Smb || source.type == IosNetworkType.Ftp ->
            track.copy(lanRequest = lanRequest(source, entry.path, entry.sizeBytes))
        source.type == IosNetworkType.WebDav && (source.username.isNotEmpty() || source.password.isNotEmpty()) ->
            track.copy(headers = listOf("Authorization: " + basicAuth(source.username, source.password)))
        else -> track
    }
}

/** Resolves a favorited remote file through its source again (the link may be temporary). */
internal suspend fun iosRemoteFavoriteTrack(source: IosNetworkSource, item: FavoriteItem): PlayerItem? {
    val provider = IosRemoteProvider(source)
    val parent = item.target.substringBeforeLast('/', "")
    val entry = provider.list(parent).firstOrNull { it.path == item.target } ?: return null
    val url = provider.playbackUrl(entry)
    return iosRemoteTrack(source, entry, url)
}

/** iOS side of the shared [RemoteBrowserPage]: folders push a new route; playable files build a stream queue. */
@Composable
fun IosRemoteBrowserScreen(
    state: IosAppState,
    source: IosNetworkSource,
    path: String,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenPlayer: () -> Unit,
    onViewImages: ((List<ViewerImage>, Int) -> Unit)? = null,
) {
    val provider = remember(source) { IosRemoteProvider(source) }
    val dateFormat = remember {
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterMediumStyle
            timeStyle = NSDateFormatterNoStyle
        }
    }
    val downloadStarted = org.jetbrains.compose.resources.stringResource(com.rosenii.player.resources.Res.string.share_download_started)
    RemoteBrowserPage(
        title = source.name,
        sourceId = source.id,
        provider = provider,
        fileLayout = state.layout.layoutFor(ViewPage.Remote),
        onBack = onBack,
        onOpenFolder = onOpenFolder,
        favorites = state.collections.favoriteItems,
        onSetFavorite = { item, favorite -> state.collections.setItem(item, favorite) },
        onPlay = { file, url, files, _ ->
            // The queue holds the folder's other files of the same kind: videos with videos, music with music.
            val queue = files.filter { it.mediaKind == file.mediaKind && it.url != null }
            val tracks = queue.map { entry ->
                iosRemoteTrack(source, entry, if (entry.path == file.path) url else entry.url.orEmpty())
            }
            state.playQueue(tracks, queue.indexOfFirst { it.path == file.path }.coerceAtLeast(0))
            onOpenPlayer()
        },
        onMessage = { message, _ -> state.toast = IosToast(message) },
        formatSize = ::formatFileSize,
        formatDate = { dateFormat.stringFromDate(NSDate.dateWithTimeIntervalSince1970(it / 1000.0)) },
        initialPath = path,
        certificateTrusted = source.trustedCertSha256.isNotEmpty(),
        onTrustCertificate = { state.network.trustCertificate(source.id, it) },
        hideNonMedia = state.network.subscriptions.hideNonMedia,
        view = state.layout.view(ViewPage.Remote),
        onViewChange = { state.updateLayout(state.layout.withView(ViewPage.Remote, it)) },
        uploads = { onUploaded -> rememberIosRemoteUploads(provider, path, onUploaded) },
        onViewImages = onViewImages,
        thumbnail = { source, modifier -> ImageThumb(source = source, modifier = modifier) },
        onDownload = { file, url ->
            IosVideoDownloads.sourceById = { id -> state.network.sources.firstOrNull { it.id == id } }
            IosVideoDownloads.rememberSource(url, source.id)
            IosVideoDownloads.startFile(url, file.name)
            state.toast = IosToast(downloadStarted)
        },
    )
}
