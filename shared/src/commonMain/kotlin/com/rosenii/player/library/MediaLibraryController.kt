package com.rosenii.player.library

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Loads the local media library in the background and keeps it across page switches. Platform scanners stay
 * platform-specific; they hand the shared [MediaLibrary] model to this common state holder.
 */
@Stable
class MediaLibraryController(
    private val scanner: suspend (filterShortAudio: Boolean) -> MediaLibrary,
) {
    /** Audio shorter than 60 seconds is left out of the library when this is on. */
    var filterShortAudio: Boolean = false

    var library by mutableStateOf(MediaLibrary())
        private set

    var loading by mutableStateOf(false)
        private set

    /** Bumped by [refresh]; a composing page reloads when it changes. */
    var generation by mutableIntStateOf(0)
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
    suspend fun awaitStartup() {
        if (startupSettled) return
        loading = true
        // The first callback runs before its frame is drawn; the second one means that frame is out.
        withFrameNanos { }
        withFrameNanos { }
        delay(STARTUP_SCAN_DELAY_MS)
        startupSettled = true
    }

    suspend fun load() {
        loading = true
        library = withContext(Dispatchers.Default) { scanner(filterShortAudio) }
        loading = false
    }

    fun clear() {
        loading = false
        library = MediaLibrary()
    }

    companion object {
        const val STARTUP_SCAN_DELAY_MS = 500L
    }
}

/** Builds the shared library model (items, videos, music, folders) from a platform scanner's entries. */
fun List<MediaEntry>.toMediaLibrary(): MediaLibrary {
    val entries = sortedByDescending { it.dateAddedMs }
    val folders = entries
        .groupBy { it.folderPath }
        .map { (path, items) -> MediaFolder(path, items.first().folderName, items) }
        .sortedBy { it.name.lowercase() }
    return MediaLibrary(
        items = entries,
        videos = entries.filter { it.isVideo },
        music = entries.filter { !it.isVideo },
        folders = folders,
    )
}

/** Best-effort user-facing name of the folder an entry lives in (used by both platforms' folder lists). */
fun MediaEntry.folderLabel(): String = folderName.ifBlank { folderPath.substringAfterLast('/') }
