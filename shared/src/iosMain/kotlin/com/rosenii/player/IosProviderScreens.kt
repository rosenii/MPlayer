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

/** One Emby title's detail page: metadata, resume progress, Play and its seasons / episodes. */
@Composable
fun IosEmbyDetailScreen(
    state: IosAppState,
    source: IosNetworkSource,
    itemId: String,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    var detail by remember(itemId) { mutableStateOf<IosEmbyDetail?>(null) }
    var children by remember(itemId) { mutableStateOf<List<IosRemoteEntry>?>(null) }
    var error by remember(itemId) { mutableStateOf<String?>(null) }
    var reload by remember(itemId) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(source.id, itemId, reload) {
        detail = null
        children = null
        error = null
        runCatching {
            val loaded = embyDetail(source, itemId) ?: error("Emby detail unavailable")
            val kids = if (loaded.type == "Series" || loaded.type == "Season") {
                runCatching { listNetworkDirectory(source, itemId) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            loaded to kids
        }.onSuccess {
            detail = it.first
            children = it.second
        }.onFailure {
            error = it.message ?: it.toString()
        }
    }
    fun play(entry: IosRemoteEntry, queue: List<IosRemoteEntry>) {
        val playable = queue.filter { !it.isDir && it.url.isNotEmpty() }
        if (playable.isEmpty() || playable.none { it.path == entry.path && it.url == entry.url }) return
        val index = playable.indexOfFirst { it.path == entry.path && it.url == entry.url }.coerceAtLeast(0)
        scope.launch {
            val markers = runCatching { embySkipMarkers(source, entry.path) }.getOrNull()
            val tracks = playable.map { item ->
                var track = remoteIosTrack(item.url, item.name.substringBeforeLast('.', item.name), item.isVideo)
                    .copy(embySourceId = source.id, embyItemId = item.path)
                if (item.path == entry.path && markers != null) {
                    track = track.copy(
                        skipIntroStartMs = markers.introStartMs,
                        skipIntroEndMs = markers.introEndMs,
                        creditsStartMs = markers.creditsStartMs,
                    )
                }
                track
            }
            state.playQueue(tracks, index, startMs = entry.resumePositionMs)
            onOpenPlayer()
        }
    }
    IosSubPage(
        title = detail?.name ?: source.name,
        onBack = onBack,
        actions = {
            TextButton(text = stringResource(Res.string.network_refresh), onClick = { reload++ })
        },
    ) { padding, _, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            when {
                error != null -> item(key = "emby-detail-error") {
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                        BasicComponent(
                            title = stringResource(Res.string.remote_error_network),
                            summary = error,
                            onClick = { reload++ },
                        )
                    }
                }

                detail == null -> item(key = "emby-detail-loading") {
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                        BasicComponent(title = stringResource(Res.string.network_refreshing))
                    }
                }

                else -> {
                    val loaded = detail ?: return@PageList
                    item(key = "emby-detail-header") {
                        Card(
                            modifier = Modifier.padding(horizontal = PageHorizontalPadding)
                                .padding(top = 12.dp, bottom = 12.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = loaded.name,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                                )
                                val meta = listOfNotNull(
                                    loaded.typeLabel,
                                    loaded.seriesName,
                                    loaded.seasonName,
                                    loaded.episodeLabel,
                                    loaded.year?.toString(),
                                    loaded.runtimeMs.takeIf { it > 0L }?.let(::formatDuration),
                                    loaded.genres.joinToString(" / ").takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                    )
                                }
                                if (loaded.positionMs > 0L || loaded.playedPercentage > 0.0) {
                                    val progress = buildString {
                                        append(stringResource(Res.string.emby_continue_watching))
                                        if (loaded.playedPercentage > 0.0) append(" · ${loaded.playedPercentage.toInt()}%")
                                        if (loaded.runtimeMs > 0L) {
                                            append(" · ${formatDuration(loaded.positionMs)} / ${formatDuration(loaded.runtimeMs)}")
                                        }
                                    }
                                    Text(
                                        text = progress,
                                        color = MiuixTheme.colorScheme.primary,
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                    )
                                }
                                loaded.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                                    Text(
                                        text = overview,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        fontSize = MiuixTheme.textStyles.body1.fontSize,
                                    )
                                }
                                if (loaded.playable) {
                                    val primary = IosRemoteEntry(
                                        name = loaded.name,
                                        path = loaded.id,
                                        isDir = false,
                                        url = loaded.playUrl,
                                        isVideo = !loaded.isAudio,
                                        resumePositionMs = loaded.positionMs,
                                    )
                                    TextButton(
                                        text = stringResource(Res.string.player_play),
                                        onClick = { play(primary, listOf(primary)) },
                                    )
                                }
                            }
                        }
                    }
                    val childList = children.orEmpty()
                    if (childList.isNotEmpty()) {
                        item(key = "emby-detail-children-title") {
                            SmallTitle(text = stringResource(Res.string.media_type_video))
                        }
                        items(childList, key = { it.path + "|" + it.name }) { entry ->
                            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                                BasicComponent(
                                    title = entry.name,
                                    summary = entry.summary,
                                    onClick = {
                                        if (entry.isDir) {
                                            onOpenFolder(entry.path)
                                        } else {
                                            play(entry, childList)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
