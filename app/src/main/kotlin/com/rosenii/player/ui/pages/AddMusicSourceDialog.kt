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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
 * 添加音源: the same glass dialog as 添加订阅 (name, address or content, pick a file). Adding a music source does
 * nothing yet: 添加 only closes the dialog, the actual import is still to come.
 */
@Composable
fun AddMusicSourceDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    // Every opening starts with empty fields, like the subscription dialog.
    LaunchedEffect(show) {
        if (show) {
            name = ""
            address = ""
        }
    }
    val readFailed = stringResource(R.string.subscription_read_failed)
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = readTextLimited(context, uri)
            if (text.isNullOrBlank()) {
                Toast.makeText(context, readFailed, Toast.LENGTH_SHORT).show()
            } else {
                address = text.trim()
            }
        }
    }
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.subscription_add_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            NetworkTextField(
                label = stringResource(R.string.network_name),
                value = name,
                onValueChange = { name = it },
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(R.string.subscription_name_hint))
            NetworkTextField(
                label = stringResource(R.string.subscription_address),
                value = address,
                onValueChange = { address = it },
                keyboardType = KeyboardType.Uri,
                singleLine = !address.contains('\n'),
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(R.string.subscription_address_hint))
            GlassDialogButton(
                onClick = { pickFile.launch(arrayOf("application/json", "text/plain", "*/*")) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.subscription_add_json),
                    style = MiuixTheme.textStyles.button,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = address.isNotBlank(),
                ) {
                    Text(text = stringResource(R.string.network_add), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
