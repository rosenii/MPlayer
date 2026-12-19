package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.rosenii.player.ui.mediaItems
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.hasQualityBadge
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.RecentPlay
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.FolderGridCard
import com.rosenii.player.ui.FolderRowCard
import com.rosenii.player.ui.MediaArtwork
import com.rosenii.player.ui.MediaGridCard
import com.rosenii.player.ui.MediaGridRow
import com.rosenii.player.ui.MediaRowCard
import com.rosenii.player.ui.MediaThumbnail
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.recentDescription
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Video
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomePage(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    layout: LayoutSettings,
    recent: List<RecentPlay>,
    library: MediaLibrary,
    libraryLoading: Boolean,
    hasMediaPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenLibrary: (LibraryKind) -> Unit,
    onPlayRecent: (RecentPlay) -> Unit,
    onRemoveRecent: (RecentPlay) -> Unit,
    onPlayMedia: (MediaEntry) -> Unit,
    favorites: List<FavoriteItem>,
    onOpenFavorite: (FavoriteItem) -> Unit,
    onManageFavorite: (FavoriteItem) -> Unit,
    onOpenAllFavorites: () -> Unit = {},
    onOpenPlayHistory: () -> Unit = {},
    onPullDown: (() -> Unit)? = null,
) {
    val allHidden = layout.homeRecentLimit == 0 &&
        layout.homeFavoritesLimit == 0 &&
        layout.homeAddedLimit == 0 &&
        !layout.homeLibraryVisible

    var pullProgress by remember { mutableFloatStateOf(0f) }
    Box(modifier = Modifier.fillMaxSize()) {
    PageList(
        state = state,
        scrollBehavior = scrollBehavior,
        contentPadding = contentPadding,
        onPullDown = onPullDown,
        // A deliberate, long pull: the hint appears first, and the verification only starts on release.
        pullDownThreshold = 150.dp,
        pullDownResistance = 0.6f,
        onPullProgress = { pullProgress = it },
    ) {
        if (layout.homeRecentLimit > 0) {
            item(key = "recent-title") {
                // "View all >" opens the play history page.
                SectionTitleWithViewAll(text = stringResource(R.string.home_recent), onViewAll = onOpenPlayHistory)
            }
            if (recent.isEmpty()) {
                item(key = "recent-empty") {
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                        BasicComponent(
                            title = stringResource(R.string.home_recent_empty),
                            summary = stringResource(R.string.home_recent_empty_summary),
                        )
                    }
                }
            } else {
                val limit = layout.homeRecentLimit
                val recentPages = recent.take(limit * HOME_MAX_PAGES).chunked(limit)
                item(key = "recent") {
                    HomePager(pageCount = recentPages.size, resetKey = limit) { page ->
                        val pageEntries = recentPages.getOrNull(page) ?: return@HomePager
                        if (layout.fileLayout == FileLayout.Grid) {
                            Column {
                                pageEntries.chunked(2).forEach { chunk ->
                                    RecentGridRow(
                                        entries = chunk,
                                        onPlay = onPlayRecent,
                                        onRemove = onRemoveRecent,
                                    )
                                }
                            }
                        } else {
                            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                pageEntries.forEach { entry ->
                                    RecentRow(
                                        entry = entry,
                                        onPlay = { onPlayRecent(entry) },
                                        onRemove = { onRemoveRecent(entry) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Shown (with a hint when empty) unless hidden in Settings, so the long-press → "Add to favorites" flow is discoverable.
        if (layout.homeFavoritesLimit > 0) {
        item(key = "favorites-title") {
            // Same title as the other sections, with "View all >" on the right opening the favorites page.
            SectionTitleWithViewAll(text = stringResource(R.string.home_favorites), onViewAll = onOpenAllFavorites)
        }
        if (favorites.isEmpty()) {
            item(key = "favorites-empty") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    BasicComponent(
                        title = stringResource(R.string.home_favorites_empty),
                        summary = stringResource(R.string.home_favorites_empty_summary),
                    )
                }
            }
        } else {
            val favoritesLimit = layout.homeFavoritesLimit
            val favoritePages = favorites.chunked(favoritesLimit)
            item(key = "favorites") {
                HomePager(pageCount = favoritePages.size, resetKey = favoritesLimit) { page ->
                    FavoritesPageContent(
                        items = favoritePages.getOrNull(page).orEmpty(),
                        layout = layout.fileLayout,
                        library = library,
                        onOpen = onOpenFavorite,
                        onManage = onManageFavorite,
                    )
                }
            }
        }
        }

        if (layout.homeAddedLimit > 0 && hasMediaPermission && library.items.isNotEmpty()) {
            item(key = "added-title") { SmallTitle(text = stringResource(R.string.home_recent_added)) }
            val limit = layout.homeAddedLimit
            val addedPages = library.items.take(limit * HOME_MAX_PAGES).chunked(limit)
            item(key = "added") {
                HomePager(pageCount = addedPages.size, resetKey = limit) { page ->
                    MediaPageContent(
                        entries = addedPages.getOrNull(page).orEmpty(),
                        layout = layout.fileLayout,
                        onClick = onPlayMedia,
                    )
                }
            }
        }

        if (layout.homeLibraryVisible) {
            item(key = "library-title") { SmallTitle(text = stringResource(R.string.home_library)) }
            item(key = "library") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    when {
                        libraryLoading && library.isEmpty -> BasicComponent(
                            title = stringResource(R.string.home_library_scanning),
                            endActions = { InfiniteProgressIndicator() },
                        )

                        !hasMediaPermission -> BasicComponent(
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

                        library.isEmpty -> BasicComponent(
                            title = stringResource(R.string.home_library_empty),
                            summary = stringResource(R.string.home_library_empty_summary),
                        )

                        else -> {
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
                        }
                    }
                }
            }
        }

        if (allHidden) {
            item(key = "all-hidden") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    BasicComponent(
                        title = stringResource(R.string.home_all_hidden),
                        summary = stringResource(R.string.home_all_hidden_summary),
                    )
                }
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
}

/** Most pages a Home section can swipe through, so a huge library never builds an endless pager. */
private const val HOME_MAX_PAGES = 8

/** Width reserved on the right of a multi-page Home section so part of the next page peeks in. */
private val HOME_PEEK = 40.dp

/**
 * Horizontal pager for a Home section. Each page holds exactly the section's visible count
 * (chosen in Settings), and every swipe moves by one whole page.
 */
@Composable
private fun HomePager(
    pageCount: Int,
    resetKey: Int,
    content: @Composable (page: Int) -> Unit,
) {
    val pagerState = key(resetKey) { rememberPagerState { pageCount } }
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxWidth(),
        // Each page already pads itself by PageHorizontalPadding on both sides, so the peek has to cover
        // that gap too before a sliver of the next page shows up on the right.
        contentPadding = PaddingValues(end = if (pageCount > 1) HOME_PEEK else 0.dp),
        verticalAlignment = Alignment.Top,
    ) { page ->
        content(page)
    }
}

/** One page of media files in the layout chosen in Settings (rows or two-column cards). */
@Composable
private fun MediaPageContent(
    entries: List<MediaEntry>,
    layout: FileLayout,
    onClick: (MediaEntry) -> Unit,
) {
    Column {
        when (layout) {
            FileLayout.List -> entries.forEach { entry ->
                MediaRowCard(entry = entry, onClick = { onClick(entry) })
            }

            FileLayout.Grid -> entries.chunked(2).forEach { chunk ->
                MediaGridRow(entries = chunk, onClick = onClick)
            }
        }
    }
}

/** A favorite resolved against the current library, so local files show their real duration/artist. */
internal data class ResolvedFavorite(
    val item: FavoriteItem,
    val media: MediaEntry?,
    val description: String?,
    val folderSummary: String?,
)

@Composable
internal fun resolveFavorite(item: FavoriteItem, library: MediaLibrary): ResolvedFavorite = when (item.kind) {
    FavoriteKind.LocalFolder -> {
        val folder = library.folders.firstOrNull { it.path == item.target }
        ResolvedFavorite(
            item = item,
            media = null,
            description = null,
            folderSummary = folder?.let {
                pluralStringResource(R.plurals.media_count_items, it.items.size, it.items.size)
            },
        )
    }

    FavoriteKind.RemoteFolder -> ResolvedFavorite(
        item = item,
        media = null,
        description = null,
        folderSummary = stringResource(R.string.home_favorite_network_folder),
    )

    FavoriteKind.VodSite -> ResolvedFavorite(
        item = item,
        media = null,
        description = null,
        folderSummary = stringResource(R.string.network_subtab_sites),
    )

    FavoriteKind.VodLive -> ResolvedFavorite(
        item = item,
        media = null,
        description = null,
        folderSummary = stringResource(R.string.network_subtab_iptv),
    )

    FavoriteKind.EmbyTitle, FavoriteKind.VodTitle -> ResolvedFavorite(
        item = item,
        media = favoriteMediaEntry(item, "title:${item.key}").copy(title = item.name, fileName = item.name),
        description = stringResource(R.string.media_type_video),
        folderSummary = null,
    )

    FavoriteKind.LocalMedia -> {
        val entry = library.items.firstOrNull { it.uri == item.target } ?: favoriteMediaEntry(item, item.target)
        ResolvedFavorite(item = item, media = entry, description = null, folderSummary = null)
    }

    FavoriteKind.DiscoverSheet, FavoriteKind.DiscoverArtist -> ResolvedFavorite(
        item = item,
        media = favoriteMediaEntry(item, "discover:${item.key}").copy(title = item.name, fileName = item.name, artist = item.artist),
        description = stringResource(
            when {
                item.kind == FavoriteKind.DiscoverArtist -> R.string.discover_artist
                item.target.startsWith("t:") -> R.string.discover_chart
                item.target.startsWith("a:") -> R.string.discover_album
                else -> R.string.discover_playlist
            },
        ),
        folderSummary = null,
    )

    FavoriteKind.NetworkSong -> ResolvedFavorite(
        item = item,
        media = favoriteMediaEntry(item, "netfav:${item.key}").copy(artist = item.artist, folderName = item.name),
        description = null,
        folderSummary = null,
    )

    FavoriteKind.RemoteFile -> ResolvedFavorite(
        item = item,
        media = favoriteMediaEntry(item, item.thumbnailUri ?: item.target),
        description = stringResource(if (item.isVideo) R.string.media_type_video else R.string.media_type_music),
        folderSummary = null,
    )
}

/** The cover of a favorited site song or title poster (loaded from its URL); null for every other favorite, which draws its own. */
internal fun favoriteArtwork(item: FavoriteItem): (@Composable (Modifier, androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp) -> Unit)? =
    if (item.kind == FavoriteKind.NetworkSong || item.kind == FavoriteKind.EmbyTitle || item.kind == FavoriteKind.VodTitle ||
        item.kind == FavoriteKind.DiscoverSheet || item.kind == FavoriteKind.DiscoverArtist
    ) {
        { modifier, cornerRadius, iconSize ->
            val context = androidx.compose.ui.platform.LocalContext.current
            com.rosenii.player.ui.CoverUrlImage(
                url = item.thumbnailUri,
                resolveKey = "lazy:${item.key}",
                resolveUrl = if (item.kind == FavoriteKind.NetworkSong && item.thumbnailUri == null &&
                    com.rosenii.player.network.MusicPluginEngine.isAudioSiteKey(item.siteKey)
                ) {
                    {
                        com.rosenii.player.network.NetSongMeta.lazyCoverUrl(
                            context, item.siteKey, item.target, item.name, item.artist, item.extra,
                        )
                    }
                } else {
                    null
                },
                modifier = modifier,
                cornerRadius = cornerRadius,
                iconSize = iconSize,
                // A site song's cover found by "Get cover & lyrics" is kept on disk under the song's identity.
                fetchedCoverKey = if (item.kind == FavoriteKind.NetworkSong) "net:${item.siteKey}:${item.target}" else null,
            )
        }
    } else {
        null
    }

/** Placeholder entry for a favorite the library does not currently list (offline, deleted or no permission). */
private fun favoriteMediaEntry(item: FavoriteItem, uri: String) = MediaEntry(
    id = 0L,
    uri = uri,
    fileName = item.name,
    title = item.name.substringBeforeLast('.', item.name),
    artist = null,
    album = null,
    durationMs = 0L,
    dateAddedMs = 0L,
    sizeBytes = 0L,
    mimeType = null,
    folderPath = "",
    folderName = "",
    isVideo = item.isVideo,
)

/** One page of favorites (folders and files mixed) in the layout chosen in Settings. */
@Composable
private fun FavoritesPageContent(
    items: List<FavoriteItem>,
    layout: FileLayout,
    library: MediaLibrary,
    onOpen: (FavoriteItem) -> Unit,
    onManage: (FavoriteItem) -> Unit,
) {
    val resolved = items.map { resolveFavorite(it, library) }
    Column {
        when (layout) {
            FileLayout.List -> resolved.forEach { favorite ->
                val item = favorite.item
                if (item.isFolder) {
                    FolderRowCard(
                        name = item.name.ifBlank { stringResource(R.string.media_unknown_folder) },
                        summary = favorite.folderSummary,
                        onClick = { onOpen(item) },
                        onLongClick = { onManage(item) },
                        sourceRoute = folderSourceRoute(item),
                        sourceKey = "favorite-folder-${item.key}",
                    )
                } else {
                    favorite.media?.let { media ->
                        MediaRowCard(
                            entry = media,
                            onClick = { onOpen(item) },
                            onLongClick = { onManage(item) },
                            description = favorite.description,
                            artwork = favoriteArtwork(item),
                            sourceRoute = favoriteMediaRoute(item),
                            sourceKey = favoriteMediaKey("favorite", item, media),
                            showQualityBadge = item.kind.hasQualityBadge,
                        )
                    }
                }
            }

            FileLayout.Grid -> resolved.chunked(2).forEach { chunk ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chunk.forEach { favorite ->
                        val item = favorite.item
                        val media = favorite.media
                        if (item.isFolder) {
                            FolderGridCard(
                                name = item.name.ifBlank { stringResource(R.string.media_unknown_folder) },
                                summary = favorite.folderSummary,
                                onClick = { onOpen(item) },
                                onLongClick = { onManage(item) },
                                sourceRoute = folderSourceRoute(item),
                                sourceKey = "favorite-folder-${item.key}",
                                modifier = Modifier.weight(1f),
                            )
                        } else if (media != null) {
                            MediaGridCard(
                                entry = media,
                                onClick = { onOpen(item) },
                                onLongClick = { onManage(item) },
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
        }
    }
}

@Composable
private fun RecentGridRow(
    entries: List<RecentPlay>,
    onPlay: (RecentPlay) -> Unit,
    onRemove: (RecentPlay) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        entries.forEach { entry ->
            RecentGridCard(
                entry = entry,
                onClick = { onPlay(entry) },
                onRemove = { onRemove(entry) },
                modifier = Modifier.weight(1f),
            )
        }
        if (entries.size < 2) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun RecentGridCard(
    entry: RecentPlay,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = if (entry.durationMs > 0L && entry.positionMs > 0L) {
        (entry.positionMs.toFloat() / entry.durationMs).coerceIn(0f, 1f)
    } else {
        null
    }
    Card(
        modifier = modifier.navTransitionSource(
            route = Route.Player,
            cornerRadius = CardDefaults.CornerRadius,
            // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
            shape = RoundedCornerShape(CardDefaults.CornerRadius),
            containerColor = MiuixTheme.colorScheme.surfaceContainer,
            sourceKey = entry.uri,
        ),
        onClick = onClick,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                MediaArtwork(
                    uri = entry.artwork ?: entry.uri,
                    isVideo = entry.isVideo,
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                    cornerRadius = 10.dp,
                    iconSize = 32.dp,
                )
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(28.dp)
                        .background(Color.Black.copy(alpha = 0.35f), CircleShape),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                        contentDescription = stringResource(R.string.home_recent_remove),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = progress,
                        height = 2.dp,
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                    )
                }
            }
            Text(
                text = entry.title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = recentDescription(entry),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentRow(
    entry: RecentPlay,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    val progress = if (entry.durationMs > 0L && entry.positionMs > 0L) {
        (entry.positionMs.toFloat() / entry.durationMs).coerceIn(0f, 1f)
    } else {
        null
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navTransitionSource(
                route = Route.Player,
                cornerRadius = CardDefaults.CornerRadius,
                // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
                shape = RoundedCornerShape(CardDefaults.CornerRadius),
                containerColor = MiuixTheme.colorScheme.surfaceContainer,
                sourceKey = entry.uri,
            )
            .clickable(onClick = onPlay),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaThumbnail(
                uri = entry.artwork ?: entry.uri,
                isVideo = entry.isVideo,
                size = 44.dp,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = entry.title,
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = recentDescription(entry),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                    contentDescription = stringResource(R.string.home_recent_remove),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (progress != null) {
            LinearProgressIndicator(
                progress = progress,
                height = 2.dp,
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun LibraryArrow(
    title: String,
    summary: String,
    icon: top.yukonga.miuix.kmp.symbol.VariableSymbol,
    onClick: () -> Unit,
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
        onClick = onClick,
    )
}

/**
 * Search inside the glass overlay while the Home tab is selected: only the three Home sections
 * (recently played, favorites, recently added) are searched, and results are grouped the same way,
 * in the list or grid layout chosen in Settings.
 * A section hidden in Settings is not searched.
 */
@Composable
fun HomeSearchResults(
    query: String,
    state: LazyListState,
    layout: LayoutSettings,
    library: MediaLibrary,
    recent: List<RecentPlay>,
    favorites: List<FavoriteItem>,
    hasMediaPermission: Boolean,
    onPlayRecent: (RecentPlay) -> Unit,
    onRemoveRecent: (RecentPlay) -> Unit,
    onOpenFavorite: (FavoriteItem) -> Unit,
    onPlayMedia: (MediaEntry) -> Unit,
) {
    if (query.isBlank()) return
    val text = query.trim()
    val recentLimit = layout.homeRecentLimit
    val favoritesLimit = layout.homeFavoritesLimit
    val addedLimit = layout.homeAddedLimit

    val recentHits = remember(text, recent, recentLimit) {
        if (recentLimit > 0) recent.filter { it.title.contains(text, ignoreCase = true) } else emptyList()
    }
    val favoriteHits = remember(text, favorites, favoritesLimit) {
        if (favoritesLimit > 0) favorites.filter { it.name.contains(text, ignoreCase = true) } else emptyList()
    }
    val addedHits = remember(text, library, addedLimit, hasMediaPermission) {
        if (addedLimit > 0 && hasMediaPermission) {
            MediaLibrary(items = library.items.take(addedLimit * HOME_MAX_PAGES)).search(text)
        } else {
            emptyList()
        }
    }

    val contentTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + SearchResultsTopGap
    if (recentHits.isEmpty() && favoriteHits.isEmpty() && addedHits.isEmpty()) {
        SearchHint(stringResource(R.string.search_empty), contentTop)
        return
    }

    LaunchedEffect(query) { state.scrollToItem(0) }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = contentTop, bottom = 24.dp),
    ) {
        val grid = layout.fileLayout == FileLayout.Grid
        if (recentHits.isNotEmpty()) {
            item(key = "search-recent-title") { SmallTitle(text = stringResource(R.string.home_recent)) }
            if (grid) {
                items(
                    items = recentHits.chunked(2),
                    key = { chunk -> "search-recent-${chunk.joinToString("|") { it.uri }}" },
                ) { chunk ->
                    RecentGridRow(entries = chunk, onPlay = onPlayRecent, onRemove = onRemoveRecent)
                }
            } else {
                item(key = "search-recent") {
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                        recentHits.forEach { entry ->
                            RecentRow(
                                entry = entry,
                                onPlay = { onPlayRecent(entry) },
                                onRemove = { onRemoveRecent(entry) },
                            )
                        }
                    }
                }
            }
        }
        if (favoriteHits.isNotEmpty()) {
            item(key = "search-favorites-title") { SmallTitle(text = stringResource(R.string.home_favorites)) }
            if (grid) {
                items(
                    items = favoriteHits.chunked(2),
                    key = { chunk -> "search-fav-${chunk.joinToString("|") { it.key }}" },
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
                                    name = item.name.ifBlank { stringResource(R.string.media_unknown_folder) },
                                    summary = favorite.folderSummary,
                                    onClick = { onOpenFavorite(item) },
                                    sourceRoute = folderSourceRoute(item),
                                    sourceKey = "search-folder-${item.key}",
                                    modifier = Modifier.weight(1f),
                                )
                            } else if (media != null) {
                                MediaGridCard(
                                    entry = media,
                                    onClick = { onOpenFavorite(item) },
                                    description = favorite.description,
                                    artwork = favoriteArtwork(item),
                                    sourceRoute = favoriteMediaRoute(item),
                                    sourceKey = favoriteMediaKey("search", item, media),
                                    showQualityBadge = item.kind.hasQualityBadge,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (chunk.size < 2) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            } else {
                items(favoriteHits, key = { "search-fav-${it.key}" }) { item ->
                    val favorite = resolveFavorite(item, library)
                    val media = favorite.media
                    if (item.isFolder) {
                        FolderRowCard(
                            name = item.name.ifBlank { stringResource(R.string.media_unknown_folder) },
                            summary = favorite.folderSummary,
                            onClick = { onOpenFavorite(item) },
                            sourceRoute = folderSourceRoute(item),
                            sourceKey = "search-folder-${item.key}",
                        )
                    } else if (media != null) {
                        MediaRowCard(
                            entry = media,
                            onClick = { onOpenFavorite(item) },
                            description = favorite.description,
                            artwork = favoriteArtwork(item),
                            sourceRoute = favoriteMediaRoute(item),
                            sourceKey = favoriteMediaKey("search", item, media),
                            showQualityBadge = item.kind.hasQualityBadge,
                        )
                    }
                }
            }
        }
        if (addedHits.isNotEmpty()) {
            item(key = "search-added-title") { SmallTitle(text = stringResource(R.string.home_recent_added)) }
            mediaItems(entries = addedHits, layout = layout.fileLayout, onClick = onPlayMedia)
        }
    }
}

/**
 * The page a favorite media card opens, which the card expands into. A title favorite (Emby / VOD) opens its detail
 * page, not the player, so its card has to be bound to that page or the open animation has no source to grow from.
 */
internal fun favoriteMediaRoute(item: FavoriteItem): Route = when (item.kind) {
    FavoriteKind.EmbyTitle -> Route.Remote(item.sourceId, item.target)
    FavoriteKind.VodTitle -> Route.Vod(item.siteKey, item.target)
    else -> Route.Player
}

/** Source key of a favorite media card: unique per place the favorite is listed, like the folder cards' keys. */
internal fun favoriteMediaKey(prefix: String, item: FavoriteItem, entry: MediaEntry): String =
    if (item.kind == FavoriteKind.EmbyTitle || item.kind == FavoriteKind.VodTitle) "$prefix-title-${item.key}" else entry.uri

/** The page a favorite folder opens, used as the shared-element source for its expansion. */
internal fun folderSourceRoute(item: FavoriteItem): Route? = when (item.kind) {
    FavoriteKind.LocalFolder -> Route.Library(LibraryKind.Folders, item.target)
    FavoriteKind.RemoteFolder -> Route.Remote(item.sourceId, item.target)
    FavoriteKind.VodSite -> Route.Vod(item.target)
    else -> null
}


/** A Home section title with the "View all >" link on its right. */
@Composable
private fun SectionTitleWithViewAll(text: String, onViewAll: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) {
        SmallTitle(text = text)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = PageHorizontalPadding - 2.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onViewAll)
                .padding(vertical = 6.dp, horizontal = 2.dp),
        ) {
            Text(
                text = stringResource(R.string.emby_view_all),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
                maxLines = 1,
            )
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 2.dp).size(16.dp),
            )
        }
    }
}
