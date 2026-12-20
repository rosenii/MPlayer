package com.rosenii.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.media_delete_action
import com.rosenii.player.resources.media_delete_note
import com.rosenii.player.resources.media_delete_title
import com.rosenii.player.resources.media_empty
import com.rosenii.player.resources.media_empty_summary
import com.rosenii.player.resources.media_import
import com.rosenii.player.resources.media_import_files
import com.rosenii.player.resources.media_import_photos
import com.rosenii.player.resources.media_type_music
import com.rosenii.player.resources.media_type_video
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.formatDuration
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The Media tab: every imported file as a card; tapping one plays it, the bin icon asks to delete it. */
fun LazyListScope.mediaLibraryItems(
    items: List<LocalMedia>,
    onOpen: (LocalMedia) -> Unit,
    onDelete: (LocalMedia) -> Unit,
) {
    if (items.isEmpty()) {
        item(key = "media-empty") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                BasicComponent(
                    title = stringResource(Res.string.media_empty),
                    summary = stringResource(Res.string.media_empty_summary),
                )
            }
        }
        return
    }
    item(key = "media-top-space") { Spacer(Modifier.height(12.dp)) }
    items(items, key = { it.fileName }) { media ->
        val type = stringResource(if (media.isVideo) Res.string.media_type_video else Res.string.media_type_music)
        val summary = buildString {
            append(type)
            if (media.durationMs > 0L) append(" · ").append(formatDuration(media.durationMs))
            append(" · ").append(formatFileSize(media.sizeBytes))
        }
        Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
            BasicComponent(
                title = media.title,
                summary = summary,
                onClick = { onOpen(media) },
                endActions = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                        contentDescription = stringResource(Res.string.media_delete_action),
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp).clickable { onDelete(media) },
                    )
                },
            )
        }
    }
}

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
    target: LocalMedia?,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onConfirm: (LocalMedia) -> Unit,
) {
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = target != null,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.media_delete_title, target?.title ?: ""),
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
