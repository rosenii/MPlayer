package com.rosenii.player.update

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

enum class DownloadPhase { Downloading, Done, Failed }

data class DownloadState(
    val release: UpdateRelease,
    val done: Long = 0L,
    val total: Long = 0L,
    val phase: DownloadPhase = DownloadPhase.Downloading,
    val file: File? = null,
) {
    val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/** State behind the two update dialogs: the new-version offer and the download progress. */
class UpdateController(private val context: Context, private val scope: CoroutineScope) {
    var offer by mutableStateOf<UpdateRelease?>(null)
        private set
    var download by mutableStateOf<DownloadState?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    private var job: Job? = null

    /** [manual] checks always report their result; the automatic one stays quiet and skips an ignored version. */
    fun check(manual: Boolean) {
        if (checking || download != null) return
        checking = true
        scope.launch {
            val result = try {
                AppUpdate.check()
            } finally {
                checking = false
            }
            when (result) {
                is UpdateCheck.Available ->
                    if (manual || !AppUpdate.isIgnored(context, result.release.version)) offer = result.release
                UpdateCheck.UpToDate -> if (manual) toast(R.string.update_latest)
                UpdateCheck.NoApk -> if (manual) toast(R.string.update_no_apk)
                UpdateCheck.Failed -> if (manual) {
                    toast(R.string.update_check_failed)
                } else {
                    // The quiet check could not reach the server (no network yet at launch): the next start tries again.
                    AppUpdate.autoChecked = false
                }
            }
        }
    }

    fun ignore() {
        offer?.let { AppUpdate.ignore(context, it.version) }
        offer = null
    }

    fun dismissOffer() {
        offer = null
    }

    fun startDownload(release: UpdateRelease? = offer ?: download?.release) {
        release ?: return
        offer = null
        download = DownloadState(release, total = release.size)
        job?.cancel()
        job = scope.launch {
            try {
                val file = AppUpdate.download(context, release) { done, total ->
                    download = download?.copy(done = done, total = total)
                }
                download = download?.copy(phase = DownloadPhase.Done, file = file, done = file.length(), total = file.length())
                install()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                download = download?.copy(phase = DownloadPhase.Failed)
            }
        }
    }

    /** Hands the downloaded APK to the installer; without the install permission its settings page opens instead. */
    fun install() {
        val file = download?.file ?: return
        val started = runCatching { AppUpdate.install(context, file) }.getOrDefault(false)
        if (!started) toast(R.string.update_install_permission)
    }

    fun closeDownload() {
        job?.cancel()
        download = null
    }

    private fun toast(res: Int) = Toast.makeText(context, res, Toast.LENGTH_LONG).show()
}

@Composable
fun rememberUpdateController(): UpdateController {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    return remember { UpdateController(context, scope) }
}
