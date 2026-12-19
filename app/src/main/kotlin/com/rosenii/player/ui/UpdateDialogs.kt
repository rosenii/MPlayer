package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.BuildConfig
import com.rosenii.player.R
import com.rosenii.player.update.DownloadPhase
import com.rosenii.player.update.DownloadState
import com.rosenii.player.update.UpdateController
import com.rosenii.player.update.UpdateRelease
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun megabytes(bytes: Long) = "%.1f MB".format(bytes / 1_048_576f)

/** The "new version" dialog (ignore / download) and the download progress dialog that replaces it. */
@Composable
fun UpdateDialogs(controller: UpdateController, backdrop: Backdrop?) {
    // Keep the last content while a dialog animates out.
    var lastOffer by remember { mutableStateOf<UpdateRelease?>(null) }
    var lastDownload by remember { mutableStateOf<DownloadState?>(null) }
    controller.offer?.let { lastOffer = it }
    controller.download?.let { lastDownload = it }

    lastOffer?.let { release ->
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = controller.offer != null,
            onDismissRequest = controller::dismissOffer,
            backdrop = backdrop,
            title = stringResource(R.string.update_available_title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.update_version_change, BuildConfig.VERSION_NAME, release.version),
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (release.size > 0) {
                    Text(
                        text = stringResource(R.string.update_size, megabytes(release.size)),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (release.notes.isNotBlank()) {
                    Text(
                        text = release.notes,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButton(onClick = controller::ignore, modifier = Modifier.weight(1f)) {
                        Text(text = stringResource(R.string.update_ignore), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = { controller.startDownload() },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    ) {
                        Text(text = stringResource(R.string.update_download), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }

    lastDownload?.let { state ->
        GlassDialog(
            material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
            show = controller.download != null,
            onDismissRequest = controller::closeDownload,
            backdrop = backdrop,
            title = stringResource(
                when (state.phase) {
                    DownloadPhase.Downloading -> R.string.update_downloading
                    DownloadPhase.Done -> R.string.update_download_done
                    DownloadPhase.Failed -> R.string.update_download_failed
                },
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = state.release.apkName,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                )
                if (state.phase != DownloadPhase.Failed) {
                    LinearProgressIndicator(
                        progress = state.fraction,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                    Text(
                        text = if (state.total > 0) {
                            "${megabytes(state.done)} / ${megabytes(state.total)} · ${(state.fraction * 100).toInt()}%"
                        } else {
                            megabytes(state.done)
                        },
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButton(onClick = controller::closeDownload, modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(if (state.phase == DownloadPhase.Downloading) R.string.action_cancel else R.string.action_done),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                    when (state.phase) {
                        DownloadPhase.Done -> GlassDialogButton(
                            onClick = controller::install,
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Primary,
                        ) { Text(text = stringResource(R.string.update_install), style = MiuixTheme.textStyles.button) }
                        DownloadPhase.Failed -> GlassDialogButton(
                            onClick = { controller.startDownload(state.release) },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Primary,
                        ) { Text(text = stringResource(R.string.update_retry), style = MiuixTheme.textStyles.button) }
                        DownloadPhase.Downloading -> Unit
                    }
                }
            }
        }
    }
}
