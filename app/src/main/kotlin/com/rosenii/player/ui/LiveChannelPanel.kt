package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.network.LiveSession
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The live player's channel list: a panel on the right edge (a tap on the dimmed rest closes it) listing every
 * channel of the IPTV list under its group, with the playing one highlighted and scrolled into view. A channel
 * with several sources gets a "线路 n / m" chip that cycles through them.
 */
@Composable
internal fun LiveChannelPanel(
    session: LiveSession,
    onSelect: (index: Int) -> Unit,
    onNextSource: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(session.channels) { buildRows(session) }
    val currentRow = rows.indexOfFirst { it is PanelRow.Channel && it.index == session.index }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        if (currentRow >= 0) listState.scrollToItem((currentRow - 2).coerceAtLeast(0))
    }
    val accent = MiuixTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .widthIn(max = 320.dp)
                .fillMaxWidth(0.82f)
                .background(Color(0xF2101014))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                // Swallow taps so they do not reach the dismiss layer behind.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.live_channels),
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = session.title,
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val sources = session.channel?.urls?.size ?: 0
                if (sources > 1) {
                    Text(
                        text = stringResource(R.string.live_source, session.sourceIndex + 1, sources),
                        color = accent,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.16f))
                            .clickable(onClick = onNextSource)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(rows, key = { _, row -> row.key }) { _, row ->
                    when (row) {
                        is PanelRow.Header -> Text(
                            text = row.name,
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                        )

                        is PanelRow.Channel -> {
                            val selected = row.index == session.index
                            Text(
                                text = row.name,
                                color = if (selected) accent else Color.White,
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable { if (selected) onDismiss() else onSelect(row.index) }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface PanelRow {
    val key: String

    data class Header(val name: String, val position: Int) : PanelRow {
        override val key: String get() = "h$position"
    }

    data class Channel(val name: String, val index: Int) : PanelRow {
        override val key: String get() = "c$index"
    }
}

/** Channels in list order, with a header wherever the group changes. */
private fun buildRows(session: LiveSession): List<PanelRow> = buildList {
    var group: String? = null
    session.channels.forEachIndexed { index, channel ->
        if (channel.group != group) {
            group = channel.group
            add(PanelRow.Header(channel.group, size))
        }
        add(PanelRow.Channel(channel.name, index))
    }
}
