package com.rosenii.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * File rows use the same 16 dp inner padding as a folder row (ArrowPreference / BasicComponent), and the
 * thumbnail is kept no taller than the two text lines, so the text decides the height and a file row is
 * exactly as tall as a folder row. Single-line ellipsis keeps long names from growing the list.
 */
private val MediaRowInsets = 16.dp
private val MediaRowThumbnail = 36.dp

/** Queues a song as the next one to play; provided by the app root, null where there is no player. */
val LocalPlayNext = compositionLocalOf<((MediaEntry) -> Unit)?> { null }

/** The small "+" at the end of a music card: play this song next. */
@Composable
fun PlayNextButton(entry: MediaEntry, modifier: Modifier = Modifier) {
    val playNext = LocalPlayNext.current ?: return
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .clickable { playNext(entry) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Add.toImageVector(),
            contentDescription = stringResource(R.string.library_play_next),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(18.dp),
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
) {
    if (selected != null) {
        Checkbox(
            state = if (selected) ToggleableState.On else ToggleableState.Off,
            onClick = onToggle,
            modifier = modifier,
        )
    } else if (showPlayNext && !entry.isVideo && LocalPlayNext.current != null) {
        PlayNextButton(entry, modifier)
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
) {
    var cardBounds by remember { mutableStateOf<Rect?>(null) }
    val reportSource = LocalPlayerOpenSource.current
    Card(
        modifier = modifier
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp)
            .onGloballyPositioned { cardBounds = it.boundsInRoot() },
        onClick = {
            if (selected == null) {
                cardBounds?.let { reportSource(PlayerOpenSource(it, CardDefaults.CornerRadius)) }
            }
            onClick()
        },
        onLongPress = onLongClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MediaRowInsets),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaThumbnail(
                uri = entry.uri,
                isVideo = entry.isVideo,
                size = MediaRowThumbnail,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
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
                    text = description ?: mediaDescription(entry),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            EntryTrailing(entry, selected, showPlayNext, onToggle = onClick, modifier = Modifier.padding(start = 8.dp))
        }
    }
}
