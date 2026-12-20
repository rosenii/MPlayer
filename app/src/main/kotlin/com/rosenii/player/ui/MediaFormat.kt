@file:kotlin.jvm.JvmName("AndroidMediaFormatKt")

package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rosenii.player.R
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.RecentPlay

/** "Movies · 12:34" for videos, just the artist for audio (music cards show no duration). */
@Composable
fun mediaDescription(entry: MediaEntry): String {
    if (!entry.isVideo) return entry.artist ?: stringResource(R.string.media_unknown_artist)
    val primary = entry.folderName.ifBlank { stringResource(R.string.media_unknown_folder) }
    return if (entry.durationMs > 0L) "$primary · ${formatDuration(entry.durationMs)}" else primary
}

/** "Video · 3:20 / 12:34" for the recently played list; music shows only its type. */
@Composable
fun recentDescription(entry: RecentPlay): String {
    val type = stringResource(if (entry.isVideo) R.string.media_type_video else R.string.media_type_music)
    val detail = when {
        !entry.isVideo -> null

        entry.durationMs > 0L && entry.positionMs > 0L ->
            "${formatDuration(entry.positionMs)} / ${formatDuration(entry.durationMs)}"

        entry.durationMs > 0L -> formatDuration(entry.durationMs)
        else -> null
    }
    return if (detail != null) "$type · $detail" else type
}
