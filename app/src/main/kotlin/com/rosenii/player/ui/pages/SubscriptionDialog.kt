package com.rosenii.player.ui.pages

import android.net.Uri
import com.rosenii.player.ui.AppGlass
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The 添加订阅 / 编辑订阅 dialog of the 订阅 tab: name, address (a URL, JSON or pasted content), pick a file.
 * Shared by the Network page and the music page's 添加音源订阅 menu entry; both feed it a [NetworkPageState].
 * The address may be a TVBox configuration, an IPTV list or a MusicFree music-source subscription (plugin
 * JSON, or a plugin script); [audio] marks the music page's use, so the result lands under 音源订阅.
 */
@Composable
fun SubscriptionDialog(
    state: NetworkPageState,
    backdrop: Backdrop,
    audio: Boolean = false,
) {
    val context = LocalContext.current
    val readFailed = stringResource(R.string.subscription_read_failed)
    val pickJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = readTextLimited(context, uri)
            if (text.isNullOrBlank()) {
                Toast.makeText(context, readFailed, Toast.LENGTH_SHORT).show()
            } else {
                state.subscriptionAddress = text.trim()
            }
        }
    }
    val jsonName = stringResource(R.string.subscription_json_name)
    val iptvName = stringResource(R.string.subscription_iptv_name)
    val audioName = stringResource(R.string.subscription_audio_name)
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = state.showSubscriptionDialog,
        onDismissRequest = { state.closeSubscriptionDialog() },
        backdrop = backdrop,
        title = stringResource(
            if (state.editingSubscriptionId != null) R.string.subscription_edit_title else R.string.subscription_add_title,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            NetworkTextField(
                label = stringResource(R.string.network_name),
                value = state.subscriptionName,
                onValueChange = { state.subscriptionName = it },
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(R.string.subscription_name_hint))
            NetworkTextField(
                label = stringResource(R.string.subscription_address),
                value = state.subscriptionAddress,
                onValueChange = { state.subscriptionAddress = it },
                keyboardType = KeyboardType.Uri,
                singleLine = !state.subscriptionAddress.contains('\n'),
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(R.string.subscription_address_hint))
            GlassDialogButton(
                onClick = { pickJson.launch(arrayOf("application/json", "text/plain", "audio/x-mpegurl", "application/vnd.apple.mpegurl", "text/javascript", "application/javascript", "*/*")) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Text(
                    text = stringResource(
                        if (state.editingSubscriptionId != null) R.string.subscription_update_file else R.string.subscription_add_json,
                    ),
                    style = MiuixTheme.textStyles.button,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.editingSubscriptionId != null) {
                    GlassDialogButton(
                        onClick = { state.requestDeleteSubscription() },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Destructive,
                    ) {
                        Text(text = stringResource(R.string.media_delete), style = MiuixTheme.textStyles.button)
                    }
                } else {
                    GlassDialogButton(
                        onClick = { state.closeSubscriptionDialog() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                }
                GlassDialogButton(
                    onClick = { state.saveSubscription(jsonName, iptvName, audioName, audio = audio, notify = audio) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = state.subscriptionAddress.isNotBlank(),
                ) {
                    Text(
                        text = stringResource(
                            if (state.editingSubscriptionId != null) R.string.network_save else R.string.network_add,
                        ),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }
}
