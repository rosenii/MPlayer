package com.rosenii.player.ui.pages

import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.backup.AndroidBackupStorage
import com.rosenii.player.backup.BackupHttpResponse
import com.rosenii.player.backup.BackupPlatform
import com.rosenii.player.backup.BackupStorage
import com.rosenii.player.backup.okHttpBackupRequest
import java.io.File

private const val MAX_BACKUP_BYTES = 32 * 1024 * 1024

/** The shared backup page with Android's document pickers. */
@Composable
fun AndroidBackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val platform = remember(context) { AndroidBackupPlatform(context.applicationContext) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                    platform.exportCache.inputStream().use { it.copyTo(out) }
                }
            }.isSuccess
            platform.onExported?.invoke(ok)
        }
        platform.exportCache.delete()
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        check(out.size() <= MAX_BACKUP_BYTES)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            }.getOrNull()
            platform.onPicked?.invoke(text)
        }
    }
    platform.launchCreate = create::launch
    platform.launchOpen = { open.launch(arrayOf("*/*")) }
    BackupScreen(platform, onBack)
}

private class AndroidBackupPlatform(private val app: Context) : BackupPlatform {
    override val storage: BackupStorage = AndroidBackupStorage(app)

    /** The text waits in a file while the system picker is open. */
    val exportCache = File(app.cacheDir, "backup-export.json")
    var onExported: ((Boolean) -> Unit)? = null
    var onPicked: ((String?) -> Unit)? = null
    var launchCreate: (String) -> Unit = {}
    var launchOpen: () -> Unit = {}

    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): BackupHttpResponse =
        okHttpBackupRequest(method, url, headers, body)

    override fun exportFile(name: String, text: String, done: (Boolean) -> Unit) {
        onExported = done
        runCatching {
            exportCache.writeText(text)
            launchCreate(name)
        }.onFailure { done(false) }
    }

    override fun pickFile(done: (String?) -> Unit) {
        onPicked = done
        runCatching { launchOpen() }.onFailure { done(null) }
    }

    override val restart: () -> Unit = {
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.component?.let {
            app.startActivity(Intent.makeRestartActivityTask(it))
        }
        Process.killProcess(Process.myPid())
    }
}
