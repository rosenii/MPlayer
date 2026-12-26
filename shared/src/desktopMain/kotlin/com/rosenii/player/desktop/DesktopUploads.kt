package com.rosenii.player.desktop

import androidx.compose.runtime.*
import com.rosenii.player.network.RemoteProvider
import com.rosenii.player.ui.pages.RemoteUploadFailure
import com.rosenii.player.ui.pages.RemoteUploadStatus
import com.rosenii.player.ui.pages.RemoteUploads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.Files

/** Uploads picked files to a WebDAV / OpenList directory, streamed from disk. */
@Composable
internal fun rememberDesktopUploads(provider: RemoteProvider, path: String, onUploaded: () -> Unit): RemoteUploads {
    val scope = rememberCoroutineScope()
    val uploaded = rememberUpdatedState(onUploaded)
    return remember(provider, path) { DesktopUploads(scope, provider, path) { uploaded.value() } }
}

private class DesktopUploads(
    private val scope: CoroutineScope,
    private val provider: RemoteProvider,
    private val path: String,
    private val onUploaded: () -> Unit,
) : RemoteUploads {
    override var status by mutableStateOf<RemoteUploadStatus?>(null)
        private set
    override var sent by mutableStateOf(0L)
        private set
    override var failure by mutableStateOf<RemoteUploadFailure?>(null)
        private set
    override var running by mutableStateOf(false)
        private set
    private var last: List<File> = emptyList()

    override fun pickFiles() {
        val dialog = FileDialog(null as Frame?)
        dialog.isMultipleMode = true
        dialog.isVisible = true
        upload(dialog.files.toList())
    }

    override fun retry() = upload(last)

    override fun dismiss() {
        failure = null
    }

    private fun upload(files: List<File>) {
        if (files.isEmpty() || running) return
        last = files
        scope.launch {
            running = true
            failure = null
            var succeeded = 0
            var failed = 0
            var firstError = ""
            files.forEachIndexed { index, file ->
                sent = 0L
                status = RemoteUploadStatus(index + 1, files.size, file.name, file.length())
                try {
                    withContext(Dispatchers.IO) {
                        val mime = runCatching { Files.probeContentType(file.toPath()) }.getOrNull()
                        provider.upload(path, file.name, mime, file.length()) { file.inputStream() }
                    }
                    sent = file.length()
                    succeeded++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                    if (firstError.isEmpty()) firstError = e.message ?: e.toString()
                }
            }
            status = null
            running = false
            if (failed > 0) failure = RemoteUploadFailure(succeeded, failed, firstError) else onUploaded()
        }
    }
}
