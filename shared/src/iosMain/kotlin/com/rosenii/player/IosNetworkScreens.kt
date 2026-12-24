package com.rosenii.player

import com.rosenii.player.ui.pages.resolve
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
import com.rosenii.player.library.pickSubscriptionFile
import androidx.compose.runtime.rememberCoroutineScope
import com.rosenii.player.ui.pages.NetworkKey
import androidx.compose.foundation.layout.BoxScope
import com.rosenii.player.ui.pages.NetworkSourceEditor
import com.rosenii.player.ui.pages.NetworkSourceDialog
import com.rosenii.player.ui.pages.DeleteSourceDialog
import top.yukonga.miuix.kmp.blur.Backdrop
import com.rosenii.player.ui.pages.RemoteBrowserPage
import com.rosenii.player.network.RemoteMediaKind
import com.rosenii.player.network.mediaKind
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.dateWithTimeIntervalSince1970

/** Platform bindings for shared source and subscription sections. */
@Composable
fun BoxScope.IosNetworkPage(
    state: IosAppState,
    editor: NetworkSourceEditor,
    deleteTarget: IosNetworkSource?,
    onDeleteTargetChange: (IosNetworkSource?) -> Unit,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    onOpenSource: (IosNetworkSource) -> Unit,
    onOpenVodSite: (com.rosenii.player.network.VodSite) -> Unit,
    onOpenLive: (com.rosenii.player.network.VodLive) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val model = state.network.subscriptions
    val statuses = remember { androidx.compose.runtime.mutableStateMapOf<Long, com.rosenii.player.ui.pages.SourceStatus>() }
    var refreshing by remember { mutableStateOf(false) }
    val savedSources = state.network.sources
    LaunchedEffect(savedSources, model.tab, model.refreshVersion) {
        refreshing = model.tab == 0 && model.refreshVersion > 0 && savedSources.isNotEmpty()
        try {
            if (model.tab == 0) {
                com.rosenii.player.ui.pages.checkSourceConnections(savedSources, statuses, { it.id }) { source ->
                    IosRemoteProvider(source).checkConnection()
                    true
                }
            }
        } finally {
            refreshing = false
        }
    }
    val subscriptionScope = rememberCoroutineScope()
    LaunchedEffect(model.tab, model.subTab, model.entries, model.refreshVersion, model.hideInvalid) {
        if (model.tab == 1 && model.subTab != 2) {
            model.probeSubscriptions(live = model.subTab == 1)
        }
    }
    LaunchedEffect(model.tab, model.subTab) {
        listState.scrollToItem(0)
    }
    SubscriptionOverlays(state.network.subscriptions, backdrop, subscriptionScope, ::pickSubscriptionFile)
    val columns = com.rosenii.player.ui.windowGridColumns()
    val store = rememberSettingsStore()
    val aggregateAnchor = top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor()
    var aggregateMenu by remember { mutableStateOf(false) }
    val live = model.subTab == 1
    val listModel = remember(model, subscriptionScope) { ControllerListState(model, subscriptionScope) }
    val groupDrag = rememberSiteGroupDrag(listModel, listState)
    val view = state.layout.view(ViewPage.Network)
    // Usable first, then not yet checked, then failed, as on Android; the top bar's sort orders each group.
    val shownSites = VodAggregate.sites(model.entries)
        .filter { model.visible(NetworkKey(it.subscriptionId, it.site.toggleId), live = false) }
        .sortedFor(view, added = { it.order }, name = { it.name })
        .sortedBy { (listModel.siteStatus(it) ?: VodSiteStatus.Pending).ordinal }
    val shownLives = VodAggregate.lives(model.entries)
        .filter { model.visible(NetworkKey(it.subscriptionId, it.live.toggleId), live = true) }
        .sortedFor(view, added = { it.order }, name = { it.name })
        .sortedBy { (listModel.liveStatus(it) ?: VodSiteStatus.Pending).ordinal }
    SharedNetworkPage(listState, scrollBehavior, contentPadding, model.tab, savedSources,
        state.layout.view(ViewPage.Network), state.layout.layoutFor(ViewPage.Network),
        openSource = { item ->
            if (model.selection.active) model.selection.toggle(NetworkKey(item.id))
            else onOpenSource(item)
        },
        openEdit = { if (model.selection.active) model.selection.toggle(NetworkKey(it.id)) else editor.openEdit(it) },
        refreshing = refreshing, statuses = statuses, selectionMode = model.selection.active,
        selectedIds = model.selection.keys.mapTo(mutableSetOf()) { it.id },
        toggleSelection = { model.selection.toggle(NetworkKey(it)) },
    ) {
            if (model.tab == 1) {
                item(key = "subscription-title") {
                    SmallTitle(
                        text = stringResource(
                            when (model.subTab) {
                                0 -> Res.string.network_subtab_sites
                                1 -> Res.string.network_subtab_iptv
                                else -> Res.string.network_subtab_subscriptions
                            },
                        ),
                    )
                }
                val result = model.collectionResult
                if (model.subTab == 2 && result != null) {
                    item(key = "collection-result") {
                        SmallTitle(text = stringResource(Res.string.subscription_collection_added, result.first, result.second))
                    }
                }
            }
            if (model.tab == 1 && model.subTab != 2 && !model.selection.active) {
                item(key = "aggregate-${model.subTab}") {
                    IosAggregateCard(state, live, aggregateAnchor, { aggregateMenu = true }, onOpenVodSite, onOpenLive)
                }
            }
            if (model.tab == 1) {
                subscriptionList(
                    listModel, groupDrag, shownSites, shownLives, view,
                    grid = state.layout.layoutFor(ViewPage.Network) == com.rosenii.player.ui.FileLayout.Grid,
                    columns = columns,
                    onOpenSite = { onOpenVodSite(it.site) },
                    onOpenLive = { onOpenLive(it.live) },
                    onLongPressSite = { entry -> model.entries.firstOrNull { it.id == entry.subscriptionId }?.let(model::open) },
                    onLongPressLive = { entry -> model.entries.firstOrNull { it.id == entry.subscriptionId }?.let(model::open) },
                )
            }
    }
    val kind = if (live) AggregateKind.Iptv else AggregateKind.Site
    val groups = iosAggregateGroups(model, live)
    val chosen = groups.resolve(AggregateSelection.get(store, kind))
    AggregateMenu(
        show = aggregateMenu,
        onDismissRequest = { aggregateMenu = false },
        anchor = aggregateAnchor,
        backdrop = backdrop,
        groups = groups,
        selectedKey = chosen?.key,
        onSelect = { AggregateSelection.set(store, kind, it.key) },
        label = chosen?.name,
    )
    NetworkSourceDialog(editor, backdrop,
        onDelete = {
            onDeleteTargetChange(state.network.sources.firstOrNull { it.id == editor.editingId })
            editor.closeConfig()
        },
        onSave = {
            editor.draft()?.let { state.network.save(it, editor.editingId) }
            editor.closeConfig()
        },
    )
    DeleteSourceDialog(deleteTarget?.name, backdrop, { onDeleteTargetChange(null) }) {
        deleteTarget?.let {
            state.network.remove(it.id)
            state.collections.removeSources(setOf(it.id))
        }
        onDeleteTargetChange(null)
    }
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
) {
    val provider = remember(source) { IosRemoteProvider(source) }
    val dateFormat = remember {
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterMediumStyle
            timeStyle = NSDateFormatterNoStyle
        }
    }
    RemoteBrowserPage(
        title = source.name,
        sourceId = source.id,
        provider = provider,
        fileLayout = state.layout.layoutFor(ViewPage.Remote),
        onBack = onBack,
        onOpenFolder = onOpenFolder,
        onPlay = { file, _, files, _ ->
            // The queue holds the folder's other files of the same kind: videos with videos, music with music.
            val queue = files.filter { it.mediaKind == file.mediaKind && it.url != null }
            val tracks = queue.map { entry ->
                val url = entry.url.orEmpty()
                val track = remoteIosTrack(url, entry.name.substringBeforeLast('.', entry.name), entry.mediaKind == RemoteMediaKind.Video)
                when {
                    source.type == IosNetworkType.Smb || source.type == IosNetworkType.Ftp ->
                        track.copy(lanRequest = lanRequest(source, entry.path, entry.sizeBytes))
                    source.type == IosNetworkType.WebDav && (source.username.isNotEmpty() || source.password.isNotEmpty()) ->
                        track.copy(headers = listOf("Authorization: " + basicAuth(source.username, source.password)))
                    else -> track
                }
            }
            state.playQueue(tracks, queue.indexOfFirst { it.path == file.path }.coerceAtLeast(0))
            onOpenPlayer()
        },
        onMessage = { message, _ -> state.toast = IosToast(message) },
        formatSize = ::formatFileSize,
        formatDate = { dateFormat.stringFromDate(NSDate.dateWithTimeIntervalSince1970(it / 1000.0)) },
        initialPath = path,
        onTrustCertificate = { state.network.trustCertificate(source.id, it) },
        hideNonMedia = state.network.subscriptions.hideNonMedia,
        view = state.layout.view(ViewPage.Remote),
        onViewChange = { state.updateLayout(state.layout.withView(ViewPage.Remote, it)) },
        uploads = { onUploaded -> rememberIosRemoteUploads(provider, path, onUploaded) },
    )
}
