package com.rosenii.player.ui

import com.rosenii.player.player.PlayerController

internal fun readQueue(controller: PlayerController): List<QueueEntry> {
    val seen = HashMap<String, Int>()
    return controller.queue.map { item ->
        val base = item.id.ifBlank { item.url }
        val nth = (seen[base] ?: 0) + 1
        seen[base] = nth
        QueueEntry(
            key = "$base#$nth",
            uri = item.url,
            title = item.title,
            artist = item.artist,
            artwork = item.artworkUrl,
        )
    }
}
