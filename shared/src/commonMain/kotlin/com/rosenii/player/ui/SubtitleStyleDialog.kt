package com.rosenii.player.ui

import com.rosenii.player.resources.subtitle_secondary
import com.rosenii.player.resources.subtitle_primary
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.mutableIntStateOf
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
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.subtitle_border_color
import com.rosenii.player.resources.subtitle_border_width
import com.rosenii.player.resources.subtitle_font_color
import com.rosenii.player.resources.subtitle_force_override
import com.rosenii.player.resources.subtitle_position
import com.rosenii.player.resources.subtitle_size
import com.rosenii.player.resources.subtitle_style
import com.rosenii.player.player.SubtitleStyle
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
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
    // mpv can only place the secondary track on its own; its colours and size follow the primary.
    secondaryStylable: Boolean = false,
) {
    val glass = AppGlass.style(true)
    // Edits go to a draft that starts from the saved style every time the dialog opens; only "Save" applies it.
    var draft by remember(show) { mutableStateOf(style) }
    GlassDialog(material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(), show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = stringResource(Res.string.subtitle_style)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            var tab by remember(show) { mutableIntStateOf(0) }
            GlassSegmentedTabRow(
                tabs = listOf(stringResource(Res.string.subtitle_primary), stringResource(Res.string.subtitle_secondary)),
                selectedIndex = tab,
                onSelect = { tab = it },
                backdrop = backdrop ?: rememberLayerBackdrop(),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                // Inside the dialog: keep the flat track, don't sample the video behind it.
                surfaceAlpha = 0f,
            )
            val current = if (tab == 0) draft else draft.secondaryView()
            fun edit(next: SubtitleStyle) {
                draft = if (tab == 0) next else draft.withSecondary(next)
            }
            val full = tab == 0 || secondaryStylable
            // Leaves room for the title, tabs and buttons, so they stay on screen in landscape fullscreen.
            val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = (windowHeight - 220.dp).coerceIn(80.dp, 420.dp))
                    .verticalScroll(rememberScrollState()),
            ) {
                if (full) {
                    SwitchRow(
                        title = stringResource(Res.string.subtitle_force_override),
                        checked = current.forceOverride,
                        onCheckedChange = { edit(current.copy(forceOverride = it)) },
                    )
                    ColorRow(stringResource(Res.string.subtitle_font_color), current.textColor) { edit(current.copy(textColor = it)) }
                    ColorRow(stringResource(Res.string.subtitle_border_color), current.borderColor) { edit(current.copy(borderColor = it)) }
                    BorderWidthRow(current.borderWidth) { edit(current.copy(borderWidth = it)) }
                    SliderRow(
                        label = stringResource(Res.string.subtitle_size),
                        valueText = oneDecimal(current.sizeDelta),
                        fraction = (current.sizeDelta + 5f) / 10f,
                        glass = glass,
                        onFraction = { f -> edit(current.copy(sizeDelta = ((f * 10f - 5f) * 10f).roundToInt() / 10f)) },
                        onReset = { edit(current.copy(sizeDelta = if (tab == 0) 0f else SubtitleStyle.DEFAULT_SECONDARY_SIZE)) },
                    )
                }
                val level = positionLevel(current.position)
                SliderRow(
                    label = stringResource(Res.string.subtitle_position),
                    valueText = oneDecimal(level),
                    fraction = (level + 5f) / 10f,
                    glass = glass,
                    onFraction = { f -> edit(current.copy(position = positionOf(((f * 10f - 5f) * 10f).roundToInt() / 10f))) },
                    onReset = { edit(current.copy(position = if (tab == 0) SubtitleStyle.DEFAULT_POSITION else SubtitleStyle.DEFAULT_SECONDARY_POSITION)) },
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
        RowTitle(text = stringResource(Res.string.subtitle_border_width), modifier = Modifier.width(LabelWidth))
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
                text = oneDecimal(width),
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


/** "HEX: #AARRGGBB" field under the palette. Applies as soon as 6 (opaque) or 8 hex digits are typed. */
@Composable
private fun HexField(color: Int, onPick: (Int) -> Unit) {
    var text by remember(color) { mutableStateOf(color.toUInt().toString(16).uppercase().padStart(8, '0')) }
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

/** "-0.5", "1.0": `String.format` is not available in common code. */
private fun oneDecimal(value: Float): String {
    val tenths = (value * 10f).roundToInt()
    val sign = if (tenths < 0) "-" else ""
    return "$sign${abs(tenths) / 10}.${abs(tenths) % 10}"
}

/** The slider's -5..+5 against [SubtitleStyle.position]: 0 is the default, +5 near the top, -5 below the edge. */
private fun positionOf(level: Float): Float =
    SubtitleStyle.DEFAULT_POSITION + level * (if (level >= 0f) 0.34f else 0.06f)

private fun positionLevel(position: Float): Float {
    val offset = position - SubtitleStyle.DEFAULT_POSITION
    return (offset / (if (offset >= 0f) 0.34f else 0.06f)).coerceIn(-5f, 5f)
}
