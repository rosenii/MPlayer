package com.rosenii.player.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** Horizontal inset shared by cards and the glass top bar. */
val PageHorizontalPadding = GlassTopAppBarDefaults.HorizontalPadding

/** Default distance past the top edge before [PageList]'s `onPullDown` fires on release. */
private val DefaultPullDownThreshold = 40.dp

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
    pullDownThreshold: Dp = DefaultPullDownThreshold,
    pullDownResistance: Float = 0f,
    onPullProgress: ((Float) -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val barState = scrollBehavior.state
    val onOverscroll: (Float) -> Unit = remember(barState) { { barState.overscrollOffset = it } }
    val thresholdPx = with(LocalDensity.current) { pullDownThreshold.toPx() }
    val resistance = pullDownResistance.coerceIn(0f, 0.95f)
    val currentOnPullDown by rememberUpdatedState(onPullDown)
    val currentOnProgress by rememberUpdatedState(onPullProgress)
    // Reports how far the pull has gone (1f = release now to trigger), so the page can show a hint.
    if (onPullDown != null) {
        LaunchedEffect(barState, thresholdPx) {
            snapshotFlow { (barState.overscrollOffset / thresholdPx).coerceIn(0f, 1.5f) }
                .distinctUntilChanged()
                .collect { currentOnProgress?.invoke(it) }
        }
    }
    // Sits outside overScrollVertical, so it sees the release (the fling) while the page is still stretched.
    val pullDownConnection = remember(barState, thresholdPx) {
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (barState.overscrollOffset >= thresholdPx) currentOnPullDown?.invoke()
                return Velocity.Zero
            }
        }
    }
    // A deliberate pull: consume part of the downward drag before the page overscrolls, so the
    // gesture needs more travel instead of triggering on a small flick.
    val pullDownDragConnection = remember(state, resistance) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || state.canScrollBackward) {
                    return Offset.Zero
                }
                return Offset(0f, available.y * resistance)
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
            .then(
                if (onPullDown != null && resistance > 0f) {
                    Modifier.nestedScroll(pullDownDragConnection)
                } else {
                    Modifier
                },
            )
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
