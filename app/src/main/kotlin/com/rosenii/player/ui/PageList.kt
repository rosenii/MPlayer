package com.rosenii.player.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** Horizontal inset shared by cards and the glass top bar. */
val PageHorizontalPadding = GlassTopAppBarDefaults.HorizontalPadding

/** How far the page must be pulled down past its top edge for [PageList]'s `onPullDown` to fire on release. */
private val PullDownThreshold = 40.dp

/**
 * Scrolling page body wired to the collapsing glass top bar. When [onPullDown] is set, releasing the page
 * after pulling it down past the top edge (the elastic over-scroll) calls it once.
 */
@Composable
fun PageList(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onPullDown: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val barState = scrollBehavior.state
    val onOverscroll: (Float) -> Unit = remember(barState) { { barState.overscrollOffset = it } }
    val thresholdPx = with(LocalDensity.current) { PullDownThreshold.toPx() }
    val currentOnPullDown by rememberUpdatedState(onPullDown)
    // Sits outside overScrollVertical, so it sees the release (the fling) while the page is still stretched.
    val pullDownConnection = remember(barState, thresholdPx) {
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (barState.overscrollOffset >= thresholdPx) currentOnPullDown?.invoke()
                return Velocity.Zero
            }
        }
    }
    LazyColumn(
        state = state,
        modifier = Modifier
            .fillMaxSize()
            // Miuix: vibrate when a scroll/fling reaches the top or bottom edge.
            .scrollEndHaptic()
            .then(if (onPullDown != null) Modifier.nestedScroll(pullDownConnection) else Modifier)
            .overScrollVertical(onOffsetChanged = onOverscroll)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        overscrollEffect = null,
        contentPadding = contentPadding,
        content = {
            content()
            item(key = "page-bottom-spacer") { Spacer(Modifier.height(24.dp)) }
        },
    )
}
