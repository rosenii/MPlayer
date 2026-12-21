package com.rosenii.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

data class SkipOptions(val introSeconds: Int = 90, val outroSeconds: Int = 90, val preferSource: Boolean = true) {
    companion object { const val MAX_SECONDS = 300 }
}

private const val STEP_SECONDS = 5

/**
 * Glass dialog for skip intro / outro: how many seconds to skip at the start and the end, and whether markers
 * set by the network source win over those fixed durations. Only Save commits changes.
 */
@Composable
fun SkipOptionsDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    settings: SkipOptions,
    onSettingsChange: (SkipOptions) -> Unit,
) {
    val glass = AppGlass.style(true)
    // Edits go to a draft that starts from the saved settings every time the dialog opens; only "Save" applies it.
    var draft by remember(show) { mutableStateOf(settings) }
    fun seconds(f: Float) = (f * SkipOptions.MAX_SECONDS / STEP_SECONDS).roundToInt() * STEP_SECONDS
    GlassDialog(material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(), show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = stringResource(Res.string.skip_title)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SliderRow(
                label = stringResource(Res.string.skip_intro),
                valueText = stringResource(Res.string.skip_seconds, draft.introSeconds),
                fraction = draft.introSeconds / SkipOptions.MAX_SECONDS.toFloat(),
                glass = glass,
                onFraction = { draft = draft.copy(introSeconds = seconds(it)) },
                onReset = { draft = draft.copy(introSeconds = SkipOptions().introSeconds) },
            )
            SliderRow(
                label = stringResource(Res.string.skip_outro),
                valueText = stringResource(Res.string.skip_seconds, draft.outroSeconds),
                fraction = draft.outroSeconds / SkipOptions.MAX_SECONDS.toFloat(),
                glass = glass,
                onFraction = { draft = draft.copy(outroSeconds = seconds(it)) },
                onReset = { draft = draft.copy(outroSeconds = SkipOptions().outroSeconds) },
            )
            SwitchRow(
                title = stringResource(Res.string.skip_prefer_source),
                checked = draft.preferSource,
                onCheckedChange = { draft = draft.copy(preferSource = it) },
            )
            ResetSaveButtons(
                onReset = { draft = SkipOptions() },
                onSave = {
                    onSettingsChange(draft)
                    onDismiss()
                },
            )
        }
    }
}

private val LabelWidth = 88.dp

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
fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowTitle(text = title, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
/** Label (with an optional value under it) and a glass slider. */
@Composable
fun SliderRow(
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
fun ResetSaveButtons(onReset: () -> Unit, onSave: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassDialogButton(onClick = onReset, modifier = Modifier.weight(1f)) {
            Text(text = stringResource(Res.string.music_reset), style = MiuixTheme.textStyles.button)
        }
        // The dialog's own primary (theme-blue) button role.
        GlassDialogButton(onClick = onSave, modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Primary) {
            Text(text = stringResource(Res.string.action_save), style = MiuixTheme.textStyles.button)
        }
    }
}
