package com.rosenii.player.library

import androidx.compose.runtime.Immutable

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
    /** Sidecar lyrics file next to an imported local media file (iOS); null when there is none. */
    val lyricsPath: String? = null,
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

