package com.rosenii.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TOUCH_EXTRA = 8.dp
private val LETTERS = ('A'..'Z').map { it.toString() }

/** Platform-neutral fallback letter: first ASCII letter upper-cased, otherwise "#". */
fun defaultIndexLetter(text: String): String {
    val c = text.trim().firstOrNull { it.isLetter() }?.uppercaseChar()
    return if (c != null && c in 'A'..'Z') c.toString() else "#"
}

/**
 * Quick-scroll strip for a list sorted by name. [letterOf] lets Android use ICU pinyin lookup while other platforms
 * can supply their own mapping.
 *
 * @param names the item names in the list's current order.
 * @param lazyIndexOf maps an index in [names] to the matching LazyColumn item index.
 */
@Composable
fun AlphabetIndexBar(
    names: List<String>,
    ascending: Boolean,
    listState: LazyListState,
    lazyIndexOf: (Int) -> Int,
    modifier: Modifier = Modifier,
    letterOf: (String) -> String = ::defaultIndexLetter,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val order = remember(ascending) { if (ascending) listOf("#") + LETTERS else LETTERS.reversed() + "#" }
    val firstIndex by produceState<Map<String, Int>>(emptyMap(), names, letterOf) {
        value = withContext(Dispatchers.Default) {
            val map = HashMap<String, Int>()
            names.forEachIndexed { i, n -> map.getOrPut(letterOf(n)) { i } }
            map
        }
    }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var active by remember { mutableIntStateOf(-1) }
    val currentLazyIndexOf by rememberUpdatedState(lazyIndexOf)
    val bgAlpha by animateFloatAsState(if (active >= 0) 0.08f else 0f, label = "indexBarBg")

    fun select(slot: Int) {
        if (names.isEmpty()) return
        val slotIndex = slot.coerceIn(0, order.lastIndex)
        val target = (slotIndex..order.lastIndex).firstNotNullOfOrNull { firstIndex[order[it]] } ?: names.lastIndex
        if (slotIndex != active) {
            active = slotIndex
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        scope.launch { listState.scrollToItem(currentLazyIndexOf(target)) }
    }

    fun slotAt(y: Float): Int {
        val h = barSize.height.coerceAtLeast(1)
        return ((y / h) * order.size).toInt().coerceIn(0, order.lastIndex)
    }

    Box(modifier = modifier.fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
        Column(
            modifier = Modifier
                .width(PageHorizontalPadding + TOUCH_EXTRA)
                .fillMaxHeight(0.8f)
                .onSizeChanged { barSize = it }
                .pointerInput(order, firstIndex, names) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        select(slotAt(down.position.y))
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            change.consume()
                            select(slotAt(change.position.y))
                        }
                        active = -1
                    }
                }
                .padding(start = TOUCH_EXTRA)
                .clip(RoundedCornerShape(PageHorizontalPadding / 2))
                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = bgAlpha)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            order.forEachIndexed { i, letter ->
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = letter,
                        fontSize = 10.sp,
                        fontWeight = if (i == active) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        color = if (i == active) MiuixTheme.colorScheme.primary else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(
                                alpha = if (firstIndex.containsKey(letter)) 1f else 0.4f,
                            )
                        },
                    )
                }
            }
        }
        if (active in order.indices) {
            Box(
                modifier = Modifier
                    .padding(end = PageHorizontalPadding + TOUCH_EXTRA + 8.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = order[active],
                    color = MiuixTheme.colorScheme.onPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
