package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.player.DecoderMode
import com.rosenii.player.player.DragPreview
import com.rosenii.player.player.DragSeek
import com.rosenii.player.player.HdrStrategy
import com.rosenii.player.player.Media3Options
import com.rosenii.player.player.Media3Settings
import com.rosenii.player.player.SeekPrecision
import com.rosenii.player.player.TriState
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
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

/** Settings → Advanced → Media3 configuration. Built only from Miuix components, like the gesture page. */
@Composable
fun Media3SettingsScreen(
    settings: Media3Settings,
    onChange: (Media3Settings) -> Unit,
    onBack: () -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    val defaults = Media3Settings()
    val cardModifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)

    // Labels are resolved up front because stringResource is composable.
    val auto = stringResource(R.string.media3_auto)
    val decoderLabels = listOf(
        stringResource(R.string.media3_decoder_auto),
        stringResource(R.string.media3_decoder_hardware),
        stringResource(R.string.media3_decoder_software),
    )
    val triStateLabels = listOf(
        auto,
        stringResource(R.string.media3_force_on),
        stringResource(R.string.media3_force_off),
    )
    val hdrLabels = listOf(
        stringResource(R.string.media3_hdr_auto),
        stringResource(R.string.media3_hdr_hdr),
        stringResource(R.string.media3_hdr_sdr),
    )
    val seekLabels = listOf(
        stringResource(R.string.media3_seek_exact),
        stringResource(R.string.media3_seek_closest),
        stringResource(R.string.media3_seek_previous),
        stringResource(R.string.media3_seek_next),
    )
    val dragSeekLabels = listOf(
        stringResource(R.string.media3_drag_on_release),
        stringResource(R.string.media3_drag_live),
        stringResource(R.string.media3_drag_scrubbing),
    )
    val previewLabels = listOf(
        stringResource(R.string.media3_preview_off),
        stringResource(R.string.media3_preview_time),
        stringResource(R.string.media3_preview_thumbnail),
    )
    val maxBufferLabels = optionLabels(Media3Options.maxBufferMs, defaults.maxBufferMs) { durationLabel(it) }
    val startBufferLabels = optionLabels(Media3Options.startBufferMs, defaults.startBufferMs) { durationLabel(it) }
    val rebufferLabels = optionLabels(Media3Options.rebufferMs, defaults.rebufferMs) { durationLabel(it) }
    val backBufferLabels = optionLabels(Media3Options.backBufferMs, defaults.backBufferMs) { durationLabel(it, zeroIsOff = true) }
    val bufferBytesLabels = optionLabels(Media3Options.bufferMegabytes, defaults.bufferMegabytes) {
        if (it == 0) auto else stringResource(R.string.media3_unit_mb, it)
    }
    val connectLabels = optionLabels(Media3Options.connectTimeoutMs, defaults.connectTimeoutMs) { durationLabel(it) }
    val readLabels = optionLabels(Media3Options.readTimeoutMs, defaults.readTimeoutMs) { durationLabel(it) }
    val retryLabels = optionLabels(Media3Options.loadRetries, defaults.loadRetries) {
        if (it == 0) stringResource(R.string.media3_off) else it.toString()
    }
    val stuckLabels = optionLabels(Media3Options.stuckTimeoutMs, defaults.stuckTimeoutMs) {
        if (it == 0) stringResource(R.string.media3_stuck_default) else durationLabel(it)
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.media3_title),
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
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        // ---- Master switch --------------------------------------------------------
                        item(key = "master") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(R.string.media3_enabled),
                                    summary = stringResource(R.string.media3_enabled_summary),
                                    checked = settings.enabled,
                                    onCheckedChange = { onChange(settings.copy(enabled = it)) },
                                )
                            }
                        }
                        item(key = "master-hint") { Footer(stringResource(R.string.media3_footer_apply)) }

                        // ---- Basics ---------------------------------------------------------------
                        item(key = "basic-title") { SmallTitle(text = stringResource(R.string.media3_section_basic)) }
                        item(key = "basic") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(R.string.media3_audio_focus),
                                    summary = stringResource(R.string.media3_audio_focus_summary),
                                    checked = settings.audioFocus,
                                    onCheckedChange = { onChange(settings.copy(audioFocus = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.media3_noisy),
                                    summary = stringResource(R.string.media3_noisy_summary),
                                    checked = settings.pauseOnNoisy,
                                    onCheckedChange = { onChange(settings.copy(pauseOnNoisy = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.media3_decoder_fallback),
                                    summary = stringResource(R.string.media3_decoder_fallback_summary),
                                    checked = settings.decoderFallback,
                                    onCheckedChange = { onChange(settings.copy(decoderFallback = it)) },
                                )
                            }
                        }

                        // ---- Decoding -------------------------------------------------------------
                        item(key = "decode-title") { SmallTitle(text = stringResource(R.string.media3_section_decode)) }
                        item(key = "decode") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_decoder_mode),
                                    summary = stringResource(R.string.media3_decoder_mode_summary),
                                    items = decoderLabels,
                                    selectedIndex = settings.decoderMode.ordinal,
                                    onSelectedIndexChange = { onChange(settings.copy(decoderMode = DecoderMode.entries[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_async_queue),
                                    summary = stringResource(R.string.media3_async_queue_summary),
                                    items = triStateLabels,
                                    selectedIndex = settings.asyncQueue.ordinal,
                                    onSelectedIndexChange = { onChange(settings.copy(asyncQueue = TriState.entries[it])) },
                                    backdrop = backdrop,
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.media3_tunneling),
                                    summary = stringResource(R.string.media3_tunneling_summary),
                                    checked = settings.tunneling,
                                    onCheckedChange = { onChange(settings.copy(tunneling = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.media3_audio_float),
                                    summary = stringResource(R.string.media3_audio_float_summary),
                                    checked = settings.audioFloatOutput,
                                    onCheckedChange = { onChange(settings.copy(audioFloatOutput = it)) },
                                )
                            }
                        }

                        // ---- HDR ------------------------------------------------------------------
                        item(key = "hdr-title") { SmallTitle(text = stringResource(R.string.media3_section_hdr)) }
                        item(key = "hdr") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_hdr_strategy),
                                    items = hdrLabels,
                                    selectedIndex = settings.hdrStrategy.ordinal,
                                    onSelectedIndexChange = { onChange(settings.copy(hdrStrategy = HdrStrategy.entries[it])) },
                                    backdrop = backdrop,
                                )
                            }
                        }
                        item(key = "hdr-hint") { Footer(stringResource(R.string.media3_hdr_footer)) }

                        // ---- Buffering ------------------------------------------------------------
                        item(key = "buffer-title") { SmallTitle(text = stringResource(R.string.media3_section_buffer)) }
                        item(key = "buffer") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_buffer_max),
                                    items = maxBufferLabels,
                                    selectedIndex = Media3Options.maxBufferMs.indexOf(settings.maxBufferMs).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(maxBufferMs = Media3Options.maxBufferMs[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_buffer_start),
                                    items = startBufferLabels,
                                    selectedIndex = Media3Options.startBufferMs.indexOf(settings.startBufferMs).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(startBufferMs = Media3Options.startBufferMs[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_buffer_rebuffer),
                                    items = rebufferLabels,
                                    selectedIndex = Media3Options.rebufferMs.indexOf(settings.rebufferMs).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(rebufferMs = Media3Options.rebufferMs[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_buffer_back),
                                    items = backBufferLabels,
                                    selectedIndex = Media3Options.backBufferMs.indexOf(settings.backBufferMs).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(backBufferMs = Media3Options.backBufferMs[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_buffer_size),
                                    items = bufferBytesLabels,
                                    selectedIndex = Media3Options.bufferMegabytes.indexOf(settings.bufferMegabytes).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(bufferMegabytes = Media3Options.bufferMegabytes[it])) },
                                    backdrop = backdrop,
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.media3_buffer_prioritize_time),
                                    summary = stringResource(R.string.media3_buffer_prioritize_time_summary),
                                    checked = settings.prioritizeTime,
                                    onCheckedChange = { onChange(settings.copy(prioritizeTime = it)) },
                                )
                            }
                        }
                        item(key = "buffer-hint") { Footer(stringResource(R.string.media3_buffer_footer)) }

                        // ---- Seeking --------------------------------------------------------------
                        item(key = "seek-title") { SmallTitle(text = stringResource(R.string.media3_section_seek)) }
                        item(key = "seek") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_seek_precision),
                                    summary = stringResource(R.string.media3_seek_precision_summary),
                                    items = seekLabels,
                                    selectedIndex = settings.seekPrecision.ordinal,
                                    onSelectedIndexChange = { onChange(settings.copy(seekPrecision = SeekPrecision.entries[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_drag_seek),
                                    summary = stringResource(R.string.media3_drag_seek_summary),
                                    items = dragSeekLabels,
                                    selectedIndex = settings.dragSeek.ordinal,
                                    onSelectedIndexChange = { onChange(settings.copy(dragSeek = DragSeek.entries[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_preview),
                                    summary = stringResource(R.string.media3_preview_summary),
                                    items = previewLabels,
                                    selectedIndex = settings.dragPreview.ordinal,
                                    onSelectedIndexChange = { onChange(settings.copy(dragPreview = DragPreview.entries[it])) },
                                    backdrop = backdrop,
                                )
                            }
                        }

                        // ---- Timeouts & retry -----------------------------------------------------
                        item(key = "timeout-title") { SmallTitle(text = stringResource(R.string.media3_section_timeout)) }
                        item(key = "timeout") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_connect_timeout),
                                    items = connectLabels,
                                    selectedIndex = Media3Options.connectTimeoutMs.indexOf(settings.connectTimeoutMs).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(connectTimeoutMs = Media3Options.connectTimeoutMs[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_read_timeout),
                                    items = readLabels,
                                    selectedIndex = Media3Options.readTimeoutMs.indexOf(settings.readTimeoutMs).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(readTimeoutMs = Media3Options.readTimeoutMs[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_load_retries),
                                    items = retryLabels,
                                    selectedIndex = Media3Options.loadRetries.indexOf(settings.loadRetries).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(loadRetries = Media3Options.loadRetries[it])) },
                                    backdrop = backdrop,
                                )
                            }
                        }
                        item(key = "timeout-hint") { Footer(stringResource(R.string.media3_timeout_footer)) }

                        // ---- Stuck detection ------------------------------------------------------
                        item(key = "stuck-title") { SmallTitle(text = stringResource(R.string.media3_section_stuck)) }
                        item(key = "stuck") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.media3_stuck_timeout),
                                    items = stuckLabels,
                                    selectedIndex = Media3Options.stuckTimeoutMs.indexOf(settings.stuckTimeoutMs).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(stuckTimeoutMs = Media3Options.stuckTimeoutMs[it])) },
                                    backdrop = backdrop,
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.media3_stuck_recover),
                                    summary = stringResource(R.string.media3_stuck_recover_summary),
                                    checked = settings.stuckRecover,
                                    onCheckedChange = { onChange(settings.copy(stuckRecover = it)) },
                                )
                            }
                        }
                        item(key = "stuck-hint") { Footer(stringResource(R.string.media3_stuck_footer)) }

                        // ---- Experimental ---------------------------------------------------------
                        item(key = "experimental-title") { SmallTitle(text = stringResource(R.string.media3_section_experimental)) }
                        item(key = "experimental") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(R.string.media3_dynamic_scheduling),
                                    summary = stringResource(R.string.media3_dynamic_scheduling_summary),
                                    checked = settings.dynamicScheduling,
                                    onCheckedChange = { onChange(settings.copy(dynamicScheduling = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.media3_sync_codec),
                                    summary = stringResource(R.string.media3_sync_codec_summary),
                                    checked = settings.syncCodecInteractions,
                                    onCheckedChange = { onChange(settings.copy(syncCodecInteractions = it)) },
                                )
                            }
                        }
                        item(key = "experimental-hint") { Footer(stringResource(R.string.media3_experimental_footer)) }

                        // ---- Reset ----------------------------------------------------------------
                        item(key = "reset") {
                            Card(modifier = cardModifier) {
                                ArrowPreference(
                                    title = stringResource(R.string.media3_reset),
                                    summary = stringResource(R.string.media3_reset_summary),
                                    onClick = { onChange(Media3Settings(enabled = settings.enabled)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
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

/** Dropdown labels for [options], with the default one marked. */
@Composable
private fun <T> optionLabels(options: List<T>, default: T, label: @Composable (T) -> String): List<String> =
    options.map {
        val text = label(it)
        if (it == default) stringResource(R.string.media3_default_format, text) else text
    }

@Composable
private fun durationLabel(ms: Int, zeroIsOff: Boolean = false): String = when {
    ms == 0 && zeroIsOff -> stringResource(R.string.media3_off)
    ms < 1_000 -> stringResource(R.string.media3_unit_ms, ms)
    ms % 60_000 == 0 -> stringResource(R.string.media3_unit_min, ms / 60_000)
    ms % 1_000 == 0 -> stringResource(R.string.media3_unit_sec, ms / 1_000)
    else -> stringResource(R.string.media3_unit_sec_decimal, ms / 1_000f)
}
