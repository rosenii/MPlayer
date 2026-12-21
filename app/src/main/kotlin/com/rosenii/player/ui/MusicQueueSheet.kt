package com.rosenii.player.ui

import androidx.media3.common.Player

internal fun readQueue(player: Player): List<QueueEntry> {
    val seen = HashMap<String, Int>()
    return List(player.mediaItemCount) { index ->
        val item = player.getMediaItemAt(index)
        val meta = item.mediaMetadata
        val uri = item.localConfiguration?.uri?.toString() ?: item.requestMetadata.mediaUri?.toString()
        val base = item.mediaId.ifBlank { uri.orEmpty() }
        val nth = (seen[base] ?: 0) + 1
        seen[base] = nth
        QueueEntry(
            key = "$base#$nth",
            uri = uri,
            title = meta.title?.toString()?.takeIf { it.isNotBlank() }
                ?: uri?.substringAfterLast('/')?.substringBefore('?').orEmpty(),
            artist = meta.artist?.toString()?.takeIf { it.isNotBlank() },
            artwork = meta.artworkUri?.toString(),
        )
    }
}
