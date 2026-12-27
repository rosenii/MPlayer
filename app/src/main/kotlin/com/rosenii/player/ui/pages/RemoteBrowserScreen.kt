package com.rosenii.player.ui.pages

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.AppLog
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.network.NetworkBrowseSettings
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.RemoteMediaKind
import com.rosenii.player.network.RemoteProvider
import com.rosenii.player.network.mediaKind
import com.rosenii.player.resources.*
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.R
import com.rosenii.player.ui.ImageThumb
import com.rosenii.player.ui.LocalVideoDownloads
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.VideoPlaylist
import com.rosenii.player.ui.ViewerImage
import com.rosenii.player.ui.remoteVideoPlaylist
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/**
 * Android side of the shared [RemoteBrowserPage]: playback queues, favorites, the picture viewer, uploading picked
 * documents and certificate trust.
 *
 * @param onPlay called with the playable URL, a display title and the folder's videos as the player's playlist (null for audio)
 */
@Composable
fun RemoteBrowserScreen(
    title: String,
    sourceId: Long,
    provider: RemoteProvider,
    fileLayout: FileLayout,
    onBack: () -> Unit,
    onOpenFolder: (path: String) -> Unit,
    onPlay: (url: String, title: String, playlist: VideoPlaylist?) -> Unit,
    onPlayAudioQueue: ((queue: List<MediaEntry>, start: MediaEntry) -> Unit)? = null,
    onViewImages: (images: List<ViewerImage>, startIndex: Int) -> Unit = { _, _ -> },
    favorites: List<FavoriteItem>,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    privateKeys: Set<String>,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
    initialPath: String = "",
    certificateTrusted: Boolean = false,
    onTrustCertificate: (sha256: String) -> Unit = {},
    view: PageView = PageView.ByName,
    onViewChange: (PageView) -> Unit = {},
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateFormat.getDateInstance(DateFormat.MEDIUM, locale) }
    val videoDownloads = LocalVideoDownloads.current
    val downloadStarted = androidx.compose.ui.res.stringResource(R.string.share_download_started)
    val hideNonMedia = remember { NetworkBrowseSettings.hideNonMedia(context) }

    RemoteBrowserPage(
        title = title,
        sourceId = sourceId,
        provider = provider,
        fileLayout = fileLayout,
        onBack = onBack,
        onOpenFolder = onOpenFolder,
        onPlay = { file, url, files, folderTitle ->
            val name = file.name.substringBeforeLast('.', file.name)
            if (file.mediaKind == RemoteMediaKind.Audio) {
                // The music player gets the folder's other audio files queued (like local music); files whose URL
                // needs a request are left out.
                val queue = files.mapIndexedNotNull { index, other ->
                    if (other.mediaKind != RemoteMediaKind.Audio) return@mapIndexedNotNull null
                    val address = if (other === file) url else provider.immediatePlaybackUrl(other) ?: other.url
                    address?.let { remoteMediaEntry(index, other, folderTitle).copy(uri = it) }
                }
                val start = queue.firstOrNull { it.uri == url }
                if (start != null && onPlayAudioQueue != null) onPlayAudioQueue(queue, start) else onPlay(url, name, null)
            } else {
                // Videos play with the folder's other videos offered as the player's playlist.
                onPlay(url, name, remoteVideoPlaylist(provider, folderTitle, files, file))
            }
        },
        onMessage = { message, long ->
            Toast.makeText(context, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        },
        formatSize = { Formatter.formatShortFileSize(context, it) },
        formatDate = { dateFormat.format(Date(it)) },
        initialPath = initialPath,
        hideNonMedia = hideNonMedia,
        view = view,
        onViewChange = onViewChange,
        favorites = favorites,
        onSetFavorite = onSetFavorite,
        privateKeys = privateKeys,
        onSetPrivate = onSetPrivate,
        onViewImages = onViewImages,
        thumbnail = { source, modifier -> ImageThumb(source = source, modifier = modifier) },
        uploads = { onUploaded -> rememberUploads(provider, initialPath, onUploaded) },
        certificateTrusted = certificateTrusted,
        onTrustCertificate = onTrustCertificate,
        onDownload = videoDownloads?.let { downloads ->
            { file, url ->
                downloads.startFile(url, file.name)
                Toast.makeText(context, downloadStarted, Toast.LENGTH_SHORT).show()
            }
        },
        onPlaybackError = { name, error -> AppLog.playbackError("Could not play $name", error) },
    )
}

@Composable
private fun rememberUploads(provider: RemoteProvider, path: String, onUploaded: () -> Unit): RemoteUploads {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uploaded = rememberUpdatedState(onUploaded)
    val uploads = remember(provider, path) { AndroidUploads(context, scope, provider, path) { uploaded.value() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uploads.upload(uris)
    }
    uploads.launchPicker = { picker.launch(arrayOf("*/*")) }
    return uploads
}

/** Uploads picked documents into [path], one after the other. */
private class AndroidUploads(
    private val context: Context,
    private val scope: CoroutineScope,
    private val provider: RemoteProvider,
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
    private var retryUris = emptyList<Uri>()
    var launchPicker: () -> Unit = {}

    override fun pickFiles() = launchPicker()
    override fun retry() = upload(retryUris)
    override fun dismiss() {
        failure = null
    }

    fun upload(uris: List<Uri>) {
        if (uris.isEmpty() || running) return
        scope.launch {
            running = true
            failure = null
            var succeeded = 0
            val failedUris = ArrayList<Uri>()
            var firstError: String? = null
            try {
                uris.forEachIndexed { index, uri ->
                    sent = 0L
                    status = RemoteUploadStatus(index + 1, uris.size, "", 0L)
                    try {
                        val info = withContext(Dispatchers.IO) { queryUploadInfo(context, uri) }
                        status = RemoteUploadStatus(index + 1, uris.size, info.name, info.sizeBytes)
                        provider.upload(path, info.name, info.mimeType, info.sizeBytes) {
                            // The request can be sent again (authentication, a redirect): progress starts over with each stream.
                            sent = 0L
                            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
                            CountingInputStream(stream) { sent = it }
                        }
                        succeeded++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failedUris += uri
                        if (firstError == null) {
                            firstError = if (e is RemoteException) {
                                getString(errorMessage(e.reason)) + (e.message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
                            } else {
                                e.message ?: e.javaClass.simpleName
                            }
                        }
                    }
                }
            } finally {
                running = false
                status = null
            }
            if (succeeded > 0) onUploaded()
            if (failedUris.isEmpty()) {
                Toast.makeText(context, getString(Res.string.remote_upload_done, succeeded), Toast.LENGTH_SHORT).show()
            } else {
                retryUris = failedUris
                failure = RemoteUploadFailure(succeeded, failedUris.size, firstError.orEmpty())
            }
        }
    }
}

private fun errorMessage(reason: RemoteException.Reason): StringResource = when (reason) {
    RemoteException.Reason.InvalidAddress -> Res.string.remote_error_invalid_address
    RemoteException.Reason.Unauthorized -> Res.string.remote_error_unauthorized
    RemoteException.Reason.Forbidden -> Res.string.remote_error_forbidden
    RemoteException.Reason.NotFound -> Res.string.remote_error_not_found
    RemoteException.Reason.Network -> Res.string.remote_error_network
    RemoteException.Reason.Server -> Res.string.remote_error_server
    RemoteException.Reason.InvalidResponse -> Res.string.remote_error_response
    RemoteException.Reason.Certificate -> Res.string.remote_error_certificate
    RemoteException.Reason.OtpRequired -> Res.string.remote_error_otp_required
    RemoteException.Reason.PasswordRequired -> Res.string.remote_error_password_required
    RemoteException.Reason.Unsupported -> Res.string.remote_error_unsupported
}

private class UploadInfo(val name: String, val mimeType: String?, val sizeBytes: Long)

/** File name, MIME type and exact byte length of a picked document (the length is counted when the provider hides it). */
private fun queryUploadInfo(context: Context, uri: Uri): UploadInfo {
    val resolver = context.contentResolver
    var name: String? = null
    var size = -1L
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
        }
    }
    val fileName = (name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file")
        .replace('/', '_').replace('\\', '_').ifBlank { "file" }
    if (size < 0L) {
        size = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
            }
            total
        } ?: throw IOException("Cannot open $uri")
    }
    val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
    return UploadInfo(fileName, mime, size)
}

/** Counts the bytes read from [input] and reports the total, at most about every 128 KB (and when the stream closes). */
private class CountingInputStream(input: InputStream, private val onProgress: (Long) -> Unit) : FilterInputStream(input) {
    private var total = 0L
    private var reported = 0L

    private fun add(n: Int) {
        total += n
        if (total - reported >= 128 * 1024) {
            reported = total
            onProgress(total)
        }
    }

    override fun read(): Int = super.read().also { if (it >= 0) add(1) }

    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) add(it) }

    override fun close() {
        if (total != reported) onProgress(total)
        super.close()
    }
}
