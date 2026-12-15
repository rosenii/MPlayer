package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.Playlist
import com.rosenii.player.library.hasQualityBadge
import com.rosenii.player.ui.MediaRowCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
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
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One playlist: its cover and size on top, then its songs in list order. Tapping a song plays the playlist from it
 * (the songs after it become the queue, exactly like the Music tab of "My favorites"); long-pressing offers taking the
 * song out of the playlist. The top bar's More menu renames or deletes the playlist.
 */
@Composable
fun PlaylistDetailScreen(
    playlist: Playlist?,
    library: MediaLibrary,
    onBack: () -> Unit,
    onPlay: (List<FavoriteItem>, FavoriteItem) -> Unit,
    onRemoveSong: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
) {
    // The playlist is gone from the store the moment it is deleted, while the page is still sliding away.
    val last = remember { arrayOfNulls<Playlist>(1) }
    if (playlist != null) last[0] = playlist
    val shown = playlist ?: last[0] ?: return

    var showMoreMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<FavoriteItem?>(null) }
    val moreAnchor = rememberGlassPopupAnchor()

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        derivedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val songs = shown.songs

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = shown.name,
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
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.glassPopupAnchor(
                                anchor = moreAnchor,
                                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                floating = true,
                            ),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.More.toImageVector(),
                                contentDescription = stringResource(R.string.network_more),
                                modifier = Modifier.size(28.dp).glassPopupAnchorContent(moreAnchor),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                )
            },
        ) { scaffoldPadding ->
            val innerPadding = PaddingValues(
                top = scaffoldPadding.calculateTopPadding(),
                bottom = scaffoldPadding.calculateBottomPadding(),
            )
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "playlist-header") {
                            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 6.dp, bottom = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PlaylistCover(playlist = shown, modifier = Modifier.size(88.dp), cornerRadius = 12.dp)
                                    Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                                        Text(
                                            text = shown.name,
                                            color = MiuixTheme.colorScheme.onBackground,
                                            fontSize = MiuixTheme.textStyles.title4.fontSize,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = pluralStringResource(R.plurals.media_count_music, songs.size, songs.size),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "playlist-songs-title") {
                            SmallTitle(text = stringResource(R.string.playlists_songs))
                        }
                        if (songs.isEmpty()) {
                            item(key = "playlist-empty") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(
                                        title = stringResource(R.string.playlists_songs_empty),
                                        summary = stringResource(R.string.playlists_songs_empty_summary),
                                    )
                                }
                            }
                        } else {
                            items(songs, key = { it.key }) { item ->
                                val favorite = resolveFavorite(item, library)
                                val media = favorite.media
                                if (media != null) {
                                    MediaRowCard(
                                        entry = media,
                                        onClick = { onPlay(songs, item) },
                                        onLongClick = { removing = item },
                                        description = favorite.description,
                                        artwork = favoriteArtwork(item),
                                        // "Play next" queues a local file; a streamed song is resolved only when it is played.
                                        showPlayNext = item.kind == FavoriteKind.LocalMedia,
                                        showQualityBadge = item.kind.hasQualityBadge,
                                        sourceRoute = favoriteMediaRoute(item),
                                        sourceKey = favoriteMediaKey("playlist", item, media),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        GlassIconDropdownMenu(
            show = showMoreMenu,
            onDismissRequest = { showMoreMenu = false },
            anchor = moreAnchor,
            anchorContent = {
                Icon(
                    imageVector = MiuixIcons.Symbol.More.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(26.dp),
                )
            },
            entries = listOf(
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = stringResource(R.string.playlists_rename),
                            onClick = {
                                showMoreMenu = false
                                renaming = true
                            },
                        ),
                        DropdownItem(
                            text = stringResource(R.string.playlists_delete),
                            onClick = {
                                showMoreMenu = false
                                confirmDelete = true
                            },
                        ),
                    ),
                ),
            ),
            backdrop = backdrop,
            collapseOnSelection = true,
        )

        PlaylistNameDialog(
            show = renaming,
            title = stringResource(R.string.playlists_rename),
            initialName = shown.name,
            confirmLabel = stringResource(R.string.action_save),
            backdrop = backdrop,
            onDismiss = { renaming = false },
            onConfirm = { name ->
                renaming = false
                onRename(name)
            },
        )

        GlassDialog(
            show = confirmDelete,
            onDismissRequest = { confirmDelete = false },
            backdrop = backdrop,
            title = stringResource(R.string.playlists_delete),
            summary = stringResource(R.string.playlists_delete_summary, shown.name),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { confirmDelete = false }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(R.string.playlists_delete), style = MiuixTheme.textStyles.button)
                }
            }
        }

        val removeItem = removing
        GlassDialog(
            show = removeItem != null,
            onDismissRequest = { removing = null },
            backdrop = backdrop,
            title = stringResource(R.string.playlists_remove_song_title),
            summary = stringResource(R.string.playlists_remove_song_summary, removeItem?.name.orEmpty()),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { removing = null }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        if (removeItem != null) onRemoveSong(removeItem.key)
                        removing = null
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(text = stringResource(R.string.playlists_remove_song), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
