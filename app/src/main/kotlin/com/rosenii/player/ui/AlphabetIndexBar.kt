package com.rosenii.player.ui

import android.icu.text.Transliterator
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
import java.util.concurrent.ConcurrentHashMap
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TOUCH_EXTRA = 8.dp

private val LETTERS = ('A'..'Z').map { it.toString() }

private val hanToLatin: Transliterator? by lazy {
    try {
        Transliterator.getInstance("Han-Latin; Latin-ASCII")
    } catch (_: Exception) {
        null
    }
}

/** Index letter by first character: a library repeats the same few hundred characters, ICU is slow per call. */
private val letterOfChar = ConcurrentHashMap<Char, String>()

/** "A".."Z" for the first letter of [text] (Chinese by pinyin), "#" for digits, symbols and the rest. */
internal fun indexLetter(text: String): String {
    val first = text.trim().firstOrNull() ?: return "#"
    return letterOfChar.getOrPut(first) {
        val latin = if (first.code < 128) first.toString() else {
            try {
                hanToLatin?.transliterate(first.toString()).orEmpty()
            } catch (_: Exception) {
                ""
            }
        }
        val c = latin.firstOrNull { it.isLetter() }?.uppercaseChar()
        if (c != null && c in 'A'..'Z') c.toString() else "#"
    }
}

/**
 * Quick-scroll strip for a list sorted by name: "# A-Z" top to bottom when [ascending], "Z-A #" when not.
 * Tapping or dragging jumps to the first item of that letter (or the next letter that has items) and
 * vibrates each time the letter changes.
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
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val order = remember(ascending) { if (ascending) listOf("#") + LETTERS else LETTERS.reversed() + "#" }
    // Worked out in the background: on the first open of a big music library the ICU pinyin lookups held up
    // the page's first frame (and with it the opening transition). The letters light up once it is done.
    val firstIndex by produceState<Map<String, Int>>(emptyMap(), names) {
        value = withContext(Dispatchers.Default) {
            val map = HashMap<String, Int>()
            names.forEachIndexed { i, n -> map.getOrPut(indexLetter(n)) { i } }
            map
        }
    }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var active by remember { mutableIntStateOf(-1) }
    val currentLazyIndexOf by rememberUpdatedState(lazyIndexOf)
    // The grey strip only shows while the bar is being touched; otherwise just the letters.
    val bgAlpha by animateFloatAsState(if (active >= 0) 0.08f else 0f, label = "indexBarBg")

    fun select(slot: Int) {
        if (names.isEmpty()) return
        val slotIndex = slot.coerceIn(0, order.lastIndex)
        // The tapped letter, or the next one in display order that has items; the last item otherwise.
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
        // The letters sit in the gutter between the cards' right edge and the screen edge; the touch area
        // reaches a little further left so the strip is still easy to hit.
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
