package com.rosenii.player.ui.pages

import android.content.ClipData
import com.rosenii.player.ui.AppGlass
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.AppLog
import com.rosenii.player.R
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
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

/** The newest records shown at once; older ones stay in the file and are part of "copy all". */
private const val MAX_SHOWN = 200

/** Lines of a record's detail visible before it is tapped open. */
private const val COLLAPSED_LINES = 4

/**
 * Settings → Advanced → Debug. A switch for recording, then the records the app kept: crashes that closed it,
 * playback failures and everything else, filterable by kind. Built only from Miuix components, like the Media3 page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DebugScreen(onBack: () -> Unit) {
    val context = LocalContext.current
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

    // Loaded off the main thread, again whenever the file changes (a record arrives while this page is open).
    var entries by remember { mutableStateOf<List<AppLog.Entry>?>(null) }
    val revision = AppLog.revision
    LaunchedEffect(revision) {
        entries = withContext(Dispatchers.IO) { AppLog.entries() }
    }
    val all = entries.orEmpty()

    // 0 = all, then one per category in [categories] order.
    val categories = AppLog.Category.entries
    var filter by remember { mutableIntStateOf(0) }
    val shown = remember(all, filter) {
        if (filter == 0) all else all.filter { it.category == categories[filter - 1] }
    }
    var expanded by remember { mutableStateOf(setOf<Long>()) }
    var showClear by remember { mutableStateOf(false) }

    val filterLabels = buildList {
        add(stringResource(R.string.debug_filter_all, all.size))
        categories.forEach { add(stringResource(categoryLabel(it), all.count { e -> e.category == it })) }
    }
    val copiedToast = stringResource(R.string.debug_copied)

    fun copy(text: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
            ?.setPrimaryClip(ClipData.newPlainText("log", text))
        Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.debug_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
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
                        // ---- Recording switch ---------------------------------------------------------------
                        item(key = "switch") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(R.string.debug_record),
                                    summary = stringResource(R.string.debug_record_summary),
                                    checked = AppLog.enabled,
                                    onCheckedChange = { AppLog.setEnabled(context, it) },
                                )
                            }
                        }
                        item(key = "switch-hint") { Footer(stringResource(R.string.debug_footer)) }

                        // ---- Log ----------------------------------------------------------------------------
                        item(key = "log-title") { SmallTitle(text = stringResource(R.string.debug_section_log)) }
                        item(key = "log-actions") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.debug_filter),
                                    items = filterLabels,
                                    selectedIndex = filter,
                                    onSelectedIndexChange = { filter = it },
                                    backdrop = backdrop,
                                )
                                ArrowPreference(
                                    title = stringResource(R.string.debug_copy_all),
                                    summary = stringResource(R.string.debug_copy_all_summary),
                                    onClick = { if (shown.isNotEmpty()) copy(AppLog.export(shown)) },
                                )
                                ArrowPreference(
                                    title = stringResource(R.string.debug_clear),
                                    onClick = { if (all.isNotEmpty()) showClear = true },
                                )
                            }
                        }

                        if (entries != null && shown.isEmpty()) {
                            item(key = "empty") {
                                Text(
                                    text = stringResource(R.string.debug_empty),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding, vertical = 24.dp),
                                )
                            }
                        } else if (shown.isNotEmpty()) {
                            item(key = "log-hint") { Footer(stringResource(R.string.debug_hint)) }
                        }

                        items(
                            count = minOf(shown.size, MAX_SHOWN),
                            key = { index -> "entry-$index-${shown[index].time}" },
                        ) { index ->
                            val entry = shown[index]
                            val open = entry.time in expanded
                            LogCard(
                                entry = entry,
                                open = open,
                                modifier = cardModifier.combinedClickable(
                                    onClick = {
                                        expanded = if (open) expanded - entry.time else expanded + entry.time
                                    },
                                    onLongClick = { copy(AppLog.format(entry)) },
                                ),
                            )
                        }
                        if (shown.size > MAX_SHOWN) {
                            item(key = "more") { Footer(stringResource(R.string.debug_truncated, MAX_SHOWN)) }
                        }
                    }
                }
            }
        }

        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = showClear,
            onDismissRequest = { showClear = false },
            backdrop = backdrop,
            title = stringResource(R.string.debug_clear),
            summary = stringResource(R.string.debug_clear_confirm),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { showClear = false }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        showClear = false
                        expanded = emptySet()
                        AppLog.clear()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.debug_clear), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

@Composable
private fun LogCard(entry: AppLog.Entry, open: Boolean, modifier: Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(categoryColor(entry.category)))
                Text(
                    text = stringResource(categoryName(entry.category)),
                    color = categoryColor(entry.category),
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.padding(start = 6.dp),
                )
                Text(
                    text = AppLog.formatTime(entry.time),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
            }
            Text(
                text = entry.title,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = MiuixTheme.textStyles.body1.fontSize,
                maxLines = if (open) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail.trimEnd(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    maxLines = if (open) Int.MAX_VALUE else COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

private fun categoryName(category: AppLog.Category): Int = when (category) {
    AppLog.Category.Crash -> R.string.debug_cat_crash
    AppLog.Category.Playback -> R.string.debug_cat_playback
    AppLog.Category.Other -> R.string.debug_cat_other
}

/** The filter's entry for [category]: its name with the number of records (a format string). */
private fun categoryLabel(category: AppLog.Category): Int = when (category) {
    AppLog.Category.Crash -> R.string.debug_filter_crash
    AppLog.Category.Playback -> R.string.debug_filter_playback
    AppLog.Category.Other -> R.string.debug_filter_other
}

private fun categoryColor(category: AppLog.Category): Color = when (category) {
    AppLog.Category.Crash -> Color(0xFFFF3B30)
    AppLog.Category.Playback -> Color(0xFFFF9500)
    AppLog.Category.Other -> Color(0xFF8E8E93)
}

/** Grey explanatory text under a card, aligned with the card contents. */
@Composable
private fun Footer(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
        modifier = Modifier.padding(start = PageHorizontalPadding + 12.dp, end = PageHorizontalPadding, top = 0.dp, bottom = 12.dp),
    )
}
