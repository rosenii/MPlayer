package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.rosenii.player.backup.BackupCrypto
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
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

private const val KEY_PASSPHRASE = "backup_passphrase"
/** 同步方式: true = the server backup replaces this device's data, false = both are joined. */
private const val KEY_SYNC_OVERWRITE = "backup_sync_overwrite"
/** The saved server passed its last test. */
private const val KEY_VERIFIED = "backup_webdav_verified"
private const val TOAST_MILLIS = 2_500L

/** A class of its own, so the same message twice restarts the timer. */
private class Toast(val text: String)

/** Any ids no network source can have: these two passwords use the same cipher as theirs. */
private const val CIPHER_ID = -77L
private const val PASSPHRASE_CIPHER_ID = -78L

/** An encrypted backup waiting for its password; [then] gets the decrypted text. */
private class Locked(val text: String, val then: (String) -> Unit)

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
    /** The password backups with account passwords are encrypted with; kept on this device only. */
    var passphrase by remember {
        mutableStateOf(
            store.getString(KEY_PASSPHRASE, null)?.let { storage.cipher.decrypt(PASSPHRASE_CIPHER_ID, it) }.orEmpty(),
        )
    }
    var syncOverwrite by remember { mutableStateOf(store.getBoolean(KEY_SYNC_OVERWRITE, false)) }
    var confirmOverwrite by remember { mutableStateOf(false) }
    var showPassphrase by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf<Locked?>(null) }
    var showServer by remember { mutableStateOf(false) }
    var verified by remember { mutableStateOf(store.getBoolean(KEY_VERIFIED, false)) }
    var testing by remember { mutableStateOf<Job?>(null) }
    var toast by remember { mutableStateOf<Toast?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var remoteFiles by remember { mutableStateOf<List<String>?>(null) }
    var toRestore by remember { mutableStateOf<String?>(null) }
    var restartNeeded by remember { mutableStateOf(false) }

    fun setVerified(value: Boolean) {
        verified = value
        store.edit().putBoolean(KEY_VERIFIED, value).apply()
    }

    fun closeServer() {
        testing?.cancel()
        testing = null
        showServer = false
    }

    /** Saves the server only if it passes the test; otherwise says why and leaves the dialog open. */
    fun testAndSave(newUrl: String, newUser: String, newPassword: String) {
        fun save() {
            url = newUrl
            user = newUser
            password = newPassword
            store.edit()
                .putString(KEY_URL, url)
                .putString(KEY_USER, user)
                .putString(KEY_PASSWORD, storage.cipher.encrypt(CIPHER_ID, password))
                .apply()
        }
        // An empty address removes the server: there is nothing to test.
        if (newUrl.isEmpty()) {
            save()
            setVerified(false)
            closeServer()
            return
        }
        testing = scope.launch {
            try {
                WebDavBackup(platform, newUrl, newUser, newPassword).test()
                save()
                setVerified(true)
                showServer = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: WebDavBackupException) {
                toast = Toast(
                    when (e.status) {
                        401, 403 -> getString(Res.string.backup_auth_failed)
                        else -> getString(Res.string.backup_test_failed, "HTTP ${e.status}")
                    },
                )
            } catch (e: Exception) {
                toast = Toast(getString(Res.string.backup_test_failed, e.message.orEmpty()))
            }
            testing = null
        }
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(TOAST_MILLIS)
            toast = null
        }
    }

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
                    setVerified(false)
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

    fun setIncludePasswords(value: Boolean) {
        includePasswords = value
        store.edit().putBoolean(KEY_SECRETS, value).apply()
    }

    /** False after asking for the backup password, when one is needed and not set yet. */
    fun readyToWrite(): Boolean {
        if (!includePasswords || passphrase.isNotEmpty()) return true
        showPassphrase = true
        return false
    }

    /** What leaves the app: encrypted when it holds account passwords. */
    suspend fun protect(plain: String): String {
        val encrypt = includePasswords
        val password = passphrase
        return withContext(Dispatchers.Default) { BackupManager.protect(storage, plain, encrypt, password) }
    }

    suspend fun create(): String {
        val include = includePasswords
        return protect(withContext(Dispatchers.Default) { BackupManager.create(storage, include) })
    }

    /**
     * Gives [then] the plain text of [text], asking for its password when the saved one does not open it.
     * Returns the status line: empty, or why the file cannot be used.
     */
    suspend fun unlock(text: String?, then: (String) -> Unit): String {
        if (text != null && BackupCrypto.isEncrypted(text)) {
            val saved = passphrase
            val plain = withContext(Dispatchers.Default) { BackupCrypto.decrypt(text, saved) }
            if (plain == null) {
                locked = Locked(text, then)
            } else {
                then(plain)
            }
        } else if (text != null && BackupManager.isValid(text)) {
            then(text)
        } else {
            return getString(Res.string.backup_invalid)
        }
        return ""
    }

    fun offerRestore(text: String?) {
        scope.launch { status = unlock(text) { toRestore = it } }
    }

    /**
     * Syncs with the newest server backup. Merge: joins it with this device's data, uploads the result and stages it
     * here. Overwrite: stages the server backup as it is, and uploads nothing.
     */
    suspend fun syncWith(dav: WebDavBackup, latest: String): String {
        check(BackupManager.isValid(latest)) { getString(Res.string.backup_invalid) }
        if (syncOverwrite) {
            if (!BackupManager.stage(storage, latest, RestoreMode.Overwrite)) return getString(Res.string.backup_failed, "")
            restartNeeded = true
            return getString(Res.string.backup_sync_overwritten)
        }
        val include = includePasswords
        val merged = withContext(Dispatchers.Default) { BackupManager.mergeForSync(storage, latest, include) }
        dav.upload(protect(merged))
        if (BackupManager.stage(storage, merged, RestoreMode.Sync)) restartNeeded = true
        return getString(Res.string.backup_synced)
    }

    fun sync() {
        withServer { dav ->
            val latest = dav.list().firstOrNull()?.let { dav.download(it) }
            if (latest == null) {
                dav.upload(create())
                getString(Res.string.backup_uploaded)
            } else {
                var plain: String? = null
                val problem = unlock(latest) { plain = it }
                val ready = plain
                if (ready != null) {
                    syncWith(dav, ready)
                } else {
                    // Locked with another password: go on once it was typed.
                    locked = locked?.let { Locked(it.text) { text -> perform { syncWith(dav, text) } } }
                    problem
                }
            }
        }
    }

    fun stage(mode: RestoreMode) {
        val text = toRestore ?: return
        toRestore = null
        if (BackupManager.stage(storage, text, mode)) {
            restartNeeded = true
        } else {
            scope.launch { status = getString(Res.string.backup_failed, "") }
        }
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
                        item(key = "content-title") { SmallTitle(text = stringResource(Res.string.backup_config)) }
                        item(key = "content") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(Res.string.backup_passwords),
                                    summary = stringResource(Res.string.backup_passwords_summary),
                                    checked = includePasswords,
                                    onCheckedChange = {
                                        // Turned on only once there is a password to encrypt with.
                                        if (it && passphrase.isEmpty()) showPassphrase = true else setIncludePasswords(it)
                                    },
                                )
                                if (includePasswords) {
                                    ArrowPreference(
                                        title = stringResource(Res.string.backup_passphrase),
                                        summary = stringResource(
                                            if (passphrase.isEmpty()) Res.string.backup_server_unset else Res.string.backup_passphrase_set,
                                        ),
                                        onClick = { showPassphrase = true },
                                    )
                                }
                                GlassDropdownPreference(
                                    title = stringResource(Res.string.backup_sync_mode),
                                    items = listOf(
                                        stringResource(Res.string.backup_merge),
                                        stringResource(Res.string.backup_overwrite),
                                    ),
                                    selectedIndex = if (syncOverwrite) 1 else 0,
                                    onSelectedIndexChange = {
                                        syncOverwrite = it == 1
                                        store.edit().putBoolean(KEY_SYNC_OVERWRITE, syncOverwrite).apply()
                                    },
                                    backdrop = backdrop,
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
                                    endActions = { if (verified) StatusDot(SourceStatus.Connected) },
                                    onClick = { showServer = true },
                                )
                                ArrowPreference(
                                    title = stringResource(Res.string.backup_sync),
                                    summary = stringResource(
                                        if (syncOverwrite) Res.string.backup_sync_overwrite_summary else Res.string.backup_sync_summary,
                                    ),
                                    onClick = {
                                        if (!readyToWrite()) return@ArrowPreference
                                        // Overwriting loses what is only on this device: ask first.
                                        if (syncOverwrite && url.isNotBlank()) confirmOverwrite = true else sync()
                                    },
                                )
                                ArrowPreference(
                                    title = stringResource(Res.string.backup_upload),
                                    onClick = {
                                        if (!readyToWrite()) return@ArrowPreference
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
                                        if (!readyToWrite()) return@ArrowPreference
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
                onDismissRequest = ::closeServer,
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
                        cancel = ::closeServer,
                        confirm = stringResource(
                            if (testing != null) Res.string.backup_testing else Res.string.backup_test_save,
                        ),
                        confirmEnabled = testing == null,
                        onConfirm = { testAndSave(newUrl.trim(), newUser.trim(), newPassword) },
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
                                    unlock(dav.download(name)) { toRestore = it }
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

            GlassDialog(
                material = AppGlass.dialogMaterial(),
                stroke = AppGlass.dialogStroke(),
                show = showPassphrase,
                onDismissRequest = { showPassphrase = false },
                backdrop = backdrop,
                title = stringResource(Res.string.backup_passphrase),
                summary = stringResource(Res.string.backup_passphrase_summary, BackupCrypto.MIN_PASSWORD_LENGTH),
            ) {
                var first by remember(showPassphrase) { mutableStateOf("") }
                var second by remember(showPassphrase) { mutableStateOf("") }
                var error by remember(showPassphrase) { mutableStateOf<String?>(null) }
                Column(modifier = Modifier.fillMaxWidth()) {
                    PasswordField(first, stringResource(Res.string.backup_passphrase)) { first = it }
                    PasswordField(second, stringResource(Res.string.backup_passphrase_again)) { second = it }
                    error?.let { Hint(it) }
                    Buttons(
                        cancel = { showPassphrase = false },
                        confirm = stringResource(Res.string.network_save),
                        onConfirm = {
                            scope.launch {
                                if (first.length < BackupCrypto.MIN_PASSWORD_LENGTH) {
                                    error = getString(Res.string.backup_passphrase_short, BackupCrypto.MIN_PASSWORD_LENGTH)
                                } else if (first != second) {
                                    error = getString(Res.string.backup_passphrase_mismatch)
                                } else {
                                    val sealed = storage.cipher.encrypt(PASSPHRASE_CIPHER_ID, first)
                                    if (sealed.isEmpty()) {
                                        error = getString(Res.string.backup_failed, "")
                                    } else {
                                        store.edit().putString(KEY_PASSPHRASE, sealed).apply()
                                        passphrase = first
                                        setIncludePasswords(true)
                                        showPassphrase = false
                                    }
                                }
                            }
                        },
                    )
                }
            }

            GlassDialog(
                material = AppGlass.dialogMaterial(),
                stroke = AppGlass.dialogStroke(),
                show = locked != null,
                onDismissRequest = { locked = null },
                backdrop = backdrop,
                title = stringResource(Res.string.backup_unlock),
                summary = stringResource(Res.string.backup_unlock_summary),
            ) {
                var typed by remember(locked) { mutableStateOf("") }
                var wrong by remember(locked) { mutableStateOf(false) }
                var checking by remember(locked) { mutableStateOf(false) }
                Column(modifier = Modifier.fillMaxWidth()) {
                    PasswordField(typed, stringResource(Res.string.backup_passphrase)) {
                        typed = it
                        wrong = false
                    }
                    if (wrong) Hint(stringResource(Res.string.backup_unlock_wrong))
                    if (checking) Hint(stringResource(Res.string.backup_working))
                    Buttons(
                        cancel = { locked = null },
                        confirm = stringResource(Res.string.backup_ok),
                        onConfirm = {
                            val target = locked
                            if (target != null && !checking && typed.isNotEmpty()) {
                                checking = true
                                scope.launch {
                                    val plain = withContext(Dispatchers.Default) { BackupCrypto.decrypt(target.text, typed) }
                                    checking = false
                                    // Cancelled while it was being checked.
                                    if (locked !== target) return@launch
                                    if (plain == null) {
                                        wrong = true
                                    } else {
                                        locked = null
                                        target.then(plain)
                                    }
                                }
                            }
                        },
                    )
                }
            }

            // A window of its own, so it shows above the dialog and its dimming.
            toast?.let {
                Popup(alignment = Alignment.BottomCenter) {
                    Card(modifier = Modifier.navigationBarsPadding().padding(horizontal = 32.dp).padding(bottom = 96.dp)) {
                        Text(text = it.text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                    }
                }
            }

            GlassDialog(
                material = AppGlass.dialogMaterial(),
                stroke = AppGlass.dialogStroke(),
                show = confirmOverwrite,
                onDismissRequest = { confirmOverwrite = false },
                backdrop = backdrop,
                title = stringResource(Res.string.backup_sync_confirm_title),
                summary = stringResource(Res.string.backup_sync_confirm_summary),
            ) {
                Buttons(
                    cancel = { confirmOverwrite = false },
                    confirm = stringResource(Res.string.backup_overwrite),
                    onConfirm = {
                        confirmOverwrite = false
                        sync()
                    },
                )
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
private fun Buttons(cancel: () -> Unit, confirm: String, confirmEnabled: Boolean = true, onConfirm: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassDialogButton(onClick = cancel, modifier = Modifier.weight(1f)) {
            Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
        }
        GlassDialogButton(
            onClick = onConfirm,
            modifier = Modifier.weight(1f),
            enabled = confirmEnabled,
            role = GlassDialogButtonRole.Primary,
        ) {
            Text(text = confirm, style = MiuixTheme.textStyles.button)
        }
    }
}

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
    TextField(
        value = value,
        onValueChange = onChange,
        label = label,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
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
