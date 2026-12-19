package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.hasQualityBadge
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.FolderGridCard
import com.rosenii.player.ui.FolderRowCard
import com.rosenii.player.ui.ManageDialog
import com.rosenii.player.ui.MediaGridCard
import com.rosenii.player.ui.MediaRowCard
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The three categories of the favorites page, in tab order. */
private enum class FavoriteTab { Music, Videos, Folders }

/** The Music tab's second row: single songs, Discover playlists (charts, playlists, albums) and Discover artists. */
private enum class MusicSubTab { Songs, Playlists, Artists }

private fun FavoriteItem.belongsTo(tab: FavoriteTab): Boolean = when (tab) {
    FavoriteTab.Folders -> isFolder
    FavoriteTab.Videos -> !isFolder && isVideo
    FavoriteTab.Music -> !isFolder && !isVideo
}

private fun FavoriteItem.belongsTo(sub: MusicSubTab): Boolean = when (sub) {
    MusicSubTab.Songs -> kind != FavoriteKind.DiscoverSheet && kind != FavoriteKind.DiscoverArtist
    MusicSubTab.Playlists -> kind == FavoriteKind.DiscoverSheet
    MusicSubTab.Artists -> kind == FavoriteKind.DiscoverArtist
}

/**
 * "My favorites": every favorite sorted into Music / Videos / Folders, switched by a neutral glass tab row
 * under the top bar. Opened from "View all" next to Home's Favorites title. Tapping opens the favorite
 * exactly like on Home; long-pressing opens the same Manage dialog.
 */
@Composable
fun FavoritesScreen(
    favorites: List<FavoriteItem>,
    library: MediaLibrary,
    fileLayout: FileLayout,
    privateKeys: Set<String>,
    onBack: () -> Unit,
    onOpenFavorite: (FavoriteItem) -> Unit,
    /** Music tab: plays [start] with the given favorites (local and online songs, in list order) as the queue. */
    onPlayMusicQueue: (List<FavoriteItem>, FavoriteItem) -> Unit = { _, start -> onOpenFavorite(start) },
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
    initialTab: Int = 0,
) {
    var tabIndex by rememberSaveable { mutableIntStateOf(initialTab) }
    var musicSubIndex by rememberSaveable { mutableIntStateOf(0) }
    val musicSub = MusicSubTab.entries[musicSubIndex.coerceIn(0, MusicSubTab.entries.lastIndex)]
    val tab = FavoriteTab.entries[tabIndex.coerceIn(0, FavoriteTab.entries.lastIndex)]
    // Item whose Manage dialog is open (long-press).
    var managing by remember { mutableStateOf<FavoriteItem?>(null) }

    val tabItems = remember(favorites, tab, musicSub) {
        favorites.filter { it.belongsTo(tab) }.let { list ->
            if (tab == FavoriteTab.Music) list.filter { it.belongsTo(musicSub) } else list
        }
    }
    val listKey = "$tabIndex-$musicSubIndex"

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val unknownFolder = stringResource(R.string.media_unknown_folder)
    // A local / site / music-source song tapped in the Music tab replaces the play queue with the favorited songs.
    val queueable = { k: FavoriteKind -> k == FavoriteKind.LocalMedia || k == FavoriteKind.NetworkSong }
    val openItem: (FavoriteItem) -> Unit = { item ->
        if (tab == FavoriteTab.Music && queueable(item.kind)) {
            onPlayMusicQueue(tabItems.filter { queueable(it.kind) }, item)
        } else {
            onOpenFavorite(item)
        }
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.favorites_title),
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
                                    stringResource(R.string.browse_music),
                                    stringResource(R.string.browse_videos),
                                    stringResource(R.string.browse_folders),
                                ),
                                selectedIndex = tabIndex,
                                onSelect = { tabIndex = it },
                                backdrop = backdrop,
                                surfaceAlpha = if (contentUnderTopBar.value) 1f else 0f,
                                height = GlassTabRowDefaults.NeutralHeight,
                                colors = GlassTabRowDefaults.neutralColors(),
                            )
                            // Under the Music tab: Miuix's own tab row sorts the music favorites.
                            if (tab == FavoriteTab.Music) {
                                TabRowWithContour(
                                    tabs = listOf(
                                        stringResource(R.string.favorites_sub_songs),
                                        stringResource(R.string.favorites_sub_playlists),
                                        stringResource(R.string.favorites_sub_artists),
                                    ),
                                    selectedTabIndex = musicSubIndex,
                                    onTabSelected = { musicSubIndex = it },
                                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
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
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "favorites-count-$listKey") {
                            SmallTitle(
                                text = pluralStringResource(
                                    R.plurals.media_count_items,
                                    tabItems.size,
                                    tabItems.size,
                                ),
                            )
                        }
                        if (tabItems.isEmpty()) {
                            item(key = "favorites-empty-$listKey") {
                                Card(
                                    modifier = Modifier
                                        .padding(horizontal = PageHorizontalPadding)
                                        .padding(bottom = 12.dp),
                                ) {
                                    BasicComponent(
                                        title = stringResource(R.string.favorites_tab_empty),
                                        summary = stringResource(R.string.home_favorites_empty_summary),
                                    )
                                }
                            }
                        } else if (fileLayout == FileLayout.Grid) {
                            items(
                                items = tabItems.chunked(2),
                                key = { chunk -> chunk.joinToString("|") { it.key } },
                            ) { chunk ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = PageHorizontalPadding)
                                        .padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    chunk.forEach { item ->
                                        val favorite = resolveFavorite(item, library)
                                        val media = favorite.media
                                        if (item.isFolder) {
                                            FolderGridCard(
                                                name = item.name.ifBlank { unknownFolder },
                                                summary = favorite.folderSummary,
                                                onClick = { openItem(item) },
                                                onLongClick = { managing = item },
                                                sourceRoute = folderSourceRoute(item),
                                                sourceKey = "favorite-folder-${item.key}",
                                                modifier = Modifier.weight(1f),
                                            )
                                        } else if (media != null) {
                                            MediaGridCard(
                                                entry = media,
                                                onClick = { openItem(item) },
                                                onLongClick = { managing = item },
                                                description = favorite.description,
                                                artwork = favoriteArtwork(item),
                                                sourceRoute = favoriteMediaRoute(item),
                                                sourceKey = favoriteMediaKey("favorite", item, media),
                                                showQualityBadge = item.kind.hasQualityBadge,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                    if (chunk.size < 2) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            items(tabItems, key = { it.key }) { item ->
                                val favorite = resolveFavorite(item, library)
                                val media = favorite.media
                                if (item.isFolder) {
                                    FolderRowCard(
                                        name = item.name.ifBlank { unknownFolder },
                                        summary = favorite.folderSummary,
                                        onClick = { openItem(item) },
                                        onLongClick = { managing = item },
                                        sourceRoute = folderSourceRoute(item),
                                        sourceKey = "favorite-folder-${item.key}",
                                    )
                                } else if (media != null) {
                                    MediaRowCard(
                                        entry = media,
                                        onClick = { openItem(item) },
                                        onLongClick = { managing = item },
                                        description = favorite.description,
                                        artwork = favoriteArtwork(item),
                                        sourceRoute = favoriteMediaRoute(item),
                                        sourceKey = favoriteMediaKey("favorite", item, media),
                                        showQualityBadge = item.kind.hasQualityBadge,
                                    )
                                }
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
            name = manageItem?.name?.ifBlank { unknownFolder },
            favorite = manageItem != null && favorites.any { it.key == manageItem.key },
            onFavoriteChange = { checked ->
                if (manageItem != null) onSetFavorite(manageItem, checked)
            },
            privateSpace = manageItem != null && manageItem.key in privateKeys,
            onPrivateChange = { checked ->
                if (manageItem != null) onSetPrivate(manageItem, checked)
            },
        )
    }
}
