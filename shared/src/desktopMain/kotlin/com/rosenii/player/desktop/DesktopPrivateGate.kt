package com.rosenii.player.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Stands before the private space: the first visit sets a password, later ones take it or Windows Hello. */
@Composable
internal fun DesktopPrivateGate(onUnlock: () -> Unit, onBack: () -> Unit) {
    var setting by remember { mutableStateOf(!DesktopPrivatePassword.isSet()) }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var hello by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val title = stringResource(Res.string.private_title)
    val wrong = stringResource(Res.string.private_password_wrong)
    val mismatch = stringResource(Res.string.private_password_mismatch)
    val failed = stringResource(Res.string.private_hello_failed)
    LaunchedEffect(Unit) { hello = withContext(Dispatchers.IO) { WindowsHello.available() } }

    fun submit() {
        if (!setting) {
            if (DesktopPrivatePassword.matches(password)) onUnlock() else error = wrong
        } else if (password.length >= 4 && password == repeat) {
            DesktopPrivatePassword.set(password)
            onUnlock()
        } else {
            error = mismatch
        }
    }

    // Hello opens the space, or lets someone who forgot the password choose a new one.
    fun verify(reset: Boolean) {
        busy = true
        scope.launch {
            val verified = withContext(Dispatchers.IO) { WindowsHello.verify(title) }
            busy = false
            if (!verified) {
                error = failed
            } else if (reset) {
                password = ""
                error = null
                setting = true
            } else {
                onUnlock()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MiuixTheme.textStyles.title2)
        TextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = stringResource(if (setting) Res.string.private_password_new else Res.string.private_password),
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.width(280.dp),
        )
        if (setting) {
            TextField(
                value = repeat,
                onValueChange = { repeat = it; error = null },
                label = stringResource(Res.string.private_password_repeat),
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.width(280.dp),
            )
        }
        error?.let { Text(it, color = MiuixTheme.colorScheme.error) }
        TextButton(text = stringResource(Res.string.private_unlock), onClick = ::submit, enabled = !busy, modifier = Modifier.width(280.dp))
        // Not offered while the first password is being set: that would skip setting one.
        if (hello && !setting) {
            TextButton(text = stringResource(Res.string.private_hello), onClick = { verify(false) }, enabled = !busy, modifier = Modifier.width(280.dp))
            TextButton(text = stringResource(Res.string.private_password_reset), onClick = { verify(true) }, enabled = !busy, modifier = Modifier.width(280.dp))
        }
        TextButton(text = stringResource(Res.string.player_back), onClick = onBack, modifier = Modifier.width(280.dp))
    }
}
