package com.rosenii.player.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The three entry points of the local media library. */
enum class LibraryKind {
    Videos,
    Music,
    Folders,

    /** 图像和写真: only ever the Home tab's page (its list lives in ImagesScreen, not LibraryScreen). */
    Images,

    /** 聚合: the chosen subscription site's home page; only ever the Home tab's page (it is not a library list). */
    Aggregate,

    /** An Emby source's home page; only ever the Home tab's page. Which source is kept apart (see MPlayerApp's home_emby_source). */
    Emby,
}

/**
 * One playable entry of the local media library. [uri] is stored as a string so the data class
 * stays stable for Compose; it is parsed again when playback starts.
 */
@Immutable
data class MediaEntry(
    val id: Long,
    val uri: String,
    val fileName: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val dateAddedMs: Long,
    val sizeBytes: Long,
    val mimeType: String?,
    val folderPath: String,
    val folderName: String,
    val isVideo: Boolean,
    /** Cover address for an item that has no file to read one from (a streamed song in the history); null otherwise. */
    val artwork: String? = null,
    /** When a picture was taken (ms; 0 = unknown). Only filled for pictures. */
    val dateTakenMs: Long = 0L,
)

/** A folder of the media library as reported by MediaStore. */
@Immutable
data class MediaFolder(
    val path: String,
    val name: String,
    val items: List<MediaEntry>,
)

/** A consistent snapshot of everything the library screens need. */
@Immutable
data class MediaLibrary(
    val items: List<MediaEntry> = emptyList(),
    val videos: List<MediaEntry> = emptyList(),
    val music: List<MediaEntry> = emptyList(),
    val folders: List<MediaFolder> = emptyList(),
    /** Pictures of the device (MediaStore images), newest first; kept apart from [items], which are playable. */
    val images: List<MediaEntry> = emptyList(),
) {
    val isEmpty: Boolean get() = items.isEmpty()

    fun search(query: String): List<MediaEntry> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        return items.asSequence()
            .filter { entry ->
                entry.title.contains(text, ignoreCase = true) ||
                    entry.artist?.contains(text, ignoreCase = true) == true ||
                    entry.album?.contains(text, ignoreCase = true) == true ||
                    entry.folderName.contains(text, ignoreCase = true)
            }
            .take(SEARCH_RESULT_LIMIT)
            .toList()
    }

    /** This library narrowed to what a page of [kind] searches: its videos, its music, or every media file. */
    fun scopedTo(kind: LibraryKind): MediaLibrary = when (kind) {
        LibraryKind.Videos -> copy(items = videos)
        LibraryKind.Music -> copy(items = music)
        LibraryKind.Folders -> this
        LibraryKind.Images -> copy(items = images)
        LibraryKind.Aggregate, LibraryKind.Emby -> this
    }

    private companion object {
        const val SEARCH_RESULT_LIMIT = 100
    }
}

/**
 * Permission requests for the media library, asked one step after another. On Android 14+ the videos step carries
 * READ_MEDIA_VISUAL_USER_SELECTED on its own (without the audio permission) so the system shows its "select photos
 * and videos" dialog next to "allow all"; music follows as a separate request. Below that, one request as before.
 */
fun mediaPermissionSteps(): List<Array<String>> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> listOf(
        arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        ),
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO),
    )

    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> listOf(
        arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_IMAGES),
    )

    else -> listOf(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
}

/** True when any part of the library can be read (Android 14 may grant only selected videos). */
fun Context.hasMediaPermission(): Boolean = canReadVideos() || canReadAudio() || canReadImages()

fun Context.canReadImages(): Boolean = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
        isGranted(Manifest.permission.READ_MEDIA_IMAGES) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
    }

    else -> isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** The permissions the pictures page asks for on its own (Android 14+ also offers "select photos"). */
fun imagePermissionRequest(): Array<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

fun Context.canReadVideos(): Boolean = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
        isGranted(Manifest.permission.READ_MEDIA_VIDEO) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
    }

    else -> isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)
}

fun Context.canReadAudio(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        isGranted(Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

fun Context.hasPermission(permission: String): Boolean = isGranted(permission)

private fun Context.isGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/**
 * Loads the media library in the background and keeps it across tab switches. [refresh] re-reads
 * MediaStore, for example after files were copied onto the device while the app was open.
 */
@Stable
class MediaLibraryController internal constructor(private val context: Context) {
    /** Audio shorter than this is left out of the library; 0 keeps everything. */
    internal var minAudioDurationMs: Long = 0L

    var library by mutableStateOf(MediaLibrary())
        private set

    var loading by mutableStateOf(false)
        private set

    internal var generation by mutableIntStateOf(0)
        private set

    fun refresh() {
        generation++
    }

    /** False until the start-up is over: only the first scan of the process waits, later ones run at once. */
    private var startupSettled = false

    /**
     * Holds the first scan back until the first screen is on display, so that neither the MediaStore queries nor the
     * rebuilding of every list that follows them compete with the cold start. [loading] is already set while it
     * waits, so the pages show their loading state and not an empty library.
     */
    internal suspend fun awaitStartup() {
        if (startupSettled) return
        loading = true
        // The first callback runs before its frame is drawn; the second one means that frame is out.
        withFrameNanos { }
        withFrameNanos { }
        delay(STARTUP_SCAN_DELAY_MS)
        startupSettled = true
    }

    internal suspend fun load() {
        loading = true
        library = withContext(Dispatchers.IO) { readLibrary(context, minAudioDurationMs) }
        loading = false
    }

    internal fun clear() {
        loading = false
        library = MediaLibrary()
    }
}

@Composable
fun rememberMediaLibrary(permissionGranted: Boolean, filterShortAudio: Boolean = false): MediaLibraryController {
    val context = LocalContext.current
    val controller = remember(context) { MediaLibraryController(context) }
    LaunchedEffect(permissionGranted, controller.generation, filterShortAudio) {
        controller.minAudioDurationMs = if (filterShortAudio) SHORT_AUDIO_LIMIT_MS else 0L
        if (permissionGranted) {
            controller.awaitStartup()
            controller.load()
        } else {
            controller.clear()
        }
    }
    return controller
}

private fun readLibrary(context: Context, minAudioDurationMs: Long): MediaLibrary {
    val videos = if (context.canReadVideos()) queryMedia(context, isVideo = true) else emptyList()
    val music = if (context.canReadAudio()) queryMedia(context, isVideo = false, minDurationMs = minAudioDurationMs) else emptyList()
    val images = if (context.canReadImages()) queryImages(context) else emptyList()
    val items = (videos + music).sortedByDescending { it.dateAddedMs }
    val folders = items
        .groupBy { it.folderPath }
        .map { (path, entries) -> MediaFolder(path, entries.first().folderName, entries) }
        .sortedBy { it.name.lowercase() }
    return MediaLibrary(
        items = items,
        videos = videos.sortedByDescending { it.dateAddedMs },
        music = music.sortedByDescending { it.dateAddedMs },
        folders = folders,
        images = images,
    )
}

private fun queryMedia(context: Context, isVideo: Boolean, minDurationMs: Long = 0L): List<MediaEntry> {
    val collection: Uri = if (isVideo) {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }
    val relativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val columns = buildList {
        add(MediaStore.MediaColumns._ID)
        add(MediaStore.MediaColumns.DISPLAY_NAME)
        add(MediaStore.MediaColumns.TITLE)
        add(MediaStore.MediaColumns.DURATION)
        add(MediaStore.MediaColumns.DATE_ADDED)
        add(MediaStore.MediaColumns.SIZE)
        add(MediaStore.MediaColumns.MIME_TYPE)
        if (!isVideo) {
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
        }
        if (relativePath) {
            add(MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            add(MediaStore.MediaColumns.DATA)
        }
    }.toTypedArray()

    val cursor = runCatching {
        context.contentResolver.query(
            collection,
            columns,
            null,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )
    }.getOrNull() ?: return emptyList()

    return cursor.use { c ->
        val idIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val titleIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.TITLE)
        val durationIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
        val dateIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
        val sizeIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val mimeIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
        val artistIndex = if (isVideo) -1 else c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val albumIndex = if (isVideo) -1 else c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val folderIndex = c.getColumnIndex(if (relativePath) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA)

        buildList(c.count) {
            while (c.moveToNext()) {
                val id = c.getLong(idIndex)
                if (id <= 0L) continue
                val displayName = c.getString(nameIndex)
                val title = c.getString(titleIndex)?.takeUnless { it.isBlank() || it == UNKNOWN }
                    ?: displayName?.substringBeforeLast('.')
                    ?: continue
                val fileName = displayName ?: title
                val durationMs = if (c.isNull(durationIndex)) 0L else c.getLong(durationIndex)
                // An unknown duration (0) is kept: only files known to be short are filtered out.
                if (minDurationMs > 0L && durationMs in 1 until minDurationMs) continue
                val path = if (folderIndex >= 0) {
                    c.getString(folderIndex).toFolderPath(isRelativePath = relativePath)
                } else {
                    ""
                }
                val folderName = path.substringAfterLast('/')
                add(
                    MediaEntry(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        fileName = fileName,
                        title = title,
                        artist = if (artistIndex >= 0) c.getString(artistIndex)?.takeUnless { it.isBlank() || it == UNKNOWN } else null,
                        album = if (albumIndex >= 0) c.getString(albumIndex)?.takeUnless { it.isBlank() || it == UNKNOWN } else null,
                        durationMs = durationMs,
                        dateAddedMs = if (c.isNull(dateIndex)) 0L else c.getLong(dateIndex) * 1_000L,
                        sizeBytes = if (c.isNull(sizeIndex)) 0L else c.getLong(sizeIndex),
                        mimeType = c.getString(mimeIndex),
                        folderPath = if (path.isBlank()) ROOT_FOLDER_PATH else path,
                        folderName = folderName,
                        isVideo = isVideo,
                    ),
                )
            }
        }
    }
}

private fun queryImages(context: Context): List<MediaEntry> {
    val collection: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val relativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val folderColumn = if (relativePath) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
    val columns = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.Images.ImageColumns.DATE_TAKEN,
        folderColumn,
    )
    val cursor = runCatching {
        context.contentResolver.query(collection, columns, null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")
    }.getOrNull() ?: return emptyList()
    return cursor.use { c ->
        val idIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val dateIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
        val sizeIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val mimeIndex = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
        val takenIndex = c.getColumnIndex(MediaStore.Images.ImageColumns.DATE_TAKEN)
        val folderIndex = c.getColumnIndex(folderColumn)
        buildList(c.count) {
            while (c.moveToNext()) {
                val id = c.getLong(idIndex)
                if (id <= 0L) continue
                val fileName = c.getString(nameIndex) ?: continue
                val path = if (folderIndex >= 0) c.getString(folderIndex).toFolderPath(isRelativePath = relativePath) else ""
                add(
                    MediaEntry(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        fileName = fileName,
                        title = fileName.substringBeforeLast('.'),
                        artist = null,
                        album = null,
                        durationMs = 0L,
                        dateTakenMs = if (takenIndex >= 0 && !c.isNull(takenIndex)) c.getLong(takenIndex) else 0L,
                        dateAddedMs = if (c.isNull(dateIndex)) 0L else c.getLong(dateIndex) * 1_000L,
                        sizeBytes = if (c.isNull(sizeIndex)) 0L else c.getLong(sizeIndex),
                        mimeType = c.getString(mimeIndex),
                        folderPath = if (path.isBlank()) ROOT_FOLDER_PATH else path,
                        folderName = path.substringAfterLast('/'),
                        isVideo = false,
                    ),
                )
            }
        }
    }
}

private fun String?.toFolderPath(isRelativePath: Boolean): String {
    if (this.isNullOrBlank()) return ""
    // RELATIVE_PATH points at the folder and may end with a slash; DATA points at the file.
    val directory = if (isRelativePath) trim().trimEnd('/') else substringBeforeLast('/')
    val withoutStorage = directory.substringAfter("emulated/0/", directory)
    return withoutStorage.trimStart('/').trimEnd('/')
}

/** How long after the first frame the first media scan starts. */
private const val STARTUP_SCAN_DELAY_MS = 500L

/** Audio shorter than this is hidden when the "filter short audio" setting is on. */
const val SHORT_AUDIO_LIMIT_MS = 60_000L

private const val ROOT_FOLDER_PATH = ""
private const val UNKNOWN = "<unknown>"
