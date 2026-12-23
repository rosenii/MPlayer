package com.rosenii.player.ui.pages

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.rosenii.player.R
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.IptvProvider
import com.rosenii.player.network.SourceHealth
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodLiveChecker
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.VodSiteStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The site / IPTV list the aggregate card shows, kept in the settings preferences. */
private fun selectionStore(context: Context) =
    SharedPreferencesStore(context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE))

fun AggregateSelection.get(context: Context, kind: AggregateKind): String? = get(selectionStore(context), kind)

fun AggregateSelection.set(context: Context, kind: AggregateKind, key: String) = set(selectionStore(context), kind, key)

/**
 * 订阅源 → 隐藏无效源, shared by the 订阅源 lists and the picker menus of the 聚合 cards: on, only sites / IPTV lists with a
 * green dot are listed; off, all of them. Kept in the Network page's view preferences; observable, so the menus follow.
 */
object HideInvalidSources {
    private const val PREFS = "network_subscription_view"
    private const val KEY = "hide_invalid"
    private val state = mutableStateOf(false)
    private var loaded = false

    fun get(context: Context): Boolean {
        if (!loaded) {
            state.value = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
            loaded = true
        }
        return state.value
    }

    fun set(context: Context, value: Boolean) {
        get(context)
        state.value = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}

private fun listed(status: VodSiteStatus, hideInvalid: Boolean): Boolean = !hideInvalid || status == VodSiteStatus.Available

private fun siteKeyOf(entry: VodSiteEntry): String =
    FavoriteItem(kind = FavoriteKind.VodSite, name = entry.name, target = entry.name).key

private fun liveKeyOf(entry: VodLiveEntry): String =
    FavoriteItem(kind = FavoriteKind.VodLive, name = entry.name, target = entry.live.url).key

/** The sites (only the valid ones with [hideInvalid]; never private ones) grouped by subscription, in the saved subscription order. */
fun siteAggregateGroups(subscriptions: List<Subscription>, privateKeys: Set<String>, hideInvalid: Boolean): List<AggregateGroup> {
    val bySubscription = VodAggregate.sites(subscriptions)
        .filter { siteKeyOf(it) !in privateKeys && listed(SourceHealth.siteStatus(it), hideInvalid) }
        .sortedWith(compareBy({ SourceHealth.siteStatus(it).ordinal }, { it.order }))
        .groupBy { it.subscriptionId }
    return subscriptions.mapNotNull { sub ->
        bySubscription[sub.id]?.let { list -> AggregateGroup(sub.id, sub.name, list.map { AggregateChoice(it.name, it.name) }) }
    }
}

/** Same for IPTV lists; a list is identified by [VodLiveChecker.key]. */
fun liveAggregateGroups(subscriptions: List<Subscription>, privateKeys: Set<String>, hideInvalid: Boolean): List<AggregateGroup> {
    val bySubscription = VodAggregate.lives(subscriptions)
        .filter { liveKeyOf(it) !in privateKeys && listed(SourceHealth.liveStatus(it), hideInvalid) }
        .sortedWith(compareBy({ SourceHealth.liveStatus(it).ordinal }, { it.order }))
        .groupBy { it.subscriptionId }
    return subscriptions.mapNotNull { sub ->
        bySubscription[sub.id]?.let { list ->
            AggregateGroup(sub.id, sub.name, list.map { AggregateChoice(VodLiveChecker.key(it), it.name) })
        }
    }
}

// ---- Covers --------------------------------------------------------------------------------------

@Composable
fun rememberSiteCover(entry: VodSiteEntry?): State<AggregateCover?> {
    val context = LocalContext.current.applicationContext
    return rememberAggregateCover(entry?.let { "site|${it.name}|${it.site.raw.hashCode()}" }) {
        withContext(Dispatchers.IO) {
            entry?.let { loadSiteCover(VodProvider(context, it.site, it.spider, VodLabels("", "", "", ""))) }
        }
    }
}

@Composable
fun rememberLiveCover(entry: VodLiveEntry?): State<AggregateCover?> {
    val ungrouped = stringResource(R.string.iptv_ungrouped)
    return rememberAggregateCover(entry?.let { "live|${VodLiveChecker.key(it)}" }) {
        withContext(Dispatchers.IO) { entry?.let { loadLiveCover(IptvProvider(it.live, ungrouped)) } }
    }
}
