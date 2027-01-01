package com.rosenii.player.desktop

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rosenii.player.DesktopStore
import com.rosenii.player.network.IptvProvider
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.toggleId
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.iptv_ungrouped
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.pages.AggregateCard
import com.rosenii.player.ui.pages.AggregateChoice
import com.rosenii.player.ui.pages.AggregateGroup
import com.rosenii.player.ui.pages.AggregateKind
import com.rosenii.player.ui.pages.AggregateMenu
import com.rosenii.player.ui.pages.AggregateSelection
import com.rosenii.player.ui.pages.NetworkKey
import com.rosenii.player.ui.pages.NetworkPageState
import com.rosenii.player.ui.pages.SubscriptionController
import com.rosenii.player.ui.pages.liveFavorite
import com.rosenii.player.ui.pages.siteFavorite
import com.rosenii.player.ui.pages.loadLiveCover
import com.rosenii.player.ui.pages.loadSiteCover
import com.rosenii.player.ui.pages.rememberAggregateCover
import com.rosenii.player.ui.pages.resolve
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.blur.Backdrop

internal fun aggregateGroups(model: SubscriptionController, live: Boolean): List<AggregateGroup> {
    val choices = if (live) {
        VodAggregate.lives(model.entries)
            .filter { liveFavorite(it).key !in HiddenSites.keys }
            .filter { model.visible(NetworkKey(it.subscriptionId, it.live.toggleId), live = true) }
            .map { Triple(it.subscriptionId, it.source, AggregateChoice(it.listKey, it.name)) }
    } else {
        VodAggregate.sites(model.entries)
            .filter { siteFavorite(it).key !in HiddenSites.keys }
            .filter { model.visible(NetworkKey(it.subscriptionId, it.site.toggleId), live = false) }
            .map { Triple(it.subscriptionId, it.source, AggregateChoice(it.name, it.name)) }
    }
    return choices.groupBy { it.first }.map { (id, list) -> AggregateGroup(id, list.first().second, list.map { it.third }) }
}

/** The 聚合 card at the top of 订阅源 → 站点 / IPTV. */
@Composable
internal fun DesktopAggregateCard(network: NetworkPageState, live: Boolean, open: (Route) -> Unit) {
    val model = network.subscriptionController
    val groups = aggregateGroups(model, live)
    if (groups.isEmpty() && model.entries.isNotEmpty()) return
    val kind = if (live) AggregateKind.Iptv else AggregateKind.Site
    val choice = groups.resolve(AggregateSelection.get(DesktopStore, kind))
    val site = if (live) null else VodAggregate.sites(model.entries).firstOrNull { it.name == choice?.key }
    val list = if (live) VodAggregate.lives(model.entries).firstOrNull { it.listKey == choice?.key } else null
    val ungrouped = stringResource(Res.string.iptv_ungrouped)
    val coverKey = site?.let { "site|${it.name}|${it.site.raw.hashCode()}" } ?: list?.let { "live|${it.listKey}" }
    val cover by rememberAggregateCover(coverKey) {
        if (site != null) {
            loadSiteCover(VodProvider(DesktopSourcePlatform, site.site, site.spider, VodLabels("", "", "", "")))
        } else {
            list?.let { loadLiveCover(IptvProvider(DesktopSourcePlatform, it.live, ungrouped)) }
        }
    }
    AggregateCard(
        siteName = choice?.name,
        groupName = groups.firstOrNull { group -> group.choices.any { it.key == choice?.key } }?.name,
        cover = cover,
        onClick = {
            site?.let { open(Route.Vod(it.name)) }
            list?.let { open(Route.Iptv(it.listKey)) }
        },
        onPick = { network.aggregateMenu = kind },
        anchor = network.aggregateAnchor,
        noSubscription = model.entries.isEmpty(),
        onAddSubscription = { network.openSubscriptionAdd() },
        sourceRoute = site?.let { Route.Vod(it.name) } ?: list?.let { Route.Iptv(it.listKey) },
        sourceKey = if (live) "aggregate-iptv" else "aggregate-site",
    )
}

/** The card's「选择站点」menu. */
@Composable
internal fun BoxScope.DesktopAggregateMenu(network: NetworkPageState, backdrop: Backdrop) {
    // The kind is kept while the menu folds away, so its rows do not change mid-animation.
    var kind by remember { mutableStateOf(AggregateKind.Site) }
    network.aggregateMenu?.let { kind = it }
    val groups = aggregateGroups(network.subscriptionController, kind == AggregateKind.Iptv)
    val chosen = groups.resolve(AggregateSelection.get(DesktopStore, kind))
    AggregateMenu(
        show = network.aggregateMenu != null,
        onDismissRequest = { network.aggregateMenu = null },
        anchor = network.aggregateAnchor,
        backdrop = backdrop,
        groups = groups,
        selectedKey = chosen?.key,
        onSelect = { AggregateSelection.set(DesktopStore, kind, it.key) },
        label = chosen?.name,
    )
}
