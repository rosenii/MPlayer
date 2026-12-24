package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.network.ShelfSource
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.allShelfSources
import com.rosenii.player.ui.pages.BindRow
import com.rosenii.player.ui.pages.BindSiteItem
import com.rosenii.player.ui.pages.MusicSiteBindSheet
import com.rosenii.player.ui.pages.toBindGroups
import com.rosenii.player.ui.pages.toBindRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import top.yukonga.miuix.kmp.blur.Backdrop

private const val AUDIO_PREFIX = "audio|"

private fun ShelfSource.toRow(): BindRow = when (this) {
    is ShelfSource.Site -> entry.toBindRow()
    is ShelfSource.Iptv -> BindRow(BindSiteItem(key, name, "IPTV"), "${entry.subscriptionId}", entry.source)
    is ShelfSource.Audio -> BindRow(BindSiteItem(key, name), source.key.substringBefore(':'), source.subscriptionName)
}

/** Reads the bindable sources for the shared [MusicSiteBindSheet] and confirms the choice with a toast. */
@Composable
fun MusicBindSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    boundKeys: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    radio: Boolean = false,
    /** The app's current subscriptions (music sources and VOD sites). */
    subscriptions: suspend () -> List<Subscription> = { emptyList() },
    onMessage: (String) -> Unit = {},
) {
    var items by remember { mutableStateOf<List<BindRow>?>(null) }
    val scope = rememberCoroutineScope()

    // Read afresh every time the sheet opens, so subscriptions edited meanwhile show up.
    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        items = null
        items = withContext(Dispatchers.Default) {
            val subs = subscriptions()
            val sources = if (radio) {
                allShelfSources(subs)
            } else {
                VodAggregate.sites(subs).map { ShelfSource.Site(it) }
            }
            sources.map { it.toRow() }
        }
    }

    val split = remember(items) { items?.partition { it.item.key.startsWith(AUDIO_PREFIX) } }
    MusicSiteBindSheet(
        show = show,
        backdrop = backdrop,
        groups = remember(split) { split?.second?.toBindGroups() },
        audioGroups = remember(split) { split?.first?.toBindGroups().orEmpty() },
        boundKeys = boundKeys,
        radio = radio,
        onDismiss = onDismiss,
        onConfirm = { selected ->
            onConfirm(selected)
            scope.launch {
                onMessage(
                    if (selected.isEmpty()) {
                        getString(Res.string.music_bind_cleared)
                    } else {
                        getString(if (radio) Res.string.radio_bind_done else Res.string.music_bind_done, selected.size)
                    },
                )
            }
        },
    )
}
