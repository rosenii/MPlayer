package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.pluralStringResource
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Video
import top.yukonga.miuix.kmp.icon.symbol.Wlan
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun BrowsePage(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    library: MediaLibrary,
    libraryLoading: Boolean,
    hasMediaPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onOpenLibrary: (LibraryKind) -> Unit,
    onOpenImages: () -> Unit = {},
    onOpenFile: () -> Unit,
    onPlayStream: (String) -> Unit,
    onPullDown: (() -> Unit)? = null,
) {
    var showNetworkDialog by remember { mutableStateOf(false) }

    var pullProgress by remember { mutableFloatStateOf(0f) }
    Box(modifier = Modifier.fillMaxSize()) {
    PageList(
        state = state,
        scrollBehavior = scrollBehavior,
        contentPadding = contentPadding,
        onPullDown = onPullDown,
        // Same deliberate long pull as Home: the hint shows first, verification starts on release.
        pullDownThreshold = 150.dp,
        pullDownResistance = 0.6f,
        onPullProgress = { pullProgress = it },
    ) {
        item(key = "media-title") { SmallTitle(text = stringResource(Res.string.browse_media_library)) }
        item(key = "media") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                if (!hasMediaPermission) {
                    BasicComponent(
                        title = stringResource(Res.string.media_permission_title),
                        summary = stringResource(Res.string.media_permission_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Folder.toImageVector(),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        endActions = {
                            TextButton(
                                text = stringResource(Res.string.media_permission_grant),
                                onClick = onRequestPermission,
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        },
                        onClick = onRequestPermission,
                    )
                } else {
                    LibraryArrow(
                        title = stringResource(Res.string.browse_videos),
                        summary = pluralStringResource(Res.plurals.media_count_videos, library.videos.size, library.videos.size),
                        icon = MiuixIcons.Symbol.Video,
                        onClick = { onOpenLibrary(LibraryKind.Videos) },
                    )
                    LibraryArrow(
                        title = stringResource(Res.string.browse_music),
                        summary = pluralStringResource(Res.plurals.media_count_music, library.music.size, library.music.size),
                        icon = MiuixIcons.Symbol.Music1,
                        onClick = { onOpenLibrary(LibraryKind.Music) },
                    )
                    LibraryArrow(
                        title = stringResource(Res.string.browse_folders),
                        summary = pluralStringResource(Res.plurals.media_count_folders, library.folders.size, library.folders.size),
                        icon = MiuixIcons.Symbol.Folder,
                        onClick = { onOpenLibrary(LibraryKind.Folders) },
                    )
                    LibraryArrow(
                        title = stringResource(Res.string.browse_images),
                        summary = stringResource(Res.string.images_count, library.images.size),
                        icon = MiuixIcons.Symbol.File,
                        onClick = onOpenImages,
                    )
                    LibraryArrow(
                        title = stringResource(Res.string.browse_rescan),
                        summary = stringResource(Res.string.browse_rescan_summary),
                        icon = MiuixIcons.Symbol.Refresh,
                        onClick = onRefreshLibrary,
                        trailing = {
                            if (libraryLoading) InfiniteProgressIndicator()
                        },
                    )
                }
            }
        }

        item(key = "sources-title") { SmallTitle(text = stringResource(Res.string.browse_sources)) }
        item(key = "sources") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                ArrowPreference(
                    title = stringResource(Res.string.browse_open_file),
                    summary = stringResource(Res.string.browse_open_file_summary),
                    startAction = {
                        Icon(
                            imageVector = MiuixIcons.Symbol.File.toImageVector(),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(end = 16.dp),
                        )
                    },
                    onClick = onOpenFile,
                )
                ArrowPreference(
                    title = stringResource(Res.string.browse_network),
                    summary = stringResource(Res.string.browse_network_summary),
                    startAction = {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Wlan.toImageVector(),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(end = 16.dp),
                        )
                    },
                    onClick = { showNetworkDialog = true },
                )
            }
        }
    }
    if (onPullDown != null && pullProgress > 0.3f) {
        Text(
            text = stringResource(
                if (pullProgress >= 1f) Res.string.home_pull_release else Res.string.home_pull_keep,
            ),
            color = MiuixTheme.colorScheme.primary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = contentPadding.calculateTopPadding() + 12.dp)
                .alpha(((pullProgress - 0.3f) / 0.5f).coerceIn(0f, 1f)),
        )
    }
    }

    DirectUrlDialog(
        show = showNetworkDialog,
        hasHost = ::hasHttpHost,
        onDismiss = { showNetworkDialog = false },
        onPlay = onPlayStream,
    )
}

@Composable
private fun LibraryArrow(
    title: String,
    summary: String,
    icon: VariableSymbol,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    ArrowPreference(
        title = title,
        summary = summary,
        startAction = {
            Icon(
                imageVector = icon.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onBackground,
                modifier = Modifier.padding(end = 16.dp),
            )
        },
        endActions = {
            if (trailing != null) trailing()
        },
        onClick = onClick,
    )
}
