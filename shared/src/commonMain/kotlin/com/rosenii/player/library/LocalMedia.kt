package com.rosenii.player.library

import kotlin.math.roundToLong

/** A video or music file the user imported into the app (iOS: a copy under Documents/Media). */
data class LocalMedia(
    val fileName: String,
    val path: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val durationMs: Long,
    val addedAtMs: Long,
    /** Title read from the file's tags; falls back to the file name when null. */
    val titleOverride: String? = null,
    val artist: String? = null,
    val album: String? = null,
    /** Folder relative to Documents/Media; empty for files dropped straight into it. */
    val folder: String = "",
    /** Sidecar .lrc next to the file, when there is one. */
    val lyricsPath: String? = null,
) {
    val title: String get() = titleOverride?.takeIf { it.isNotBlank() } ?: fileName.substringBeforeLast('.', fileName)

    /** Folder name shown in lists and used by the Folders tab. */
    val folderName: String get() = folder.substringAfterLast('/').ifEmpty { "Media" }
}

/** Which file extensions count as video / music in the imported library. */
object LocalMediaTypes {
    private val video = setOf(
        "mp4", "m4v", "mov", "3gp", "ts", "mts", "m2ts", "mkv", "avi", "webm", "flv", "wmv", "mpg", "mpeg", "vob", "ogv", "rmvb",
    )
    private val audio = setOf(
        "mp3", "m4a", "aac", "wav", "aif", "aiff", "caf", "flac", "alac", "ogg", "oga", "opus", "wma", "ape", "mka", "wv",
    )

    fun isLyrics(fileName: String): Boolean = fileName.substringAfterLast('.', "").lowercase() in setOf("lrc", "srt", "vtt")

    /** true = video, false = music, null = not a media file the library lists. */
    fun isVideo(fileName: String): Boolean? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in video -> true
            in audio -> false
            else -> null
        }
    }
}

/** "532 B" / "12.3 MB" / "1.4 GB". */
fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    val tenths = (value * 10).roundToLong()
    return "${tenths / 10}.${tenths % 10} ${units[unit]}"
}
