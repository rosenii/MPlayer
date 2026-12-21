package com.rosenii.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.action_confirm
import com.rosenii.player.resources.action_save
import com.rosenii.player.resources.music_reset
import com.rosenii.player.resources.skip_intro
import com.rosenii.player.resources.skip_outro
import com.rosenii.player.resources.skip_prefer_source
import com.rosenii.player.resources.skip_seconds
import com.rosenii.player.resources.skip_title
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** A native explanation shown in place of an Android-only settings page, with the same title as Android. */
data class IosSettingsNotice(val title: String, val message: String)

/** Interactive skip-intro/outro dialog, matching Android's SkipSettingsDialog rows and Reset/Save buttons. */
@Composable
fun IosSkipSettingsDialog(
    show: Boolean,
    backdrop: Backdrop,
    settings: IosPlaybackSettings,
    onDismiss: () -> Unit,
    onApply: (IosPlaybackSettings) -> Unit,
) {
    com.rosenii.player.ui.SkipOptionsDialog(show, onDismiss, backdrop,
        com.rosenii.player.ui.SkipOptions(settings.skipIntroSec, settings.skipOutroSec, settings.skipPreferSource)) {
        onApply(settings.copy(skipIntroSec = it.introSeconds, skipOutroSec = it.outroSeconds, skipPreferSource = it.preferSource))
    }
}

/** Simple OK dialog for the Android-only capability notice. */
@Composable
fun IosSettingsNoticeDialog(notice: IosSettingsNotice?, backdrop: Backdrop, onDismiss: () -> Unit) {
    GlassDialog(
        material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
        show = notice != null,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = notice?.title ?: "",
        summary = notice?.message,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Primary) {
                Text(text = stringResource(Res.string.action_confirm), style = MiuixTheme.textStyles.button)
            }
        }
    }
}
