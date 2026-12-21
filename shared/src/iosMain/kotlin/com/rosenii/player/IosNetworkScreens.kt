package com.rosenii.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.resources.*
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.rosenii.player.ui.pages.DirectUrlDialog
import com.rosenii.player.ui.pages.SharedNetworkPage
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.pages.hasHttpHost
import com.rosenii.player.ui.pages.subscriptionList
import com.rosenii.player.ui.pages.PluginSearch
import com.rosenii.player.ui.pages.pluginSearch
import com.rosenii.player.ui.pages.SubscriptionOverlays
import com.rosenii.player.library.pickSubscriptionFile
import androidx.compose.runtime.rememberCoroutineScope
import com.rosenii.player.ui.pages.NetworkAddMenu
import com.rosenii.player.ui.pages.NetworkMoreMenu
import com.rosenii.player.ui.pages.NetworkKey
import androidx.compose.foundation.layout.BoxScope
import com.rosenii.player.ui.pages.NetworkSourceEditor
import com.rosenii.player.ui.pages.NetworkSourceDialog
import com.rosenii.player.ui.pages.DeleteSourceDialog
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceType
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Platform bindings for shared source and subscription sections. */
@Composable
fun BoxScope.IosNetworkPage(
    moreAnchor: top.yukonga.miuix.kmp.glass.GlassPopupAnchor,
    addAnchor: top.yukonga.miuix.kmp.glass.GlassPopupAnchor,
    state: IosAppState,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    onOpenSource: (IosNetworkSource) -> Unit,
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
                    listNetworkDirectory(source, "")
                    true
                }
            }
        } finally {
            refreshing = false
        }
    }
    var deleteTarget by remember { mutableStateOf<IosNetworkSource?>(null) }
    val editor = remember { NetworkSourceEditor() }

    val subscriptionScope = rememberCoroutineScope()
    LaunchedEffect(model.tab, model.subTab, model.entries, model.refreshVersion, model.hideInvalid) {
        if (model.tab == 1 && model.subTab != 2 && (model.hideInvalid || model.refreshVersion > 0)) {
            model.probeSubscriptions(live = model.subTab == 1)
        }
    }
    LaunchedEffect(model.tab, model.subTab, model.cms.site, model.cms.detail) {
        listState.scrollToItem(0)
    }
    val search = remember(model.entries, model.tab, model.subTab) { PluginSearch(state.network.musicClient) }
    androidx.compose.runtime.DisposableEffect(search) { onDispose { search.clear() } }
    com.rosenii.player.ui.pages.SubscriptionChannels(model) { session ->
        val tracks = session.channels.mapIndexed { index, channel ->
            val live = session.copy(index = index, sourceIndex = if (index == session.index) session.sourceIndex else 0)
            remoteIosTrack(live.url ?: channel.urls.first(), channel.name, true).copy(live = live)
        }
        state.playQueue(tracks, session.index)
        onOpenPlayer()
    }
    SubscriptionOverlays(state.network.subscriptions, backdrop, subscriptionScope, ::pickSubscriptionFile)
    val columns = com.rosenii.player.ui.windowGridColumns()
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
            if (model.subTab == 2 && !model.selection.active) pluginSearch(model.entries, search, subscriptionScope) { url, entry ->
                state.playQueue(listOf(remoteIosTrack(url, entry.title, false, entry.artist)), 0)
                onOpenPlayer()
            }
            subscriptionList(model, subscriptionScope, state.layout.view(ViewPage.Network),
                state.layout.layoutFor(ViewPage.Network) == com.rosenii.player.ui.FileLayout.Grid, columns) { episodes, index ->
                state.playQueue(episodes.map { (name, url) -> remoteIosTrack(url, name, true) }, index)
                onOpenPlayer()
            }
    }
    NetworkMoreMenu(moreAnchor, backdrop, model.showMore, model.tab, model.selection.active,
        model.hideInvalid, model.groupSites, model.hideNonMedia, { model.showMore = false },
        { model.hideInvalid = !model.hideInvalid; model.persistView() },
        { model.groupSites = !model.groupSites; model.persistView() },
        { model.hideNonMedia = !model.hideNonMedia; model.persistView() },
        toggleSelectionMode = model.selection::toggleMode,
        allowSelect = model.tab == 0 || model.subTab != 0 || model.cms.site == null,
        refresh = {
            model.showMore = false
            if (model.tab == 0 || model.subTab != 2) model.refreshVersion++
            else model.entries.filter { it.enabled }.forEach { model.reload(subscriptionScope, it) }
        },
    )
    NetworkAddMenu(addAnchor, backdrop, model.chooseSource, NetworkSourceType.entries,
        onDismiss = { model.chooseSource = false }, onChoose = { model.chooseSource = false; editor.openConfig(it) })
    NetworkSourceDialog(editor, backdrop,
        onDelete = {
            deleteTarget = state.network.sources.firstOrNull { it.id == editor.editingId }
            editor.closeConfig()
        },
        onSave = {
            editor.draft()?.let { state.network.save(it, editor.editingId) }
            editor.closeConfig()
        },
    )
    DeleteSourceDialog(deleteTarget?.name, backdrop, { deleteTarget = null }) {
        deleteTarget?.let { state.network.remove(it.id) }
        deleteTarget = null
    }
}

/** Browses one network folder (WebDAV / Emby / OpenList). Folders push a new route; playable files build a stream queue. */
@Composable
fun IosRemoteBrowserScreen(
    state: IosAppState,
    source: IosNetworkSource,
    path: String,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    var entries by remember(source.id, path) { mutableStateOf<List<IosRemoteEntry>?>(null) }
    var error by remember(source.id, path) { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(source.id, path, reload) {
        entries = null
        error = null
        runCatching { listNetworkDirectory(source, path) }
            .onSuccess { entries = it }
            .onFailure { error = it.message ?: it.toString() }
    }
    IosSubPage(
        title = source.name,
        onBack = onBack,
        actions = {
            TextButton(text = stringResource(Res.string.network_refresh), onClick = { reload++ })
        },
    ) { padding, _, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            val current = entries?.filter { it.isDir || !state.network.subscriptions.hideNonMedia ||
                source.type == IosNetworkType.Emby || LocalMediaTypes.isVideo(it.name) != null }
            when {
                error != null -> {
                    item(key = "remote-error") {
                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                            BasicComponent(
                                title = stringResource(Res.string.remote_error_network),
                                summary = error,
                                onClick = { reload++ },
                            )
                        }
                    }
                }
                current == null -> {
                    item(key = "remote-loading") {
                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                            BasicComponent(title = stringResource(Res.string.network_refreshing))
                        }
                    }
                }
                current.isEmpty() -> {
                    item(key = "remote-empty") {
                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                            BasicComponent(title = stringResource(Res.string.ios_browse_empty))
                        }
                    }
                }
                else -> {
                    item(key = "remote-spacer") { Spacer(Modifier.height(12.dp)) }
                    val list = current
                    val playable = list.filter { !it.isDir && it.url.isNotEmpty() }
                    items(list, key = { it.path + "|" + it.name }) { entry ->
                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                            BasicComponent(
                                title = entry.name,
                                summary = if (entry.isDir) {
                                    stringResource(Res.string.browse_folders)
                                } else {
                                    (if (entry.isVideo) stringResource(Res.string.media_type_video) else stringResource(Res.string.media_type_music)) +
                                        (if (entry.sizeBytes > 0L) " · " + formatFileSize(entry.sizeBytes) else "")
                                },
                                onClick = {
                                    if (entry.isDir) {
                                        onOpenFolder(entry.path)
                                    } else {
                                        val index = playable.indexOf(entry).coerceAtLeast(0)
                                        val tracks = playable.map {
                                            val track = remoteIosTrack(it.url, it.name.substringBeforeLast('.', it.name), it.isVideo)
                                            if (source.type != IosNetworkType.Smb && source.type != IosNetworkType.Ftp) track else track.copy(lanItem = {
                                                LanBridge.provider?.playerItem(lanRequest(source, it.path, it.sizeBytes))
                                            })
                                        }
                                        state.playQueue(tracks, index)
                                        onOpenPlayer()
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
