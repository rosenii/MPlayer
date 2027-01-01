package com.rosenii.player.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.resources.*
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.windowGridColumns
import com.rosenii.player.ui.pages.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

internal fun pickSubscriptionText(onPicked: (String?) -> Unit) {
    val dialog = FileDialog(null as Frame?)
    dialog.isVisible = true
    val name = dialog.file ?: return
    onPicked(runCatching { File(dialog.directory, name).readText() }.getOrNull())
}

/** Windows side of the shared Network destination: 网络源 and 订阅源. */
@Composable
internal fun BoxScope.DesktopNetworkPage(
    network: NetworkPageState,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    layout: LayoutSettings,
    favorites: FavoritesStore,
    open: (Route) -> Unit,
) {
    val model = network.subscriptionController
    val scope = rememberCoroutineScope()
    LaunchedEffect(network.sources, network.refreshGeneration) { network.checkConnections() }
    LaunchedEffect(network.tab, network.subTab, network.subscriptions, network.refreshGeneration, network.hideInvalid) {
        network.ensureHealth()
    }
    LaunchedEffect(network.tab, network.subTab) { listState.scrollToItem(0) }
    SubscriptionOverlays(model, backdrop, scope, ::pickSubscriptionText)
    val columns = windowGridColumns()
    val pro = com.rosenii.player.ui.LocalProUnlocked.current
    var managing by remember { mutableStateOf<FavoriteItem?>(null) }
    val groupDrag = rememberSiteGroupDrag(network, listState)
    val view = layout.view(ViewPage.Network)
    val shownSites = network.shownSites(view, HiddenSites.keys)
    val shownLives = network.shownLives(view, HiddenSites.keys)
    // The 聚合 menu has to share a root box with the capsule that anchors it.
    Box(Modifier.fillMaxSize()) {
        SharedNetworkPage(
            listState, scrollBehavior, contentPadding, network.tab, network.sources,
            view, layout.layoutFor(ViewPage.Network),
            openSource = { source ->
                if (network.selectionMode) network.toggleSelection(source.id) else open(Route.Remote(source.id))
            },
            openEdit = { if (network.selectionMode) network.toggleSelection(it.id) else network.openEdit(it) },
            refreshing = network.refreshing, statuses = network.statuses, selectionMode = network.selectionMode,
            selectedIds = network.selectedIds,
            toggleSelection = { network.toggleSelection(it) },
        ) {
            if (network.tab == 1 && network.subTab != SUBTAB_SUBSCRIPTIONS && !network.selectionMode) {
                item(key = "aggregate-${network.subTab}") {
                    DesktopAggregateCard(network, live = network.subTab == 1, open = open)
                }
            }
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
                subscriptionList(
                    network, groupDrag, shownSites, shownLives, view,
                    grid = layout.layoutFor(ViewPage.Network) == FileLayout.Grid,
                    columns = columns,
                    onOpenSite = { open(Route.Vod(it.name)) },
                    onOpenLive = { open(Route.Iptv(it.listKey)) },
                    onLongPressSite = { entry -> managing = siteFavorite(entry) },
                    onLongPressLive = { entry -> managing = liveFavorite(entry) },
                )
            }
        }
        DesktopAggregateMenu(network, backdrop)
    }
    val managed = managing
    ManageDialog(
        show = managed != null,
        onDismissRequest = { managing = null },
        backdrop = backdrop,
        name = managed?.name,
        favorite = managed != null && favorites.isFavorite(managed.key),
        onFavoriteChange = { checked -> if (managed != null) favorites.setFavorite(managed, checked) },
        privateSpace = false,
        onPrivateChange = if (pro && managed != null && (managed.kind == FavoriteKind.VodSite || managed.kind == FavoriteKind.VodLive)) {
            { checked ->
                HiddenSites.set(managed, checked)
                managing = null
            }
        } else {
            null
        },
        onDisabledChange = if (managed != null && (managed.kind == FavoriteKind.VodSite || managed.kind == FavoriteKind.VodLive)) {
            { disabled ->
                if (disabled) {
                    if (managed.kind == FavoriteKind.VodSite) {
                        VodAggregate.sites(network.subscriptions).firstOrNull { it.name == managed.target }
                            ?.let { network.setSiteEnabled(it.subscriptionId, it.site, false) }
                    } else {
                        VodAggregate.lives(network.subscriptions).firstOrNull { it.live.url == managed.target }
                            ?.let { network.setLiveEnabled(it.subscriptionId, it.live, false) }
                    }
                    managing = null
                }
            }
        } else {
            null
        },
    )
    NetworkSourceDialog(network, backdrop, onDelete = { network.requestDelete() }, onSave = { network.saveConfig() })
    DeleteSourceDialog(network.deletingSource?.name, backdrop, { network.cancelDelete() }) { network.confirmDelete() }
}

/** The desktop's stand-in for a toast. */
@Composable
internal fun BoxScope.DesktopMessage(network: DesktopNetwork) {
    val text = network.message ?: return
    LaunchedEffect(text) {
        delay(3_000)
        network.message = null
    }
    Card(Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 112.dp)) {
        Text(text, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
    }
}
