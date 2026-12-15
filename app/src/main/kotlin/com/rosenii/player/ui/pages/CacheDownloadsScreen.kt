@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.rosenii.player.ui.pages

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.network.NetworkMusicCache
import com.rosenii.player.network.NetworkMusicCache.CachedSong
import com.rosenii.player.network.VideoDownloader
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Settings → Advanced → Cache and downloads. Like the favorites page it is a glass tab row under the top bar:
 * "Downloads" lists the network videos that are saved or being saved (tap plays, a failed one retries, long-press
 * deletes), "Cache" lists the network music in the song cache (tap replays it, long-press edits or deletes it).
 */
@Composable
fun CacheDownloadsScreen(
    onBack: () -> Unit,
    onPlayDownload: (uri: String, title: String) -> Unit,
    onPlayCached: (CachedSong) -> Unit,
    initialTab: Int = 0,
) {
    val context = LocalContext.current
    remember(context) { VideoDownloader.load(context) }
    var tabIndex by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    // ---- Downloads ---------------------------------------------------------------------------------
    val downloads = VideoDownloader.tasks
    var managingDownload by remember { mutableStateOf<VideoDownloader.Task?>(null) }

    // ---- Cache -------------------------------------------------------------------------------------
    var cacheRev by remember { mutableIntStateOf(0) }
    var cached by remember { mutableStateOf<List<CachedSong>?>(null) }
    LaunchedEffect(cacheRev) {
        cached = withContext(Dispatchers.IO) { runCatching { NetworkMusicCache.list(context) }.getOrDefault(emptyList()) }
    }
    val cacheOn = remember(cacheRev) { NetworkMusicCache.limitMb(context) > 0 }
    var managingSong by remember { mutableStateOf<CachedSong?>(null) }
    var editingSong by remember { mutableStateOf<CachedSong?>(null) }
    var editTitle by remember(editingSong) { mutableStateOf(editingSong?.title.orEmpty()) }
    var editArtist by remember(editingSong) { mutableStateOf(editingSong?.artist.orEmpty()) }
    val deletedLabel = stringResource(R.string.cd_deleted)

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.cache_downloads_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    bottomContent = {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = PageHorizontalPadding)
                                .padding(top = 6.dp, bottom = 12.dp),
                        ) {
                            GlassTabRow(
                                tabs = listOf(
                                    stringResource(R.string.cd_tab_downloads),
                                    stringResource(R.string.cd_tab_cache),
                                ),
                                selectedIndex = tabIndex,
                                onSelect = { tabIndex = it },
                                backdrop = backdrop,
                                surfaceAlpha = if (contentUnderTopBar.value) 1f else 0f,
                                height = GlassTabRowDefaults.NeutralHeight,
                                colors = GlassTabRowDefaults.neutralColors(),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        if (tabIndex == 0) {
                            item(key = "downloads-count") {
                                SmallTitle(text = pluralStringResource(R.plurals.media_count_items, downloads.size, downloads.size))
                            }
                            if (downloads.isEmpty()) {
                                item(key = "downloads-empty") { EmptyCard(stringResource(R.string.cd_downloads_empty)) }
                            } else {
                                items(downloads, key = { "dl-" + it.id }) { task ->
                                    DownloadRow(
                                        task = task,
                                        onClick = {
                                            when (task.state) {
                                                VideoDownloader.State.Done -> task.uri?.let { onPlayDownload(it, task.title) }
                                                VideoDownloader.State.Failed -> VideoDownloader.start(context, task.url, task.title)
                                                VideoDownloader.State.Downloading -> Unit
                                            }
                                        },
                                        onLongClick = { managingDownload = task },
                                    )
                                }
                            }
                        } else {
                            val songs = cached
                            item(key = "cache-count") {
                                SmallTitle(
                                    text = pluralStringResource(R.plurals.media_count_music, songs?.size ?: 0, songs?.size ?: 0),
                                )
                            }
                            if (!cacheOn) {
                                item(key = "cache-off") { EmptyCard(stringResource(R.string.cd_cache_off)) }
                            } else if (songs != null && songs.isEmpty()) {
                                item(key = "cache-empty") { EmptyCard(stringResource(R.string.cd_cache_empty)) }
                            } else if (songs != null) {
                                items(songs, key = { "c-" + it.key }) { song ->
                                    val size = Formatter.formatFileSize(context, song.bytes)
                                    val state = stringResource(if (song.fullyCached) R.string.cd_cache_full else R.string.cd_cache_partial)
                                    Card(
                                        modifier = Modifier
                                            .padding(horizontal = PageHorizontalPadding)
                                            .padding(bottom = 8.dp)
                                            .combinedClickable(
                                                onClick = { if (song.fullyCached && song.streamUrl != null) onPlayCached(song) },
                                                onLongClick = { managingSong = song },
                                            ),
                                    ) {
                                        BasicComponent(
                                            title = song.title,
                                            summary = listOf(song.artist, size, state).filter { it.isNotBlank() }.joinToString(" · "),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Downloads: long-press → delete (also cancels a running download).
        val dl = managingDownload
        GlassDialog(
            show = dl != null,
            onDismissRequest = { managingDownload = null },
            backdrop = backdrop,
            title = stringResource(R.string.manage_title),
            summary = dl?.title,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(onClick = { managingDownload = null }, modifier = Modifier.weight(1f)) {
                        Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            dl?.let { VideoDownloader.remove(context, it.id) }
                            managingDownload = null
                            Toast.makeText(context, deletedLabel, Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    ) {
                        Text(text = stringResource(R.string.cd_delete), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }

        // Cache: long-press → edit / delete.
        val song = managingSong
        GlassDialog(
            show = song != null,
            onDismissRequest = { managingSong = null },
            backdrop = backdrop,
            title = stringResource(R.string.manage_title),
            summary = song?.title,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(
                        onClick = {
                            editingSong = song
                            managingSong = null
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.cd_edit), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            val target = song
                            managingSong = null
                            if (target != null) {
                                cached = cached?.filterNot { it.key == target.key }
                                Thread {
                                    runCatching { NetworkMusicCache.remove(context, target.key) }
                                }.start()
                                Toast.makeText(context, deletedLabel, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    ) {
                        Text(text = stringResource(R.string.cd_delete), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }

        val editing = editingSong
        GlassDialog(
            show = editing != null,
            onDismissRequest = { editingSong = null },
            backdrop = backdrop,
            title = stringResource(R.string.cd_edit_title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                NetworkTextField(
                    label = stringResource(R.string.cd_field_title),
                    value = editTitle,
                    onValueChange = { editTitle = it },
                )
                NetworkTextField(
                    label = stringResource(R.string.cd_field_artist),
                    value = editArtist,
                    onValueChange = { editArtist = it },
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(onClick = { editingSong = null }, modifier = Modifier.weight(1f)) {
                        Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            val target = editing
                            val newTitle = editTitle.trim()
                            val newArtist = editArtist.trim()
                            editingSong = null
                            if (target != null && newTitle.isNotEmpty()) {
                                cached = cached?.map {
                                    if (it.key == target.key) it.copy(title = newTitle, artist = newArtist) else it
                                }
                                Thread {
                                    runCatching { NetworkMusicCache.updateInfo(context, target.key, newTitle, newArtist) }
                                }.start()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                        enabled = editTitle.isNotBlank(),
                    ) {
                        Text(text = stringResource(R.string.cd_save), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCard(text: String) {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        BasicComponent(title = text)
    }
}

@Composable
private fun DownloadRow(
    task: VideoDownloader.Task,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val size = if (task.totalBytes > 0L) Formatter.formatFileSize(context, task.totalBytes) else Formatter.formatFileSize(context, task.bytes)
    val summary = when (task.state) {
        VideoDownloader.State.Downloading ->
            if (task.progress < 0f) {
                stringResource(R.string.cd_download_waiting)
            } else {
                stringResource(R.string.cd_download_progress, (task.progress * 100).toInt(), size)
            }
        VideoDownloader.State.Done -> size
        VideoDownloader.State.Failed -> stringResource(R.string.cd_download_failed_tap)
    }
    Card(
        modifier = Modifier
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                BasicComponent(
                    title = task.title,
                    summary = summary,
                    modifier = Modifier.weight(1f),
                )
                if (task.state == VideoDownloader.State.Failed) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                        contentDescription = stringResource(R.string.share_download_retry),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(end = 16.dp).size(24.dp),
                    )
                }
            }
            if (task.state == VideoDownloader.State.Downloading) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 14.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MiuixTheme.colorScheme.secondaryContainer),
                ) {
                    if (task.progress >= 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(task.progress.coerceIn(0f, 1f))
                                .height(4.dp)
                                .background(MiuixTheme.colorScheme.primary),
                        )
                    }
                }
            }
        }
    }
}
