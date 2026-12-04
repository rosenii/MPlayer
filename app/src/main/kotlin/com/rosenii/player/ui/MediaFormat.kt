package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rosenii.player.R
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.RecentPlay

/** "1:05" / "1:02:03"; negative or unknown values become "0:00". */
fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

/** "Movies · 12:34" for videos, "Artist · 3:21" for audio. */
@Composable
fun mediaDescription(entry: MediaEntry): String {
    val duration = formatDuration(entry.durationMs).takeIf { entry.durationMs > 0L }
    val primary = if (entry.isVideo) {
        entry.folderName.ifBlank { stringResource(R.string.media_unknown_folder) }
    } else {
        entry.artist ?: stringResource(R.string.media_unknown_artist)
    }
    return if (duration != null) "$primary · $duration" else primary
}

/** "Video · 3:20 / 12:34" for the recently played list. */
@Composable
fun recentDescription(entry: RecentPlay): String {
    val type = stringResource(if (entry.isVideo) R.string.media_type_video else R.string.media_type_music)
    val detail = when {
        entry.durationMs > 0L && entry.positionMs > 0L ->
            "${formatDuration(entry.positionMs)} / ${formatDuration(entry.durationMs)}"

        entry.durationMs > 0L -> formatDuration(entry.durationMs)
        else -> null
    }
    return if (detail != null) "$type · $detail" else type
}
