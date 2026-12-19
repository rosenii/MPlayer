package com.rosenii.player.ui.pages

import android.content.Context
import com.rosenii.player.ui.AppGlass
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.favoriteKey
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.network.NaturalNameComparator
import com.rosenii.player.network.NetworkBrowseSettings
import com.rosenii.player.network.RemoteEntry
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.RemoteMediaKind
import com.rosenii.player.network.CertFingerprint
import com.rosenii.player.network.RemoteProvider
import com.rosenii.player.network.ServerCertificate
import com.rosenii.player.network.isImage
import com.rosenii.player.network.mediaKind
import com.rosenii.player.ui.ImageThumb
import com.rosenii.player.ui.ViewerImage
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.FolderItem
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.PageViewMenu
import com.rosenii.player.ui.SortKey
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.VideoPlaylist
import com.rosenii.player.ui.remoteVideoPlaylist
import com.rosenii.player.ui.folderItems
import com.rosenii.player.ui.mediaItems
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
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
 * @param initialPath directory to open first (a favorite folder), relative to the source root
 * @param favorites / [onSetFavorite] the shared favorites; a long press on a folder or file opens the
 *   "Manage" dialog where it can be added or removed
 * @param onPlay called with the playable URL, a display title and the folder's videos as the player's playlist (null for audio)
 * @param certificateTrusted whether the user already trusted a certificate for this source, so a
 *   certificate failure now means the server's certificate changed
 * @param onTrustCertificate called with the SHA-256 fingerprint the user agreed to trust; the caller
 *   stores it and hands in a provider that uses it
 */
@Composable
fun RemoteBrowserScreen(
    title: String,
    sourceId: Long,
    provider: RemoteProvider,
    fileLayout: FileLayout,
    onBack: () -> Unit,
    onOpenFolder: (path: String) -> Unit,
    onPlay: (url: String, title: String, playlist: VideoPlaylist?) -> Unit,
    onPlayAudioQueue: ((queue: List<MediaEntry>, start: MediaEntry) -> Unit)? = null,
    onViewImages: (images: List<ViewerImage>, startIndex: Int) -> Unit = { _, _ -> },
    favorites: List<FavoriteItem>,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    privateKeys: Set<String>,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (sha256: String) -> Unit = {},
    /** Sort / list-or-grid choice of the top-bar menu, kept by the caller (shared by every folder of every source). */
    view: PageView = PageView.ByName,
    onViewChange: (PageView) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Path relative to the source root; "" is the root.
    val path = initialPath
    // Providers with opaque paths (Emby item ids) supply a display name; path-shaped ones fall back
    // to their last segment.
    var folderTitle by remember {
        mutableStateOf(if (path.isEmpty()) title else path.substringAfterLast('/').ifEmpty { title })
    }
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

    LaunchedEffect(provider, path, title) {
        folderTitle = if (path.isEmpty()) {
            title
        } else {
            provider.title(path)?.takeIf { it.isNotBlank() }
                ?: path.substringAfterLast('/').ifEmpty { title }
        }
    }

    // Certificate the user is being asked to trust, after a certificate failure.
    var pendingCertificate by remember { mutableStateOf<ServerCertificate?>(null) }
    var inspecting by remember { mutableStateOf(false) }
    val certificateReadFailed = stringResource(R.string.remote_cert_read_failed)
    val inspectCertificate: () -> Unit = inspect@{
        if (inspecting) return@inspect
        scope.launch {
            inspecting = true
            try {
                val certificate = provider.inspectCertificate()
                if (certificate != null) pendingCertificate = certificate
                else Toast.makeText(context, certificateReadFailed, Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, certificateReadFailed, Toast.LENGTH_SHORT).show()
            } finally {
                inspecting = false
            }
        }
    }

    val loading = loadState is RemoteLoadState.Loading
    val refresh: () -> Unit = {
        cache.remove(path)
        reload++
    }

    val lazyState = rememberLazyListState()

    // "Add": uploads local files into the folder being shown (providers that support it: WebDAV, OpenList).
    var uploading by remember { mutableStateOf(false) }
    // Shown under the top bar: the running upload's progress, then (after a failure) what failed and a retry button.
    var uploadStatus by remember { mutableStateOf<UploadStatus?>(null) }
    var uploadSent by remember { mutableLongStateOf(0L) }
    var uploadFailure by remember { mutableStateOf<UploadFailure?>(null) }
    var showAddMenu by remember { mutableStateOf(false) }
    val addAnchor = rememberGlassPopupAnchor()
    var showSortMenu by remember { mutableStateOf(false) }
    val sortAnchor = rememberGlassPopupAnchor()
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    val createFolder: (String) -> Unit = { rawName ->
        val name = rawName.trim().replace('/', '_')
        if (name.isNotEmpty()) {
            scope.launch {
                try {
                    provider.createFolder(path, name)
                    refresh()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val detail = if (e is RemoteException) {
                        context.getString(errorMessage(e.reason)) + (e.message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
                    } else {
                        e.message ?: e.javaClass.simpleName
                    }
                    Toast.makeText(context, context.getString(R.string.remote_new_folder_failed, detail), Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    val runUpload: (List<Uri>) -> Unit = run@{ uris ->
        if (uris.isEmpty() || uploading) return@run
        scope.launch {
            uploading = true
            uploadFailure = null
            lazyState.scrollToItem(0)
            var succeeded = 0
            val failedUris = ArrayList<Uri>()
            var firstError: String? = null
            try {
                uris.forEachIndexed { index, uri ->
                    uploadSent = 0L
                    uploadStatus = UploadStatus(index + 1, uris.size, "", 0L)
                    try {
                        val info = withContext(Dispatchers.IO) { queryUploadInfo(context, uri) }
                        uploadStatus = UploadStatus(index + 1, uris.size, info.name, info.sizeBytes)
                        provider.upload(path, info.name, info.mimeType, info.sizeBytes) {
                            // The request can be sent again (authentication, a redirect): progress starts over with each stream.
                            uploadSent = 0L
                            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
                            CountingInputStream(stream) { uploadSent = it }
                        }
                        succeeded++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failedUris += uri
                        if (firstError == null) {
                            firstError = if (e is RemoteException) {
                                context.getString(errorMessage(e.reason)) + (e.message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
                            } else {
                                e.message ?: e.javaClass.simpleName
                            }
                        }
                    }
                }
            } finally {
                uploading = false
                uploadStatus = null
            }
            if (succeeded > 0) refresh()
            if (failedUris.isEmpty()) {
                Toast.makeText(context, context.getString(R.string.remote_upload_done, succeeded), Toast.LENGTH_SHORT).show()
            } else {
                uploadFailure = UploadFailure(succeeded, failedUris, firstError.orEmpty())
            }
        }
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        runUpload(uris)
    }

    // What the user is asked to type after an OtpRequired / PasswordRequired failure (a two-factor code or a folder password).
    var pendingSecret by remember { mutableStateOf<RemoteException.Reason?>(null) }
    var secretInput by remember { mutableStateOf("") }
    val entries = (loadState as? RemoteLoadState.Loaded)?.entries.orEmpty()
    // The top-bar sort menu: names in natural order ("Episode 2" before "Episode 10"), or by modified time (newest first
    // unless ascending). "Default" is the name order with the direction inverted, as on the Music page.
    val sortEntries: (List<RemoteEntry>) -> List<RemoteEntry> = remember(view) {
        { list ->
            val byName = list.sortedWith(compareBy(NaturalNameComparator) { it.name })
            when (view.sort) {
                SortKey.Default -> if (view.ascending) byName.asReversed() else byName
                SortKey.Name -> if (view.ascending) byName else byName.asReversed()
                else -> byName.sortedBy { it.modifiedMs }.let { if (view.ascending) it else it.asReversed() }
            }
        }
    }
    // Folders and files moved into the private space are hidden here like everywhere else.
    val folders = remember(entries, privateKeys, sortEntries) {
        entries
            .filter { it.isDirectory && favoriteKey(FavoriteKind.RemoteFolder, sourceId, it.path) !in privateKeys }
            .let(sortEntries)
    }
    val files = remember(entries, privateKeys, sortEntries) {
        entries
            .filter { it.mediaKind != null && favoriteKey(FavoriteKind.RemoteFile, sourceId, it.path) !in privateKeys }
            .let(sortEntries)
    }
    // 隐藏非媒体文件 (the 网络源 tab's more menu) is on by default; off also lists the files that are neither video nor audio.
    val hideNonMedia = remember { NetworkBrowseSettings.hideNonMedia(context) }
    // Pictures are viewable, so 隐藏非媒体文件 does not hide them.
    val imageFiles = remember(entries, privateKeys, sortEntries) {
        entries
            .filter { it.isImage && favoriteKey(FavoriteKind.RemoteFile, sourceId, it.path) !in privateKeys }
            .let(sortEntries)
    }
    val otherFiles = remember(entries, privateKeys, hideNonMedia, sortEntries) {
        if (hideNonMedia) {
            emptyList()
        } else {
            entries
                .filter { !it.isDirectory && it.mediaKind == null && !it.isImage && favoriteKey(FavoriteKind.RemoteFile, sourceId, it.path) !in privateKeys }
                .let(sortEntries)
        }
    }
    val folderRows = remember(folders) { folders.map { FolderItem(key = it.path, name = it.name) } }
    // The shared media rows/cards take MediaEntry; remote files are mapped onto it.
    val mediaEntries = remember(files, folderTitle) {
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
                folderName = folderTitle,
                isVideo = file.mediaKind == RemoteMediaKind.Video,
            )
        }
    }
    val filesByKey = remember(files) { files.associateBy { it.url ?: it.path } }
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateFormat.getDateInstance(DateFormat.MEDIUM, locale) }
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
            // Audio opens the music player with the folder's other audio files queued (like local music);
            // `tappedUrl` is the resolved URL of the pressed file. Files whose URL needs a request are left out.
            val playAudio: (String) -> Unit = { tappedUrl ->
                val queue = files.mapIndexedNotNull { index, file ->
                    if (file.mediaKind != RemoteMediaKind.Audio) return@mapIndexedNotNull null
                    val url = if (file === remote) tappedUrl else provider.immediatePlaybackUrl(file) ?: file.url
                    url?.let { mediaEntries[index].copy(uri = it) }
                }
                val start = queue.firstOrNull { it.uri == tappedUrl }
                if (start != null && onPlayAudioQueue != null) {
                    onPlayAudioQueue(queue, start)
                } else {
                    onPlay(tappedUrl, entry.title, null)
                }
            }
            // Videos play with the folder's other videos offered as the player's playlist.
            val playlist = if (remote.mediaKind == RemoteMediaKind.Video) {
                remoteVideoPlaylist(provider, folderTitle, files, remote)
            } else {
                null
            }
            val isAudio = remote.mediaKind == RemoteMediaKind.Audio
            // Emby and similar sources already know the stream URL, so open the player from this row
            // right away (the card stays the active expansion source); otherwise resolve it first.
            val immediate = provider.immediatePlaybackUrl(remote)
            if (immediate != null) {
                if (isAudio) playAudio(immediate) else onPlay(immediate, entry.title, playlist)
            } else {
                scope.launch {
                    try {
                        val url = provider.playbackUrl(remote)
                        if (isAudio) playAudio(url) else onPlay(url, entry.title, playlist)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        com.rosenii.player.AppLog.playbackError("Could not play ${entry.title}", e)
                        Toast.makeText(context, playFailed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Opens the viewer on the folder's pictures at [file]; a picture whose address is unknown is left out.
    val openImage: (RemoteEntry) -> Unit = { file ->
        val shown = imageFiles.mapNotNull { image ->
            (provider.immediatePlaybackUrl(image) ?: image.url)?.let { ViewerImage(image.name, it) }
        }
        val tapped = (provider.immediatePlaybackUrl(file) ?: file.url)
        val index = shown.indexOfFirst { it.source == tapped }
        if (index >= 0) onViewImages(shown, index)
    }

    // Item whose "Manage" dialog is open (a folder or a media file of this source).
    var managing by remember { mutableStateOf<FavoriteItem?>(null) }
    val favoriteKeys = remember(favorites) { favorites.mapTo(HashSet()) { it.key } }
    val manageFolder: (FolderItem) -> Unit = { folder ->
        managing = FavoriteItem(
            kind = FavoriteKind.RemoteFolder,
            name = folder.name,
            target = folder.key,
            sourceId = sourceId,
        )
    }
    val manageFile: (MediaEntry) -> Unit = { entry ->
        val remote = filesByKey[entry.uri]
        if (remote != null) {
            managing = FavoriteItem(
                kind = FavoriteKind.RemoteFile,
                name = remote.name,
                target = remote.path,
                sourceId = sourceId,
                isVideo = remote.mediaKind == RemoteMediaKind.Video,
                thumbnailUri = remote.url ?: remote.path,
            )
        }
    }

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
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
                    title = folderTitle,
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
                    actions = {
                        GlassIconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.glassPopupAnchor(
                                anchor = sortAnchor,
                                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                floating = true,
                            ),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Sort1.toImageVector(),
                                contentDescription = stringResource(R.string.sort_title),
                                modifier = Modifier.size(28.dp).glassPopupAnchorContent(sortAnchor),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        if (provider.supportsUpload) {
                            GlassIconButton(
                                onClick = { if (!uploading) showAddMenu = true },
                                modifier = Modifier.glassPopupAnchor(
                                    anchor = addAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                    floating = true,
                                ),
                            ) {
                                if (uploading) {
                                    InfiniteProgressIndicator(
                                        color = MiuixTheme.colorScheme.onSurface,
                                        size = 22.dp,
                                        strokeWidth = 2.dp,
                                        orbitingDotSize = 2.5.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                                        contentDescription = stringResource(R.string.remote_upload_add),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .glassPopupAnchorContent(addAnchor),
                                    )
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                        }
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
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(lazyState, scrollBehavior, innerPadding) {
                        val progress = uploadStatus
                        val failure = uploadFailure
                        if (progress != null || failure != null) {
                            item(key = "upload-status") {
                                UploadBanner(
                                    status = progress,
                                    sent = uploadSent,
                                    failure = failure,
                                    onRetry = { failure?.let { runUpload(it.uris) } },
                                    onDismiss = { uploadFailure = null },
                                )
                            }
                        }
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
                                        summary = current.detail
                                            ?.takeIf { it.isNotBlank() && !current.reason.hasOwnAction() },
                                        endActions = {
                                            when (current.reason) {
                                                RemoteException.Reason.Certificate -> TextButton(
                                                    text = stringResource(R.string.remote_trust_certificate),
                                                    onClick = inspectCertificate,
                                                    enabled = !inspecting,
                                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                                )

                                                RemoteException.Reason.OtpRequired,
                                                RemoteException.Reason.PasswordRequired,
                                                -> TextButton(
                                                    text = stringResource(
                                                        if (current.reason == RemoteException.Reason.OtpRequired) {
                                                            R.string.remote_enter_code
                                                        } else {
                                                            R.string.remote_enter_password
                                                        },
                                                    ),
                                                    onClick = {
                                                        secretInput = ""
                                                        pendingSecret = current.reason
                                                    },
                                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                                )

                                                else -> TextButton(
                                                    text = stringResource(R.string.remote_retry),
                                                    onClick = refresh,
                                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                                )
                                            }
                                        },
                                    )
                                }
                            }

                            is RemoteLoadState.Loaded -> {
                                if (folderRows.isEmpty() && mediaEntries.isEmpty() && imageFiles.isEmpty() && otherFiles.isEmpty()) {
                                    item(key = "remote-empty") {
                                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                            BasicComponent(title = stringResource(R.string.library_empty_items))
                                        }
                                    }
                                }
                                if (folderRows.isNotEmpty()) {
                                    item(key = "folders-title") {
                                        SmallTitle(text = pluralStringResource(R.plurals.media_count_folders, folderRows.size, folderRows.size))
                                    }
                                    folderItems(
                                        folders = folderRows,
                                        layout = fileLayout,
                                        onClick = { folder -> onOpenFolder(folder.key) },
                                        onLongClick = manageFolder,
                                        sourceRoute = { folder -> Route.Remote(sourceId, folder.key) },
                                        sourceKey = { folder -> "remote-folder-${sourceId}-${folder.key}" },
                                    )
                                }
                                if (mediaEntries.isNotEmpty()) {
                                    item(key = "items-title") {
                                        SmallTitle(text = pluralStringResource(R.plurals.media_count_items, mediaEntries.size, mediaEntries.size))
                                    }
                                    mediaItems(
                                        entries = mediaEntries,
                                        layout = fileLayout,
                                        onClick = playEntry,
                                        onLongClick = manageFile,
                                        descriptionOf = describe,
                                        showPlayNext = false,
                                    )
                                }
                                if (imageFiles.isNotEmpty()) {
                                    item(key = "image-files-title") {
                                        SmallTitle(text = stringResource(R.string.browse_images))
                                    }
                                    items(imageFiles, key = { "image-file-${it.path}" }) { file ->
                                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                                            // The row's preview: the picture itself, fetched with the source's credentials.
                                            val thumbSource = provider.immediatePlaybackUrl(file) ?: file.url
                                            BasicComponent(
                                                title = file.name,
                                                summary = listOfNotNull(
                                                    file.sizeBytes.takeIf { it > 0L }?.let { Formatter.formatShortFileSize(context, it) },
                                                    file.modifiedMs.takeIf { it > 0L }?.let { dateFormat.format(Date(it)) },
                                                ).joinToString(" · ").ifEmpty { null },
                                                startAction = {
                                                    val shape = RoundedCornerShape(12.dp)
                                                    val frame = Modifier.padding(end = 16.dp).size(56.dp).clip(shape)
                                                    if (thumbSource != null) {
                                                        ImageThumb(source = thumbSource, modifier = frame)
                                                    } else {
                                                        Box(modifier = frame.background(MiuixTheme.colorScheme.secondaryContainer))
                                                    }
                                                },
                                                onClick = { openImage(file) },
                                            )
                                        }
                                    }
                                }
                                if (otherFiles.isNotEmpty()) {
                                    item(key = "other-files-title") {
                                        SmallTitle(text = stringResource(R.string.remote_other_files))
                                    }
                                    items(otherFiles, key = { "other-file-${it.path}" }) { file ->
                                        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                                            BasicComponent(
                                                title = file.name,
                                                summary = listOfNotNull(
                                                    file.sizeBytes.takeIf { it > 0L }?.let { Formatter.formatShortFileSize(context, it) },
                                                    file.modifiedMs.takeIf { it > 0L }?.let { dateFormat.format(Date(it)) },
                                                ).joinToString(" · ").ifEmpty { null },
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
        PageViewMenu(
            show = showSortMenu,
            onDismissRequest = { showSortMenu = false },
            anchor = sortAnchor,
            backdrop = backdrop,
            page = ViewPage.Remote,
            effectiveLayout = fileLayout,
            view = view,
            onViewChange = onViewChange,
        )
        val manageItem = managing
        ManageDialog(
            show = manageItem != null,
            onDismissRequest = { managing = null },
            backdrop = backdrop,
            name = manageItem?.name,
            favorite = manageItem != null && manageItem.key in favoriteKeys,
            onFavoriteChange = { checked ->
                if (manageItem != null) onSetFavorite(manageItem, checked)
            },
            privateSpace = manageItem != null && manageItem.key in privateKeys,
            onPrivateChange = { checked ->
                if (manageItem != null) onSetPrivate(manageItem, checked)
            },
        )
        val newFolderLabel = stringResource(R.string.remote_new_folder)
        val uploadLabel = stringResource(R.string.remote_upload_file)
        GlassIconDropdownMenu(
            visuals = AppGlass.popupVisuals(),
            show = showAddMenu,
            onDismissRequest = { showAddMenu = false },
            anchor = addAnchor,
            anchorContent = {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(26.dp),
                )
            },
            entries = listOf(
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = newFolderLabel,
                            onClick = {
                                showAddMenu = false
                                newFolderName = ""
                                showNewFolder = true
                            },
                        ),
                        DropdownItem(
                            text = uploadLabel,
                            onClick = {
                                showAddMenu = false
                                pickFiles.launch(arrayOf("*/*"))
                            },
                        ),
                    ),
                ),
            ),
            backdrop = backdrop,
            collapseOnSelection = true,
        )
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = showNewFolder,
            onDismissRequest = { showNewFolder = false },
            backdrop = backdrop,
            title = newFolderLabel,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = newFolderLabel,
                    singleLine = true,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButton(
                        onClick = { showNewFolder = false },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                    GlassDialogButton(
                        onClick = {
                            showNewFolder = false
                            createFolder(newFolderName)
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                        enabled = newFolderName.isNotBlank(),
                    ) {
                        Text(
                            text = stringResource(R.string.action_confirm),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }
        val certificate = pendingCertificate
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = certificate != null,
            onDismissRequest = { pendingCertificate = null },
            backdrop = backdrop,
            title = stringResource(R.string.remote_cert_title),
            summary = stringResource(
                if (certificateTrusted) R.string.remote_cert_changed_summary else R.string.remote_cert_summary,
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (certificate != null) {
                    CertificateField(stringResource(R.string.remote_cert_subject), certificate.subject)
                    if (!certificate.selfSigned) {
                        CertificateField(stringResource(R.string.remote_cert_issuer), certificate.issuer)
                    }
                    CertificateField(
                        stringResource(R.string.remote_cert_valid_until),
                        DateFormat.getDateInstance(DateFormat.MEDIUM, LocalConfiguration.current.locales[0]).format(Date(certificate.notAfterMs)),
                    )
                    CertificateField(
                        stringResource(R.string.remote_cert_fingerprint),
                        CertFingerprint.pretty(certificate.sha256),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButton(
                        onClick = { pendingCertificate = null },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                    GlassDialogButton(
                        onClick = {
                            val trusted = certificate?.sha256
                            pendingCertificate = null
                            if (trusted != null) onTrustCertificate(trusted)
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    ) {
                        Text(
                            text = stringResource(R.string.remote_cert_trust),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }
        val secretReason = pendingSecret
        val isOtp = secretReason == RemoteException.Reason.OtpRequired
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = secretReason != null,
            onDismissRequest = { pendingSecret = null },
            backdrop = backdrop,
            title = stringResource(if (isOtp) R.string.remote_otp_title else R.string.remote_folder_password_title),
            summary = stringResource(if (isOtp) R.string.remote_otp_summary else R.string.remote_folder_password_summary),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = secretInput,
                    // A two-factor code is digits only.
                    onValueChange = { secretInput = if (isOtp) it.filter(Char::isDigit).take(8) else it },
                    label = stringResource(if (isOtp) R.string.remote_otp_label else R.string.network_password),
                    singleLine = true,
                    maxLines = 1,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isOtp) KeyboardType.NumberPassword else KeyboardType.Password,
                    ),
                    visualTransformation = if (isOtp) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButton(
                        onClick = { pendingSecret = null },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                    GlassDialogButton(
                        onClick = {
                            val reason = pendingSecret
                            pendingSecret = null
                            if (reason != null && secretInput.isNotBlank()) {
                                provider.submitSecret(reason, secretInput, path)
                                secretInput = ""
                                refresh()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                        enabled = secretInput.isNotBlank(),
                    ) {
                        Text(
                            text = stringResource(R.string.action_confirm),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CertificateField(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
        Text(
            text = value,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
    }
}

/** Failures that have their own button on the error card, so the raw server message is not shown under them. */
private fun RemoteException.Reason.hasOwnAction(): Boolean =
    this == RemoteException.Reason.Certificate ||
        this == RemoteException.Reason.OtpRequired ||
        this == RemoteException.Reason.PasswordRequired

@StringRes
private fun errorMessage(reason: RemoteException.Reason): Int = when (reason) {
    RemoteException.Reason.InvalidAddress -> R.string.remote_error_invalid_address
    RemoteException.Reason.Unauthorized -> R.string.remote_error_unauthorized
    RemoteException.Reason.Forbidden -> R.string.remote_error_forbidden
    RemoteException.Reason.NotFound -> R.string.remote_error_not_found
    RemoteException.Reason.Network -> R.string.remote_error_network
    RemoteException.Reason.Server -> R.string.remote_error_server
    RemoteException.Reason.InvalidResponse -> R.string.remote_error_response
    RemoteException.Reason.Certificate -> R.string.remote_error_certificate
    RemoteException.Reason.OtpRequired -> R.string.remote_error_otp_required
    RemoteException.Reason.PasswordRequired -> R.string.remote_error_password_required
    RemoteException.Reason.Unsupported -> R.string.remote_error_unsupported
}

private class UploadInfo(val name: String, val mimeType: String?, val sizeBytes: Long)

/** File name, MIME type and exact byte length of a picked document (the length is counted when the provider hides it). */
private fun queryUploadInfo(context: Context, uri: Uri): UploadInfo {
    val resolver = context.contentResolver
    var name: String? = null
    var size = -1L
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
        }
    }
    val fileName = (name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file")
        .replace('/', '_').replace('\\', '_').ifBlank { "file" }
    if (size < 0L) {
        size = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
            }
            total
        } ?: throw IOException("Cannot open $uri")
    }
    val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
    return UploadInfo(fileName, mime, size)
}

/** The file being uploaded ([index] of [total], 1-based) and its exact [size]; [name] is empty until the file is looked up. */
private data class UploadStatus(val index: Int, val total: Int, val name: String, val size: Long)

/** What is left after an upload finished with errors: the files that failed (to send again), how many went through, and why the first failed. */
private data class UploadFailure(val succeeded: Int, val uris: List<Uri>, val error: String)

/** Counts the bytes read from [input] and reports the total, at most about every 128 KB (and when the stream closes). */
private class CountingInputStream(input: InputStream, private val onProgress: (Long) -> Unit) : FilterInputStream(input) {
    private var total = 0L
    private var reported = 0L

    private fun add(n: Int) {
        total += n
        if (total - reported >= 128 * 1024) {
            reported = total
            onProgress(total)
        }
    }

    override fun read(): Int = super.read().also { if (it >= 0) add(1) }

    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) add(it) }

    override fun close() {
        if (total != reported) onProgress(total)
        super.close()
    }
}

/** The card under the top bar: upload progress, or what failed with Retry / Cancel. */
@Composable
private fun UploadBanner(
    status: UploadStatus?,
    sent: Long,
    failure: UploadFailure?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            if (status != null) {
                val fraction = if (status.size > 0L) (sent.toFloat() / status.size).coerceIn(0f, 1f) else 0f
                Text(
                    text = stringResource(R.string.remote_upload_progress, status.index, status.total, status.name),
                    color = MiuixTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = fraction,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                if (status.size > 0L) {
                    Text(
                        text = "${Formatter.formatShortFileSize(context, sent.coerceAtMost(status.size))} / " +
                            "${Formatter.formatShortFileSize(context, status.size)} · ${(fraction * 100).toInt()}%",
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            } else if (failure != null) {
                Text(
                    text = if (failure.succeeded > 0) {
                        stringResource(R.string.remote_upload_partial, failure.succeeded, failure.uris.size, failure.error)
                    } else {
                        stringResource(R.string.remote_upload_failed, failure.error)
                    },
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.remote_retry),
                        onClick = onRetry,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}
