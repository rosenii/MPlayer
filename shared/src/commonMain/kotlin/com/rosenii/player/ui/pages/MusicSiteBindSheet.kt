package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import com.rosenii.player.resources.discover_radio_bind
import com.rosenii.player.resources.radio_bind_button
import com.rosenii.player.resources.radio_bind_empty_audio
import com.rosenii.player.resources.radio_bind_tab_audio
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.music_bind_button
import com.rosenii.player.resources.music_bind_empty
import com.rosenii.player.resources.music_bind_group
import com.rosenii.player.resources.music_bind_title
import com.rosenii.player.ui.AppGlass
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
data class BindSiteItem(val key: String, val name: String, val summary: String? = null)

@Immutable
data class BindSiteGroup(val name: String, val items: List<BindSiteItem>)

/** One tickable row and the subscription it is listed under. */
class BindRow(val item: BindSiteItem, val groupId: String, val groupName: String)

fun VodSiteEntry.toBindRow(): BindRow = BindRow(BindSiteItem(bindKey, name), "$subscriptionId", source)

/** Rows of one subscription together, subscriptions in the order they first appear. */
fun List<BindRow>.toBindGroups(): List<BindSiteGroup> =
    groupBy { it.groupId }.values.map { group -> BindSiteGroup(group.first().groupName, group.map { it.item }) }

/**
 * 绑定音乐站点, shared by both platforms: a subscription menu, the tickable sites of the chosen one (ticks are kept
 * while switching) and a bind button. The caller supplies the groups (null while they are being read) and persists
 * the returned keys. With [radio] (广播电台) a tab row splits it into 订阅源 ([groups]) and 音源 ([audioGroups]).
 */
@Composable
fun MusicSiteBindSheet(
    show: Boolean,
    backdrop: Backdrop,
    groups: List<BindSiteGroup>?,
    boundKeys: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
    radio: Boolean = false,
    audioGroups: List<BindSiteGroup> = emptyList(),
) {
    var selected by remember(show) { mutableStateOf(boundKeys) }
    var tab by remember(show) { mutableIntStateOf(0) }
    // The chosen subscription of each tab.
    var siteIndex by remember(show) { mutableIntStateOf(0) }
    var audioIndex by remember(show) { mutableIntStateOf(0) }
    val loaded = groups != null
    LaunchedEffect(show, loaded, boundKeys) {
        if (!show || groups == null) return@LaunchedEffect
        val siteKeys = groups.flatMapTo(HashSet()) { group -> group.items.map { it.key } }
        val audioKeys = audioGroups.flatMapTo(HashSet()) { group -> group.items.map { it.key } }
        selected = boundKeys.filterTo(LinkedHashSet()) { it in siteKeys || it in audioKeys }
        // Start on the tab and the subscription that already have something bound.
        fun boundGroup(list: List<BindSiteGroup>) =
            list.indexOfFirst { group -> group.items.any { it.key in selected } }.coerceAtLeast(0)
        siteIndex = boundGroup(groups)
        audioIndex = boundGroup(audioGroups)
        tab = if (selected.isNotEmpty() && selected.all { it in audioKeys }) 1 else 0
    }
    val audioTab = radio && tab == 1
    val shownGroups = if (audioTab) audioGroups else groups.orEmpty()
    val groupIndex = if (audioTab) audioIndex else siteIndex
    val current = shownGroups.getOrNull(groupIndex.coerceIn(0, (shownGroups.size - 1).coerceAtLeast(0)))
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(),
        stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(if (radio) Res.string.discover_radio_bind else Res.string.music_bind_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            if (radio) {
                GlassTabRow(
                    tabs = listOf(stringResource(Res.string.music_bind_group), stringResource(Res.string.radio_bind_tab_audio)),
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
                !loaded -> Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) { InfiniteProgressIndicator() }

                current == null -> Text(
                    text = stringResource(if (audioTab) Res.string.radio_bind_empty_audio else Res.string.music_bind_empty),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 24.dp),
                )

                else -> {
                    Card {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.music_bind_group),
                            items = shownGroups.map { it.name },
                            selectedIndex = shownGroups.indexOf(current),
                            onSelectedIndexChange = { if (audioTab) audioIndex = it else siteIndex = it },
                            backdrop = backdrop,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        Card {
                            current.items.forEach { item ->
                                val checked = item.key in selected
                                val toggle = { selected = if (checked) selected - item.key else selected + item.key }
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
                        text = stringResource(if (radio) Res.string.radio_bind_button else Res.string.music_bind_button, selected.size),
                        onClick = { onConfirm(selected) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
