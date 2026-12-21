package com.rosenii.player.ui.pages

import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import com.rosenii.player.network.Subscription

interface SubscriptionFields {
    val showSubscriptionDialog: Boolean
    val editingSubscriptionId: Long?
    var subscriptionName: String
    var subscriptionAddress: String
    fun closeSubscriptionDialog()
    fun requestDeleteSubscription()
}

/** Editing preserves the last successful parse and the user's per-entry switches. */
fun SubscriptionFields.entryForSave(previous: List<Subscription>, name: String, audio: Boolean): Subscription? {
    val address = subscriptionAddress.trim().ifEmpty { return null }
    val editing = editingSubscriptionId
    if (editing != null) return previous.firstOrNull { it.id == editing }?.copy(name = name, address = address)
    return Subscription((previous.maxOfOrNull { it.id } ?: 0L) + 1L, name, address, audio = audio)
}

@Composable
fun SubscriptionEditor(
    state: SubscriptionFields,
    backdrop: Backdrop,
    pickFile: () -> Unit,
    readFailed: Boolean = false,
    save: (jsonName: String, iptvName: String, audioName: String) -> Unit,
) {
    val jsonName = stringResource(Res.string.subscription_json_name)
    val iptvName = stringResource(Res.string.subscription_iptv_name)
    val audioName = stringResource(Res.string.subscription_audio_name)
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = state.showSubscriptionDialog,
        onDismissRequest = { state.closeSubscriptionDialog() },
        backdrop = backdrop,
        title = stringResource(
            if (state.editingSubscriptionId != null) Res.string.subscription_edit_title else Res.string.subscription_add_title,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            NetworkTextField(
                label = stringResource(Res.string.network_name),
                value = state.subscriptionName,
                onValueChange = { state.subscriptionName = it },
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(Res.string.subscription_name_hint))
            NetworkTextField(
                label = stringResource(Res.string.subscription_address),
                value = state.subscriptionAddress,
                onValueChange = { state.subscriptionAddress = it },
                keyboardType = KeyboardType.Uri,
                singleLine = !state.subscriptionAddress.contains('\n'),
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(if (readFailed) Res.string.subscription_read_failed else Res.string.subscription_address_hint))
            GlassDialogButton(
                onClick = pickFile,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Text(
                    text = stringResource(
                        if (state.editingSubscriptionId != null) Res.string.subscription_update_file else Res.string.subscription_add_json,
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
                        Text(text = stringResource(Res.string.media_delete), style = MiuixTheme.textStyles.button)
                    }
                } else {
                    GlassDialogButton(
                        onClick = { state.closeSubscriptionDialog() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                }
                GlassDialogButton(
                    onClick = { save(jsonName, iptvName, audioName) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = state.subscriptionAddress.isNotBlank(),
                ) {
                    Text(
                        text = stringResource(
                            if (state.editingSubscriptionId != null) Res.string.network_save else Res.string.network_add,
                        ),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }
}
