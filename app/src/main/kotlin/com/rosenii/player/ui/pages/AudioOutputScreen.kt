package com.rosenii.player.ui.pages

import android.content.Intent
import com.rosenii.player.ui.AppGlass
import android.media.AudioManager
import android.media.AudioTrack
import android.media.audiofx.AudioEffect
import android.widget.Toast
import com.rosenii.player.player.VideoBackend
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.player.AudioDsp
import com.rosenii.player.player.AudioOutputSettings
import com.rosenii.player.player.AudioSessionHolder
import com.rosenii.player.player.FocusLoss
import com.rosenii.player.ui.GlassSlider
import com.rosenii.player.ui.LocalProUnlocked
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

/** Equalizer presets, in dB per band of [AudioDsp.BANDS]. */
private val EqPresets = listOf(
    R.string.audio_eq_flat to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    R.string.audio_eq_bass to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
    R.string.audio_eq_vocal to listOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 2f, 0f, -1f),
    R.string.audio_eq_treble to listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f),
)
private const val EQ_RANGE = 12f

/** Settings → Advanced → Audio output. */
@Composable
fun AudioOutputScreen(
    settings: AudioOutputSettings,
    onChange: (AudioOutputSettings) -> Unit,
    onOpenDecoding: () -> Unit,
    onOpenUsb: () -> Unit,
    onBack: () -> Unit,
) {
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
    val proUnlocked = LocalProUnlocked.current
    val exclusive = VideoBackend.usbExclusiveSupported && proUnlocked && settings.usbExclusive
    val usbStatus = usbExclusiveStatus()
    val card = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)

    val focusLossLabels = listOf(stringResource(R.string.audio_focus_duck), stringResource(R.string.audio_focus_pause))
    val sourceRate = stringResource(R.string.audio_rate_source)
    val rateLabels = AudioOutputSettings.SAMPLE_RATES.map { if (it == 0) sourceRate else "$it Hz" }
    val deviceRate = remember { AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC) }
    val noPanel = stringResource(R.string.audio_system_eq_missing)
    val panel = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.audio_output_title),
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
                        item(key = "warning") {
                            Card(modifier = card) { Note(stringResource(R.string.audio_warning)) }
                        }
                        if (VideoBackend.usbExclusiveSupported) {
                            item(key = "usb") {
                                Card(modifier = card) {
                                    // The master switch and everything else about the DAC live on the page behind it.
                                    ArrowPreference(
                                        title = stringResource(R.string.audio_usb),
                                        summary = if (exclusive) usbStatus else stringResource(R.string.audio_usb_summary),
                                        onClick = onOpenUsb,
                                    )
                                }
                            }
                        }

                        item(key = "output-title") { SmallTitle(text = stringResource(R.string.audio_output_title)) }
                        item(key = "output") {
                            Card(modifier = card) {
                                SwitchPreference(
                                    title = stringResource(R.string.audio_focus),
                                    summary = stringResource(R.string.audio_focus_summary),
                                    checked = settings.audioFocus,
                                    onCheckedChange = { onChange(settings.copy(audioFocus = it)) },
                                )
                                if (settings.audioFocus && !exclusive) {
                                    GlassDropdownPreference(
                                        title = stringResource(R.string.audio_focus_loss),
                                        items = focusLossLabels,
                                        selectedIndex = settings.focusLoss.ordinal,
                                        onSelectedIndexChange = { onChange(settings.copy(focusLoss = FocusLoss.entries[it])) },
                                        backdrop = backdrop,
                                    )
                                }
                                if (!exclusive) {
                                    SwitchPreference(
                                        title = stringResource(R.string.audio_replay_gain),
                                        summary = stringResource(R.string.audio_replay_gain_summary),
                                        checked = settings.replayGain,
                                        onCheckedChange = { onChange(settings.copy(replayGain = it)) },
                                    )
                                    SwitchPreference(
                                        title = stringResource(R.string.audio_fade),
                                        checked = settings.fade,
                                        onCheckedChange = { onChange(settings.copy(fade = it)) },
                                    )
                                }
                            }
                        }

                        if (!exclusive) {
                            item(key = "rate-title") { SmallTitle(text = stringResource(R.string.audio_rate_title)) }
                            item(key = "rate") {
                                Card(modifier = card) {
                                    Note(stringResource(R.string.audio_rate_device, deviceRate))
                                    GlassDropdownPreference(
                                        title = stringResource(R.string.audio_rate_title),
                                        summary = stringResource(R.string.audio_rate_summary),
                                        items = rateLabels,
                                        selectedIndex = AudioOutputSettings.SAMPLE_RATES.indexOf(settings.sampleRate).coerceAtLeast(0),
                                        onSelectedIndexChange = {
                                            onChange(settings.copy(sampleRate = AudioOutputSettings.SAMPLE_RATES[it]))
                                        },
                                        backdrop = backdrop,
                                    )
                                }
                            }

                            item(key = "dsp-title") { SmallTitle(text = stringResource(R.string.audio_dsp_title)) }
                            item(key = "dsp") {
                                Card(modifier = card) {
                                    GlassDropdownPreference(
                                        title = stringResource(R.string.audio_speed),
                                        items = AudioOutputSettings.SPEEDS.map { speedLabel(it) },
                                        selectedIndex = AudioOutputSettings.SPEEDS.indexOf(settings.speed).coerceAtLeast(0),
                                        onSelectedIndexChange = { onChange(settings.copy(speed = AudioOutputSettings.SPEEDS[it])) },
                                        backdrop = backdrop,
                                    )
                                    if (VideoBackend.audioEffectsSupported) {
                                        SwitchPreference(
                                            title = stringResource(R.string.audio_eq),
                                            checked = settings.equalizer,
                                            onCheckedChange = { onChange(settings.copy(equalizer = it)) },
                                        )
                                        if (settings.equalizer) {
                                            Chips(
                                                labels = EqPresets.map { stringResource(it.first) },
                                                selected = EqPresets.indexOfFirst { it.second == settings.eqDb },
                                                onSelect = { onChange(settings.copy(eqDb = EqPresets[it].second)) },
                                            )
                                            AudioDsp.BANDS.forEachIndexed { i, freq ->
                                                EqBand(
                                                    label = if (freq >= 1000f) "${(freq / 1000).toInt()}k" else "${freq.toInt()}",
                                                    db = settings.eqDb[i],
                                                    onChange = { db ->
                                                        onChange(settings.copy(eqDb = settings.eqDb.toMutableList().also { it[i] = db }))
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    if (VideoBackend.systemEqualizerSupported) {
                                        ArrowPreference(
                                            title = stringResource(R.string.audio_system_eq),
                                            summary = stringResource(R.string.audio_system_eq_summary),
                                            onClick = {
                                                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                                                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioSessionHolder.id)
                                                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                                                runCatching { panel.launch(intent) }
                                                    .onFailure { Toast.makeText(context, noPanel, Toast.LENGTH_SHORT).show() }
                                            },
                                        )
                                    }
                                    if (VideoBackend.audioEffectsSupported) {
                                        SwitchPreference(
                                            title = stringResource(R.string.audio_reverb),
                                            checked = settings.reverb,
                                            onCheckedChange = { onChange(settings.copy(reverb = it)) },
                                        )
                                        if (settings.reverb) {
                                            ReverbSlider(
                                                label = stringResource(R.string.audio_reverb_amount),
                                                percent = settings.reverbAmount,
                                                onChange = { onChange(settings.copy(reverbAmount = it)) },
                                            )
                                            ReverbSlider(
                                                label = stringResource(R.string.audio_reverb_size),
                                                percent = settings.reverbSize,
                                                onChange = { onChange(settings.copy(reverbSize = it)) },
                                            )
                                        }
                                        SwitchPreference(
                                            title = stringResource(R.string.audio_compressor),
                                            summary = stringResource(R.string.audio_compressor_summary),
                                            checked = settings.compressor,
                                            onCheckedChange = { onChange(settings.copy(compressor = it)) },
                                        )
                                    }
                                }
                            }
                        }

                        // 解码设置在 Media3 页面里，mpv 版没有。
                        if (!VideoBackend.musicOnMpv) {
                            item(key = "decode") {
                                Card(modifier = card) {
                                    ArrowPreference(
                                        title = stringResource(R.string.audio_decoding),
                                        summary = stringResource(R.string.audio_decoding_summary),
                                        onClick = onOpenDecoding,
                                    )
                                }
                            }
                        }

                        item(key = "reset") {
                            Card(modifier = card) {
                                ArrowPreference(
                                    title = stringResource(R.string.audio_reset),
                                    onClick = { onChange(AudioOutputSettings()) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "1x", "0.5x", "1.25x". */
private fun speedLabel(speed: Float): String = "%.2f".format(speed).trimEnd('0').trimEnd('.') + "x"

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** A sideways-scrolling row of choices, the selected one filled. */
@Composable
private fun Chips(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { i, label ->
            Text(
                text = label,
                color = if (i == selected) Color.White else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (i == selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surface)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 12.dp, vertical = 16.dp),
            )
        }
    }
}

/** One equalizer band; the value is saved when the finger lifts. */
@Composable
private fun EqBand(label: String, db: Float, onChange: (Float) -> Unit) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val latest by rememberUpdatedState(onChange)
    val shown = dragged ?: db
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, modifier = Modifier.width(40.dp))
        GlassSlider(
            fraction = (shown + EQ_RANGE) / (2 * EQ_RANGE),
            onFractionChange = { dragged = Math.round(it * 2 * EQ_RANGE - EQ_RANGE).toFloat() },
            onFractionChangeFinished = {
                dragged?.let(latest)
                dragged = null
            },
            backdrop = null,
            style = AppGlass.style(isDark),
            playedColor = MiuixTheme.colorScheme.primary,
            fallbackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(text = "%+d".format(shown.toInt()), textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
    }
}

/** A reverb setting in percent, in steps of 5; the value is saved when the finger lifts. */
@Composable
private fun ReverbSlider(label: String, percent: Int, onChange: (Int) -> Unit) {
    var dragged by remember { mutableStateOf<Int?>(null) }
    val latest by rememberUpdatedState(onChange)
    val shown = dragged ?: percent
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, modifier = Modifier.width(88.dp))
        GlassSlider(
            fraction = shown / 100f,
            onFractionChange = { dragged = Math.round(it * 20) * 5 },
            onFractionChangeFinished = {
                dragged?.let(latest)
                dragged = null
            },
            backdrop = null,
            style = AppGlass.style(isDark),
            playedColor = MiuixTheme.colorScheme.primary,
            fallbackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(text = "$shown%", textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
    }
}
