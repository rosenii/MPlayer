package com.rosenii.player.desktop

import com.rosenii.player.backup.BackupSlot
import com.rosenii.player.backup.Binding
import com.rosenii.player.network.LiveChannel
import com.rosenii.player.network.ShelfBinding
import com.rosenii.player.network.LiveSession
import com.rosenii.player.player.PlayerItem

/**
 * The bound sites of one Discover row, kept in the same file and shape the backup reads and restores
 * ([DesktopBackupStorage]), so a binding restored from a phone shows up here.
 */
internal class DesktopShelfBinding(private val slot: BackupSlot) : ShelfBinding {
    private val storage = DesktopBackupStorage()

    private fun load() = Binding.decode(storage.read(slot).orEmpty())

    override fun bound(): Set<String> = load().bound

    override fun active(): String? = load().active.takeIf { it.isNotBlank() }

    override fun save(bound: Set<String>, active: String?) {
        // A full or read-only disk loses the choice on restart, but must not take the app down.
        runCatching { storage.write(slot, Binding(bound, active.orEmpty()).encode()) }
    }
}

/** A live list as a play queue, starting at channel [index]; null when that channel has no address. */
internal fun liveQueue(listName: String, channels: List<LiveChannel>, index: Int): Pair<List<PlayerItem>, Int>? {
    if (channels.getOrNull(index)?.urls?.none { it.isNotBlank() } != false) return null
    val session = LiveSession(listName, channels, index)
    val tracks = channels.mapIndexedNotNull { i, channel ->
        channel.urls.firstOrNull { it.isNotBlank() }?.let { url ->
            PlayerItem(
                id = url,
                url = url,
                title = channel.name,
                isVideo = true,
                remote = true,
                live = session.copy(index = i, sourceIndex = 0),
            )
        }
    }
    return tracks to tracks.indexOfFirst { it.live?.index == index }.coerceAtLeast(0)
}
