@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.pickDocumentFiles
import com.rosenii.player.network.RemoteBrowser
import com.rosenii.player.ui.pages.RemoteUploadFailure
import com.rosenii.player.ui.pages.RemoteUploadStatus
import com.rosenii.player.ui.pages.RemoteUploads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.*

/** iOS file uploader for WebDAV / OpenList: picks copied documents and sends their bytes through [RemoteBrowser.upload]. */
@Composable
internal fun rememberIosRemoteUploads(
    provider: RemoteBrowser,
    path: String,
    onUploaded: () -> Unit,
): RemoteUploads {
    val scope = rememberCoroutineScope()
    val uploaded = rememberUpdatedState(onUploaded)
    return remember(provider, path) {
        IosRemoteUploads(scope, provider, path) { uploaded.value() }
    }
}

private class IosRemoteUploads(
    private val scope: CoroutineScope,
    private val provider: RemoteBrowser,
    private val path: String,
    private val onUploaded: () -> Unit,
) : RemoteUploads {
    override var status by mutableStateOf<RemoteUploadStatus?>(null)
        private set
    override var sent by mutableLongStateOf(0L)
        private set
    override var failure by mutableStateOf<RemoteUploadFailure?>(null)
        private set
    override var running by mutableStateOf(false)
        private set
    private var retryUrls: List<NSURL> = emptyList()

    override fun pickFiles() {
        pickDocumentFiles { urls -> upload(urls) }
    }

    override fun retry() = upload(retryUrls)

    override fun dismiss() {
        failure = null
    }

    private fun upload(urls: List<NSURL>) {
        if (urls.isEmpty() || running) return
        retryUrls = urls
        scope.launch {
            running = true
            failure = null
            var succeeded = 0
            var failed = 0
            var firstError: String? = null
            urls.forEachIndexed { index, url ->
                val name = url.lastPathComponent ?: "file"
                sent = 0L
                status = RemoteUploadStatus(index + 1, urls.size, name, 0L)
                try {
                    val scoped = url.startAccessingSecurityScopedResource()
                    val data = withContext(Dispatchers.Default) {
                        NSData.dataWithContentsOfURL(url)?.toByteArray()
                    } ?: error("Unreadable file")
                    if (scoped) url.stopAccessingSecurityScopedResource()
                    status = RemoteUploadStatus(index + 1, urls.size, name, data.size.toLong())
                    provider.upload(path, name, mimeOf(name), data)
                    sent = data.size.toLong()
                    succeeded++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                    if (firstError == null) firstError = e.message ?: e.toString()
                }
            }
            status = null
            running = false
            if (failed > 0) {
                failure = RemoteUploadFailure(succeeded, failed, firstError.orEmpty().ifBlank { "Upload failed" })
            } else {
                onUploaded()
            }
        }
    }
}

private fun mimeOf(name: String): String = when (LocalMediaTypes.isVideo(name)) {
    true -> "video/*"
    false -> "audio/*"
    null -> "application/octet-stream"
}
