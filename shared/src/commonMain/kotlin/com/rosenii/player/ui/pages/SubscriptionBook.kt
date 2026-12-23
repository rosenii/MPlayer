package com.rosenii.player.ui.pages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.SubscriptionEdits
import com.rosenii.player.network.MusicPlugin
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodSite

/** Where a platform keeps its subscriptions. Each keeps its own file and key, so no data has to move. */
interface SubscriptionRepository {
    fun load(): List<Subscription>
    fun save(list: List<Subscription>)
}

/**
 * The saved subscriptions as observable state, with every edit of them. The Android network page and
 * [SubscriptionController] both change the list only through here; downloading, health checks and
 * messages stay with the caller.
 */
class SubscriptionBook(private val repository: SubscriptionRepository, initial: List<Subscription> = emptyList()) {
    var entries by mutableStateOf(initial)
        private set

    /** Takes over a list that was just read from storage, without writing it back. */
    fun adopt(stored: List<Subscription>) {
        entries = stored
    }

    fun commit(next: List<Subscription>) {
        entries = next
        repository.save(next)
    }

    fun change(id: Long, transform: (Subscription) -> Subscription) {
        commit(entries.map { if (it.id == id) transform(it) else it })
    }

    fun remove(ids: Set<Long>) {
        commit(entries.filterNot { it.id in ids })
    }

    /** Moves subscription [id] to where [targetId] is. */
    fun move(id: Long, targetId: Long) {
        val list = entries.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = list.indexOfFirst { it.id == targetId }
        if (from < 0 || to < 0 || from == to) return
        list.add(to, list.removeAt(from))
        commit(list)
    }

    fun setEnabled(ids: Set<Long>, on: Boolean) {
        commit(entries.map { if (it.id in ids) it.copy(enabled = on) else it })
    }

    fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) = change(id) { it.withSite(site, on) }

    fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) = change(id) { it.withLive(live, on) }

    fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) = change(id) { it.withPlugin(plugin, on) }

    fun disableChildren(children: Map<Long, Collection<String>>, live: Boolean) {
        commit(SubscriptionEdits.disableChildren(entries, children, live))
    }
}
