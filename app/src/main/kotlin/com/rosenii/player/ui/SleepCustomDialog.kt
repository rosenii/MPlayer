package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.ui.pages.NetworkTextField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Longest custom sleep timer, in minutes (12 hours). */
private const val MAX_SLEEP_MINUTES = 720

/** Glass dialog where the sleep timer length is typed in minutes. [onConfirm] gets a value in 1..720. */
@Composable
fun SleepCustomDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    onConfirm: (Int) -> Unit,
) {
    // Starts empty every time the dialog opens.
    var text by remember(show) { mutableStateOf("") }
    val minutes = text.toIntOrNull()?.takeIf { it in 1..MAX_SLEEP_MINUTES }
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.music_sleep_custom),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            NetworkTextField(
                label = stringResource(R.string.music_sleep_custom_hint),
                value = text,
                onValueChange = { new -> text = new.filter { it.isDigit() }.take(3) },
                keyboardType = KeyboardType.Number,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = { minutes?.let(onConfirm) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = minutes != null,
                ) {
                    Text(text = stringResource(R.string.action_confirm), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
