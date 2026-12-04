package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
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
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.RecentPlay
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.MediaArtwork
import com.rosenii.player.ui.MediaGridRow
import com.rosenii.player.ui.MediaRowCard
import com.rosenii.player.ui.MediaThumbnail
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.recentDescription
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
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
) {
    val allHidden = layout.homeRecentLimit == 0 &&
        layout.homeAddedLimit == 0 &&
        !layout.homeLibraryVisible

    PageList(state, scrollBehavior, contentPadding) {
        if (layout.homeRecentLimit > 0) {
            item(key = "recent-title") { SmallTitle(text = stringResource(R.string.home_recent)) }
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
}

/** Most pages a Home section can swipe through, so a huge library never builds an endless pager. */
private const val HOME_MAX_PAGES = 8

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
    Card(modifier = modifier, onClick = onClick) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                MediaArtwork(
                    uri = entry.uri,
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
                uri = entry.uri,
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
