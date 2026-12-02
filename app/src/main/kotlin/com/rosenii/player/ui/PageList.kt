package com.rosenii.player.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.utils.overScrollVertical

/** Horizontal inset shared by cards and the glass top bar. */
val PageHorizontalPadding = GlassTopAppBarDefaults.HorizontalPadding

/** Scrolling page body wired to the collapsing glass top bar. */
@Composable
fun PageList(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    content: LazyListScope.() -> Unit,
) {
    val barState = scrollBehavior.state
    val onOverscroll: (Float) -> Unit = remember(barState) { { barState.overscrollOffset = it } }
    LazyColumn(
        state = state,
        modifier = Modifier
            .fillMaxSize()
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
