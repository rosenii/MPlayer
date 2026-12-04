package com.rosenii.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The long-press dialog shared by local folders, local media files and network folders/files.
 * Title is always "Manage", the name of the item is the summary, and the first row is the
 * "Add to favorites" checkbox. [content] holds whatever else the item supports (rename, delete…);
 * when it is empty a single "Done" button closes the dialog.
 *
 * The favorite checkbox applies immediately: [favorite] should reflect the stored state.
 */
@Composable
fun ManageDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    backdrop: Backdrop,
    name: String?,
    favorite: Boolean,
    onFavoriteChange: (Boolean) -> Unit,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    GlassDialog(
        show = show,
        onDismissRequest = onDismissRequest,
        backdrop = backdrop,
        title = stringResource(R.string.manage_title),
        summary = name,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            FavoriteCheckRow(checked = favorite, onCheckedChange = onFavoriteChange)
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
                            text = stringResource(R.string.action_done),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteCheckRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            state = if (checked) ToggleableState.On else ToggleableState.Off,
            onClick = { onCheckedChange(!checked) },
        )
        Text(
            text = stringResource(R.string.manage_favorite),
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = MiuixTheme.textStyles.body1.fontSize,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
