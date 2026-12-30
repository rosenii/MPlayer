package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.NasDevice
import com.rosenii.player.network.discoverNas
import com.rosenii.player.network.localIpv4Addresses
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

open class NetworkSourceEditor {
    var configType by mutableStateOf<NetworkSourceType?>(null)
        private set
    var editingId by mutableStateOf<Long?>(null)
        private set
    var configName by mutableStateOf("")
    var configAddress by mutableStateOf("")
    var configUsername by mutableStateOf("")
    var configPassword by mutableStateOf("")
    /** Fingerprint of the server certificate trusted for the source being edited; "" when none. */
    var configCertSha256 by mutableStateOf("")
    var configRoot by mutableStateOf("/")
    /** The "scan the local network" dialog. */
    var showDiscovery by mutableStateOf(false)

    /** Opens the add dialog filled in with a device found on the network. */
    fun addDiscovered(device: NasDevice) {
        showDiscovery = false
        openConfig(device.type)
        configName = "${device.type.label} ${device.host}"
        configAddress = device.address
    }

    open fun openConfig(type: NetworkSourceType) {
        editingId = null
        configType = type
        configName = type.label
        configAddress = ""
        configUsername = ""
        configPassword = ""
        configCertSha256 = ""
        configRoot = "/"
    }

    open fun openEdit(source: NetworkSource) {
        editingId = source.id
        configType = source.type
        configName = source.name
        configAddress = source.address
        configUsername = source.username
        configPassword = source.password
        configCertSha256 = source.trustedCertSha256
        configRoot = source.rootPath
    }

    fun closeConfig() {
        editingId = null
        configType = null
        configName = ""
        configAddress = ""
        configUsername = ""
        configPassword = ""
        configCertSha256 = ""
        configRoot = "/"
    }


    fun draft(): NetworkSource? {
        val type = configType ?: return null
        if (configAddress.isBlank()) return null
        return NetworkSource(
            id = editingId ?: 0L, type = type, name = configName.ifBlank { type.label },
            address = configAddress.trim(), username = configUsername.trim(), password = configPassword,
            trustedCertSha256 = configCertSha256, rootPath = "/" + configRoot.trim().trim('/'),
        )
    }
}

@Composable
fun NetworkSourceDialog(
    state: NetworkSourceEditor,
    backdrop: Backdrop,
    onDelete: () -> Unit,
    onSave: () -> Unit,
    formatFingerprint: (String) -> String = { it },
) {
    NasDiscoveryDialog(state, backdrop)
    val type = state.configType
    val dialogTitle = when {
        type == null -> ""
        state.editingId != null -> stringResource(Res.string.network_edit_title, type.label)
        else -> stringResource(Res.string.network_add_title, type.label)
    }
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = type != null,
        onDismissRequest = { state.closeConfig() },
        backdrop = backdrop,
        title = dialogTitle,
        summary = when {
            type == null -> null
            !type.isBrowsable -> stringResource(Res.string.network_demo_note)
            type == NetworkSourceType.OpenList -> stringResource(Res.string.network_hint_openlist)
            type == NetworkSourceType.Smb -> stringResource(Res.string.network_hint_smb)
            type == NetworkSourceType.Ftp -> stringResource(Res.string.network_hint_ftp)
            type == NetworkSourceType.Emby -> stringResource(Res.string.network_hint_emby)
            type == NetworkSourceType.Synology -> stringResource(Res.string.network_hint_synology)
            else -> null
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            NetworkTextField(
                label = stringResource(Res.string.network_name),
                value = state.configName,
                onValueChange = { state.configName = it },
            )
            NetworkTextField(
                label = stringResource(Res.string.network_address),
                value = state.configAddress,
                onValueChange = { state.configAddress = it },
                keyboardType = KeyboardType.Uri,
            )
            // Emby always starts at the user's libraries, so it has no filesystem root to configure.
            if (type?.isBrowsable == true && type != NetworkSourceType.Emby) {
                NetworkTextField(
                    label = stringResource(Res.string.network_root),
                    value = state.configRoot,
                    onValueChange = { state.configRoot = it },
                    keyboardType = KeyboardType.Uri,
                )
            }
            NetworkTextField(
                label = stringResource(Res.string.network_username),
                value = state.configUsername,
                onValueChange = { state.configUsername = it },
            )
            NetworkTextField(
                label = stringResource(Res.string.network_password),
                value = state.configPassword,
                onValueChange = { state.configPassword = it },
                password = true,
            )
            if (state.configCertSha256.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Text(
                        text = stringResource(Res.string.network_cert_trusted),
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                    )
                    Text(
                        text = formatFingerprint(state.configCertSha256).take(23) + "…",
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                    )
                    TextButton(
                        text = stringResource(Res.string.network_cert_remove),
                        onClick = { state.configCertSha256 = "" },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.editingId != null) {
                    GlassDialogButton(
                        onClick = onDelete,
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Destructive,
                    ) {
                        Text(
                            text = stringResource(Res.string.media_delete),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                } else {
                    GlassDialogButton(
                        onClick = { state.closeConfig() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(Res.string.action_cancel),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
                GlassDialogButton(
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = state.configAddress.isNotBlank(),
                ) {
                    Text(
                        text = stringResource(Res.string.network_save),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }
}

@Composable
private fun NasDiscoveryDialog(state: NetworkSourceEditor, backdrop: Backdrop) {
    val found = remember { mutableStateListOf<NasDevice>() }
    var scanning by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    // Leaving the dialog cancels the scan.
    LaunchedEffect(state.showDiscovery) {
        if (!state.showDiscovery) return@LaunchedEffect
        found.clear()
        scanning = true
        val own = withContext(Dispatchers.Default) { localIpv4Addresses() }
        offline = own.isEmpty()
        discoverNas(own) { device -> found.add(device) }
        scanning = false
    }
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = state.showDiscovery,
        onDismissRequest = { state.showDiscovery = false },
        backdrop = backdrop,
        title = stringResource(Res.string.nas_scan),
        summary = stringResource(
            when {
                scanning -> Res.string.nas_scanning
                offline -> Res.string.nas_scan_offline
                found.isEmpty() -> Res.string.nas_scan_empty
                else -> Res.string.nas_scan_done
            },
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            // Answers arrive in any order: show them by host number.
            found.sortedWith(compareBy({ it.host.substringAfterLast('.').toIntOrNull() ?: 0 }, { it.type.ordinal }))
                .forEach { device ->
                    BasicComponent(
                        title = "${device.type.label}  ${device.host}",
                        summary = device.address,
                        onClick = { state.addDiscovered(device) },
                    )
                }
        }
        GlassDialogButton(
            onClick = { state.showDiscovery = false },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
        }
    }
}

@Composable
fun DeleteSourceDialog(name: String?, backdrop: Backdrop, cancel: () -> Unit, subscription: Boolean = false, confirm: () -> Unit) {
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = name != null,
        onDismissRequest = cancel,
        backdrop = backdrop,
        title = stringResource(if (subscription) Res.string.subscription_delete_title else Res.string.network_delete_title),
        summary = stringResource(if (subscription) Res.string.subscription_delete_summary else Res.string.network_delete_summary, name.orEmpty()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassDialogButton(
                onClick = cancel,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(Res.string.action_cancel),
                    style = MiuixTheme.textStyles.button,
                )
            }
            GlassDialogButton(
                onClick = confirm,
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(
                    text = stringResource(Res.string.media_delete),
                    style = MiuixTheme.textStyles.button,
                )
            }
        }
    }
}

