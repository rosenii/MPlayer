package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val GRID_COLUMNS = 2
private val GridArtworkHeight = 96.dp

/**
 * Width / height of a grid card's artwork at this window width (two columns, 8 dp gaps, 8 dp card padding). A video
 * row in the list shows its preview in this same shape, scaled down, so switching layouts keeps the picture's
 * proportions.
 */
@Composable
internal fun gridArtworkAspect(): Float {
    val widthPx = LocalWindowInfo.current.containerSize.width
    val screenWidth = with(LocalDensity.current) { widthPx.toDp() }
    val cardWidth = (screenWidth - PageHorizontalPadding * 2 - 8.dp) / GRID_COLUMNS
    return ((cardWidth - 16.dp) / GridArtworkHeight).coerceIn(1f, 2.2f)
}

/** Adds a media list in the layout chosen in Settings (single-column rows or two-column cards). */
fun LazyListScope.mediaItems(
    entries: List<MediaEntry>,
    layout: FileLayout,
    onClick: (MediaEntry) -> Unit,
    onLongClick: ((MediaEntry) -> Unit)? = null,
    descriptionOf: ((MediaEntry) -> String)? = null,
    selectedUris: Set<String>? = null,
    showPlayNext: Boolean = true,
    trailingOf: (@Composable (MediaEntry, Modifier) -> Unit)? = null,
) {
    when (layout) {
        FileLayout.List -> items(entries, key = { it.uri }) { entry ->
            MediaRowCard(
                entry = entry,
                onClick = { onClick(entry) },
                onLongClick = onLongClick?.let { { it(entry) } },
                description = descriptionOf?.invoke(entry),
                selected = selectedUris?.let { entry.uri in it },
                showPlayNext = showPlayNext,
                trailing = if (trailingOf != null) { { m -> trailingOf(entry, m) } } else null,
            )
        }

        FileLayout.Grid -> items(
            items = entries.chunked(GRID_COLUMNS),
            key = { chunk -> chunk.joinToString("|") { it.uri } },
        ) { chunk ->
            MediaGridRow(
                entries = chunk,
                onClick = onClick,
                onLongClick = onLongClick,
                descriptionOf = descriptionOf,
                selectedUris = selectedUris,
                showPlayNext = showPlayNext,
                trailingOf = trailingOf,
            )
        }
    }
}

@Composable
fun MediaGridRow(
    entries: List<MediaEntry>,
    onClick: (MediaEntry) -> Unit,
    onLongClick: ((MediaEntry) -> Unit)? = null,
    descriptionOf: ((MediaEntry) -> String)? = null,
    selectedUris: Set<String>? = null,
    showPlayNext: Boolean = true,
    trailingOf: (@Composable (MediaEntry, Modifier) -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        entries.forEach { entry ->
            MediaGridCard(
                entry = entry,
                onClick = { onClick(entry) },
                onLongClick = onLongClick?.let { { it(entry) } },
                description = descriptionOf?.invoke(entry),
                selected = selectedUris?.let { entry.uri in it },
                showPlayNext = showPlayNext,
                trailing = if (trailingOf != null) { { m -> trailingOf(entry, m) } } else null,
                modifier = Modifier.weight(1f),
            )
        }
        if (entries.size < GRID_COLUMNS) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun MediaGridCard(
    entry: MediaEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    selected: Boolean? = null,
    showPlayNext: Boolean = true,
    artwork: (@Composable (Modifier, Dp, Dp) -> Unit)? = null,
    onPlayNext: ((MediaEntry) -> Unit)? = null,
    showQualityBadge: Boolean = true,
    trailing: (@Composable (Modifier) -> Unit)? = null,
    sourceRoute: NavKey = Route.Player,
    sourceKey: String = entry.uri,
) {
    Card(
        modifier = modifier.navTransitionSource(
            route = sourceRoute,
            cornerRadius = CardDefaults.CornerRadius,
            shape = RoundedCornerShape(CardDefaults.CornerRadius),
            containerColor = MiuixTheme.colorScheme.surfaceContainer,
            sourceKey = sourceKey,
        ),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GridArtworkHeight),
            ) {
                if (artwork != null) {
                    artwork(Modifier.fillMaxSize(), 10.dp, 32.dp)
                } else {
                    MediaArtwork(
                        uri = entry.artwork ?: entry.uri,
                        isVideo = entry.isVideo,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 10.dp,
                        iconSize = 32.dp,
                    )
                }
                if (!entry.isVideo && showQualityBadge) {
                    LocalMediaQualityBadge.current?.invoke(
                        entry,
                        onClick,
                        Modifier.align(Alignment.BottomEnd).padding(4.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        color = MiuixTheme.colorScheme.onBackground,
                        fontSize = MiuixTheme.textStyles.headline1.fontSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MediaDescriptionLine(entry = entry, description = description)
                }
                if (trailing != null) {
                    trailing(Modifier.padding(start = 6.dp))
                } else {
                    EntryTrailing(entry, selected, showPlayNext, onToggle = onClick, modifier = Modifier.padding(start = 6.dp), onPlayNext = onPlayNext)
                }
            }
        }
    }
}
