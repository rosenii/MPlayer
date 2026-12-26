package com.rosenii.player.ui

import android.content.Context
import android.net.Uri
import com.rosenii.player.network.NetSongMeta
import com.rosenii.player.network.SearchSongs
import com.rosenii.player.player.PlayerController

internal fun readQueue(context: Context, controller: PlayerController): List<QueueEntry> {
    val app = context.applicationContext
    return queueEntries(controller.queue, uriOf = { it.url }) { item ->
        // A queued network song is only a placeholder address until it is played: its cover comes from what the
        // search / playlist knows about it, without asking for the stream.
        SearchSongs.find(item.url)?.let { NetSongMeta.coverFile(app, it) }?.let { Uri.fromFile(it).toString() }
    }
}
