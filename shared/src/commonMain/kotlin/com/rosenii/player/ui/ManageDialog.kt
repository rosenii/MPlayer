package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The long-press dialog shared by local folders, local media files and network folders/files.
 * Title is always "Manage", the name of the item is the summary, and the first rows are the
 * "Add to private space" switch (only when [onPrivateChange] is given) and the "Add to favorites" switch (only when
 * [onFavoriteChange] is given: pictures cannot be favorited). [content] holds whatever else the item supports (rename, delete…);
 * when it is empty a single "Done" button closes the dialog.
 *
 * The switches apply immediately: [favorite] and [privateSpace] should reflect the stored state.
 */
@Composable
fun ManageDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    backdrop: Backdrop,
    name: String?,
    favorite: Boolean = false,
    onFavoriteChange: ((Boolean) -> Unit)? = null,
    privateSpace: Boolean = false,
    onPrivateChange: ((Boolean) -> Unit)? = null,
    /** 站点 / IPTV cards only: a 停用 switch (off by default) that switches the card off in its subscription. */
    disabled: Boolean = false,
    onDisabledChange: ((Boolean) -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismissRequest,
        backdrop = backdrop,
        title = stringResource(Res.string.manage_title),
        summary = name,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (onPrivateChange != null) {
                PrivateSwitchRow(checked = privateSpace, onCheckedChange = onPrivateChange)
            }
            if (onFavoriteChange != null) {
                FavoriteSwitchRow(checked = favorite, onCheckedChange = onFavoriteChange)
            }
            if (onDisabledChange != null) {
                SwitchPreference(
                    title = stringResource(Res.string.manage_disable),
                    checked = disabled,
                    onCheckedChange = onDisabledChange,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            if (content != null) {
                content()
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButton(
                        onClick = onDismissRequest,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(Res.string.action_done),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SwitchPreference(
        title = stringResource(Res.string.manage_favorite),
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun PrivateSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SwitchPreference(
        title = stringResource(Res.string.manage_private),
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}
