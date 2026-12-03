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
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
fun BrowsePage(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onOpenFile: () -> Unit,
) {
    PageList(state, scrollBehavior, contentPadding) {
        item(key = "sources-title") { SmallTitle(text = stringResource(R.string.browse_sources)) }
        item(key = "sources") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                ArrowPreference(
                    title = stringResource(R.string.browse_open_file),
                    summary = stringResource(R.string.browse_open_file_summary),
                    onClick = onOpenFile,
                )
                // TODO: open the matching library screens once the media scanner exists.
                ArrowPreference(title = stringResource(R.string.browse_videos), onClick = {})
                ArrowPreference(title = stringResource(R.string.browse_music), onClick = {})
                ArrowPreference(title = stringResource(R.string.browse_folders), onClick = {})
                ArrowPreference(
                    title = stringResource(R.string.browse_network),
                    summary = stringResource(R.string.browse_network_summary),
                    onClick = {},
                )
            }
        }
    }
}
