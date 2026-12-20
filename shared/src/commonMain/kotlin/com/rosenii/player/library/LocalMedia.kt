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
) {
    val title: String get() = fileName.substringBeforeLast('.', fileName)
}

/** Which file extensions count as video / music in the imported library. */
object LocalMediaTypes {
    private val video = setOf(
        "mp4", "m4v", "mov", "3gp", "ts", "mts", "m2ts", "mkv", "avi", "webm", "flv", "wmv", "mpg", "mpeg", "vob", "ogv", "rmvb",
    )
    private val audio = setOf(
        "mp3", "m4a", "aac", "wav", "aif", "aiff", "caf", "flac", "alac", "ogg", "oga", "opus", "wma", "ape", "mka", "wv",
    )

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
