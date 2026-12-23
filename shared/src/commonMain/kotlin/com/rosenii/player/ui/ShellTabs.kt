package com.rosenii.player.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage

/**
 * The selected bottom-bar tab. Tabs are pages of a pager so a switch slides left/right with miuix's pager spring:
 * [destination] moves immediately (bar highlight, title) and the pager catches up.
 */
class ShellTabs(
    private val selected: MutableIntState,
    val pagerState: PagerState,
    private val scope: CoroutineScope,
) {
    val destination: Destination get() = Destination.entries[selected.intValue]

    fun select(destination: Destination) {
        val index = destination.ordinal
        if (index != selected.intValue) {
            selected.intValue = index
            scope.launch { pagerState.springAnimateToPage(index) }
        }
    }
}

/** [visible] are the tabs not hidden in Settings; a hidden one that is selected falls back to the first. */
@Composable
fun rememberShellTabs(visible: List<Destination>): ShellTabs {
    val selected = rememberSaveable { mutableIntStateOf(visible.first().ordinal) }
    val pagerState = rememberPagerState(initialPage = selected.intValue, pageCount = { Destination.entries.size })
    val tabs = ShellTabs(selected, pagerState, rememberCoroutineScope())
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
        key = { it },
    ) { page(Destination.entries[it]) }
}
