package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.rosenii.player.player.MpvUserConfig
import com.rosenii.player.rememberSettingsStore
import top.yukonga.miuix.kmp.basic.TextField

/** Settings → Advanced → MPV, one page for every platform that plays through libmpv. */
@Composable
fun MpvConfigScreen(onBack: () -> Unit) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val cardModifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)
    val noteModifier = Modifier.padding(horizontal = PageHorizontalPadding + 12.dp).padding(bottom = 12.dp)

    val store = rememberSettingsStore()
    var config by remember { mutableStateOf(MpvUserConfig.read(store)) }
    var draft by remember { mutableStateOf(config.custom) }
    fun update(next: MpvUserConfig) {
        config = next
        next.save(store)
    }
    val rejected = remember(config.custom) { config.parseCustom().rejected }
    val defaultLabel = stringResource(Res.string.mpv_default)
    val onLabel = stringResource(Res.string.mpv_on)
    val offLabel = stringResource(Res.string.mpv_off)

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(Res.string.mpv_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(Res.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    material = AppGlass.buttonMaterial(),
                    stroke = AppGlass.buttonStroke(),
                    buttonShadow = AppGlass.buttonShadow(),
                    buttonShape = AppGlass.buttonShape(),
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "hint") { Note(stringResource(Res.string.mpv_footer), noteModifier) }
                        MpvGroups.forEachIndexed { number, group ->
                            item(key = "title-$number") { SmallTitle(text = stringResource(group.title)) }
                            item(key = "group-$number") {
                                Card(modifier = cardModifier) {
                                    group.options.forEach { option ->
                                        val current = config.picked[option.name]
                                        GlassDropdownPreference(
                                            title = stringResource(option.title),
                                            summary = option.name,
                                            items = listOf(defaultLabel) + option.values.map {
                                                when (it) {
                                                    "yes" -> onLabel
                                                    "no" -> offLabel
                                                    else -> it
                                                }
                                            },
                                            selectedIndex = option.values.indexOf(current) + 1,
                                            onSelectedIndexChange = { index ->
                                                val value = option.values.getOrNull(index - 1)
                                                update(
                                                    config.copy(
                                                        picked = if (value == null) config.picked - option.name
                                                        else config.picked + (option.name to value),
                                                    ),
                                                )
                                            },
                                            backdrop = backdrop,
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "custom-title") { SmallTitle(text = stringResource(Res.string.mpv_custom)) }
                        item(key = "custom") {
                            Card(modifier = cardModifier) {
                                TextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    singleLine = false,
                                    maxLines = 12,
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                )
                                ArrowPreference(
                                    title = stringResource(
                                        if (draft == config.custom && draft.isNotEmpty()) Res.string.mpv_custom_saved
                                        else Res.string.mpv_custom_save,
                                    ),
                                    onClick = { update(config.copy(custom = draft)) },
                                )
                            }
                        }
                        item(key = "custom-hint") { Note(stringResource(Res.string.mpv_custom_hint), noteModifier) }
                        if (rejected.isNotEmpty()) {
                            item(key = "rejected") {
                                Note(
                                    stringResource(Res.string.mpv_custom_rejected) + "\n" + rejected.joinToString("\n"),
                                    noteModifier,
                                )
                            }
                        }
                        item(key = "reset") {
                            Card(modifier = cardModifier) {
                                ArrowPreference(
                                    title = stringResource(Res.string.mpv_reset),
                                    onClick = {
                                        draft = ""
                                        update(MpvUserConfig())
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String, modifier: Modifier) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
        modifier = modifier,
    )
}
