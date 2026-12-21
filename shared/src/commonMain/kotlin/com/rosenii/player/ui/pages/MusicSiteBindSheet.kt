package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

/**
 * 绑定音乐站点: grouped site checklist shared by both platforms. The caller supplies the groups built from its
 * subscriptions (Android: VOD sites + optionally IPTV/music sources; iOS: VOD sites) and persists the returned keys.
 */
@Composable
fun MusicSiteBindSheet(
    show: Boolean,
    backdrop: Backdrop,
    groups: List<BindSiteGroup>,
    boundKeys: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    var selected by remember(show) { mutableStateOf(boundKeys) }
    var groupIndex by remember(show) { mutableIntStateOf(0) }
    LaunchedEffect(show, boundKeys) {
        if (show) selected = boundKeys
    }
    val current = groups.getOrNull(groupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0)))
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(),
        stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.music_bind_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            when {
                groups.isEmpty() -> Text(
                    text = stringResource(Res.string.music_bind_empty),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 24.dp),
                )

                else -> {
                    Card {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.music_bind_group),
                            items = groups.map { it.name },
                            selectedIndex = groups.indexOf(current),
                            onSelectedIndexChange = { groupIndex = it },
                            backdrop = backdrop,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    ) {
                        Card {
                            current?.items.orEmpty().forEach { item ->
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
                        text = stringResource(Res.string.music_bind_button, selected.size),
                        onClick = { onConfirm(selected) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
