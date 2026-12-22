package com.rosenii.player.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.R
import com.rosenii.player.network.ShelfSource
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.allShelfSources
import com.rosenii.player.ui.pages.BindSiteGroup
import com.rosenii.player.ui.pages.BindSiteItem
import com.rosenii.player.ui.pages.MusicSiteBindSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.blur.Backdrop

private const val AUDIO_PREFIX = "audio|"

private class BindItem(val item: BindSiteItem, val groupId: String, val groupName: String)

private fun ShelfSource.toBindItem(): BindItem = when (this) {
    is ShelfSource.Site -> BindItem(BindSiteItem(key, name), "${entry.subscriptionId}", entry.source)
    is ShelfSource.Iptv -> BindItem(BindSiteItem(key, name, "IPTV"), "${entry.subscriptionId}", entry.source)
    is ShelfSource.Audio -> BindItem(BindSiteItem(key, name), source.key.substringBefore(':'), source.subscriptionName)
}

private fun List<BindItem>.toGroups(): List<BindSiteGroup> =
    groupBy { it.groupId }.values.map { group -> BindSiteGroup(group.first().groupName, group.map { it.item }) }

/** Reads the bindable sources for the shared [MusicSiteBindSheet] and confirms the choice with a toast. */
@Composable
fun MusicBindSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    boundKeys: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    radio: Boolean = false,
) {
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<BindItem>?>(null) }

    // Read afresh every time the sheet opens, so subscriptions edited meanwhile show up.
    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        items = null
        items = withContext(Dispatchers.IO) {
            val sources = if (radio) {
                allShelfSources(context)
            } else {
                VodAggregate.sites(SubscriptionStore(context).load()).map { ShelfSource.Site(it) }
            }
            sources.map { it.toBindItem() }
        }
    }

    val split = remember(items) { items?.partition { it.item.key.startsWith(AUDIO_PREFIX) } }
    MusicSiteBindSheet(
        show = show,
        backdrop = backdrop,
        groups = remember(split) { split?.second?.toGroups() },
        audioGroups = remember(split) { split?.first?.toGroups().orEmpty() },
        boundKeys = boundKeys,
        radio = radio,
        onDismiss = onDismiss,
        onConfirm = { selected ->
            Toast.makeText(
                context,
                if (selected.isEmpty()) {
                    context.getString(R.string.music_bind_cleared)
                } else {
                    context.getString(if (radio) R.string.radio_bind_done else R.string.music_bind_done, selected.size)
                },
                Toast.LENGTH_SHORT,
            ).show()
            onConfirm(selected)
        },
    )
}
