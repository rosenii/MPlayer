package com.rosenii.player.ui.pages

import com.rosenii.player.ui.LOCAL_NETWORK_PERMISSION
import androidx.core.content.ContextCompat
import android.os.Build
import android.content.pm.PackageManager
import androidx.compose.foundation.shape.RoundedCornerShape
import com.rosenii.player.ui.AppGlass
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import com.rosenii.player.R
import com.rosenii.player.network.CertFingerprint
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceStore
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.favoriteKey
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodSite
import com.rosenii.player.network.toggleId
import com.rosenii.player.network.SourceHealth
import com.rosenii.player.network.NetworkBrowseSettings
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodConfigException
import com.rosenii.player.network.VodConfigParser
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.VodLiveChecker
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.MusicPlugin
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.pluginKey
import com.rosenii.player.network.createRemoteProvider
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.sortedFor
import com.rosenii.player.ui.SelectionDeleteDialog
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.PageList
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.ShortVideo
import top.yukonga.miuix.kmp.icon.symbol.Tv
import androidx.compose.foundation.clickable
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme


@Composable
fun NetworkPage(
    state: NetworkPageState,
    layout: FileLayout,
    view: PageView = PageView(),
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onOpenSource: (NetworkSource) -> Unit,
    onOpenSite: (VodSiteEntry) -> Unit = {},
    onOpenLive: (VodLiveEntry) -> Unit = {},
    /** Keys of favorites / private items; private sites and IPTV lists are hidden here. */
    privateKeys: Set<String> = emptySet(),
    /** Long press on a 站点 / IPTV card: opens the shared "Manage" dialog for it. */
    onManage: (FavoriteItem) -> Unit = {},
) {
    val context = LocalContext.current
    val unsupportedMessage = stringResource(R.string.network_unsupported)
    val openSource: (NetworkSource) -> Unit = { source ->
        when {
            state.selectionMode -> state.toggleSelection(source.id)
            source.type.isBrowsable -> onOpenSource(source)
            else -> Toast.makeText(context, unsupportedMessage, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(state.refreshGeneration) {
        if (state.refreshGeneration > 0) {
            delay(900)
            state.refreshing = false
        }
    }

    LaunchedEffect(state.sources, state.refreshGeneration) { state.checkConnections() }
    // Each tab starts at the top; the first composition keeps the scroll position it came back with.
    var shownTab by remember { mutableIntStateOf(state.tab) }
    LaunchedEffect(state.tab) {
        if (shownTab != state.tab) {
            shownTab = state.tab
            listState.scrollToItem(0)
        }
    }

    val siteEntries = remember(state.subscriptions, privateKeys) {
        VodAggregate.sites(state.subscriptions).filter { siteFavorite(it).key !in privateKeys }
    }
    val liveEntries = remember(state.subscriptions, privateKeys) {
        VodAggregate.lives(state.subscriptions).filter { liveFavorite(it).key !in privateKeys }
    }
    val sortedSites = remember(siteEntries, view) { siteEntries.sortedFor(view, added = { it.order }, name = { it.name }) }
    val sortedLives = remember(liveEntries, view) { liveEntries.sortedFor(view, added = { it.order }, name = { it.name }) }
    // Usable first, then pending, broken and unsupported ones; the top bar's sort orders each group
    // (the sort below is stable, so it keeps the order the top bar chose inside a group).
    val shownSites = sortedSites.sortedBy { state.siteStatus(it).ordinal }
        .filter { !state.hideInvalid || state.siteStatus(it) == VodSiteStatus.Available }
    val shownLives = sortedLives.sortedBy { state.liveStatus(it).ordinal }
        .filter { !state.hideInvalid || state.liveStatus(it) == VodSiteStatus.Available }
    // 全选 / 反选 of the select bar act on the 站点 / IPTV cards that are on screen.
    SideEffect {
        state.selectableSites = shownSites
        state.selectableLives = shownLives
    }

    val groupDrag = rememberSiteGroupDrag(state, listState)

    // 聚合: the usable sites / IPTV lists by subscription, for the card's menu.
    val aggregateSites = if (state.tab == 1 && state.subTab == SUBTAB_SITES) siteAggregateGroups(state.subscriptions, privateKeys, state.hideInvalid) else emptyList()
    val aggregateLives = if (state.tab == 1 && state.subTab == 1) liveAggregateGroups(state.subscriptions, privateKeys, state.hideInvalid) else emptyList()
    SideEffect {
        state.aggregateSiteGroups = aggregateSites
        state.aggregateLiveGroups = aggregateLives
    }

    val gridColumns = com.rosenii.player.ui.windowGridColumns()
    SharedNetworkPage(listState, scrollBehavior, contentPadding, state.tab, state.sources, view, layout,
        openSource, state::openEdit, state.refreshing, state.statuses, state.selectionMode, state.selectedIds,
        state::toggleSelection) {
        if (state.tab == 1) {
            item(key = "subscription-title") {
                SmallTitle(
                    text = stringResource(
                        when (state.subTab) {
                            0 -> R.string.network_subtab_sites
                            1 -> R.string.network_subtab_iptv
                            else -> R.string.network_subtab_subscriptions
                        },
                    ),
                )
            }
            if (state.subTab == 0 && (aggregateSites.isNotEmpty() || state.subscriptions.isEmpty()) && !state.selectionMode) {
                item(key = "aggregate-site") {
                    val choice = aggregateSites.resolve(AggregateSelection.get(context, AggregateKind.Site))
                    val entry = choice?.let { c -> siteEntries.firstOrNull { it.name == c.key } }
                    val cover by rememberSiteCover(entry)
                    AggregateCard(
                        siteName = choice?.name,
                        groupName = aggregateSites.firstOrNull { g -> g.choices.any { it.key == choice?.key } }?.name,
                        cover = cover,
                        onClick = { entry?.let(onOpenSite) },
                        noSubscription = state.subscriptions.isEmpty(),
                        onAddSubscription = { state.openSubscriptionAdd() },
                        onPick = { state.aggregateMenu = AggregateKind.Site },
                        anchor = state.aggregateAnchor,
                        sourceRoute = entry?.let { Route.Vod(it.name) },
                        sourceKey = "aggregate-site",
                    )
                }
            } else if (state.subTab == 1 && (aggregateLives.isNotEmpty() || state.subscriptions.isEmpty()) && !state.selectionMode) {
                item(key = "aggregate-iptv") {
                    val choice = aggregateLives.resolve(AggregateSelection.get(context, AggregateKind.Iptv))
                    val entry = choice?.let { c -> liveEntries.firstOrNull { VodLiveChecker.key(it) == c.key } }
                    val cover by rememberLiveCover(entry)
                    AggregateCard(
                        siteName = choice?.name,
                        groupName = aggregateLives.firstOrNull { g -> g.choices.any { it.key == choice?.key } }?.name,
                        cover = cover,
                        onClick = { entry?.let(onOpenLive) },
                        noSubscription = state.subscriptions.isEmpty(),
                        onAddSubscription = { state.openSubscriptionAdd() },
                        onPick = { state.aggregateMenu = AggregateKind.Iptv },
                        anchor = state.aggregateAnchor,
                        sourceRoute = entry?.let { Route.Iptv(VodLiveChecker.key(it)) },
                        sourceKey = "aggregate-iptv",
                    )
                }
            }
            subscriptionList(
                state, groupDrag, shownSites, shownLives, view,
                grid = layout == FileLayout.Grid, columns = gridColumns,
                onOpenSite = onOpenSite,
                onOpenLive = { entry ->
                    if (state.liveStatus(entry) == VodSiteStatus.Unsupported) {
                        Toast.makeText(context, unsupportedMessage, Toast.LENGTH_SHORT).show()
                    } else {
                        onOpenLive(entry)
                    }
                },
                onLongPressSite = { onManage(siteFavorite(it)) },
                onLongPressLive = { onManage(liveFavorite(it)) },
                siteModifier = { vodSiteModifier(it) },
                liveModifier = { iptvListModifier(it) },
            )
        }

    }
}


/** Lets a 站点 card expand into its VOD page (and collapse back into the card) like a network source. */
@Composable
private fun vodSiteModifier(entry: VodSiteEntry): Modifier =
    Modifier.navTransitionSource(
        route = Route.Vod(entry.name),
        cornerRadius = CardDefaults.CornerRadius,
        // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
        shape = RoundedCornerShape(CardDefaults.CornerRadius),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "vod-site-${entry.name}",
    )

/** Lets an IPTV card expand into its list page (and collapse back into the card), like a 站点 card. */
@Composable
private fun iptvListModifier(entry: VodLiveEntry): Modifier =
    Modifier.navTransitionSource(
        route = Route.Iptv(VodLiveChecker.key(entry)),
        cornerRadius = CardDefaults.CornerRadius,
        // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
        shape = RoundedCornerShape(CardDefaults.CornerRadius),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "iptv-list-${VodLiveChecker.key(entry)}",
    )


/** Menus and the configuration sheet for the Network destination. */
@Composable
fun BoxScope.NetworkPageOverlays(
    state: NetworkPageState,
    backdrop: Backdrop,
) {
    val context = LocalContext.current
    val localNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) state.showDiscovery = true
    }
    NetworkAddMenu(state.addAnchor, backdrop, state.showAddMenu, NetworkSourceType.entries,
        onDismiss = { state.showAddMenu = false }, onChoose = state::openConfig,
        onScan = {
            state.showAddMenu = false
            // Android 17 keeps apps off the local network until the user allows it.
            if (Build.VERSION.SDK_INT >= 37 &&
                ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED
            ) {
                localNetwork.launch(LOCAL_NETWORK_PERMISSION)
            } else {
                state.showDiscovery = true
            }
        })
    NetworkMoreMenu(state.moreAnchor, backdrop, state.showMoreMenu, state.tab, state.selectionMode,
        state.hideInvalid, state.groupSites, state.hideNonMedia, { state.showMoreMenu = false },
        state::toggleHideInvalid, state::toggleGroupSites, state::toggleHideNonMedia,
        state::toggleSelectionMode, state::refresh)

    NetworkSourceDialog(state, backdrop, state::requestDelete, state::saveConfig) { CertFingerprint.pretty(it) }

    SubscriptionDialog(state = state, backdrop = backdrop)

    val deletingSubscription = state.deletingSubscription
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = deletingSubscription != null,
        onDismissRequest = { state.cancelDeleteSubscription() },
        backdrop = backdrop,
        title = stringResource(R.string.subscription_delete_title),
        summary = stringResource(R.string.subscription_delete_summary, deletingSubscription?.name.orEmpty()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassDialogButton(
                onClick = { state.cancelDeleteSubscription() },
                modifier = Modifier.weight(1f),
            ) {
                Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = { state.confirmDeleteSubscription() },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(text = stringResource(R.string.media_delete), style = MiuixTheme.textStyles.button)
            }
        }
    }

    DeleteSourceDialog(state.deletingSource?.name, backdrop, state::cancelDelete, confirm = state::confirmDelete)

    SelectionDeleteDialog(
        show = state.confirmingDeleteSelected,
        backdrop = backdrop,
        summary = stringResource(
            if (state.tab == 1) R.string.selection_delete_subscription_summary else R.string.selection_delete_network_summary,
            state.selectedCount,
        ),
        onConfirm = { state.confirmDeleteSelected() },
        onDismiss = { state.cancelDeleteSelected() },
    )

    // 聚合 card's「选择站点」menu. The kind is kept while the menu folds away, so its rows do not change mid-animation.
    val aggregateContext = LocalContext.current
    var aggregateKind by remember { mutableStateOf(AggregateKind.Site) }
    state.aggregateMenu?.let { aggregateKind = it }
    AggregateMenu(
        show = state.aggregateMenu != null,
        onDismissRequest = { state.aggregateMenu = null },
        anchor = state.aggregateAnchor,
        backdrop = backdrop,
        groups = if (aggregateKind == AggregateKind.Iptv) state.aggregateLiveGroups else state.aggregateSiteGroups,
        selectedKey = (if (aggregateKind == AggregateKind.Iptv) state.aggregateLiveGroups else state.aggregateSiteGroups)
            .resolve(AggregateSelection.get(aggregateContext, aggregateKind))?.key,
        onSelect = { choice -> AggregateSelection.set(aggregateContext, aggregateKind, choice.key) },
        label = (if (aggregateKind == AggregateKind.Iptv) state.aggregateLiveGroups else state.aggregateSiteGroups)
            .resolve(AggregateSelection.get(aggregateContext, aggregateKind))?.name,
    )
}



/** Index of the 站点 tab under 订阅源 (the one shown when 订阅源 is opened). */
const val SUBTAB_SITES = 0

/** Index of the 订阅 tab under 订阅源. */
const val SUBTAB_SUBSCRIPTIONS = 2

private const val MAX_SUBSCRIPTION_BYTES = 2 * 1024 * 1024

/** Text of a picked file, at most 2 MB; null when it cannot be read or is larger than that. */
internal fun readTextLimited(context: android.content.Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_SUBSCRIPTION_BYTES) return@use null
        }
        out.toString(Charsets.UTF_8.name())
    }
}.getOrNull()
