package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun DirectUrlDialog(
    show: Boolean,
    hasHost: (String) -> Boolean,
    onDismiss: () -> Unit,
    onPlay: (String) -> Unit,
) {
    var streamUrl by remember { mutableStateOf("") }
    val trimmedUrl = streamUrl.trim()
    val urlValid = (trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) &&
        hasHost(trimmedUrl)
    OverlayDialog(
        title = stringResource(Res.string.browse_network_dialog),
        show = show,
        onDismissRequest = onDismiss,
    ) {
        TextField(
            value = streamUrl,
            onValueChange = { streamUrl = it },
            label = stringResource(Res.string.browse_network_url),
            singleLine = true,
            maxLines = 1,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            modifier = Modifier.padding(bottom = 8.dp),
        )
        if (streamUrl.isNotBlank() && !urlValid) {
            Text(
                text = stringResource(Res.string.browse_network_invalid),
                color = MiuixTheme.colorScheme.error,
                style = MiuixTheme.textStyles.body2,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
        }
        Row(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = stringResource(Res.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(Res.string.browse_network_play),
                onClick = {
                    onPlay(trimmedUrl)
                    onDismiss()
                    streamUrl = ""
                },
                enabled = urlValid,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun NetworkTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    singleLine: Boolean = true,
    bottomPadding: androidx.compose.ui.unit.Dp = 12.dp,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 6,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = bottomPadding),
    )
}

/** Small grey explanation under a dialog field. */
@Composable
fun NetworkFieldHint(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.footnote1.fontSize,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 12.dp),
    )
}

/** Whether [url] is an http(s) address with a non-empty host; shared by Android and iOS dialogs instead of platform URL parsers. */
fun hasHttpHost(url: String): Boolean {
    val text = url.trim()
    val scheme = when {
        text.startsWith("http://", ignoreCase = true) -> "http://"
        text.startsWith("https://", ignoreCase = true) -> "https://"
        else -> return false
    }
    val rest = text.substring(scheme.length).substringBefore('/')
    return rest.isNotBlank() && !rest.startsWith(":") && !rest.contains(' ')
}
