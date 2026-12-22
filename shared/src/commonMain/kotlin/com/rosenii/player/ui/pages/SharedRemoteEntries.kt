package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.ui.PageHorizontalPadding
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle

/** Shared remote directory rows; providers inject folder and playback actions. */
fun LazyListScope.sharedRemoteEntries(
    entries: List<RemoteEntryUi>,
    onOpenFolder: (RemoteEntryUi) -> Unit,
    onPlay: (RemoteEntryUi) -> Unit,
) {
    item(key = "remote-spacer") { Spacer(Modifier.height(12.dp)) }
    items(entries, key = { "remote:${it.path}" }) { entry ->
        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
            BasicComponent(
                title = entry.name,
                summary = entry.summary,
                onClick = { if (entry.directory) onOpenFolder(entry) else onPlay(entry) },
            )
        }
    }
}

data class RemoteEntryUi(
    val name: String,
    val path: String,
    val directory: Boolean,
    val summary: String,
)
