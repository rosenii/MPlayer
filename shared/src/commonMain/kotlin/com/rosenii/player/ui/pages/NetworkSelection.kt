package com.rosenii.player.ui.pages

import androidx.compose.runtime.*
import com.rosenii.player.network.*
import com.rosenii.player.resources.*
import com.rosenii.player.ui.SelectionActionBar
import com.rosenii.player.ui.SelectionDeleteDialog
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.blur.Backdrop

/** Avoid using list positions: a refresh can reorder channels while a selection is open. */
data class NetworkKey(val id: Long, val child: String? = null)

/** Selection key parts: sources, subscriptions and the site / IPTV cards of a subscription are told apart by prefix. */
const val NETWORK_KEY_SOURCE = "source"
const val NETWORK_KEY_SUBSCRIPTION = "subscription"
const val NETWORK_KEY_SITE_PREFIX = "site:"
const val NETWORK_KEY_LIVE_PREFIX = "live:"

fun networkSourceKey(id: Long) = NetworkKey(id, NETWORK_KEY_SOURCE)
fun networkSubscriptionKey(id: Long) = NetworkKey(id, NETWORK_KEY_SUBSCRIPTION)
fun networkSiteKey(entry: VodSiteEntry) = NetworkKey(entry.subscriptionId, NETWORK_KEY_SITE_PREFIX + entry.site.toggleId)
fun networkLiveKey(entry: VodLiveEntry) = NetworkKey(entry.subscriptionId, NETWORK_KEY_LIVE_PREFIX + entry.live.toggleId)

class NetworkSelection {
    var active by mutableStateOf(false)
        private set
    var keys by mutableStateOf<Set<NetworkKey>>(emptySet())
        private set
    var confirmation by mutableStateOf<Set<NetworkKey>>(emptySet())
        private set
    fun cancel() { active = false; keys = emptySet(); dismiss() }
    fun toggleMode() { if (active) cancel() else active = true }
    fun toggle(key: NetworkKey) { if (active) keys = if (key in keys) keys - key else keys + key }
    fun select(all: Set<NetworkKey>, invert: Boolean) { keys = if (invert) all - keys else all }
    fun request(all: Set<NetworkKey>) { confirmation = keys.intersect(all) }
    fun dismiss() { confirmation = emptySet() }
}

fun SubscriptionController.visibleKeys(sourceIds: List<Long>): Set<NetworkKey> = buildSet {
    if (tab == 0) sourceIds.forEach { add(networkSourceKey(it)) }
    else for (entry in entries) {
        if (subTab == 2) { add(networkSubscriptionKey(entry.id)); continue }
        if (!entry.enabled) continue
        if (subTab == 0) {
            entry.sites.filterNot { it.toggleId in entry.disabledSites || !visible(NetworkKey(entry.id, it.toggleId), false) }
                .forEach { add(NetworkKey(entry.id, NETWORK_KEY_SITE_PREFIX + it.toggleId)) }
        } else {
            entry.lives.filterNot { it.toggleId in entry.disabledLives || !visible(NetworkKey(entry.id, it.toggleId), true) }
                .forEach { add(NetworkKey(entry.id, NETWORK_KEY_LIVE_PREFIX + it.toggleId)) }
        }
    }
}

@Composable
fun NetworkSelectionActions(model: SubscriptionController, sourceIds: List<Long>, backdrop: Backdrop,
                            removeSources: (Set<Long>) -> Unit) {
    val selection = model.selection
    if (!selection.active) return
    val all = model.visibleKeys(sourceIds)
    val children = model.tab == 1 && model.subTab != 2
    val subscriptions = model.tab == 1 && model.subTab == 2
    val selected = selection.keys.intersect(all)
    SelectionActionBar(visible = true, backdrop = backdrop, selectedCount = selected.size,
        onSelectAll = { selection.select(all, false) }, onInvert = { selection.select(all, true) },
        onCancel = selection::cancel,
        deleteText = stringResource(if (children) Res.string.selection_disable_all else Res.string.selection_delete_all),
        onDelete = {
            if (children) {
                model.disableSelected(selected)
                selection.cancel()
            } else selection.request(all)
        },
        endText = if (subscriptions) stringResource(Res.string.selection_disable_all) else null,
        onEnd = if (subscriptions) {
            {
                model.disableSubscriptions(selected.mapTo(mutableSetOf()) { it.id })
                selection.cancel()
            }
        } else {
            null
        },
    )
    val pending = selection.confirmation.intersect(all)
    SelectionDeleteDialog(show = !children && pending.isNotEmpty(), backdrop = backdrop,
        summary = stringResource(if (model.tab == 0) Res.string.selection_delete_network_summary else Res.string.selection_delete_subscription_summary, pending.size),
        onDismiss = selection::dismiss,
        onConfirm = {
            val ids = pending.mapTo(mutableSetOf()) { it.id }
            if (model.tab == 0) removeSources(ids) else model.deleteEntries(ids)
            selection.cancel()
        })
}
