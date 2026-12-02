package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle

@Composable
fun HomePage(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
) {
    PageList(state, scrollBehavior, contentPadding) {
        item(key = "recent-title") { SmallTitle(text = stringResource(R.string.home_recent)) }
        item(key = "recent") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                BasicComponent(
                    title = stringResource(R.string.home_recent_empty),
                    summary = stringResource(R.string.home_recent_empty_summary),
                )
            }
        }
        item(key = "library-title") { SmallTitle(text = stringResource(R.string.home_library)) }
        item(key = "library") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                BasicComponent(title = stringResource(R.string.home_library_empty))
            }
        }
    }
}
