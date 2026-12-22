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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.formatFixed
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbySection
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.emby_my_media
import com.rosenii.player.resources.emby_view_all
import com.rosenii.player.resources.library_empty_items
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

val HeroHeight = 600.dp

/**
 * The native Emby home: hero pager, "My media" and one shelf per library. The platform supplies the page frame
 * ([scaffold]: top bar and background) and the card transition modifiers.
 */
@Composable
fun EmbyHomeContent(
    home: EmbyHome,
    provider: EmbyBackend,
    bottomPadding: Dp,
    onOpenLibrary: (EmbyItem) -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
    detailSource: @Composable (EmbyItem) -> Modifier,
    librarySource: @Composable (EmbyItem) -> Modifier,
    scaffold: @Composable (listState: LazyListState, background: Color, content: @Composable () -> Unit) -> Unit,
) {
    val listState = rememberLazyListState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val surface = MiuixTheme.colorScheme.surface
    val pagerState = rememberPagerState(pageCount = { home.featured.size })
    // Tint of every hero cover, so the page background below the hero can continue the current cover's colour.
    val tints = remember { mutableStateMapOf<String, Color>() }
    val currentId = home.featured.getOrNull(pagerState.currentPage)?.id
    val tintTarget = currentId?.let { tints["$it:$isDark"] } ?: surface
    val tint by animateColorAsState(tintTarget, tween(300), label = "emby-home-tint")
    // The whole page, not just the area under the hero, takes the cover's colour, so nothing turns plain
    // white/black once the hero has scrolled away.
    scaffold(listState, tint) {
        LazyColumn(
            state = listState,
            overscrollEffect = null,
            contentPadding = PaddingValues(bottom = bottomPadding + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (home.featured.isNotEmpty()) {
                item(key = "emby-hero") {
                    EmbyHeroPager(
                        featured = home.featured,
                        provider = provider,
                        detailSource = detailSource,
                        pagerState = pagerState,
                        onTint = { id, color -> tints["$id:$isDark"] = color },
                        onOpenDetail = onOpenDetail,
                    )
                }
            } else {
                item(key = "emby-home-top-space") {
                    Spacer(Modifier.height(statusTop + 70.dp))
                }
            }
            item(key = "emby-my-media") {
                EmbyMyMediaRow(
                    libraries = home.libraries,
                    provider = provider,
                    librarySource = librarySource,
                    onOpenLibrary = onOpenLibrary,
                )
            }
            items(home.sections, key = { "section-${it.library.id}" }) { section ->
                EmbySectionRow(
                    section = section,
                    provider = provider,
                    detailSource = detailSource,
                    librarySource = librarySource,
                    onViewAll = { onOpenLibrary(section.library) },
                    onOpenDetail = onOpenDetail,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop + 100.dp)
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
 * The title logo over the cover. Logos are usually white, which vanishes on a light page; when the logo's
 * brightness would clash with the text colour of this page it is drawn as a single-colour silhouette in
 * [textColor] instead, so it is readable on both themes and never replaced by plain text.
 */
@Composable
fun EmbyTitleLogo(
    provider: EmbyBackend,
    url: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    var logo by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var brightness by remember(url) { mutableStateOf<Float?>(null) }
    LaunchedEffect(logo) {
        val bitmap = logo ?: return@LaunchedEffect
        brightness = withContext(Dispatchers.Default) { logoBrightness(bitmap) }
    }
    val backgroundDark = textColor.luminance() > 0.5f
    val b = brightness
    val clash = b != null && ((backgroundDark && b < 0.4f) || (!backgroundDark && b > 0.6f))
    EmbyImage(
        provider = provider,
        url = url,
        modifier = modifier,
        cornerRadius = 0.dp,
        contentScale = ContentScale.Fit,
        iconSize = 0.dp,
        transparentBackground = true,
        colorFilter = if (clash) ColorFilter.tint(textColor) else null,
        onBitmap = { logo = it },
    )
}

/** Average brightness (0..1) of the visible pixels of a logo. */
private fun logoBrightness(image: ImageBitmap): Float {
    val w = image.width
    val h = image.height
    if (w <= 0 || h <= 0) return 0.5f
    val pixels = IntArray(w * h)
    image.readPixels(pixels)
    val stepX = maxOf(1, w / 48)
    val stepY = maxOf(1, h / 48)
    var sum = 0.0
    var weight = 0.0
    for (y in 0 until h step stepY) {
        for (x in 0 until w step stepX) {
            val c = pixels[y * w + x]
            val a = (c ushr 24) / 255.0
            if (a < 0.1) continue
            val r = ((c shr 16) and 0xFF) / 255.0
            val g = ((c shr 8) and 0xFF) / 255.0
            val bl = (c and 0xFF) / 255.0
            sum += a * (0.299 * r + 0.587 * g + 0.114 * bl)
            weight += a
        }
    }
    return if (weight == 0.0) 0.5f else (sum / weight).toFloat()
}

@Composable
private fun EmbyHeroPager(
    featured: List<EmbyItem>,
    provider: EmbyBackend,
    detailSource: @Composable (EmbyItem) -> Modifier,
    pagerState: PagerState,
    onTint: (String, Color) -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    LaunchedEffect(featured.size) {
        if (featured.isNotEmpty() && pagerState.currentPage > featured.lastIndex) {
            pagerState.scrollToPage(0)
        }
    }
    val dot = MiuixTheme.colorScheme.onSurface
    Box(modifier = Modifier.fillMaxWidth().height(HeroHeight)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            EmbyHeroPage(
                item = featured[index],
                provider = provider,
                detailSource = detailSource,
                onTint = { onTint(featured[index].id, it) },
                onClick = { onOpenDetail(featured[index]) },
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            repeat(featured.size) { index ->
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (index == pagerState.currentPage) dot.copy(alpha = 0.9f)
                            else dot.copy(alpha = 0.3f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun EmbyHeroPage(
    item: EmbyItem,
    provider: EmbyBackend,
    detailSource: @Composable (EmbyItem) -> Modifier,
    onTint: (Color) -> Unit,
    onClick: () -> Unit,
) {
    val surface = MiuixTheme.colorScheme.surface
    val fg = MiuixTheme.colorScheme.onSurface
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    var coverTint by remember(item.id, isDark) { mutableStateOf(Color.Unspecified) }
    val end = if (coverTint != Color.Unspecified) coverTint else surface
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(detailSource(item))
            .clickable(onClick = onClick),
    ) {
        EmbyImage(
            provider = provider,
            url = provider.imageUrl(item, EmbyImageType.Backdrop, 960)
                ?: provider.imageUrl(item, EmbyImageType.Primary, 960),
            // A channel logo is shown whole in the clear upper part of the cover (above the title), not cropped.
            modifier = if (provider.playsOnOpen) {
                Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 96.dp, bottom = 190.dp)
            } else {
                Modifier.fillMaxSize()
            },
            cornerRadius = 0.dp,
            contentScale = ContentScale.Crop,
            iconSize = 64.dp,
            transparentBackground = provider.playsOnOpen,
            onBitmap = { bitmap ->
                val t = bitmap.dominantTint(isDark)
                if (t != Color.Unspecified) {
                    coverTint = t
                    onTint(t)
                }
            },
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = if (isDark) 0.40f else 0.15f),
                    0.22f to Color.Transparent,
                    0.38f to Color.Transparent,
                    0.62f to end.copy(alpha = 0.8f),
                    0.8f to end.copy(alpha = 0.96f),
                    1f to end,
                ),
            ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val logoUrl = provider.imageUrl(item, EmbyImageType.Logo, 640)
            if (logoUrl != null) {
                EmbyTitleLogo(
                    provider = provider,
                    url = logoUrl,
                    textColor = fg,
                    modifier = Modifier.fillMaxWidth(0.74f).height(88.dp),
                )
            } else {
                Text(
                    text = item.name,
                    color = fg,
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(14.dp))
            EmbyHeroMetaLine(item, color = fg.copy(alpha = 0.9f))
            item.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = overview,
                    color = fg.copy(alpha = 0.82f),
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.communityRating > 0f) {
                Spacer(Modifier.height(12.dp))
                EmbyHeroRating(item.communityRating, color = fg)
            }
        }
    }
}

/** "★ 8.2 | 2026 | 动画,剧情 | TV-14": one centered line, the content rating drawn as an outlined tag. */
@Composable
fun EmbyHeroMetaLine(
    item: EmbyItem,
    color: Color = Color.White.copy(alpha = 0.9f),
    showRating: Boolean = false,
) {
    val parts = ArrayList<String>(2)
    if (item.productionYear > 0) parts += item.productionYear.toString()
    if (item.genres.isNotEmpty()) parts += item.genres.take(3).joinToString(",")
    val text = parts.joinToString("  |  ")
    val rating = item.officialRating?.takeIf { it.isNotBlank() }
    val hasRating = showRating && item.communityRating > 0f
    val sep: @Composable () -> Unit = {
        Text(text = "  |  ", color = color, fontSize = 14.sp)
    }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasRating) {
            Text(text = "\u2605", color = Color(0xFFF5C518), fontSize = 14.sp)
            Text(text = " ${formatFixed(item.communityRating, 1)}", color = color, fontSize = 14.sp, maxLines = 1)
        }
        if (text.isNotEmpty()) {
            if (hasRating) sep()
            Text(
                text = text,
                color = color,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (rating != null) {
            if (hasRating || text.isNotEmpty()) sep()
            Text(
                text = rating,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier
                    .border(0.8.dp, color.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
fun EmbyHeroRating(rating: Float, color: Color = Color.White) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "★",
            color = Color(0xFFF5C518),
            fontSize = 17.sp,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = formatFixed(rating, 1),
            color = color,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun EmbyMyMediaRow(
    libraries: List<EmbyItem>,
    provider: EmbyBackend,
    librarySource: @Composable (EmbyItem) -> Modifier,
    onOpenLibrary: (EmbyItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(Res.string.emby_my_media),
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 8.dp, bottom = 10.dp),
        )
        if (libraries.isEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageHorizontalPadding),
            ) {
                BasicComponent(title = stringResource(Res.string.library_empty_items))
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(libraries, key = { "library-${it.id}" }) { library ->
                    EmbyLibraryCard(
                        item = library,
                        provider = provider,
                        onClick = { onOpenLibrary(library) },
                        modifier = librarySource(library),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmbySectionRow(
    section: EmbySection,
    provider: EmbyBackend,
    detailSource: @Composable (EmbyItem) -> Modifier,
    librarySource: @Composable (EmbyItem) -> Modifier,
    onViewAll: () -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = section.library.name,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .then(librarySource(section.library))
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onViewAll)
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
        // Same breathing room under the title as "My media" has above its cards.
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(section.items, key = { "section-item-${it.id}" }) { item ->
                EmbyPosterCell(
                    item = item,
                    provider = provider,
                    onClick = { onOpenDetail(item) },
                    width = 104.dp,
                    modifier = detailSource(item),
                )
            }
        }
    }
}
