package com.rosenii.player.ui.pages

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.rosenii.player.R
import com.rosenii.player.network.CertFingerprint
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbyProvider
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.ServerCertificate
import com.rosenii.player.ui.EmbyImage
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.formatDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private sealed interface EmbyPage {
    data object Home : EmbyPage
    data class Library(val item: EmbyItem) : EmbyPage
    data class Detail(val item: EmbyItem) : EmbyPage
}

private val EMBY_LIBRARY_TYPES = setOf("CollectionFolder", "UserView")

private sealed interface EmbyLoad {
    data object Loading : EmbyLoad
    data class Failed(val reason: RemoteException.Reason, val detail: String?) : EmbyLoad
    data class HomeData(val home: EmbyHome) : EmbyLoad
    data class Children(val items: List<EmbyItem>) : EmbyLoad
    data class DetailData(val detail: EmbyDetail) : EmbyLoad
}

/**
 * Native Emby browsing: a home row of resumable titles and libraries, poster grids, and a detail page
 * with backdrop, overview and seasons/episodes. Artwork and metadata come from [EmbyProvider]; playback
 * still goes through the app's normal player page, so gestures, lyrics and page transitions are kept.
 */
@Composable
fun EmbyBrowseScreen(
    title: String,
    provider: EmbyProvider,
    sourceId: Long,
    onBack: () -> Unit,
    onOpenFolder: (itemId: String) -> Unit,
    onPlay: (itemId: String, url: String, title: String, startPositionMs: Long) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<EmbyPage>(EmbyPage.Home) }
    var openedInitialPath by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop()
    var reload by remember { mutableIntStateOf(0) }
    var load by remember(page) { mutableStateOf<EmbyLoad>(EmbyLoad.Loading) }
    var pendingCertificate by remember { mutableStateOf<ServerCertificate?>(null) }
    var inspecting by remember { mutableStateOf(false) }
    val certificateReadFailed = stringResource(R.string.remote_cert_read_failed)
    val inspectCertificate: () -> Unit = inspect@{
        if (inspecting) return@inspect
        scope.launch {
            inspecting = true
            try {
                val certificate = provider.inspectCertificate()
                if (certificate != null) {
                    pendingCertificate = certificate
                } else {
                    Toast.makeText(context, certificateReadFailed, Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, certificateReadFailed, Toast.LENGTH_SHORT).show()
            } finally {
                inspecting = false
            }
        }
    }

    // A favorite or a folder card opens on its own page; selecting a library card pushes another route.
    LaunchedEffect(provider, initialPath, reload) {
        if (initialPath.isBlank() || openedInitialPath) return@LaunchedEffect
        val id = initialPath.substringAfterLast('/')
        val detail = try {
            provider.detail(id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (detail != null) {
            openedInitialPath = true
            page = if (detail.item.type in EMBY_LIBRARY_TYPES) {
                EmbyPage.Library(detail.item)
            } else {
                EmbyPage.Detail(detail.item)
            }
        }
    }
    LaunchedEffect(provider, page, reload) {
        val current = page
        load = EmbyLoad.Loading
        load = try {
            when (current) {
                EmbyPage.Home -> EmbyLoad.HomeData(provider.home())
                is EmbyPage.Library -> EmbyLoad.Children(provider.children(current.item.id))
                is EmbyPage.Detail -> {
                    val detail = provider.detail(current.item.id)
                        ?: throw RemoteException(RemoteException.Reason.NotFound)
                    EmbyLoad.DetailData(detail)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            EmbyLoad.Failed(e.reason, e.message)
        } catch (e: Exception) {
            EmbyLoad.Failed(RemoteException.Reason.Server, e.message)
        }
    }
    LaunchedEffect(page) { listState.scrollToItem(0) }

    val playFailed = stringResource(R.string.remote_play_failed)
    val playItem: (EmbyItem) -> Unit = { item ->
        if (item.isPlayable) {
            val start = if (item.played) 0L else item.resumeMs
            val immediate = provider.immediatePlaybackUrl(item)
            if (immediate != null) {
                onPlay(item.id, immediate, item.displayTitle, start)
            } else {
                scope.launch {
                    try {
                        onPlay(item.id, provider.playbackUrl(item), item.displayTitle, start)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(context, playFailed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    val openFolder: (EmbyItem) -> Unit = { item -> onOpenFolder(item.id) }
    val goBack: () -> Unit = onBack

    val currentPage = page
    val pageTitle = when (currentPage) {
        EmbyPage.Home -> title
        is EmbyPage.Library -> currentPage.item.name
        is EmbyPage.Detail -> currentPage.item.displayTitle
    }
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val loading = load is EmbyLoad.Loading

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                topBar = {
                    GlassTopAppBar(
                        title = pageTitle,
                        isContentScrolled = contentUnderTopBar.value,
                        backdrop = backdrop,
                        scrollBehavior = scrollBehavior,
                        progressiveBlur = blurEnabled,
                        style = style,
                        navigationIcon = {
                            GlassIconButton(onClick = goBack) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                    contentDescription = stringResource(R.string.player_back),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        },
                        actions = {
                            GlassIconButton(onClick = { reload++ }) {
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
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    when (val current = load) {
                        EmbyLoad.Loading -> EmbyLoading(innerPadding)
                        is EmbyLoad.Failed -> EmbyError(
                            reason = current.reason,
                            detail = current.detail,
                            contentPadding = innerPadding,
                            onRetry = { reload++ },
                            onTrustCertificate = if (current.reason == RemoteException.Reason.Certificate) {
                                inspectCertificate
                            } else {
                                null
                            },
                            trustEnabled = !inspecting,
                        )

                        is EmbyLoad.HomeData -> EmbyHomeContent(
                            home = current.home,
                            provider = provider,
                            listState = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            sourceId = sourceId,
                            onOpenLibrary = openFolder,
                            onPlay = playItem,
                            onOpenDetail = openFolder,
                        )

                        is EmbyLoad.Children -> EmbyLibraryContent(
                            entries = current.items,
                            provider = provider,
                            sourceId = sourceId,
                            listState = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            onPlay = playItem,
                            onOpenDetail = openFolder,
                        )

                        is EmbyLoad.DetailData -> EmbyDetailContent(
                            detail = current.detail,
                            provider = provider,
                            sourceId = sourceId,
                            listState = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            onPlay = playItem,
                            onOpenDetail = openFolder,
                        )
                    }
                }
            }
        }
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
                Text(
                    text = stringResource(R.string.remote_cert_fingerprint),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
                Text(
                    text = CertFingerprint.pretty(certificate.sha256),
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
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
                    Text(text = stringResource(R.string.action_cancel))
                }
                GlassDialogButton(
                    onClick = {
                        val trusted = certificate
                        pendingCertificate = null
                        if (trusted != null) onTrustCertificate(trusted.sha256)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.remote_trust_certificate))
                }
            }
        }
    }
    }
}

@Composable
private fun EmbyHomeContent(
    home: EmbyHome,
    provider: EmbyProvider,
    sourceId: Long,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onOpenLibrary: (EmbyItem) -> Unit,
    onPlay: (EmbyItem) -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    PageList(
        state = listState,
        scrollBehavior = scrollBehavior,
        contentPadding = contentPadding,
    ) {
        if (home.resume.isNotEmpty()) {
            item(key = "emby-resume-title") {
                SmallTitle(text = stringResource(R.string.emby_continue_watching))
            }
            item(key = "emby-resume-row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(home.resume, key = { "resume-${it.id}" }) { item ->
                        EmbyResumeCard(
                            item = item,
                            provider = provider,
                            onClick = { onPlay(item) },
                            onLongClick = { onOpenDetail(item) },
                        )
                    }
                }
            }
        }

        item(key = "emby-libraries-title") {
            SmallTitle(text = stringResource(R.string.home_library))
        }
        if (home.libraries.isEmpty()) {
            item(key = "emby-libraries-empty") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    BasicComponent(title = stringResource(R.string.library_empty_items))
                }
            }
        } else {
            items(home.libraries.chunked(2), key = { row -> "libs-${row.joinToString("|") { it.id }}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { item ->
                        EmbyLibraryCard(
                            item = item,
                            provider = provider,
                            sourceId = sourceId,
                            onClick = { onOpenLibrary(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size < 2) Spacer(Modifier.weight(1f))
                }
            }
        }
        item(key = "emby-home-bottom") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun EmbyLibraryContent(
    entries: List<EmbyItem>,
    provider: EmbyProvider,
    sourceId: Long,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onPlay: (EmbyItem) -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    PageList(
        state = listState,
        scrollBehavior = scrollBehavior,
        contentPadding = contentPadding,
    ) {
        item(key = "emby-library-count") {
            SmallTitle(text = pluralStringResource(R.plurals.media_count_items, entries.size, entries.size))
        }
        if (entries.isEmpty()) {
            item(key = "emby-library-empty") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    BasicComponent(title = stringResource(R.string.library_empty_items))
                }
            }
        } else {
            items(entries.chunked(2), key = { row -> "posters-${row.joinToString("|") { it.id }}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { item ->
                        EmbyPosterCard(
                            item = item,
                            provider = provider,
                            sourceId = sourceId,
                            onClick = { if (item.isPlayable) onPlay(item) else onOpenDetail(item) },
                            onLongClick = { onOpenDetail(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size < 2) Spacer(Modifier.weight(1f))
                }
            }
        }
        item(key = "emby-library-bottom") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun EmbyDetailContent(
    detail: EmbyDetail,
    provider: EmbyProvider,
    sourceId: Long,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onPlay: (EmbyItem) -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    val item = detail.item
    val backdropUrl = provider.imageUrl(item, EmbyImageType.Backdrop, 1280)
        ?: provider.imageUrl(item, EmbyImageType.Primary, 1280)
    PageList(
        state = listState,
        scrollBehavior = scrollBehavior,
        contentPadding = contentPadding,
    ) {
        item(key = "emby-detail-hero") {
            Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
                EmbyImage(
                    provider = provider,
                    url = backdropUrl,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 0.dp,
                    contentScale = ContentScale.Crop,
                    iconSize = 56.dp,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.65f to Color.Black.copy(alpha = 0.35f),
                                1f to Color.Black.copy(alpha = 0.8f),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 14.dp),
                ) {
                    Text(
                        text = item.displayTitle,
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = embyMeta(item),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        item(key = "emby-detail-summary") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(top = 14.dp),
            ) {
                EmbyImage(
                    provider = provider,
                    url = provider.imageUrl(item, EmbyImageType.Primary, 320),
                    modifier = Modifier.width(104.dp).aspectRatio(2f / 3f),
                    cornerRadius = 12.dp,
                    iconSize = 32.dp,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.overview ?: item.seriesName.orEmpty(),
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        maxLines = 7,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.isPlayable) {
                        Spacer(Modifier.height(12.dp))
                        TextButton(
                            text = stringResource(R.string.player_play),
                            onClick = { onPlay(item) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = embyPlayerSource(item),
                        )
                    }
                }
            }
        }
        if (detail.children.isNotEmpty()) {
            items(detail.children, key = { "child-${it.id}" }) { child ->
                EmbyChildRow(
                    item = child,
                    provider = provider,
                    sourceId = sourceId,
                    onClick = { if (child.isPlayable) onPlay(child) else onOpenDetail(child) },
                )
            }
        }
        item(key = "emby-detail-bottom") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun EmbyLoading(contentPadding: PaddingValues) {
    Box(modifier = Modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.TopCenter) {
        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
            BasicComponent(
                title = stringResource(R.string.remote_loading),
                endActions = { InfiniteProgressIndicator() },
            )
        }
    }
}

@Composable
private fun EmbyError(
    reason: RemoteException.Reason,
    detail: String?,
    contentPadding: PaddingValues,
    onRetry: () -> Unit,
    onTrustCertificate: (() -> Unit)?,
    trustEnabled: Boolean,
) {
    Box(modifier = Modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.TopCenter) {
        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(embyErrorText(reason)),
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                detail?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onTrustCertificate != null) {
                        TextButton(
                            text = stringResource(R.string.remote_trust_certificate),
                            onClick = onTrustCertificate,
                            enabled = trustEnabled,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                    TextButton(
                        text = stringResource(R.string.remote_retry),
                        onClick = onRetry,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmbyResumeCard(
    item: EmbyItem,
    provider: EmbyProvider,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val progress = resumeFraction(item)
    Card(
        modifier = Modifier.width(220.dp).then(embyPlayerSource(item)),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            EmbyImage(
                provider = provider,
                url = provider.imageUrl(item, EmbyImageType.Backdrop, 720)
                    ?: provider.imageUrl(item, EmbyImageType.Primary, 720),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))),
                ),
            )
            if (progress != null) {
                LinearProgressIndicator(
                    progress = progress,
                    height = 2.dp,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 10.dp)
                    .padding(bottom = 10.dp),
            ) {
                Text(
                    text = item.displayTitle,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                item.seriesName?.let {
                    Text(
                        text = it,
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmbyLibraryCard(
    item: EmbyItem,
    provider: EmbyProvider,
    sourceId: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.then(embyCardSource(item, sourceId)), onClick = onClick) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                EmbyImage(
                    provider = provider,
                    url = provider.imageUrl(item, EmbyImageType.Primary, 640),
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                text = item.name,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun EmbyPosterCard(
    item: EmbyItem,
    provider: EmbyProvider,
    sourceId: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = resumeFraction(item)
    Card(
        modifier = modifier.then(embyCardSource(item, sourceId)),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                EmbyImage(
                    provider = provider,
                    url = provider.imageUrl(item, EmbyImageType.Primary, 420),
                    modifier = Modifier.fillMaxSize(),
                )
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = progress,
                        height = 2.dp,
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                    )
                }
            }
            Text(
                text = item.displayTitle,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = embyMeta(item),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmbyChildRow(
    item: EmbyItem,
    provider: EmbyProvider,
    sourceId: Long,
    onClick: () -> Unit,
) {
    val progress = resumeFraction(item)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp)
            .then(embyCardSource(item, sourceId)),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.width(54.dp).aspectRatio(2f / 3f)) {
                EmbyImage(
                    provider = provider,
                    url = provider.imageUrl(item, EmbyImageType.Primary, 220),
                    modifier = Modifier.fillMaxSize(),
                )
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = progress,
                        height = 2.dp,
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayTitle,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = embyMeta(item),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun embyCardSource(item: EmbyItem, sourceId: Long): Modifier = when {
    item.isPlayable -> embyPlayerSource(item)
    item.isFolder -> Modifier.navTransitionSource(
        route = Route.Remote(sourceId, item.id),
        cornerRadius = 16.dp,
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "emby-folder-${item.id}",
    )

    else -> Modifier
}

@Composable
private fun embyPlayerSource(item: EmbyItem): Modifier =
    if (item.isPlayable) {
        Modifier.navTransitionSource(
            route = Route.Player,
            cornerRadius = 16.dp,
            containerColor = MiuixTheme.colorScheme.surfaceContainer,
            sourceKey = "emby-${item.id}",
        )
    } else {
        Modifier
    }

private fun resumeFraction(item: EmbyItem): Float? {
    if (item.played || item.runtimeMs <= 0L || item.resumeMs <= 0L) return null
    return (item.resumeMs.toFloat() / item.runtimeMs).coerceIn(0f, 1f)
}

private fun embyMeta(item: EmbyItem): String {
    val parts = ArrayList<String>(4)
    item.seriesName?.takeIf { it.isNotBlank() && it != item.name }?.let(parts::add)
    if (item.productionYear > 0) parts += item.productionYear.toString()
    if (item.runtimeMs > 0L) parts += formatDuration(item.runtimeMs)
    item.officialRating?.takeIf { it.isNotBlank() }?.let(parts::add)
    return parts.joinToString(" · ").ifBlank { item.type }
}

private fun embyErrorText(reason: RemoteException.Reason): Int = when (reason) {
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
