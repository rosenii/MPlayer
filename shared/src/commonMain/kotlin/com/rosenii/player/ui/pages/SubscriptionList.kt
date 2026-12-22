package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.*
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.sortedFor
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.*
import com.rosenii.player.resources.*
import com.rosenii.player.ui.PageHorizontalPadding
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.Backdrop

private data class ChannelItem(val key: NetworkKey, val name: String, val parent: Subscription,
                               val site: VodSite? = null, val live: VodLive? = null)

fun LazyListScope.subscriptionList(state: SubscriptionController, scope: CoroutineScope,
                                   view: PageView, grid: Boolean, columns: Int,
                                   onOpenSite: ((VodSite) -> Unit)? = null,
                                   onOpenLive: ((VodLive) -> Unit)? = null,
                                   play: (List<Pair<String, String>>, Int) -> Unit) {
    if (state.subTab == 0 && state.cms.site != null) {
        cmsList(state.cms, scope, play = play)
        return
    }
    if (state.subTab != 2) {
        if (state.subTab == 1 && (state.liveLoading || state.liveError)) item {
            SmallTitle(text = stringResource(if (state.liveLoading) Res.string.subscription_loading else Res.string.subscription_fetch_failed))
        }
        val liveTab = state.subTab == 1
        val shown = state.entries.filter { it.enabled }.flatMap { entry ->
            if (liveTab) entry.lives.filterNot { it.toggleId in entry.disabledLives }.map {
                ChannelItem(NetworkKey(entry.id, it.toggleId), it.name, entry, live = it)
            } else entry.sites.filterNot { it.toggleId in entry.disabledSites }.map {
                ChannelItem(NetworkKey(entry.id, it.toggleId), it.name, entry, site = it)
            }
        }.filter { state.visible(it.key, liveTab) }.distinctBy { it.key }.sortedFor(view, added = { it.parent.id }, name = { it.name })
        if (shown.isEmpty()) item { SubscriptionEmptyCard() }
        val grouped = shown.groupBy { if (state.groupSites) it.parent.id else null }
        for ((id, members) in grouped) {
            val open = id == null || state.expandedSiteGroups[id] == true
            if (id != null) item(key = "group:$id") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                    BasicComponent(
                        title = members.first().parent.name,
                        summary = "${members.size}  ${if (open) "▾" else "▸"}",
                        onClick = { state.expandedSiteGroups[id] = !open },
                    )
                }
            }
            if (open) subscriptionItems(members, grid, columns = columns,
                keyOf = { "${if (liveTab) "live" else "site"}:${it.parent.id}:${it.key.child}" },
                title = { it.name }, summary = { it.parent.name },
                overlay = { item ->
                    if (!state.selection.active) (if (liveTab) state.liveHealth else state.siteHealth)[item.key]?.let {
                        StatusDot(it, Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(top = 12.dp, end = 12.dp))
                    }
                },
                titleReserve = { 14.dp }, listTitleReserve = { 14.dp },
                selectionMode = state.selection.active, isSelected = { it.key in state.selection.keys },
                onToggle = { state.selection.toggle(it.key) }, onLongPress = { state.open(it.parent) },
                onClick = { item ->
                    item.live?.let { live -> if (onOpenLive != null) onOpenLive(live) else state.openLive(scope, live) }
                    item.site?.let { site -> if (onOpenSite != null) onOpenSite(site) else state.cms.open(scope, site) }
                })
        }
        return
    }
    state.collectionResult?.let { (added, skipped) ->
        item("collection-result") { SmallTitle(text = stringResource(Res.string.subscription_collection_added, added, skipped)) }
    }
    if (state.entries.isEmpty()) item {
        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding)) {
            BasicComponent(title = stringResource(Res.string.subscription_empty),
                summary = stringResource(Res.string.subscription_empty_summary), onClick = { state.open() })
        }
    }
    val sorted = state.entries.sortedFor(view, added = { it.id }, name = { it.name })
    val expandedIds = state.expanded.filterValues { it }.keys
    items(subscriptionRows(sorted, grid, expandedIds, columns), key = { row -> "subscription:${row.joinToString { it.id.toString() }}" }) { row ->
        Row(Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { entry ->
                val id = entry.id
                val description = when {
                    id in state.loading -> stringResource(Res.string.subscription_loading)
                    state.failures[id] == true -> stringResource(Res.string.subscription_fetch_failed)
                    state.failures[id] == false -> stringResource(Res.string.subscription_parse_failed)
                    entry.isAudio -> stringResource(Res.string.subscription_summary_plugins, entry.plugins.size)
                    else -> stringResource(Res.string.subscription_summary, entry.sites.size, entry.lives.size)
                }
                SharedSubscriptionCard(
                    subscription = entry, compact = grid && id !in expandedIds, description = description,
                    selecting = state.selection.active, selected = NetworkKey(id) in state.selection.keys,
                    onSelect = { state.selection.toggle(NetworkKey(id)) },
                    modifier = Modifier.weight(1f),
                    remote = SubscriptionContent.remote(entry.address), playlist = SubscriptionContent.playlist(entry.address),
                    loading = id in state.loading, expanded = state.expanded[id] == true,
                    onExpand = { state.expanded[id] = state.expanded[id] != true },
                    onEdit = { state.open(entry) }, onUpdate = { state.reload(scope, entry) },
                    onEnabled = { on ->
                        state.change(id) { it.copy(enabled = on) }
                        state.reload(scope, entry.copy(enabled = on))
                    },
                    onSite = { site, on -> state.change(id) { it.withSite(site, on) } },
                    onLive = { live, on -> state.change(id) { it.withLive(live, on) } },
                    onPlugin = { plugin, on -> state.change(id) { it.withPlugin(plugin, on) } },
                )
            }
            if (grid && row.first().id !in expandedIds) repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun SubscriptionOverlays(state: SubscriptionController, backdrop: Backdrop, scope: CoroutineScope,
                         pick: ((String?) -> Unit) -> Unit) {
    SubscriptionEditor(state, backdrop, pickFile = {
        pick { text ->
            state.fileError = text.isNullOrBlank()
            if (!text.isNullOrBlank()) state.subscriptionAddress = text
        }
    }, save = { json, iptv, music -> state.save(scope, json, iptv, music) }, readFailed = state.fileError)
    DeleteSourceDialog(state.pendingDelete?.name, backdrop, { state.pendingDelete = null }, subscription = true, confirm = state::delete)
}

@Composable
fun SubscriptionEmptyCard() {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
        BasicComponent(
            title = stringResource(Res.string.subscription_category_empty),
            summary = stringResource(Res.string.subscription_category_empty_summary),
        )
    }
}

@Composable
fun SubscriptionChannels(state: SubscriptionController, play: (LiveSession) -> Unit) {
    val session = state.liveSession ?: return
    androidx.compose.ui.window.Popup(onDismissRequest = { state.liveSession = null }) {
        com.rosenii.player.ui.LiveChannelPanel(session,
            onSelect = { index ->
                state.liveSession = null
                play(session.copy(index = index, sourceIndex = 0))
            },
            onNextSource = {
                val size = session.channel?.urls?.size ?: 0
                if (size > 1) state.liveSession = session.copy(sourceIndex = (session.sourceIndex + 1) % size)
            },
            onDismiss = { state.liveSession = null },
        )
    }
}
