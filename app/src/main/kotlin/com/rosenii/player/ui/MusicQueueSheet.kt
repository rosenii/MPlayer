package com.rosenii.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One row of the play queue, read from the player's media items. */
private class QueueRow(val title: String, val artist: String?)

/**
 * The current play queue (by default the audio files of the playing song's folder). Tapping a row jumps
 * to it; the playing row is highlighted and scrolled into view when the sheet opens.
 */
@Composable
internal fun MusicQueueSheet(
    show: Boolean,
    player: Player,
    currentIndex: Int,
    queueSize: Int,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
) {
    val rows = remember(show, queueSize) {
        if (!show) {
            emptyList()
        } else {
            List(player.mediaItemCount) { index ->
                val meta = player.getMediaItemAt(index).mediaMetadata
                QueueRow(
                    title = meta.title?.toString().orEmpty(),
                    artist = meta.artist?.toString()?.takeIf { it.isNotBlank() },
                )
            }
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(show) {
        if (show) listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
    }
    GlassBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.music_queue),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(bottom = 24.dp),
        ) {
            itemsIndexed(rows) { index, row ->
                val playing = index == currentIndex
                val color = if (playing) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            player.seekTo(index, 0L)
                            player.play()
                        }
                        .padding(horizontal = 28.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = (index + 1).toString(),
                        color = if (playing) color else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.width(26.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = row.title,
                            color = color,
                            fontSize = 16.sp,
                            fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (row.artist != null) {
                            Text(
                                text = row.artist,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
