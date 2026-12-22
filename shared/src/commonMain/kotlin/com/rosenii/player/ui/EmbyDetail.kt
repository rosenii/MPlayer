package com.rosenii.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.emby_episodes
import com.rosenii.player.resources.emby_genres
import com.rosenii.player.resources.emby_season_count
import com.rosenii.player.resources.emby_view_all
import com.rosenii.player.resources.network_subtab_sites
import com.rosenii.player.resources.player_play
import com.rosenii.player.ui.pages.DetailSiteMatch
import com.rosenii.player.ui.pages.DetailSites
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.CollapseList
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The detail page under its frame. The platform supplies [scaffold] (top bar and background) and the card
 * transition modifiers.
 */
@Composable
fun EmbyDetailContent(
    detail: EmbyDetail,
    provider: EmbyBackend,
    onOpenFolder: (EmbyItem) -> Unit,
    onPlay: (EmbyItem) -> Unit,
    onPlayOrResolve: (EmbyItem) -> Unit,
    detailSites: DetailSites? = null,
    /** The site the 站点 row highlights; null = the page's own site. */
    activeSite: String? = null,
    /** A line / season / site is loading: the episode list below is dimmed until it is replaced. */
    switching: Boolean = false,
    onSelectSeason: (EmbyItem) -> Unit = {},
    onSelectSite: (DetailSiteMatch?) -> Unit = {},
    detailSource: @Composable (EmbyItem) -> Modifier = { Modifier },
    playerSource: @Composable (EmbyItem) -> Modifier = { Modifier },
    cardSource: @Composable (EmbyItem) -> Modifier = { Modifier },
    scaffold: @Composable (listState: LazyListState, background: Color, content: @Composable () -> Unit) -> Unit,
) {
    val item = detail.item
    // Other sites of the subscription that have this title; they appear one by one as their searches finish.
    val siteMatches = remember(item.name, detailSites?.current) { mutableStateListOf<DetailSiteMatch>() }
    if (detailSites != null) {
        LaunchedEffect(item.name, detailSites.current) {
            try {
                detailSites.find(item.name) { match -> if (siteMatches.none { it.site == match.site }) siteMatches.add(match) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }
    val listState = rememberLazyListState()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val cards = if (detail.episodes.isNotEmpty()) detail.episodes else detail.children
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val surface = MiuixTheme.colorScheme.surface
    var coverTint by remember(item.id, isDark) { mutableStateOf<Color?>(null) }
    val tint by animateColorAsState(coverTint ?: surface, tween(300), label = "emby-detail-tint")
    scaffold(listState, tint) {
        LazyColumn(
            state = listState,
            overscrollEffect = null,
            contentPadding = PaddingValues(bottom = navBottom + 32.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "emby-detail-hero") {
                EmbyDetailHero(
                    item = item,
                    provider = provider,
                    tint = tint,
                    isDark = isDark,
                    onTint = { coverTint = it },
                )
            }
            item(key = "emby-detail-info") {
                var overviewExpanded by remember(item.id) { mutableStateOf(false) }
                val secondary = MiuixTheme.colorScheme.onSurfaceVariantSummary
                val subParts = ArrayList<String>(2)
                if (detail.seasons.isNotEmpty() && item.type == "Series") {
                    subParts += stringResource(Res.string.emby_season_count, detail.seasons.size)
                }
                if (item.runtimeMs > 0L) subParts += formatDuration(item.runtimeMs)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EmbyHeroMetaLine(
                        item = item,
                        color = MiuixTheme.colorScheme.onSurface,
                        showRating = true,
                    )
                    if (subParts.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = subParts.joinToString(" \u00B7 "),
                            color = secondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                    }
                    if (item.isPlayable || item.isFolder) {
                        Spacer(Modifier.height(16.dp))
                        EmbyPlayButton(
                            onClick = { onPlayOrResolve(item) },
                            source = if (item.isPlayable) playerSource(item) else Modifier,
                        )
                    }
                    item.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = overview,
                            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            maxLines = if (overviewExpanded) 30 else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { overviewExpanded = !overviewExpanded },
                        )
                    }
                }
            }
            if (detailSites != null && siteMatches.isNotEmpty()) {
                item(key = "emby-detail-sites") {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 22.dp)) {
                        Text(
                            text = stringResource(Res.string.network_subtab_sites),
                            color = MiuixTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // This page's site first (selected), then the others that have the title.
                            item(key = "site-current") {
                                GlassCapsuleChip(
                                    text = detailSites.current,
                                    selected = activeSite == null,
                                    onClick = { onSelectSite(null) },
                                    base = tint,
                                )
                            }
                            items(siteMatches.toList(), key = { "site-${it.site}" }) { match ->
                                GlassCapsuleChip(
                                    text = match.site,
                                    selected = activeSite == match.site,
                                    onClick = { onSelectSite(match) },
                                    base = tint,
                                )
                            }
                        }
                    }
                }
            }
            if (cards.isNotEmpty() || switching) {
                item(key = "emby-detail-cards-section") {
                    var seasonMenu by remember(item.id) { mutableStateOf(false) }
                    var range by remember(cards) { mutableIntStateOf(0) }
                    val pageSize = 10
                    val ranges = remember(cards) { cards.chunked(pageSize) }
                    val shown = ranges.getOrElse(range.coerceIn(0, (ranges.size - 1).coerceAtLeast(0))) { cards }
                    val canPickSeason = detail.seasons.size > 1
                    val sectionTitle = detail.selectedSeason?.name
                        ?: item.seriesName
                        ?: stringResource(Res.string.emby_episodes)
                    val seasonTarget = detail.selectedSeason?.takeIf { it.id != item.id && provider.hasSeasonPages }
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 22.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(if (canPickSeason) Modifier.clickable { seasonMenu = !seasonMenu } else Modifier)
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = sectionTitle,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (canPickSeason) {
                                    Icon(
                                        imageVector = (
                                            if (seasonMenu) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList
                                            ).toImageVector(),
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(start = 6.dp).size(18.dp),
                                    )
                                }
                            }
                            if (seasonTarget != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .then(detailSource(seasonTarget))
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onOpenFolder(seasonTarget) }
                                        .padding(vertical = 6.dp, horizontal = 2.dp),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.emby_view_all),
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        fontSize = 15.sp,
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
                        if (canPickSeason && seasonMenu) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                items(detail.seasons, key = { "season-${it.id}" }) { season ->
                                    GlassCapsuleChip(
                                        text = season.name,
                                        selected = season.id == detail.selectedSeason?.id,
                                        onClick = { onSelectSeason(season) },
                                        base = tint,
                                        modifier = detailSource(season),
                                    )
                                }
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(top = 10.dp).alpha(if (switching) 0.35f else 1f),
                        ) {
                            items(shown, key = { "detail-card-${it.id}" }) { child ->
                                EmbyEpisodeCard(
                                    item = child,
                                    provider = provider,
                                    onClick = { if (child.isPlayable) onPlay(child) else onOpenFolder(child) },
                                    modifier = cardSource(child),
                                )
                            }
                        }
                        if (switching && cards.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(120.dp),
                                contentAlignment = Alignment.Center,
                            ) { InfiniteProgressIndicator() }
                        }
                        if (ranges.size > 1) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 12.dp).alpha(if (switching) 0.35f else 1f),
                            ) {
                                items(ranges.size, key = { "range-$it" }) { index ->
                                    val first = index * pageSize + 1
                                    val last = first + ranges[index].size - 1
                                    val selected = index == range
                                    Text(
                                        text = "$first-$last",
                                        color = MiuixTheme.colorScheme.onSurface,
                                        fontSize = 14.sp,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(
                                                MiuixTheme.colorScheme.onSurface.copy(alpha = if (selected) 0.14f else 0f),
                                            )
                                            .border(
                                                1.dp,
                                                MiuixTheme.colorScheme.onSurface.copy(alpha = if (selected) 0.7f else 0.3f),
                                                CircleShape,
                                            )
                                            .clickable { range = index }
                                            .padding(horizontal = 16.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (item.genres.isNotEmpty()) {
                item(key = "emby-detail-genres") {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
                        Text(
                            text = stringResource(Res.string.emby_genres),
                            color = MiuixTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 10.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(item.genres.take(8), key = { "genre-$it" }) { genre ->
                                Text(
                                    text = genre,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 16.sp,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                        .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.22f), CircleShape)
                                        .padding(horizontal = 22.dp, vertical = 11.dp),
                                )
                            }
                        }
                    }
                }
            }
            detail.media?.let { media ->
                item(key = "emby-detail-media") {
                    EmbyMediaInfoSection(media = media, runtimeMs = item.runtimeMs)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop + 92.dp)
                .background(
                    Brush.verticalGradient(
                        0f to (if (isDark) Color.Black else Color.White).copy(alpha = 0.5f),
                        1f to Color.Transparent,
                    ),
                ),
        )
    }
}

/**
 * A glass capsule for the detail page's 站点 / 线路 / 季 rows. The page's own backdrop layer holds the row itself, so the
 * glass samples a small layer of its own that carries just the page colour [base] behind the capsule. The selected
 * one is tinted with the theme colour.
 */
@Composable
private fun GlassCapsuleChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    base: Color,
    modifier: Modifier = Modifier,
) {
    val height = 36.dp
    val textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val width = with(density) { measurer.measure(text, textStyle, maxLines = 1).size.width.toDp() } + 32.dp
    val layer = rememberLayerBackdrop()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = remember(isDark) { AppGlass.style(isDark) }
    val primary = MiuixTheme.colorScheme.primary
    // The selected capsule's text is the inverse of what it sits on: the theme tint laid over the page colour.
    val selectedFill = primary.copy(alpha = 0.85f)
    val onSelected = if (selectedFill.compositeOver(base).luminance() > 0.5f) Color(0xFF1B1B1F) else Color.White
    Box(modifier = modifier.width(width.coerceIn(64.dp, 220.dp)).height(height)) {
        Box(modifier = Modifier.matchParentSize().layerBackdrop(layer).background(base))
        GlassIconButton(
            onClick = onClick,
            backdrop = layer,
            inheritTopBarMaterial = false,
            style = style,
            size = height,
            fill = if (selected) selectedFill else GlassTopAppBarDefaults.buttonFill(),
            modifier = Modifier.fillMaxSize(),
            stroke = AppGlass.buttonStroke(),
            // The rows clip to their own height, so the soft shadow of the capsules showed up as a grey strip.
            shadow = null,
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape((height) / 2),
        ) {
            Text(
                text = text,
                color = if (selected) onSelected else MiuixTheme.colorScheme.onSurface,
                style = textStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun EmbyDetailHero(
    item: EmbyItem,
    provider: EmbyBackend,
    tint: Color,
    isDark: Boolean,
    onTint: (Color) -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth().height(440.dp)) {
        EmbyImage(
            provider = provider,
            url = provider.imageUrl(item, EmbyImageType.Backdrop, 960)
                ?: provider.imageUrl(item, EmbyImageType.Primary, 960),
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 0.dp,
            contentScale = ContentScale.Crop,
            iconSize = 64.dp,
            onBitmap = { bitmap ->
                val t = bitmap.dominantTint(isDark)
                if (t != Color.Unspecified) onTint(t)
            },
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = if (isDark) 0.40f else 0.15f),
                    0.2f to Color.Transparent,
                    0.45f to Color.Transparent,
                    0.7f to tint.copy(alpha = 0.8f),
                    0.88f to tint.copy(alpha = 0.97f),
                    1f to tint,
                ),
            ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            val logoUrl = provider.imageUrl(item, EmbyImageType.Logo, 640)
            if (logoUrl != null) {
                EmbyTitleLogo(
                    provider = provider,
                    url = logoUrl,
                    textColor = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(0.72f).height(84.dp),
                )
            } else {
                Text(
                    text = item.name,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EmbyPlayButton(onClick: () -> Unit, source: Modifier) {
    val onSurface = MiuixTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .then(source)
            .clip(RoundedCornerShape(25.dp))
            .background(onSurface.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Play.toImageVector(),
            contentDescription = null,
            tint = onSurface,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(Res.string.player_play),
            color = onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
