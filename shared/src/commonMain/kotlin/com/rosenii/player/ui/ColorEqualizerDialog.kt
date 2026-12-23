package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.player.VideoColor
import com.rosenii.player.resources.Res
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt
import com.rosenii.player.resources.action_done
import com.rosenii.player.resources.color_blue
import com.rosenii.player.resources.color_brightness
import com.rosenii.player.resources.color_contrast
import com.rosenii.player.resources.color_green
import com.rosenii.player.resources.color_red
import com.rosenii.player.resources.color_saturation
import com.rosenii.player.resources.music_reset
import com.rosenii.player.resources.player_color_equalizer

/** Glass dialog with one slider per colour channel; the picture updates when a slider is released. */
@Composable
fun ColorEqualizerDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    color: VideoColor,
    onColorChange: (VideoColor) -> Unit,
    onCommit: () -> Unit,
) {
    val style = AppGlass.style(true)
    GlassDialog(material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(), show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = stringResource(Res.string.player_color_equalizer)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            @Composable
            fun Channel(label: String, value: Float, set: (Float) -> Unit) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = label, color = MiuixTheme.colorScheme.onSurface, fontSize = 15.sp, modifier = Modifier.width(56.dp))
                    GlassSlider(
                        fraction = (value + 1f) / 2f,
                        onFractionChange = { f -> set(((f * 2f - 1f) * 100f).roundToInt() / 100f) },
                        onFractionChangeFinished = onCommit,
                        backdrop = null,
                        style = style,
                        modifier = Modifier.weight(1f),
                        playedColor = MiuixTheme.colorScheme.primary,
                        fallbackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                    )
                    Text(
                        text = signed((value * 100).roundToInt()),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(44.dp),
                    )
                    SliderResetButton(
                        onClick = {
                            set(0f)
                            onCommit()
                        },
                        enabled = value != 0f,
                    )
                }
            }
            Channel(stringResource(Res.string.color_brightness), color.brightness) { onColorChange(color.copy(brightness = it)) }
            Channel(stringResource(Res.string.color_contrast), color.contrast) { onColorChange(color.copy(contrast = it)) }
            Channel(stringResource(Res.string.color_saturation), color.saturation) { onColorChange(color.copy(saturation = it)) }
            Channel(stringResource(Res.string.color_red), color.red) { onColorChange(color.copy(red = it)) }
            Channel(stringResource(Res.string.color_green), color.green) { onColorChange(color.copy(green = it)) }
            Channel(stringResource(Res.string.color_blue), color.blue) { onColorChange(color.copy(blue = it)) }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(
                    onClick = {
                        onColorChange(VideoColor())
                        onCommit()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(text = stringResource(Res.string.music_reset)) }
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_done))
                }
            }
        }
    }
}

private fun signed(value: Int): String = if (value < 0) "$value" else "+$value"
