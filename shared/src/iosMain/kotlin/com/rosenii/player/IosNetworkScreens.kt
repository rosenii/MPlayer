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
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The Network tab: direct streams and the saved WebDAV / Emby / OpenList servers. */
@Composable
fun IosNetworkPage(
    state: IosAppState,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    onOpenSource: (IosNetworkSource) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    var showDirect by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<IosNetworkSource?>(null) }
    LaunchedEffect(deleteTarget) { /* keeps the confirmation in sync when the list changes */ }

    PageList(listState, scrollBehavior, contentPadding) {
        item(key = "network-direct") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp).padding(bottom = 12.dp)) {
                BasicComponent(
                    title = stringResource(Res.string.ios_direct_stream),
                    summary = stringResource(Res.string.browse_network_summary),
                    onClick = { showDirect = true },
                )
            }
        }
        item(key = "network-title") { SmallTitle(text = stringResource(Res.string.ios_server_sources)) }
        item(key = "network-add") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                BasicComponent(
                    title = stringResource(Res.string.ios_server_add),
                    summary = stringResource(Res.string.network_empty_summary),
                    onClick = { showAdd = true },
                )
            }
        }
        val sources = state.network.sources
        if (sources.isEmpty()) {
            item(key = "network-empty") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    BasicComponent(title = stringResource(Res.string.ios_server_none))
                }
            }
        } else {
            items(sources, key = { "source-${it.id}" }) { source ->
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                    BasicComponent(
                        title = source.name,
                        summary = source.type.label + " · " + source.address,
                        onClick = { onOpenSource(source) },
                        endActions = {
                            TextButton(
                                text = "⋯",
                                onClick = { deleteTarget = source },
                            )
                        },
                    )
                }
            }
        }
    }

    IosDirectUrlDialog(
        show = showDirect,
        backdrop = backdrop,
        onDismiss = { showDirect = false },
        onPlay = { url ->
            val name = url.substringBefore('?').substringAfterLast('/').ifBlank { "Stream" }
            val isAudio = LocalMediaTypes.isVideo(name) == false
            state.playStream(url, name, isVideo = !isAudio)
            onOpenPlayer()
        },
    )
    IosAddNetworkSourceDialog(
        show = showAdd,
        backdrop = backdrop,
        onDismiss = { showAdd = false },
        onCreate = { type, name, address, username, password, root ->
            val source = state.network.add(type, name, address, username, password, root)
            showAdd = false
            onOpenSource(source)
        },
    )
    val deleting = deleteTarget
    GlassDialog(
        material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
        show = deleting != null,
        onDismissRequest = { deleteTarget = null },
        backdrop = backdrop,
        title = stringResource(Res.string.network_delete_title),
        summary = stringResource(Res.string.network_delete_summary, deleting?.name ?: ""),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(onClick = { deleteTarget = null }, modifier = Modifier.weight(1f)) {
                Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = {
                    deleting?.let { state.network.remove(it.id) }
                    deleteTarget = null
                },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(text = stringResource(Res.string.media_delete), style = MiuixTheme.textStyles.button)
            }
        }
    }
}

@Composable
private fun IosDirectUrlDialog(
    show: Boolean,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onPlay: (String) -> Unit,
) {
    var url by remember(show) { mutableStateOf("") }
    var invalid by remember(show) { mutableStateOf(false) }
    GlassDialog(
        material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.browse_network_dialog),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = url,
                onValueChange = {
                    url = it
                    invalid = false
                },
                label = stringResource(Res.string.browse_network_url),
                singleLine = true,
                maxLines = 1,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            if (invalid) {
                Text(
                    text = stringResource(Res.string.browse_network_invalid),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        val clean = url.trim()
                        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
                            invalid = true
                        } else {
                            onDismiss()
                            onPlay(clean)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = url.isNotBlank(),
                ) {
                    Text(text = stringResource(Res.string.browse_network_play), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

@Composable
private fun IosAddNetworkSourceDialog(
    show: Boolean,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onCreate: (IosNetworkType, String, String, String, String, String) -> Unit,
) {
    val types = IosNetworkType.entries
    var typeIndex by remember(show) { mutableIntStateOf(0) }
    var name by remember(show) { mutableStateOf("") }
    var address by remember(show) { mutableStateOf("") }
    var username by remember(show) { mutableStateOf("") }
    var password by remember(show) { mutableStateOf("") }
    var root by remember(show) { mutableStateOf("/") }
    val type = types.getOrElse(typeIndex) { IosNetworkType.WebDav }
    GlassDialog(
        material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.ios_server_add),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Card {
                GlassDropdownPreference(
                    title = stringResource(Res.string.ios_network_type),
                    items = types.map { it.label },
                    selectedIndex = typeIndex,
                    onSelectedIndexChange = { typeIndex = it },
                    backdrop = backdrop,
                )
            }
            Spacer(Modifier.height(8.dp))
            TextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(Res.string.network_name),
                singleLine = true,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            TextField(
                value = address,
                onValueChange = { address = it },
                label = stringResource(Res.string.network_address),
                singleLine = true,
                maxLines = 1,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            if (type != IosNetworkType.Emby) {
                TextField(
                    value = root,
                    onValueChange = { root = it },
                    label = stringResource(Res.string.network_root),
                    singleLine = true,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            TextField(
                value = username,
                onValueChange = { username = it },
                label = stringResource(Res.string.network_username),
                singleLine = true,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            TextField(
                value = password,
                onValueChange = { password = it },
                label = stringResource(Res.string.network_password),
                singleLine = true,
                maxLines = 1,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            val hint = when (type) {
                IosNetworkType.WebDav -> null
                IosNetworkType.Emby -> stringResource(Res.string.network_hint_emby)
                IosNetworkType.OpenList -> stringResource(Res.string.network_hint_openlist)
            }
            if (hint != null) {
                Text(
                    text = hint,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = { onCreate(type, name, address, username, password, root) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = address.isNotBlank(),
                ) {
                    Text(text = stringResource(Res.string.network_save), style = MiuixTheme.textStyles.button)
                }
            }
        }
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
            val current = entries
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
                                            remoteIosTrack(it.url, it.name.substringBeforeLast('.', it.name), it.isVideo)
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
