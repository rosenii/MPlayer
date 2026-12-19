package com.rosenii.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.player.SubtitleStyle
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val LabelWidth = 88.dp
private val RowShape = RoundedCornerShape(10.dp)

// One text style for every row of the two dialogs, so sizes and weights match.
private val RowTitleSize = 16.sp
private val RowValueSize = 12.sp
private val RowTitleWeight = FontWeight.Medium

/** A row title: the same size and weight in every row (label, switch, button text). */
@Composable
private fun RowTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurface,
        fontSize = RowTitleSize,
        fontWeight = RowTitleWeight,
        modifier = modifier,
    )
}

/**
 * Title on the left, a Miuix switch on the right. Drawn here instead of with SwitchPreference, whose own side
 * padding pushed it away from the left / right edges the other rows use.
 */
@Composable
internal fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowTitle(text = title, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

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
    val glass = AppGlass.style(true)
    // Edits go to a draft that starts from the saved style every time the dialog opens; only "Save" applies it.
    var draft by remember(show) { mutableStateOf(style) }
    GlassDialog(material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(), show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = stringResource(R.string.subtitle_style)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SwitchRow(
                    title = stringResource(R.string.subtitle_force_override),
                    checked = draft.forceOverride,
                    onCheckedChange = { draft = draft.copy(forceOverride = it) },
                )
                ColorRow(stringResource(R.string.subtitle_font_color), draft.textColor) { draft = draft.copy(textColor = it) }
                ColorRow(stringResource(R.string.subtitle_border_color), draft.borderColor) { draft = draft.copy(borderColor = it) }
                BorderWidthRow(draft.borderWidth) { draft = draft.copy(borderWidth = it) }
                SliderRow(
                    label = stringResource(R.string.subtitle_size),
                    valueText = "%.1f".format(draft.sizeDelta),
                    fraction = (draft.sizeDelta + 1f) / 2f,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(sizeDelta = ((f * 2f - 1f) * 10f).roundToInt() / 10f) },
                    onReset = { draft = draft.copy(sizeDelta = SubtitleStyle().sizeDelta) },
                )
                SliderRow(
                    label = stringResource(R.string.subtitle_position),
                    valueText = null,
                    fraction = draft.position,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(position = (f * 100f).roundToInt() / 100f) },
                    onReset = { draft = draft.copy(position = SubtitleStyle().position) },
                )
            }
            ResetSaveButtons(
                onReset = { draft = SubtitleStyle(primaryOn = draft.primaryOn, secondaryOn = draft.secondaryOn) },
                onSave = {
                    onStyleChange(draft)
                    onDismiss()
                },
            )
        }
    }
}

/** A label and a colour bar; tapping the bar folds out the Miuix colour palette. */
@Composable
private fun ColorRow(label: String, color: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowTitle(text = label, modifier = Modifier.width(LabelWidth))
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
            Column(modifier = Modifier.fillMaxWidth()) {
                ColorPalette(
                    color = Color(color),
                    onColorChanged = { onPick(it.toArgb()) },
                    // The colour bar of the row above already shows the colour; hide the palette's own preview.
                    showPreview = false,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                HexField(color = color, onPick = onPick)
            }
        }
    }
}

/** The outline width as a primary-coloured bar with minus / plus at the ends (0 = no outline). */
@Composable
private fun BorderWidthRow(width: Float, onChange: (Float) -> Unit) {
    fun step(delta: Float) = onChange(((width + delta).coerceIn(0f, MAX_BORDER) * 10f).roundToInt() / 10f)
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RowTitle(text = stringResource(R.string.subtitle_border_width), modifier = Modifier.width(LabelWidth))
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
            ) { Text(text = "\u2212", color = onPrimary, fontSize = 20.sp, fontWeight = RowTitleWeight) }
            Text(
                text = "%.1f".format(width),
                color = onPrimary,
                fontSize = RowTitleSize,
                fontWeight = RowTitleWeight,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(2f),
            )
            Box(
                modifier = Modifier.weight(1f).height(40.dp).clickable { step(0.5f) },
                contentAlignment = Alignment.Center,
            ) { Text(text = "+", color = onPrimary, fontSize = 20.sp, fontWeight = RowTitleWeight) }
        }
    }
}

/** Label (with an optional value under it) and a glass slider. */
@Composable
internal fun SliderRow(
    label: String,
    valueText: String?,
    fraction: Float,
    glass: top.yukonga.miuix.kmp.material.GlassStyle,
    onFraction: (Float) -> Unit,
    onReset: (() -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.width(LabelWidth)) {
            RowTitle(text = label)
            if (valueText != null) {
                Text(text = valueText, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = RowValueSize)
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
        if (onReset != null) SliderResetButton(onClick = onReset)
    }
}

/** Bottom buttons of both dialogs: reset on the left, save (closes the dialog) on the right. */
@Composable
internal fun ResetSaveButtons(onReset: () -> Unit, onSave: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassDialogButton(onClick = onReset, modifier = Modifier.weight(1f)) {
            Text(text = stringResource(R.string.music_reset), style = MiuixTheme.textStyles.button)
        }
        // The dialog's own primary (theme-blue) button role.
        GlassDialogButton(onClick = onSave, modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Primary) {
            Text(text = stringResource(R.string.action_save), style = MiuixTheme.textStyles.button)
        }
    }
}

/** "HEX: #AARRGGBB" field under the palette. Applies as soon as 6 (opaque) or 8 hex digits are typed. */
@Composable
private fun HexField(color: Int, onPick: (Int) -> Unit) {
    var text by remember(color) { mutableStateOf("%08X".format(color)) }
    val textStyle = TextStyle(color = MiuixTheme.colorScheme.onSurface, fontSize = RowTitleSize, fontWeight = RowTitleWeight)
    BasicTextField(
        value = text,
        onValueChange = { input ->
            val clean = input.filter { it.isDigit() || it.uppercaseChar() in 'A'..'F' }.take(8).uppercase()
            text = clean
            when (clean.length) {
                8 -> onPick(clean.toLong(16).toInt())
                6 -> onPick((0xFF000000L or clean.toLong(16)).toInt())
            }
        },
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RowShape)
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "HEX: #", fontSize = RowTitleSize, fontWeight = RowTitleWeight, color = MiuixTheme.colorScheme.onSurface)
                Box(modifier = Modifier.weight(1f)) { inner() }
            }
        },
    )
}

private const val MAX_BORDER = 4f
