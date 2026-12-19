package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.Playlist
import com.rosenii.player.library.hasQualityBadge
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.ui.DiscoverBarSearch
import com.rosenii.player.ui.DiscoverFloatingBar
import com.rosenii.player.ui.MediaRowCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.PlaylistAddSheet
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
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
 * One playlist, laid out like a Discover list: the centred cover header on top, then its songs in list order. Tapping a song plays the playlist from it
 * (the songs after it become the queue, exactly like the Music tab of "My favorites"); long-pressing offers taking the
 * song out of the playlist. The top bar's More menu renames or deletes the playlist.
 */
@Composable
fun PlaylistDetailScreen(
    playlist: Playlist?,
    library: MediaLibrary,
    onBack: () -> Unit,
    onPlay: (List<FavoriteItem>, FavoriteItem) -> Unit,
    /** The "+" under the cover: a new play queue of these songs, without leaving the page. */
    onNewQueue: (List<FavoriteItem>) -> Unit,
    /** The "+" of a music source's song; local songs use the app's own play-next action. */
    onPlayNext: (FavoriteItem) -> Unit,
    onRemoveSong: (String) -> Unit,
    /** The favorite items the 导入 sheet's 收藏 tab offers. */
    favorites: List<FavoriteItem>,
    /** The songs picked in the 导入 sheet; the caller adds the ones the playlist does not hold yet. */
    onAddSongs: (List<FavoriteItem>) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
) {
    // The playlist is gone from the store the moment it is deleted, while the page is still sliding away.
    val last = remember { arrayOfNulls<Playlist>(1) }
    if (playlist != null) last[0] = playlist
    val shown = playlist ?: last[0] ?: return

    var showMoreMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<FavoriteItem?>(null) }
    val moreAnchor = rememberGlassPopupAnchor()

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        derivedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val songs = shown.songs

    // The floating bar's search filters the rows; the header buttons always take the whole list.
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = searching) { searching = false; searchQuery = "" }
    val searchHint = stringResource(R.string.discover_bar_list_search_hint)
    val barSearch = remember(searching, searchQuery, searchHint) {
        DiscoverBarSearch(
            active = searching,
            query = searchQuery,
            hint = searchHint,
            onQueryChange = { searchQuery = it },
            onClose = { searching = false; searchQuery = "" },
        )
    }

    // Looked up once per change: a playlist can hold thousands of songs.
    val byUri = remember(library) { library.items.associateBy { it.uri } }
    fun artistOf(item: FavoriteItem): String? = byUri[item.target]?.artist ?: item.artist
    // A local song whose file was deleted is not queued.
    val playable = remember(songs, byUri) { songs.filter { it.kind != FavoriteKind.LocalMedia || it.target in byUri } }
    val needle = searchQuery.trim()
    val visible = remember(songs, byUri, needle) {
        if (needle.isEmpty()) {
            songs
        } else {
            songs.filter { it.name.contains(needle, ignoreCase = true) || artistOf(it).orEmpty().contains(needle, ignoreCase = true) }
        }
    }
    val artists = remember(songs, byUri) {
        songs.mapNotNull { artistOf(it)?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.take(4).joinToString("、") { it.key }
    }
    // Streamed songs do not all carry a length; a partial total would mislead, so it is left out then.
    val durations = songs.map { byUri[it.target]?.durationMs ?: 0L }
    val minutes = if (durations.all { it > 0L }) (durations.sum() / 60_000L).toInt() else 0
    val duration = when {
        minutes <= 0 -> null
        minutes < 60 -> stringResource(R.string.discover_duration_m, minutes)
        else -> stringResource(R.string.discover_duration_hm, minutes / 60, minutes % 60)
    }
    val info = listOfNotNull(
        stringResource(R.string.discover_playlist),
        stringResource(R.string.discover_track_count, "${songs.size}"),
        duration,
    ).joinToString(" · ")

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                DiscoverFloatingBar(backdrop = backdrop, onSearch = { searching = true }, inlineSearch = barSearch)
            },
            topBar = {
                // No title here: the header under the bar carries it.
                GlassTopAppBar(
                    title = "",
                    expandable = false,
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
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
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
                            SongListHeader(
                                cover = { modifier -> PlaylistCover(playlist = shown, modifier = modifier, cornerRadius = 20.dp) },
                                title = shown.name,
                                subtitle = artists,
                                info = info,
                                enabled = playable.isNotEmpty(),
                                onShuffle = {
                                    val mixed = playable.shuffled()
                                    onPlay(mixed, mixed.first())
                                },
                                onPlay = { onPlay(playable, playable.first()) },
                                onNewQueue = { onNewQueue(playable) },
                            )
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
                            items(visible, key = { it.key }) { item ->
                                val favorite = resolveFavorite(item, library)
                                val media = favorite.media
                                if (media != null) {
                                    MediaRowCard(
                                        entry = media,
                                        onClick = { onPlay(songs, item) },
                                        onLongClick = { removing = item },
                                        description = favorite.description,
                                        artwork = favoriteArtwork(item),
                                        // A streamed song of a music source is resolved first; site songs have no "+".
                                        showPlayNext = item.kind == FavoriteKind.LocalMedia ||
                                            MusicPluginEngine.isAudioSiteKey(item.siteKey),
                                        onPlayNext = if (item.kind == FavoriteKind.LocalMedia) {
                                            null
                                        } else {
                                            { _ -> onPlayNext(item) }
                                        },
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
            visuals = AppGlass.popupVisuals(),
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
                            text = stringResource(R.string.playlists_import_songs),
                            onClick = {
                                showMoreMenu = false
                                importing = true
                            },
                        ),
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

        val context = androidx.compose.ui.platform.LocalContext.current
        PlaylistAddSheet(
            show = importing,
            onDismiss = { importing = false },
            backdrop = backdrop,
            library = library,
            favorites = favorites,
            existingKeys = remember(songs) { songs.mapTo(HashSet()) { it.key } },
            onAdd = { picked ->
                importing = false
                val fresh = picked.count { pick -> songs.none { it.key == pick.key } }
                onAddSongs(picked)
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.playlists_add_done, fresh),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            },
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
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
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
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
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
