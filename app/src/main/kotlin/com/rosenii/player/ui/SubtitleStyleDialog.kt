package com.rosenii.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.player.SubtitleStyle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val LabelWidth = 88.dp
private val RowShape = RoundedCornerShape(10.dp)

/**
 * Glass dialog for the subtitle look: ASS override, font colour, outline colour and width, size and position.
 * Every change is reported straight away through [onStyleChange] (the caller saves it); the picture is live.
 */
@Composable
fun SubtitleStyleDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    style: SubtitleStyle,
    onStyleChange: (SubtitleStyle) -> Unit,
) {
    val glass = GlassDefaults.style(true)
    GlassDialog(show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = stringResource(R.string.subtitle_style)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SwitchPreference(
                    title = stringResource(R.string.subtitle_force_override),
                    checked = style.forceOverride,
                    onCheckedChange = { onStyleChange(style.copy(forceOverride = it)) },
                )
                ColorRow(stringResource(R.string.subtitle_font_color), style.textColor) { onStyleChange(style.copy(textColor = it)) }
                ColorRow(stringResource(R.string.subtitle_border_color), style.borderColor) { onStyleChange(style.copy(borderColor = it)) }
                BorderWidthRow(style.borderWidth) { onStyleChange(style.copy(borderWidth = it)) }
                SliderRow(
                    label = stringResource(R.string.subtitle_size),
                    valueText = "%.1f".format(style.sizeDelta),
                    fraction = (style.sizeDelta + 1f) / 2f,
                    glass = glass,
                    onFraction = { f -> onStyleChange(style.copy(sizeDelta = ((f * 2f - 1f) * 10f).roundToInt() / 10f)) },
                    onReset = { onStyleChange(style.copy(sizeDelta = 0f)) },
                )
                SliderRow(
                    label = stringResource(R.string.subtitle_position),
                    valueText = null,
                    fraction = style.position,
                    glass = glass,
                    onFraction = { f -> onStyleChange(style.copy(position = (f * 100f).roundToInt() / 100f)) },
                    onReset = { onStyleChange(style.copy(position = SubtitleStyle.DEFAULT_POSITION)) },
                )
            }
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(text = stringResource(R.string.action_done))
            }
        }
    }
}

/** A label and a colour bar; tapping the bar folds out the preset colours. */
@Composable
private fun ColorRow(label: String, color: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, color = MiuixTheme.colorScheme.onSurface, fontSize = 15.sp, modifier = Modifier.width(LabelWidth))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RowShape)
                    .background(Color(color))
                    .border(BorderStroke(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.2f)), RowShape)
                    .clickable { open = !open },
            )
        }
        AnimatedVisibility(visible = open) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SubtitleStyle.Palette.forEach { swatch ->
                    val selected = swatch == color
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(swatch))
                            .border(
                                BorderStroke(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                                ),
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { onPick(swatch) },
                    )
                }
            }
        }
    }
}

/** The outline width as a primary-coloured bar with minus / plus at the ends (0 = no outline). */
@Composable
private fun BorderWidthRow(width: Float, onChange: (Float) -> Unit) {
    fun step(delta: Float) = onChange(((width + delta).coerceIn(0f, MAX_BORDER) * 10f).roundToInt() / 10f)
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.subtitle_border_width),
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            modifier = Modifier.width(LabelWidth),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(RowShape)
                .background(MiuixTheme.colorScheme.primary),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val onPrimary = MiuixTheme.colorScheme.onPrimary
            Box(
                modifier = Modifier.weight(1f).height(40.dp).clickable { step(-0.5f) },
                contentAlignment = Alignment.Center,
            ) { Text(text = "\u2212", color = onPrimary, fontSize = 20.sp) }
            Text(
                text = "%.1f".format(width),
                color = onPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(2f),
            )
            Box(
                modifier = Modifier.weight(1f).height(40.dp).clickable { step(0.5f) },
                contentAlignment = Alignment.Center,
            ) { Text(text = "+", color = onPrimary, fontSize = 20.sp) }
        }
    }
}

/** Label (with an optional value under it), a glass slider and a reset button. */
@Composable
internal fun SliderRow(
    label: String,
    valueText: String?,
    fraction: Float,
    glass: top.yukonga.miuix.kmp.material.GlassStyle,
    onFraction: (Float) -> Unit,
    onReset: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.width(LabelWidth)) {
            Text(text = label, color = MiuixTheme.colorScheme.onSurface, fontSize = 15.sp)
            if (valueText != null) {
                Text(text = valueText, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 12.sp)
            }
        }
        GlassSlider(
            fraction = fraction,
            onFractionChange = onFraction,
            onFractionChangeFinished = {},
            backdrop = null,
            style = glass,
            modifier = Modifier.weight(1f),
            playedColor = MiuixTheme.colorScheme.primary,
            fallbackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f),
        )
        GlassDialogButton(onClick = onReset, modifier = Modifier.padding(start = 8.dp).width(64.dp)) {
            // Unbounded width: the button's inner padding is tight and the text got clipped.
            Text(
                text = stringResource(R.string.music_reset),
                maxLines = 1,
                softWrap = false,
                fontSize = 14.sp,
                modifier = Modifier.wrapContentWidth(unbounded = true),
            )
        }
    }
}

private const val MAX_BORDER = 4f
