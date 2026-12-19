package com.rosenii.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import top.yukonga.miuix.kmp.basic.Text

/** One row of the play queue, read from the player's media items. */
@Immutable
internal class QueueEntry(
    /** Stable across moves, so a row being dragged keeps its identity. */
    val key: String,
    val uri: String?,
    val title: String,
    val artist: String?,
    /** The cover address put into the item's metadata (a streamed song gets one once its cover is found); null for none. */
    val artwork: String? = null,
)

internal fun readQueue(player: Player): List<QueueEntry> {
    val seen = HashMap<String, Int>()
    return List(player.mediaItemCount) { index ->
        val item = player.getMediaItemAt(index)
        val meta = item.mediaMetadata
        val uri = item.localConfiguration?.uri?.toString() ?: item.requestMetadata.mediaUri?.toString()
        val base = item.mediaId.ifBlank { uri.orEmpty() }
        val nth = (seen[base] ?: 0) + 1
        seen[base] = nth
        QueueEntry(
            key = "$base#$nth",
            uri = uri,
            title = meta.title?.toString()?.takeIf { it.isNotBlank() }
                ?: uri?.substringAfterLast('/')?.substringBefore('?').orEmpty(),
            artist = meta.artist?.toString()?.takeIf { it.isNotBlank() },
            artwork = meta.artworkUri?.toString(),
        )
    }
}

private val QueueRowHeight = 60.dp

/**
 * The play queue as it is drawn inside the music player: artwork, title / artist and a drag handle per
 * row. Tapping a row plays it (or ticks it while [selecting]); dragging the handle reorders the queue.
 * The playing row is highlighted and scrolled to the top when the list first appears; the bottom edge fades out.
 */
@Composable
internal fun MusicQueueList(
    entries: List<QueueEntry>,
    currentIndex: Int,
    selecting: Boolean,
    selected: Set<String>,
    onItemClick: (Int) -> Unit,
    onToggleSelect: (String) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    titleColor: Color,
    subColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(entries.isEmpty()) {
        if (entries.isNotEmpty()) listState.scrollToItem(currentIndex.coerceIn(0, entries.size - 1))
    }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { QueueRowHeight.toPx() }
    val latestEntries by rememberUpdatedState(entries)
    val latestOnMove by rememberUpdatedState(onMove)

    LazyColumn(
        state = listState,
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(0.8f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
            val dragging = draggingKey == entry.key
            val playing = index == currentIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(QueueRowHeight)
                    .then(if (dragging) Modifier else Modifier.animateItem())
                    .zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                    .clickable { if (selecting) onToggleSelect(entry.key) else onItemClick(index) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) {
                    val ticked = entry.key in selected
                    Box(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(if (ticked) accentColor else Color.Transparent)
                            .border(2.dp, accentColor, CircleShape),
                    )
                }
                MediaThumbnail(uri = entry.artwork ?: entry.uri, isVideo = false, size = 46.dp)
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp, end = 6.dp)) {
                    Text(
                        text = entry.title,
                        color = if (playing) accentColor else titleColor,
                        fontSize = 15.sp,
                        fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.artist != null) {
                        Text(
                            text = entry.artist,
                            color = subColor,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!selecting) {
                    val handleColor = subColor
                    Canvas(
                        modifier = Modifier
                            .size(36.dp)
                            .pointerInput(entry.key) {
                                detectDragGestures(
                                    onDragStart = {
                                        draggingKey = entry.key
                                        dragOffset = 0f
                                    },
                                    onDragEnd = {
                                        draggingKey = null
                                        dragOffset = 0f
                                    },
                                    onDragCancel = {
                                        draggingKey = null
                                        dragOffset = 0f
                                    },
                                ) { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    val from = latestEntries.indexOfFirst { it.key == entry.key }
                                    if (from >= 0) {
                                        if (dragOffset > rowPx / 2 && from < latestEntries.size - 1) {
                                            latestOnMove(from, from + 1)
                                            dragOffset -= rowPx
                                        } else if (dragOffset < -rowPx / 2 && from > 0) {
                                            latestOnMove(from, from - 1)
                                            dragOffset += rowPx
                                        }
                                    }
                                }
                            },
                    ) {
                        val stroke = 2.dp.toPx()
                        val half = 7.dp.toPx()
                        val gap = 2.5.dp.toPx()
                        val cx = size.width / 2
                        val cy = size.height / 2
                        for (dy in listOf(-gap, gap)) {
                            drawLine(
                                color = handleColor,
                                start = Offset(cx - half, cy + dy),
                                end = Offset(cx + half, cy + dy),
                                strokeWidth = stroke,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }
        }
    }
}
