package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.formatFixed
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun EmbyCategoryCell(
    item: EmbyItem,
    provider: EmbyBackend,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            EmbyImage(
                provider = provider,
                url = provider.imageUrl(item, EmbyImageType.Primary, 360),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
            EmbyRatingBadge(item.communityRating, Modifier.align(Alignment.BottomCenter))
        }
        Text(
            text = item.name,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = embyYear(item),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun EmbyPosterCell(
    item: EmbyItem,
    provider: EmbyBackend,
    onClick: () -> Unit,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = Modifier
            .width(width)
            .then(modifier)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            EmbyImage(
                provider = provider,
                url = provider.imageUrl(item, EmbyImageType.Primary, 320),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
            EmbyRatingBadge(item.communityRating, Modifier.align(Alignment.BottomCenter))
        }
        Text(
            text = item.name,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = embyYear(item),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun EmbyLibraryCard(
    item: EmbyItem,
    provider: EmbyBackend,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = Modifier
            .width(190.dp)
            .then(modifier)
            .clickable(onClick = onClick),
    ) {
        EmbyImage(
            provider = provider,
            url = provider.imageUrl(item, EmbyImageType.Primary, 640),
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            cornerRadius = 12.dp,
        )
        Text(
            text = item.name,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp),
        )
    }
}

@Composable
fun EmbyEpisodeCard(
    item: EmbyItem,
    provider: EmbyBackend,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = resumeFraction(item)
    Column(
        modifier = Modifier
            .width(208.dp)
            .then(modifier)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            EmbyImage(
                provider = provider,
                url = provider.imageUrl(item, EmbyImageType.Backdrop, 480)
                    ?: provider.imageUrl(item, EmbyImageType.Primary, 480),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
            if (progress != null) {
                LinearProgressIndicator(
                    progress = progress,
                    height = 2.dp,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                )
            }
        }
        val cardTitle = if (item.type == "Episode" && item.episodeNumber > 0) {
            "${item.episodeNumber}. ${item.name}"
        } else {
            item.displayTitle
        }
        Text(
            text = cardTitle,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp),
        )
        if (item.runtimeMs > 0L) {
            Text(
                text = formatDuration(item.runtimeMs),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}

@Composable
private fun EmbyRatingBadge(rating: Float, modifier: Modifier = Modifier) {
    if (rating <= 0f) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.6f),
                ),
            ),
    ) {
        Text(
            text = formatFixed(rating, 1),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 5.dp),
        )
    }
}

private fun resumeFraction(item: EmbyItem): Float? {
    if (item.played || item.runtimeMs <= 0L || item.resumeMs <= 0L) return null
    return (item.resumeMs.toFloat() / item.runtimeMs).coerceIn(0f, 1f)
}

/** What an item shows as its subtitle when it has no year / meta: the generic "Movie" of VOD cards reads "Media". */
fun typeLabel(type: String): String = if (type == "Movie") "Media" else type

private fun embyYear(item: EmbyItem): String =
    when {
        item.productionYear > 0 -> item.productionYear.toString()
        // An IPTV channel: its group instead of "Video".
        item.type == "Video" && item.parentId == null && !item.seriesName.isNullOrBlank() -> item.seriesName.orEmpty()
        else -> typeLabel(item.type)
    }
