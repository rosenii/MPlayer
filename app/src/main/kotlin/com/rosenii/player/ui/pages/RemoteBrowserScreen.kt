package com.rosenii.player.ui.pages

import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.network.NaturalNameComparator
import com.rosenii.player.network.RemoteEntry
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.RemoteMediaKind
import com.rosenii.player.network.RemoteProvider
import com.rosenii.player.network.mediaKind
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.FolderItem
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.folderItems
import com.rosenii.player.ui.mediaItems
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DateFormat
import java.util.Date

private sealed interface RemoteLoadState {
    data object Loading : RemoteLoadState
    data class Loaded(val entries: List<RemoteEntry>) : RemoteLoadState
    data class Failed(val reason: RemoteException.Reason, val detail: String?) : RemoteLoadState
}

/**
 * Full-screen browser for any [RemoteProvider] (WebDAV today; OpenList, SMB, FTP, Emby later).
 * It looks like Media > Folders: folders drill down one level at a time, media files use the same
 * rows/cards, and the list or grid layout follows the "content display style" setting. The page
 * knows nothing about protocols, so supporting a new source type only needs a new provider.
 *
 * @param title shown at the root of the source (normally the source name)
 * @param onPlay called with the playable URL and a display title
 */
@Composable
fun RemoteBrowserScreen(
    title: String,
    provider: RemoteProvider,
    fileLayout: FileLayout,
    onBack: () -> Unit,
    onPlay: (url: String, title: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Path relative to the source root; "" is the root.
    var path by rememberSaveable { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var loadState by remember { mutableStateOf<RemoteLoadState>(RemoteLoadState.Loading) }
    // Directories already listed, so going back is instant. Refresh drops the current one.
    val cache = remember(provider) { HashMap<String, List<RemoteEntry>>() }

    LaunchedEffect(provider, path, reload) {
        val cached = cache[path]
        if (cached != null) {
            loadState = RemoteLoadState.Loaded(cached)
            return@LaunchedEffect
        }
        loadState = RemoteLoadState.Loading
        loadState = try {
            val listed = provider.list(path)
            cache[path] = listed
            RemoteLoadState.Loaded(listed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            RemoteLoadState.Failed(e.reason, e.message)
        } catch (e: Exception) {
            RemoteLoadState.Failed(RemoteException.Reason.Server, e.message)
        }
    }

    val loading = loadState is RemoteLoadState.Loading
    val refresh: () -> Unit = {
        cache.remove(path)
        reload++
    }
    val goUp: () -> Unit = { if (path.isNotEmpty()) path = path.substringBeforeLast('/', "") else onBack() }
    BackHandler(onBack = goUp)

    val entries = (loadState as? RemoteLoadState.Loaded)?.entries.orEmpty()
    val folders = remember(entries) {
        entries.filter { it.isDirectory }.sortedWith(compareBy(NaturalNameComparator) { it.name })
    }
    val files = remember(entries) {
        entries.filter { it.mediaKind != null }.sortedWith(compareBy(NaturalNameComparator) { it.name })
    }
    val folderName = path.substringAfterLast('/').ifEmpty { title }
    val folderRows = remember(folders) { folders.map { FolderItem(key = it.path, name = it.name) } }
    // The shared media rows/cards take MediaEntry; remote files are mapped onto it.
    val mediaEntries = remember(files, folderName) {
        files.mapIndexed { index, file ->
            MediaEntry(
                id = index.toLong(),
                uri = file.url ?: file.path,
                fileName = file.name,
                title = file.name.substringBeforeLast('.', file.name),
                artist = null,
                album = null,
                durationMs = 0L,
                dateAddedMs = file.modifiedMs,
                sizeBytes = file.sizeBytes,
                mimeType = file.mimeType,
                folderPath = file.path.substringBeforeLast('/', ""),
                folderName = folderName,
                isVideo = file.mediaKind == RemoteMediaKind.Video,
            )
        }
    }
    val filesByKey = remember(files) { files.associateBy { it.url ?: it.path } }
    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val describe: (MediaEntry) -> String = remember(context, dateFormat) {
        { entry ->
            listOfNotNull(
                entry.sizeBytes.takeIf { it > 0L }?.let { Formatter.formatShortFileSize(context, it) },
                entry.dateAddedMs.takeIf { it > 0L }?.let { dateFormat.format(Date(it)) },
            ).joinToString(" · ")
        }
    }

    val playFailed = stringResource(R.string.remote_play_failed)
    val playEntry: (MediaEntry) -> Unit = { entry ->
        val remote = filesByKey[entry.uri]
        if (remote != null) {
            scope.launch {
                try {
                    onPlay(provider.playbackUrl(remote), entry.title)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, playFailed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val lazyState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(lazyState, scrollBehavior) {
        computedStateOf { lazyState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    LaunchedEffect(path) { lazyState.scrollToItem(0) }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = folderName,
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = goUp) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    actions = {
                        GlassIconButton(onClick = refresh) {
                            if (loading) {
                                InfiniteProgressIndicator(
                                    color = MiuixTheme.colorScheme.onSurface,
                                    size = 22.dp,
                                    strokeWidth = 2.dp,
                                    orbitingDotSize = 2.5.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                                    contentDescription = stringResource(R.string.network_refresh),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(lazyState, scrollBehavior, innerPadding) {
                        when (val current = loadState) {
                            RemoteLoadState.Loading -> item(key = "remote-loading") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(
                                        title = stringResource(R.string.remote_loading),
                                        endActions = { InfiniteProgressIndicator() },
                                    )
                                }
                            }

                            is RemoteLoadState.Failed -> item(key = "remote-error") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(
                                        title = stringResource(errorMessage(current.reason)),
                                        summary = current.detail?.takeIf { it.isNotBlank() },
                                        endActions = {
                                            TextButton(
                                                text = stringResource(R.string.remote_retry),
                                                onClick = refresh,
                                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                            )
                                        },
                                    )
                                }
                            }

                            is RemoteLoadState.Loaded -> {
                                if (folderRows.isEmpty() && mediaEntries.isEmpty()) {
                                    item(key = "remote-empty") {
                                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                            BasicComponent(title = stringResource(R.string.library_empty_items))
                                        }
                                    }
                                }
                                if (folderRows.isNotEmpty()) {
                                    item(key = "folders-title") {
                                        SmallTitle(text = stringResource(R.string.media_count_folders, folderRows.size))
                                    }
                                    folderItems(
                                        folders = folderRows,
                                        layout = fileLayout,
                                        onClick = { folder -> path = folder.key },
                                    )
                                }
                                if (mediaEntries.isNotEmpty()) {
                                    item(key = "items-title") {
                                        SmallTitle(text = stringResource(R.string.media_count_items, mediaEntries.size))
                                    }
                                    mediaItems(
                                        entries = mediaEntries,
                                        layout = fileLayout,
                                        onClick = playEntry,
                                        descriptionOf = describe,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@StringRes
private fun errorMessage(reason: RemoteException.Reason): Int = when (reason) {
    RemoteException.Reason.InvalidAddress -> R.string.remote_error_invalid_address
    RemoteException.Reason.Unauthorized -> R.string.remote_error_unauthorized
    RemoteException.Reason.Forbidden -> R.string.remote_error_forbidden
    RemoteException.Reason.NotFound -> R.string.remote_error_not_found
    RemoteException.Reason.Network -> R.string.remote_error_network
    RemoteException.Reason.Server -> R.string.remote_error_server
    RemoteException.Reason.InvalidResponse -> R.string.remote_error_response
}
