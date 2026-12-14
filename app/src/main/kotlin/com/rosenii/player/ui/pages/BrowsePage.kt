package com.rosenii.player.ui.pages

import android.net.Uri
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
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
    var streamUrl by remember { mutableStateOf("") }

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
        item(key = "media-title") { SmallTitle(text = stringResource(R.string.browse_media_library)) }
        item(key = "media") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                if (!hasMediaPermission) {
                    BasicComponent(
                        title = stringResource(R.string.media_permission_title),
                        summary = stringResource(R.string.media_permission_summary),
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
                                text = stringResource(R.string.media_permission_grant),
                                onClick = onRequestPermission,
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        },
                        onClick = onRequestPermission,
                    )
                } else {
                    LibraryArrow(
                        title = stringResource(R.string.browse_videos),
                        summary = pluralStringResource(R.plurals.media_count_videos, library.videos.size, library.videos.size),
                        icon = MiuixIcons.Symbol.Video,
                        onClick = { onOpenLibrary(LibraryKind.Videos) },
                    )
                    LibraryArrow(
                        title = stringResource(R.string.browse_music),
                        summary = pluralStringResource(R.plurals.media_count_music, library.music.size, library.music.size),
                        icon = MiuixIcons.Symbol.Music1,
                        onClick = { onOpenLibrary(LibraryKind.Music) },
                    )
                    LibraryArrow(
                        title = stringResource(R.string.browse_folders),
                        summary = pluralStringResource(R.plurals.media_count_folders, library.folders.size, library.folders.size),
                        icon = MiuixIcons.Symbol.Folder,
                        onClick = { onOpenLibrary(LibraryKind.Folders) },
                    )
                    LibraryArrow(
                        title = stringResource(R.string.browse_images),
                        summary = stringResource(R.string.images_count, library.images.size),
                        icon = MiuixIcons.Symbol.File,
                        onClick = onOpenImages,
                    )
                    LibraryArrow(
                        title = stringResource(R.string.browse_rescan),
                        summary = stringResource(R.string.browse_rescan_summary),
                        icon = MiuixIcons.Symbol.Refresh,
                        onClick = onRefreshLibrary,
                        trailing = {
                            if (libraryLoading) InfiniteProgressIndicator()
                        },
                    )
                }
            }
        }

        item(key = "sources-title") { SmallTitle(text = stringResource(R.string.browse_sources)) }
        item(key = "sources") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                ArrowPreference(
                    title = stringResource(R.string.browse_open_file),
                    summary = stringResource(R.string.browse_open_file_summary),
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
                    title = stringResource(R.string.browse_network),
                    summary = stringResource(R.string.browse_network_summary),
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
                if (pullProgress >= 1f) R.string.home_pull_release else R.string.home_pull_keep,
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

    val trimmedUrl = streamUrl.trim()
    val urlValid = (trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) &&
        Uri.parse(trimmedUrl).host?.isNotBlank() == true
    OverlayDialog(
        title = stringResource(R.string.browse_network_dialog),
        show = showNetworkDialog,
        onDismissRequest = { showNetworkDialog = false },
    ) {
        TextField(
            value = streamUrl,
            onValueChange = { streamUrl = it },
            label = stringResource(R.string.browse_network_url),
            singleLine = true,
            maxLines = 1,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            modifier = Modifier.padding(bottom = 8.dp),
        )
        if (streamUrl.isNotBlank() && !urlValid) {
            Text(
                text = stringResource(R.string.browse_network_invalid),
                color = MiuixTheme.colorScheme.error,
                style = MiuixTheme.textStyles.body2,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
        }
        Row(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = { showNetworkDialog = false },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.browse_network_play),
                onClick = {
                    onPlayStream(trimmedUrl)
                    showNetworkDialog = false
                    streamUrl = ""
                },
                enabled = urlValid,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.weight(1f),
            )
        }
    }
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
