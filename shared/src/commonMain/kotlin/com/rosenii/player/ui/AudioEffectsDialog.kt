package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.player.AudioDsp
import com.rosenii.player.player.AudioEffectSettings
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.audio_compressor
import com.rosenii.player.resources.audio_eq
import com.rosenii.player.resources.audio_eq_bass
import com.rosenii.player.resources.audio_eq_flat
import com.rosenii.player.resources.audio_eq_treble
import com.rosenii.player.resources.audio_eq_vocal
import com.rosenii.player.resources.audio_output_title
import com.rosenii.player.resources.audio_replay_gain
import com.rosenii.player.resources.audio_reverb
import com.rosenii.player.resources.audio_reverb_amount
import com.rosenii.player.resources.audio_reverb_size
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private const val EQ_RANGE = 12f

/** ReplayGain, equalizer, reverb and compressor for the platforms that play with mpv; [audioFilters] hides the rest. */
@Composable
fun AudioEffectsDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    audioFilters: Set<String>,
    settings: AudioEffectSettings,
    onChange: (AudioEffectSettings) -> Unit,
) {
    val glass = AppGlass.style(true)
    var draft by remember(show) { mutableStateOf(settings) }
    val presets = listOf(
        Res.string.audio_eq_flat to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        Res.string.audio_eq_bass to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        Res.string.audio_eq_vocal to listOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 2f, 0f, -1f),
        Res.string.audio_eq_treble to listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f),
    )
    GlassDialog(
        material = AppGlass.dialogMaterial(),
        stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.audio_output_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                SwitchRow(stringResource(Res.string.audio_replay_gain), draft.replayGain) { draft = draft.copy(replayGain = it) }
                if ("aecho" in audioFilters || "firequalizer" in audioFilters) {
                    SwitchRow(stringResource(Res.string.audio_reverb), draft.reverb) { draft = draft.copy(reverb = it) }
                    if (draft.reverb) {
                        SliderRow(
                            label = stringResource(Res.string.audio_reverb_amount),
                            valueText = "${draft.reverbAmount}%",
                            fraction = draft.reverbAmount / 100f,
                            glass = glass,
                            onFraction = { draft = draft.copy(reverbAmount = (it * 20).roundToInt() * 5) },
                        )
                        SliderRow(
                            label = stringResource(Res.string.audio_reverb_size),
                            valueText = "${draft.reverbSize}%",
                            fraction = draft.reverbSize / 100f,
                            glass = glass,
                            onFraction = { draft = draft.copy(reverbSize = (it * 20).roundToInt() * 5) },
                        )
                    }
                }
                if ("acompressor" in audioFilters) {
                    SwitchRow(stringResource(Res.string.audio_compressor), draft.compressor) { draft = draft.copy(compressor = it) }
                }
                if ("equalizer" in audioFilters) {
                    SwitchRow(stringResource(Res.string.audio_eq), draft.equalizer) { draft = draft.copy(equalizer = it) }
                }
                if ("equalizer" in audioFilters && draft.equalizer) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.forEach { (label, bands) ->
                            GlassDialogButton(onClick = { draft = draft.copy(eqDb = bands) }, modifier = Modifier.weight(1f)) {
                                Text(text = stringResource(label), style = MiuixTheme.textStyles.button)
                            }
                        }
                    }
                    AudioDsp.BANDS.forEachIndexed { i, hz ->
                        val db = draft.eqDb[i]
                        SliderRow(
                            label = if (hz >= 1000f) "${(hz / 1000f).toInt()} kHz" else "${hz.toInt()} Hz",
                            valueText = "${db.roundToInt()} dB",
                            fraction = (db + EQ_RANGE) / (EQ_RANGE * 2),
                            glass = glass,
                            onFraction = { f ->
                                val next = (f * EQ_RANGE * 2 - EQ_RANGE).roundToInt().toFloat()
                                draft = draft.copy(eqDb = draft.eqDb.toMutableList().also { it[i] = next })
                            },
                        )
                    }
                }
            }
            ResetSaveButtons(
                onReset = { draft = AudioEffectSettings() },
                onSave = {
                    onChange(draft)
                    onDismiss()
                },
            )
        }
    }
}
