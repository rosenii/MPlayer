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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.*
import com.rosenii.player.network.LiveSession
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The live player's channel list: a panel on the right edge (a tap on the dimmed rest closes it) listing every
 * group of the IPTV list on the left and the selected group's channels on the right, with the playing one highlighted and scrolled into view. A channel
 * with several sources gets a "线路 n / m" chip that cycles through them.
 */
@Composable
fun LiveChannelPanel(
    session: LiveSession,
    onSelect: (index: Int) -> Unit,
    onNextSource: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Left: the groups; right: the channels of the selected group. Opens on the playing channel's group.
    val groups = remember(session.channels) {
        val map = LinkedHashMap<String, MutableList<Int>>()
        session.channels.forEachIndexed { index, channel -> map.getOrPut(channel.group) { ArrayList() }.add(index) }
        map.map { it.key to it.value }
    }
    var selectedGroup by remember { mutableIntStateOf(groups.indexOfFirst { session.index in it.second }.coerceAtLeast(0)) }
    val members = groups.getOrNull(selectedGroup)?.second.orEmpty()
    val groupState = rememberLazyListState()
    val channelState = rememberLazyListState()
    LaunchedEffect(Unit) {
        groupState.scrollToItem((selectedGroup - 2).coerceAtLeast(0))
    }
    LaunchedEffect(selectedGroup) {
        val position = members.indexOf(session.index)
        channelState.scrollToItem(if (position >= 0) (position - 2).coerceAtLeast(0) else 0)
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
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.92f)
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
                        text = stringResource(Res.string.live_channels),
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
                        text = stringResource(Res.string.live_source, session.sourceIndex + 1, sources),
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
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = groupState,
                    modifier = Modifier.width(110.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.05f)),
                ) {
                    itemsIndexed(groups, key = { index, _ -> "g$index" }) { index, (name, _) ->
                        val selected = index == selectedGroup
                        Text(
                            text = name,
                            color = if (selected) accent else Color.White.copy(alpha = 0.85f),
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { selectedGroup = index }
                                .padding(horizontal = 12.dp, vertical = 13.dp),
                        )
                    }
                }
                LazyColumn(state = channelState, modifier = Modifier.weight(1f).fillMaxHeight()) {
                    itemsIndexed(members, key = { _, index -> "c$index" }) { _, index ->
                        val selected = index == session.index
                        Text(
                            text = session.channels[index].name,
                            color = if (selected) accent else Color.White,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 1.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { if (selected) onDismiss() else onSelect(index) }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                        )
                    }
                }
            }
        }
    }
}
