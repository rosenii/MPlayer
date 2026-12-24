package com.rosenii.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.media_delete_action
import com.rosenii.player.resources.media_delete_note
import com.rosenii.player.resources.media_delete_title
import com.rosenii.player.resources.media_import
import com.rosenii.player.resources.media_import_files
import com.rosenii.player.resources.media_import_photos
import com.rosenii.player.ui.AppGlass
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet

/** "+" in the Media top bar: pick where to import from. */
@Composable
fun MediaImportSheet(
    show: Boolean,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onFiles: () -> Unit,
    onPhotos: () -> Unit,
) {
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.media_import),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Card {
                BasicComponent(
                    title = stringResource(Res.string.media_import_files),
                    onClick = {
                        onDismiss()
                        onFiles()
                    },
                )
                BasicComponent(
                    title = stringResource(Res.string.media_import_photos),
                    onClick = {
                        onDismiss()
                        onPhotos()
                    },
                )
            }
        }
    }
}

/** Confirmation before a file is removed from the app. */
@Composable
fun MediaDeleteSheet(
    target: MediaEntry?,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onConfirm: (MediaEntry) -> Unit,
) {
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = target != null,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.media_delete_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Card {
                BasicComponent(
                    title = stringResource(Res.string.media_delete_action),
                    summary = stringResource(Res.string.media_delete_note),
                    onClick = {
                        val media = target
                        onDismiss()
                        if (media != null) onConfirm(media)
                    },
                )
            }
        }
    }
}
