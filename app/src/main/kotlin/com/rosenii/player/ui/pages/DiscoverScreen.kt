package com.rosenii.player.ui.pages

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.ui.CoverUrlImage
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** A large "recommended for you" card. */
data class DiscoverPick(val label: String, val title: String, val summary: String = "", val coverUrl: String? = null)

/** A playlist; [coverUrls] fill the 2×2 collage. */
data class DiscoverPlaylist(val title: String, val summary: String, val coverUrls: List<String> = emptyList())

data class DiscoverArtist(val name: String, val songCount: Int, val coverUrl: String? = null)

data class DiscoverVideo(val title: String, val author: String, val coverUrl: String? = null)

/** Everything the Discover page shows; the data source only has to fill this. */
data class DiscoverContent(
    val picks: List<DiscoverPick>,
    val playlists: List<DiscoverPlaylist>,
    val artists: List<DiscoverArtist>,
    val videos: List<DiscoverVideo>,
)

/** Placeholder content until a real source is connected. */
private val PlaceholderContent = DiscoverContent(
    picks = List(4) { DiscoverPick("为你推荐", "推荐专辑 ${it + 1}", "2026年") },
    playlists = List(6) { DiscoverPlaylist("推荐歌单 ${it + 1}", "创建者 • 播放量") },
    artists = List(8) { DiscoverArtist("歌手 ${it + 1}", 3) },
    videos = List(12) { DiscoverVideo("音乐视频标题 ${it + 1}", "频道名称") },
)

/** "发现": four horizontally scrolling rows (picks, playlists, artists, music videos). */
@Composable
fun DiscoverScreen(
    onBack: () -> Unit,
    content: DiscoverContent = PlaceholderContent,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    // Card sizes follow the screen width, capped so landscape and tablets don't get giant cards.
    val base = minOf(LocalConfiguration.current.screenWidthDp, 480).dp
    val context = LocalContext.current
    val comingSoon = stringResource(R.string.discover_coming_soon)
    val notReady = { Toast.makeText(context, comingSoon, Toast.LENGTH_SHORT).show() }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.discover_title),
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
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "picks") {
                            SectionTitle(stringResource(R.string.discover_for_you))
                            SectionRow {
                                items(content.picks) { PickCard(it, base * 0.6f, notReady) }
                            }
                        }
                        item(key = "playlists") {
                            SectionTitle(stringResource(R.string.discover_playlists))
                            SectionRow {
                                items(content.playlists) { PlaylistCard(it, base * 0.37f, notReady) }
                            }
                        }
                        item(key = "artists") {
                            SectionTitle(stringResource(R.string.discover_artists), onViewAll = notReady)
                            SectionRow {
                                items(content.artists) { ArtistCard(it, base * 0.37f, notReady) }
                            }
                        }
                        item(key = "videos") {
                            SectionTitle(stringResource(R.string.discover_videos))
                            // Four rows per column; a swipe snaps to the next column, which peeks in from the right.
                            val videoState = rememberLazyListState()
                            LazyRow(
                                state = videoState,
                                flingBehavior = rememberSnapFlingBehavior(videoState),
                                contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(bottom = 16.dp),
                            ) {
                                items(content.videos.chunked(4)) { column ->
                                    Column(
                                        modifier = Modifier.width(base * 0.86f),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        column.forEach { VideoRow(it, notReady) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, onViewAll: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (onViewAll != null) {
            Text(
                text = stringResource(R.string.emby_view_all),
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                modifier = Modifier.clickable(onClick = onViewAll),
            )
        }
    }
}

@Composable
private fun SectionRow(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(bottom = 16.dp),
        content = content,
    )
}

/** A cover: a tinted placeholder until there is an address to load. */
@Composable
private fun DiscoverCover(url: String?, modifier: Modifier, cornerRadius: Dp = 0.dp) {
    if (url != null) {
        CoverUrlImage(url = url, modifier = modifier, cornerRadius = cornerRadius)
    } else {
        val primary = MiuixTheme.colorScheme.primary
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(cornerRadius))
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .background(Brush.linearGradient(listOf(primary.copy(alpha = 0.35f), primary.copy(alpha = 0.1f)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Music1.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Hairline edge that keeps dark covers apart from a black page. */
@Composable
private fun Modifier.coverEdge(radius: Dp): Modifier = this
    .clip(RoundedCornerShape(radius))
    .border(1.dp, MiuixTheme.colorScheme.onBackground.copy(alpha = 0.1f), RoundedCornerShape(radius))

@Composable
private fun PickCard(pick: DiscoverPick, width: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(0.75f)
            .coverEdge(18.dp)
            .clickable(onClick = onClick),
    ) {
        DiscoverCover(pick.coverUrl, Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.4f to Color.Black.copy(alpha = 0.4f),
                        1f to Color.Black.copy(alpha = 0.6f),
                    ),
                )
                .padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 16.dp),
        ) {
            Text(text = pick.label, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
            Text(
                text = pick.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (pick.summary.isNotEmpty()) {
                Text(text = pick.summary, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CardCaption(title: String, summary: String) {
    Text(
        text = title,
        color = MiuixTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
    Text(
        text = summary,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PlaylistCard(playlist: DiscoverPlaylist, width: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.width(width).clickable(onClick = onClick)) {
        Column(modifier = Modifier.width(width).aspectRatio(1f).coverEdge(14.dp)) {
            repeat(2) { row ->
                Row(modifier = Modifier.weight(1f)) {
                    repeat(2) { column ->
                        DiscoverCover(
                            url = playlist.coverUrls.getOrNull(row * 2 + column),
                            modifier = Modifier.weight(1f).fillMaxSize(),
                        )
                    }
                }
            }
        }
        CardCaption(playlist.title, playlist.summary)
    }
}

@Composable
private fun ArtistCard(artist: DiscoverArtist, width: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.width(width).clickable(onClick = onClick)) {
        DiscoverCover(artist.coverUrl, Modifier.width(width).aspectRatio(1f).coverEdge(14.dp))
        CardCaption(artist.name, pluralStringResource(R.plurals.media_count_music, artist.songCount, artist.songCount))
    }
}

@Composable
private fun VideoRow(video: DiscoverVideo, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DiscoverCover(video.coverUrl, Modifier.width(100.dp).height(56.dp).coverEdge(10.dp))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = video.title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = video.author,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onClick) {
            Icon(
                imageVector = MiuixIcons.Symbol.More.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp).rotate(90f),
            )
        }
    }
}
