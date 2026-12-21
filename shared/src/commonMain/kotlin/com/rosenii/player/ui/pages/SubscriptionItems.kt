package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.Subscription
import com.rosenii.player.ui.PageHorizontalPadding
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The cards of one 订阅源 section (站点 / IPTV / 订阅): one per row in list layout, two per row in grid
 * layout, following the same 网格 / 列表 choice as the 网络源 tab.
 */
fun <T> LazyListScope.subscriptionItems(
    entries: List<T>,
    grid: Boolean,
    keyOf: (T) -> String,
    title: (T) -> String,
    summary: @Composable (T) -> String,
    onLongPress: ((T) -> Unit)? = null,
    onClick: ((T) -> Unit)? = null,
    sourceOf: @Composable (T) -> Modifier = { Modifier },
    /** Drawn over the card's top-right corner (a status dot or label). */
    overlay: @Composable BoxScope.(T) -> Unit = {},
    /** Space kept free at the end of a card's title for the [overlay] (grid cards). */
    titleReserve: @Composable (T) -> androidx.compose.ui.unit.Dp = { 0.dp },
    /** Same, for the list layout (where the [overlay] sits over the card's [BasicComponent]). */
    listTitleReserve: @Composable (T) -> androidx.compose.ui.unit.Dp = { 0.dp },
    /** Select mode: a tick box shows on each card and tapping a card ticks it ([isSelected] / [onToggle]). */
    selectionMode: Boolean = false,
    isSelected: (T) -> Boolean = { false },
    onToggle: (T) -> Unit = {},
) {
    val tap: (T) -> (() -> Unit)? = { entry ->
        if (selectionMode) ({ onToggle(entry) }) else onClick?.let { { it(entry) } }
    }
    val press: (T) -> (() -> Unit)? = { entry ->
        if (selectionMode) ({ onToggle(entry) }) else onLongPress?.let { { it(entry) } }
    }
    if (!grid) {
        items(entries, key = keyOf) { entry ->
            Card(
                modifier = Modifier
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(bottom = 8.dp)
                    .then(sourceOf(entry)),
                onClick = tap(entry),
                onLongPress = press(entry),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        modifier = Modifier.padding(end = listTitleReserve(entry)),
                        title = title(entry),
                        summary = summary(entry),
                        endActions = {
                            if (selectionMode) {
                                Checkbox(
                                    state = if (isSelected(entry)) ToggleableState.On else ToggleableState.Off,
                                    onClick = { onToggle(entry) },
                                )
                            }
                        },
                    )
                    overlay(entry)
                }
            }
        }
        return
    }
    items(items = entries.chunked(2), key = { chunk -> chunk.joinToString("|", transform = keyOf) }) { chunk ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PageHorizontalPadding)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chunk.forEach { entry ->
                Card(
                    modifier = Modifier.weight(1f).then(sourceOf(entry)),
                    onClick = tap(entry),
                    onLongPress = press(entry),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(
                                text = title(entry),
                                color = MiuixTheme.colorScheme.onBackground,
                                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(end = titleReserve(entry)),
                            )
                            Text(
                                text = summary(entry),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            if (selectionMode) {
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                    Checkbox(
                                        state = if (isSelected(entry)) ToggleableState.On else ToggleableState.Off,
                                        onClick = { onToggle(entry) },
                                    )
                                }
                            }
                        }
                        overlay(entry)
                    }
                }
            }
            if (chunk.size < 2) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

fun subscriptionRows(list: List<Subscription>, grid: Boolean, expandedIds: Set<Long>): List<List<Subscription>> =
    if (grid) {
        buildList {
            var pending: Subscription? = null
            for (subscription in list) {
                if (subscription.id in expandedIds) {
                    pending?.let { add(listOf(it)) }
                    pending = null
                    add(listOf(subscription))
                } else if (pending == null) {
                    pending = subscription
                } else {
                    add(listOf(pending, subscription))
                    pending = null
                }
            }
            pending?.let { add(listOf(it)) }
        }
    } else {
        list.map { listOf(it) }
    }
