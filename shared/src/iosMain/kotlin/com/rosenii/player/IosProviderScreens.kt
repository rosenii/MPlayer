package com.rosenii.player

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.LiveChannel
import com.rosenii.player.network.LiveSession
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodSite
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.live_source
import com.rosenii.player.resources.emby_continue_watching
import com.rosenii.player.resources.media_type_video
import com.rosenii.player.resources.network_refresh
import com.rosenii.player.resources.network_refreshing
import com.rosenii.player.resources.player_play
import com.rosenii.player.resources.remote_error_network
import com.rosenii.player.resources.search_empty
import com.rosenii.player.resources.subscription_fetch_failed
import com.rosenii.player.resources.subscription_loading
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.formatDuration
import com.rosenii.player.ui.pages.CmsBrowser
import com.rosenii.player.ui.pages.SubscriptionEmptyCard
import com.rosenii.player.ui.pages.cmsList
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.launch

/**
 * A VOD site (订阅源 → 站点) as its own pushed page. Uses the same shared [CmsBrowser] / `cmsList`
 * (search, categories, title detail, play lines) as the rest of the app instead of rendering inline inside
 * the Network tab.
 */
@Composable
fun IosVodScreen(
    state: IosAppState,
    site: VodSite,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val browser = remember(site.key, site.api) { CmsBrowser(state.network::fetchText) }
    LaunchedEffect(browser, site) {
        browser.open(scope, site)
    }
    IosSubPage(title = site.name, onBack = onBack, actions = {
        TextButton(
            text = stringResource(Res.string.network_refresh),
            onClick = { browser.browse(scope) },
        )
    }) { padding, _, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            cmsList(browser, scope, onClose = onBack) { episodes, index ->
                val tracks = episodes.map { (name, url) -> remoteIosTrack(url, name, true) }
                if (tracks.isNotEmpty()) {
                    state.playQueue(tracks, index.coerceIn(0, tracks.lastIndex))
                    onOpenPlayer()
                }
            }
        }
    }
}

/**
 * An IPTV list (订阅源 → IPTV) as its own pushed page, grouped by its `#genre#` / `group-title` groups.
 * The player gets a [LiveSession] so channel switching and multi-line lists use the same shared panel as Android.
 */
@Composable
fun IosIptvScreen(
    state: IosAppState,
    live: VodLive,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    var channels by remember(live) { mutableStateOf<List<LiveChannel>?>(null) }
    var error by remember(live) { mutableStateOf<String?>(null) }
    var reload by remember(live) { mutableIntStateOf(0) }
    LaunchedEffect(live, reload) {
        channels = null
        error = null
        runCatching { state.network.subscriptions.readChannels(live) }
            .onSuccess { channels = it }
            .onFailure { error = it.message ?: it.toString() }
    }

    IosSubPage(title = live.name, onBack = onBack, actions = {
        TextButton(
            text = stringResource(Res.string.network_refresh),
            onClick = { reload++ },
        )
    }) { padding, _, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            val current = channels
            when {
                error != null -> item(key = "iptv-error") {
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                        BasicComponent(
                            title = stringResource(Res.string.subscription_fetch_failed),
                            summary = error,
                            onClick = { reload++ },
                        )
                    }
                }

                current == null -> item(key = "iptv-loading") {
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                        BasicComponent(title = stringResource(Res.string.subscription_loading))
                    }
                }

                current.isEmpty() -> item(key = "iptv-empty") {
                    SubscriptionEmptyCard()
                }

                else -> iptvChannels(current, live, state, onOpenPlayer)
            }
        }
    }
}

private fun LazyListScope.iptvChannels(
    channels: List<LiveChannel>,
    live: VodLive,
    state: IosAppState,
    onOpenPlayer: () -> Unit,
) {
    val groups = channels.withIndex().groupBy { it.value.group }
    for ((group, indexed) in groups) {
        item(key = "iptv-group:$group") { SmallTitle(text = group) }
        items(indexed, key = { "iptv-channel:${it.index}" }) { entry ->
            val channel = entry.value
            if (channel.urls.isEmpty()) return@items
            val summary = if (channel.urls.size > 1) stringResource(Res.string.live_source, 1, channel.urls.size) else null
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                BasicComponent(
                    title = channel.name,
                    summary = summary,
                    onClick = {
                        val session = LiveSession(live.name, channels, entry.index)
                        val tracks = channels.mapIndexed { index, each ->
                            remoteIosTrack(each.urls.first(), each.name, true)
                                .copy(live = session.copy(index = index, sourceIndex = 0))
                        }
                        state.playQueue(tracks, entry.index)
                        onOpenPlayer()
                    },
                )
            }
        }
    }
}
