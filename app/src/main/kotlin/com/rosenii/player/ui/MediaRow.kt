package com.rosenii.player.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * File rows use the same 16 dp inner padding as a folder row (ArrowPreference / BasicComponent), and the
 * thumbnail is kept no taller than the two text lines, so the text decides the height and a file row is
 * exactly as tall as a folder row. Single-line ellipsis keeps long names from growing the list.
 */
private val MediaRowInsets = 16.dp

/** Gap between the artwork and the card edge (top, bottom and start): the artwork nearly fills the row. */
private val MediaRowArtworkInset = 6.dp

/** How much of the row height a video's preview takes in the list layout. */
private const val VideoArtworkScale = 0.82f

/**
 * Makes a child invisible to intrinsic measurement. The row height is taken from the text only; without
 * this the artwork bitmap's own pixel size would be counted and stretch the row.
 */
private object NoIntrinsics : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = 0
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = 0
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = 0
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = 0
}

/** Queues a song as the next one to play; provided by the app root, null where there is no player. */
val LocalPlayNext = compositionLocalOf<((MediaEntry) -> Unit)?> { null }

/** The small "+" at the end of a music card: play this song next. */
@Composable
fun PlayNextButton(entry: MediaEntry, modifier: Modifier = Modifier, onPlayNext: ((MediaEntry) -> Unit)? = null) {
    val playNext = onPlayNext ?: LocalPlayNext.current ?: return
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .clickable { playNext(entry) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Add.toImageVector(),
            contentDescription = stringResource(R.string.library_play_next),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** What ends a card: a check box while selecting, the "+" for music otherwise. */
@Composable
fun EntryTrailing(
    entry: MediaEntry,
    selected: Boolean?,
    showPlayNext: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    /** Overrides the app's play-next action (network search results resolve their stream first). */
    onPlayNext: ((MediaEntry) -> Unit)? = null,
) {
    if (selected != null) {
        Checkbox(
            state = if (selected) ToggleableState.On else ToggleableState.Off,
            onClick = onToggle,
            modifier = modifier,
        )
    } else if (showPlayNext && !entry.isVideo && (onPlayNext != null || LocalPlayNext.current != null)) {
        PlayNextButton(entry, modifier, onPlayNext)
    }
}

/**
 * One media file row: artwork, title and summary. The title and summary are single-line with
 * ellipsis and the card has a fixed height, so rows stay aligned regardless of name length.
 */
@Composable
fun MediaRowCard(
    entry: MediaEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    selected: Boolean? = null,
    showPlayNext: Boolean = true,
    /** Replaces the local artwork (network results draw their cover); receives modifier, corner radius, icon size. */
    artwork: (@Composable (Modifier, Dp, Dp) -> Unit)? = null,
    onPlayNext: ((MediaEntry) -> Unit)? = null,
    showQualityBadge: Boolean = true,
    /** Replaces the end of the card (check box / "+"); receives the modifier carrying the end padding. */
    trailing: (@Composable (Modifier) -> Unit)? = null,
    /** Gives a custom [artwork] of a video the video preview's proportions instead of a square. */
    videoArtwork: Boolean = false,
    /** The page tapping the card opens, which the card expands into; a title favorite opens its detail page, not the player. */
    sourceRoute: NavKey = Route.Player,
    sourceKey: String = entry.uri,
) {
    Card(
        modifier = modifier
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp)
            .navTransitionSource(
                route = sourceRoute,
                cornerRadius = CardDefaults.CornerRadius,
                // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
                shape = RoundedCornerShape(CardDefaults.CornerRadius),
                containerColor = MiuixTheme.colorScheme.surfaceContainer,
                sourceKey = sourceKey,
            ),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        // The text (with the usual 16 dp above and below) decides the row height; the artwork is as tall as the
        // row minus a small inset, so it fills almost the whole row. Music is a square; a video's preview has the
        // grid card's proportions (a smaller copy of it).
        val artworkAspect = if (entry.isVideo && (artwork == null || videoArtwork)) gridArtworkAspect() else 1f
        // A video's preview is a bit smaller than the row's full height (same proportions, just scaled down).
        val artworkScale = if (entry.isVideo) VideoArtworkScale else 1f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .then(NoIntrinsics)
                    .padding(MediaRowArtworkInset)
                    .fillMaxHeight(artworkScale)
                    .aspectRatio(artworkAspect),
            ) {
                if (artwork != null) {
                    artwork(Modifier.fillMaxSize(), 12.dp, 28.dp)
                } else {
                    MediaArtwork(
                        uri = entry.artwork ?: entry.uri,
                        isVideo = entry.isVideo,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 12.dp,
                        iconSize = 28.dp,
                    )
                }
                if (!entry.isVideo && showQualityBadge) {
                    AudioQualityBadge(
                        entry = entry,
                        onClick = onClick,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp, top = MediaRowInsets, bottom = MediaRowInsets),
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
                MediaDescriptionLine(entry = entry, description = description)
            }
            val trailingModifier = Modifier.padding(start = 8.dp, end = MediaRowInsets)
            if (trailing != null) {
                trailing(trailingModifier)
            } else {
                EntryTrailing(
                    entry, selected, showPlayNext, onToggle = onClick,
                    modifier = trailingModifier,
                    onPlayNext = onPlayNext,
                )
            }
        }
    }
}
