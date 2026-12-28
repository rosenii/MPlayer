package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.rosenii.player.backup.BackupManager
import com.rosenii.player.backup.BackupPlatform
import com.rosenii.player.backup.RestoreMode
import com.rosenii.player.backup.WebDavBackup
import com.rosenii.player.backup.WebDavBackupException
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Opens Settings → 高级 → 备份与恢复; provided by each platform's navigation root. */
val LocalOpenBackup = compositionLocalOf<(() -> Unit)?> { null }

private const val KEY_URL = "backup_webdav_url"
private const val KEY_USER = "backup_webdav_user"
private const val KEY_PASSWORD = "backup_webdav_password"
private const val KEY_SECRETS = "backup_include_passwords"

/** Any id no network source can have: the WebDAV password uses the same cipher as theirs. */
private const val CIPHER_ID = -77L

/** Settings → Advanced → Backup and restore: WebDAV sync, and backup files on this device. */
@Composable
fun BackupScreen(platform: BackupPlatform, onBack: () -> Unit) {
    val storage = platform.storage
    val store = storage.store
    val scope = rememberCoroutineScope()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val cardModifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)

    var url by remember { mutableStateOf(store.getString(KEY_URL, "").orEmpty()) }
    var user by remember { mutableStateOf(store.getString(KEY_USER, "").orEmpty()) }
    var password by remember {
        mutableStateOf(store.getString(KEY_PASSWORD, null)?.let { storage.cipher.decrypt(CIPHER_ID, it) }.orEmpty())
    }
    var includePasswords by remember { mutableStateOf(store.getBoolean(KEY_SECRETS, false)) }
    var showServer by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var remoteFiles by remember { mutableStateOf<List<String>?>(null) }
    var toRestore by remember { mutableStateOf<String?>(null) }
    var restartNeeded by remember { mutableStateOf(false) }

    /** Runs one operation at a time and turns its failure into the status line. */
    fun perform(block: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            status = getString(Res.string.backup_working)
            status = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: WebDavBackupException) {
                if (e.status == 401 || e.status == 403) {
                    getString(Res.string.backup_auth_failed)
                } else {
                    getString(Res.string.backup_failed, "HTTP ${e.status}")
                }
            } catch (e: Exception) {
                getString(Res.string.backup_failed, e.message.orEmpty())
            }
            busy = false
        }
    }

    fun withServer(block: suspend (WebDavBackup) -> String) {
        if (url.isBlank()) {
            showServer = true
            return
        }
        perform { block(WebDavBackup(platform, url, user, password)) }
    }

    suspend fun create(): String = withContext(Dispatchers.Default) { BackupManager.create(storage, includePasswords) }

    fun offerRestore(text: String?) {
        if (text != null && BackupManager.isValid(text)) {
            toRestore = text
        } else {
            scope.launch { status = getString(Res.string.backup_invalid) }
        }
    }

    fun stage(mode: RestoreMode) {
        val text = toRestore ?: return
        toRestore = null
        if (BackupManager.stage(storage, text, mode)) restartNeeded = true
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(Res.string.backup_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = isRuntimeShaderSupported(),
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(Res.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    material = AppGlass.buttonMaterial(),
                    stroke = AppGlass.buttonStroke(),
                    buttonShadow = AppGlass.buttonShadow(),
                    buttonShape = AppGlass.buttonShape(),
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "content") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(Res.string.backup_passwords),
                                    summary = stringResource(Res.string.backup_passwords_summary),
                                    checked = includePasswords,
                                    onCheckedChange = {
                                        includePasswords = it
                                        store.edit().putBoolean(KEY_SECRETS, it).apply()
                                    },
                                )
                            }
                        }
                        item(key = "content-hint") { Hint(stringResource(Res.string.backup_content_hint)) }

                        item(key = "webdav-title") { SmallTitle(text = "WebDAV") }
                        item(key = "webdav") {
                            Card(modifier = cardModifier) {
                                ArrowPreference(
                                    title = stringResource(Res.string.backup_server),
                                    summary = url.ifBlank { stringResource(Res.string.backup_server_unset) },
                                    onClick = { showServer = true },
                                )
                                ArrowPreference(
                                    title = stringResource(Res.string.backup_sync),
                                    summary = stringResource(Res.string.backup_sync_summary),
                                    onClick = {
                                        withServer { dav ->
                                            val latest = dav.list().firstOrNull()?.let { dav.download(it) }
                                            if (latest == null) {
                                                dav.upload(create())
                                                getString(Res.string.backup_uploaded)
                                            } else {
                                                check(BackupManager.isValid(latest)) { getString(Res.string.backup_invalid) }
                                                val merged = withContext(Dispatchers.Default) {
                                                    BackupManager.mergeForSync(storage, latest, includePasswords)
                                                }
                                                dav.upload(merged)
                                                BackupManager.stage(storage, merged, RestoreMode.Sync)
                                                restartNeeded = true
                                                getString(Res.string.backup_synced)
                                            }
                                        }
                                    },
                                )
                                ArrowPreference(
                                    title = stringResource(Res.string.backup_upload),
                                    onClick = {
                                        withServer { dav ->
                                            dav.upload(create())
                                            getString(Res.string.backup_uploaded)
                                        }
                                    },
                                )
                                ArrowPreference(
                                    title = stringResource(Res.string.backup_download),
                                    onClick = {
                                        withServer { dav ->
                                            val files = dav.list()
                                            if (files.isEmpty()) {
                                                getString(Res.string.backup_none)
                                            } else {
                                                remoteFiles = files.take(30)
                                                ""
                                            }
                                        }
                                    },
                                )
                            }
                        }

                        item(key = "local-title") { SmallTitle(text = stringResource(Res.string.backup_local)) }
                        item(key = "local") {
                            Card(modifier = cardModifier) {
                                ArrowPreference(
                                    title = stringResource(Res.string.backup_export),
                                    onClick = {
                                        perform {
                                            val text = create()
                                            platform.exportFile(WebDavBackup.fileName(storage.platform), text) { ok ->
                                                scope.launch {
                                                    status = if (ok) {
                                                        getString(Res.string.backup_exported)
                                                    } else {
                                                        getString(Res.string.backup_failed, "")
                                                    }
                                                }
                                            }
                                            ""
                                        }
                                    },
                                )
                                ArrowPreference(
                                    title = stringResource(Res.string.backup_import),
                                    onClick = { if (!busy) platform.pickFile(::offerRestore) },
                                )
                            }
                        }
                        if (status.isNotEmpty()) item(key = "status") { Hint(status) }
                    }
                }
            }

            GlassDialog(
                material = AppGlass.dialogMaterial(),
                stroke = AppGlass.dialogStroke(),
                show = showServer,
                onDismissRequest = { showServer = false },
                backdrop = backdrop,
                title = stringResource(Res.string.backup_server),
            ) {
                var newUrl by remember(showServer) { mutableStateOf(url) }
                var newUser by remember(showServer) { mutableStateOf(user) }
                var newPassword by remember(showServer) { mutableStateOf(password) }
                Column(modifier = Modifier.fillMaxWidth()) {
                    val field = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    TextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        label = stringResource(Res.string.backup_address),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = field,
                    )
                    TextField(
                        value = newUser,
                        onValueChange = { newUser = it },
                        label = stringResource(Res.string.backup_username),
                        singleLine = true,
                        modifier = field,
                    )
                    TextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        label = stringResource(Res.string.backup_password),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = field,
                    )
                    Buttons(
                        cancel = { showServer = false },
                        confirm = stringResource(Res.string.network_save),
                        onConfirm = {
                            url = newUrl.trim()
                            user = newUser.trim()
                            password = newPassword
                            store.edit()
                                .putString(KEY_URL, url)
                                .putString(KEY_USER, user)
                                .putString(KEY_PASSWORD, storage.cipher.encrypt(CIPHER_ID, password))
                                .apply()
                            showServer = false
                        },
                    )
                }
            }

            GlassDialog(
                material = AppGlass.dialogMaterial(),
                stroke = AppGlass.dialogStroke(),
                show = remoteFiles != null,
                onDismissRequest = { remoteFiles = null },
                backdrop = backdrop,
                title = stringResource(Res.string.backup_download),
            ) {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    remoteFiles.orEmpty().forEach { name ->
                        ArrowPreference(
                            title = name.removePrefix("mplayer-").removeSuffix(".json"),
                            onClick = {
                                remoteFiles = null
                                withServer { dav ->
                                    offerRestore(dav.download(name))
                                    ""
                                }
                            },
                        )
                    }
                }
            }

            GlassDialog(
                material = AppGlass.dialogMaterial(),
                stroke = AppGlass.dialogStroke(),
                show = toRestore != null,
                onDismissRequest = { toRestore = null },
                backdrop = backdrop,
                title = stringResource(Res.string.backup_restore),
                summary = stringResource(Res.string.backup_restore_summary),
            ) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassDialogButton(
                        onClick = { stage(RestoreMode.Merge) },
                        modifier = Modifier.fillMaxWidth(),
                        role = GlassDialogButtonRole.Primary,
                    ) { Text(text = stringResource(Res.string.backup_merge), style = MiuixTheme.textStyles.button) }
                    GlassDialogButton(onClick = { stage(RestoreMode.Overwrite) }, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(Res.string.backup_overwrite), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(onClick = { toRestore = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                }
            }

            val restart = platform.restart
            GlassDialog(
                material = AppGlass.dialogMaterial(),
                stroke = AppGlass.dialogStroke(),
                show = restartNeeded,
                onDismissRequest = { restartNeeded = false },
                backdrop = backdrop,
                title = stringResource(Res.string.backup_restart_title),
                summary = stringResource(if (restart != null) Res.string.backup_restart_now_summary else Res.string.backup_restart_manual),
            ) {
                Buttons(
                    cancel = { restartNeeded = false },
                    confirm = stringResource(if (restart != null) Res.string.backup_restart else Res.string.backup_ok),
                    onConfirm = {
                        restartNeeded = false
                        restart?.invoke()
                    },
                )
            }
        }
    }
}

@Composable
private fun Buttons(cancel: () -> Unit, confirm: String, onConfirm: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassDialogButton(onClick = cancel, modifier = Modifier.weight(1f)) {
            Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
        }
        GlassDialogButton(onClick = onConfirm, modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Primary) {
            Text(text = confirm, style = MiuixTheme.textStyles.button)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.footnote1.fontSize,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding + 12.dp).padding(bottom = 12.dp),
    )
}
