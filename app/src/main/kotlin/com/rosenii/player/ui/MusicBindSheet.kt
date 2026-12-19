package com.rosenii.player.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.network.ShelfSource
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.allShelfSources
import com.rosenii.player.network.VodAggregate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class BindItem(val key: String, val name: String, val summary: String?, val groupId: String, val groupName: String)

/** The items of one subscription, as listed in the group menu of [MusicBindSheet]. */
private data class BindGroup(val name: String, val items: List<BindItem>)

private fun ShelfSource.toBindItem(): BindItem = when (this) {
    is ShelfSource.Site -> BindItem(key, name, null, "${entry.subscriptionId}", entry.source)
    is ShelfSource.Iptv -> BindItem(key, name, "IPTV", "${entry.subscriptionId}", entry.source)
    is ShelfSource.Audio -> BindItem(key, name, null, source.key.substringBefore(':'), source.subscriptionName)
}

private const val AUDIO_PREFIX = "audio|"
private const val TAB_AUDIO = 1

/**
 * 绑定音乐站点: a glass bottom sheet. The first row is the subscription (订阅源) menu; below it the sites of the
 * chosen subscription, several of which can be ticked (ticks are kept while switching subscription), and the
 * button at the bottom binds everything ticked. Binding nothing clears the binding.
 *
 * With [radio] (广播电台) a tab row on top splits it into 订阅源 (sites and IPTV lists) and 音源 (music sources).
 */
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
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var tab by remember { mutableIntStateOf(0) }
    // The chosen subscription of each tab.
    var siteGroupIndex by remember { mutableIntStateOf(0) }
    var audioGroupIndex by remember { mutableIntStateOf(0) }

    // Read afresh every time the sheet opens, so subscriptions edited meanwhile show up.
    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        items = null
        val loaded = withContext(Dispatchers.IO) {
            val sources = if (radio) {
                allShelfSources(context)
            } else {
                VodAggregate.sites(SubscriptionStore(context).load()).map { ShelfSource.Site(it) }
            }
            sources.map { it.toBindItem() }
        }
        val available = loaded.mapTo(HashSet()) { it.key }
        selected = boundKeys.filterTo(LinkedHashSet()) { it in available }
        // Start on the tab and the subscription that already have something bound.
        val (audio, other) = loaded.partition { it.key.startsWith(AUDIO_PREFIX) }
        fun boundGroup(list: List<BindItem>) = list.groupBy { it.groupId }.values
            .indexOfFirst { group -> group.any { it.key in selected } }.coerceAtLeast(0)
        siteGroupIndex = boundGroup(other)
        audioGroupIndex = boundGroup(audio)
        tab = if (selected.isNotEmpty() && selected.all { it.startsWith(AUDIO_PREFIX) }) TAB_AUDIO else 0
        items = loaded
    }

    val audioTab = radio && tab == TAB_AUDIO
    val groups = remember(items, audioTab) {
        items.orEmpty().filter { it.key.startsWith(AUDIO_PREFIX) == audioTab }
            .groupBy { it.groupId }.values.map { BindGroup(it.first().groupName, it) }
    }
    val groupIndex = if (audioTab) audioGroupIndex else siteGroupIndex
    val current = groups.getOrNull(groupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0)))

    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(if (radio) R.string.discover_radio_bind else R.string.music_bind_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            if (radio) {
                GlassTabRow(
                    tabs = listOf(stringResource(R.string.music_bind_group), stringResource(R.string.radio_bind_tab_audio)),
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    backdrop = backdrop,
                    surfaceAlpha = 1f,
                    height = GlassTabRowDefaults.NeutralHeight,
                    colors = GlassTabRowDefaults.neutralColors(),
                )
                Spacer(Modifier.height(12.dp))
            }
            when {
                items == null -> Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) { InfiniteProgressIndicator() }

                current == null -> Text(
                    text = stringResource(if (audioTab) R.string.radio_bind_empty_audio else R.string.music_bind_empty),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 24.dp),
                )

                else -> {
                    Card {
                        GlassDropdownPreference(
                            title = stringResource(R.string.music_bind_group),
                            items = groups.map { it.name },
                            selectedIndex = groups.indexOf(current),
                            onSelectedIndexChange = { if (audioTab) audioGroupIndex = it else siteGroupIndex = it },
                            backdrop = backdrop,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        Card {
                            current.items.forEach { item ->
                                val checked = item.key in selected
                                val toggle = {
                                    selected = if (checked) selected - item.key else selected + item.key
                                }
                                BasicComponent(
                                    title = item.name,
                                    summary = item.summary,
                                    endActions = {
                                        Checkbox(
                                            state = if (checked) ToggleableState.On else ToggleableState.Off,
                                            onClick = { toggle() },
                                        )
                                    },
                                    onClick = { toggle() },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    TextButton(
                        text = stringResource(if (radio) R.string.radio_bind_button else R.string.music_bind_button, selected.size),
                        onClick = {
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
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
