package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import com.rosenii.player.player.SkipSettings
import top.yukonga.miuix.kmp.blur.Backdrop

@Composable
fun SkipSettingsDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    settings: SkipSettings,
    onSettingsChange: (SkipSettings) -> Unit,
) {
    SkipOptionsDialog(show, onDismiss, backdrop,
        SkipOptions(settings.introSeconds, settings.outroSeconds, settings.preferSource)) {
        onSettingsChange(SkipSettings(it.introSeconds, it.outroSeconds, it.preferSource))
    }
}
