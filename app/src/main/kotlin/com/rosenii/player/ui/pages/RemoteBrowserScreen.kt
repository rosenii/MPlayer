package com.rosenii.player.ui.pages

import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.favoriteKey
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.network.NaturalNameComparator
import com.rosenii.player.network.RemoteEntry
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.RemoteMediaKind
import com.rosenii.player.network.CertFingerprint
import com.rosenii.player.network.RemoteProvider
import com.rosenii.player.network.ServerCertificate
import com.rosenii.player.network.mediaKind
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.FolderItem
import com.rosenii.player.ui.FolderStack
import com.rosenii.player.ui.ManageDialog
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
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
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
 * @param initialPath directory to open first (a favorite folder), relative to the source root
 * @param favorites / [onSetFavorite] the shared favorites; a long press on a folder or file opens the
 *   "Manage" dialog where it can be added or removed
 * @param onPlay called with the playable URL and a display title
 * @param certificateTrusted whether the user already trusted a certificate for this source, so a
 *   certificate failure now means the server's certificate changed
 * @param onTrustCertificate called with the SHA-256 fingerprint the user agreed to trust; the caller
 *   stores it and hands in a provider that uses it
 */
/**
 * Network source browser. Each folder level is its own page: opening a folder grows it out of the tapped card
 * and going up shrinks it back ([FolderStack]). The first level is [initialPath] (a favorite folder opens
 * deeper); back at that level leaves the screen.
 */
@Composable
fun RemoteBrowserScreen(
    title: String,
    sourceId: Long,
    provider: RemoteProvider,
    fileLayout: FileLayout,
    onBack: () -> Unit,
    onPlay: (url: String, title: String) -> Unit,
    favorites: List<FavoriteItem>,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    privateKeys: Set<String>,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (sha256: String) -> Unit = {},
) {
    // Path relative to the source root; "" is the root.
    var path by rememberSaveable { mutableStateOf(initialPath) }
    // Directories already listed, so going back is instant. Refresh drops the current one.
    val cache = remember(provider) { HashMap<String, List<RemoteEntry>>() }
    // One level per folder below the first one: initialPath/a, initialPath/a/b, ...
    val levels = remember(path, initialPath) { remotePathLevels(initialPath, path) }
    FolderStack(stack = levels) { _, item, active ->
        RemoteBrowserPage(
                title = title,
                sourceId = sourceId,
                provider = provider,
                fileLayout = fileLayout,
                onBack = onBack,
                onPlay = onPlay,
                favorites = favorites,
                onSetFavorite = onSetFavorite,
                privateKeys = privateKeys,
                onSetPrivate = onSetPrivate,
                initialPath = initialPath,
                certificateTrusted = certificateTrusted,
                onTrustCertificate = onTrustCertificate,
                path = item ?: initialPath,
                onPathChange = { path = it },
                cache = cache,
                isBase = item == null,
                active = active,
        )
    }
}

/** The folders strictly below [base] on the way to [path], shallowest first. */
private fun remotePathLevels(base: String, path: String): List<String> {
    if (path.length <= base.length || !path.startsWith(base)) return emptyList()
    val levels = ArrayList<String>()
    var current = path
    while (current.length > base.length) {
        levels.add(0, current)
        current = current.substringBeforeLast('/', "")
    }
    return levels
}

@Composable
private fun RemoteBrowserPage(
    title: String,
    sourceId: Long,
    provider: RemoteProvider,
    fileLayout: FileLayout,
    onBack: () -> Unit,
    onPlay: (url: String, title: String) -> Unit,
    favorites: List<FavoriteItem>,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    privateKeys: Set<String>,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (sha256: String) -> Unit = {},
    path: String,
    onPathChange: (String) -> Unit,
    cache: HashMap<String, List<RemoteEntry>>,
    isBase: Boolean,
    active: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var reload by remember { mutableIntStateOf(0) }
    var loadState by remember { mutableStateOf<RemoteLoadState>(RemoteLoadState.Loading) }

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

    // What the user is asked to type after an OtpRequired / PasswordRequired failure (a two-factor code or a folder password).
    var pendingSecret by remember { mutableStateOf<RemoteException.Reason?>(null) }
    var secretInput by remember { mutableStateOf("") }
    val goUp: () -> Unit = { if (!isBase) onPathChange(path.substringBeforeLast('/', "")) else onBack() }
    // Only enabled below the source root; at the root the back gesture falls through to NavDisplay.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = !isBase && active,
        onBackCompleted = { onPathChange(path.substringBeforeLast('/', "")) },
    )

    val entries = (loadState as? RemoteLoadState.Loaded)?.entries.orEmpty()
    // Folders and files moved into the private space are hidden here like everywhere else.
    val folders = remember(entries, privateKeys) {
        entries
            .filter { it.isDirectory && favoriteKey(FavoriteKind.RemoteFolder, sourceId, it.path) !in privateKeys }
            .sortedWith(compareBy(NaturalNameComparator) { it.name })
    }
    val files = remember(entries, privateKeys) {
        entries
            .filter { it.mediaKind != null && favoriteKey(FavoriteKind.RemoteFile, sourceId, it.path) !in privateKeys }
            .sortedWith(compareBy(NaturalNameComparator) { it.name })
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
            Box(modifier = Modifier.fillMaxSize()) {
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
                                if (folderRows.isEmpty() && mediaEntries.isEmpty()) {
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
                                        onClick = { folder -> onPathChange(folder.key) },
                                        onLongClick = manageFolder,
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
                            }
                        }
                    }
                }
            }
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
            val certificate = pendingCertificate
            GlassDialog(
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
}
