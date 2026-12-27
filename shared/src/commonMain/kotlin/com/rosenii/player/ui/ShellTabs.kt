package com.rosenii.player.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage

/**
 * The selected bottom-bar tab. Tabs are pages of a pager so a switch slides left/right with miuix's pager spring:
 * [destination] moves immediately (bar highlight, title) and the pager catches up.
 *
 * A pager slides past every page in between, so for a switch to a tab that is not next door the target is first
 * moved next to the current page ([order]) and only that one step is animated.
 */
class ShellTabs(
    private val selected: MutableIntState,
    val pagerState: PagerState,
    private val scope: CoroutineScope,
) {
    val destination: Destination get() = Destination.entries[selected.intValue]

    /** Which tab each pager page shows. */
    internal var order by mutableStateOf(Destination.entries.toList())
        private set

    private var job: Job? = null

    fun select(destination: Destination) {
        if (destination.ordinal == selected.intValue) return
        selected.intValue = destination.ordinal
        val previous = job
        job = scope.launch {
            previous?.cancelAndJoin()
            // A switch that was interrupted continues from the tab that is mostly on screen.
            val from = order[pagerState.currentPage]
            show(from)
            val distance = destination.ordinal - from.ordinal
            if (distance == 0) return@launch
            val next = from.ordinal + distance.sign
            if (next != destination.ordinal) {
                order = order.toMutableList().apply {
                    this[next] = destination
                    this[destination.ordinal] = Destination.entries[next]
                }
            }
            pagerState.springAnimateToPage(next)
            show(destination)
        }
    }

    /** Back to the normal order with [destination] on screen, within one frame. */
    internal suspend fun show(destination: Destination) {
        order = Destination.entries.toList()
        pagerState.scrollToPage(destination.ordinal)
    }
}

/** [visible] are the tabs not hidden in Settings; a hidden one that is selected falls back to the first. */
@Composable
fun rememberShellTabs(visible: List<Destination>): ShellTabs {
    val selected = rememberSaveable { mutableIntStateOf(visible.first().ordinal) }
    val pagerState = rememberPagerState(initialPage = selected.intValue, pageCount = { Destination.entries.size })
    val scope = rememberCoroutineScope()
    val tabs = remember(selected, pagerState, scope) { ShellTabs(selected, pagerState, scope) }
    // A restored pager may have been saved in the middle of a switch.
    LaunchedEffect(tabs) {
        if (pagerState.currentPage != selected.intValue) tabs.show(tabs.destination)
    }
    LaunchedEffect(visible, tabs.destination) {
        if (tabs.destination !in visible) tabs.select(visible.first())
    }
    return tabs
}

/** The tab pages. Switching is driven by the bottom bar only; no swipe between tabs. */
@Composable
fun ShellPager(tabs: ShellTabs, page: @Composable (Destination) -> Unit) {
    HorizontalPager(
        state = tabs.pagerState,
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = false,
        verticalAlignment = Alignment.Top,
        flingBehavior = PagerDefaults.flingBehavior(
            state = tabs.pagerState,
            snapAnimationSpec = PagerNavigationSpringSpec,
        ),
        // Keyed by tab, not position: a page keeps its state while it is moved.
        key = { tabs.order[it].ordinal },
    ) { page(tabs.order[it]) }
}
