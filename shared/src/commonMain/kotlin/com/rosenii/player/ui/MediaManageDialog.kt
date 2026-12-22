package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * [ManageDialog] for one local media file: the switches, then [actions] (extra rows of the platform), the file name
 * field and the delete / save buttons. [onDelete] only asks; the caller shows the confirmation.
 * [onRename] is called only when the name actually changed.
 */
@Composable
fun MediaManageDialog(
    fileName: String?,
    onDismissRequest: () -> Unit,
    backdrop: Backdrop,
    favorite: Boolean,
    onFavoriteChange: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    privateSpace: Boolean = false,
    onPrivateChange: ((Boolean) -> Unit)? = null,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    var text by remember { mutableStateOf(fileName.orEmpty()) }
    // Every opening starts from the current name; the text stays while the dialog animates out.
    LaunchedEffect(fileName) {
        if (fileName != null) text = fileName
    }
    ManageDialog(
        show = fileName != null,
        onDismissRequest = onDismissRequest,
        backdrop = backdrop,
        name = fileName,
        favorite = favorite,
        onFavoriteChange = onFavoriteChange,
        privateSpace = privateSpace,
        onPrivateChange = onPrivateChange,
    ) {
        actions?.invoke(this)
        TextField(
            value = text,
            onValueChange = { text = it },
            label = stringResource(Res.string.media_rename_label),
            singleLine = true,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassDialogButton(
                onClick = {
                    onDelete()
                    onDismissRequest()
                },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(text = stringResource(Res.string.media_delete), style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = {
                    val newName = text.trim()
                    if (fileName != null && newName.isNotEmpty()) {
                        if (newName != fileName) onRename(newName)
                        onDismissRequest()
                    }
                },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Primary,
                enabled = text.isNotBlank(),
            ) {
                Text(text = stringResource(Res.string.media_save), style = MiuixTheme.textStyles.button)
            }
        }
    }
}
