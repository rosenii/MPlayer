package com.rosenii.player.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.player.SkipSettings
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.material.GlassDefaults
import kotlin.math.roundToInt

private const val STEP_SECONDS = 5

/**
 * Glass dialog for skip intro / outro: how many seconds to skip at the start and the end, and whether markers
 * set by the network source win over those fixed durations. Changes are reported straight away.
 */
@Composable
fun SkipSettingsDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    settings: SkipSettings,
    onSettingsChange: (SkipSettings) -> Unit,
) {
    val glass = GlassDefaults.style(true)
    fun seconds(f: Float) = (f * SkipSettings.MAX_SECONDS / STEP_SECONDS).roundToInt() * STEP_SECONDS
    GlassDialog(show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = stringResource(R.string.skip_title)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SliderRow(
                label = stringResource(R.string.skip_intro),
                valueText = stringResource(R.string.skip_seconds, settings.introSeconds),
                fraction = settings.introSeconds / SkipSettings.MAX_SECONDS.toFloat(),
                glass = glass,
                onFraction = { onSettingsChange(settings.copy(introSeconds = seconds(it))) },
                onReset = { onSettingsChange(settings.copy(introSeconds = SkipSettings.DEFAULT_SECONDS)) },
            )
            SliderRow(
                label = stringResource(R.string.skip_outro),
                valueText = stringResource(R.string.skip_seconds, settings.outroSeconds),
                fraction = settings.outroSeconds / SkipSettings.MAX_SECONDS.toFloat(),
                glass = glass,
                onFraction = { onSettingsChange(settings.copy(outroSeconds = seconds(it))) },
                onReset = { onSettingsChange(settings.copy(outroSeconds = SkipSettings.DEFAULT_SECONDS)) },
            )
            SwitchRow(
                title = stringResource(R.string.skip_prefer_source),
                checked = settings.preferSource,
                onCheckedChange = { onSettingsChange(settings.copy(preferSource = it)) },
            )
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(text = stringResource(R.string.action_done), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
