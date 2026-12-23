package com.rosenii.player.ui.pages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.network.MusicPlugin
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.SubscriptionLoader
import com.rosenii.player.network.VodConfigException
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodSite
import kotlinx.coroutines.CoroutineScope

/**
 * Everything the 订阅源 pages of both platforms do with the saved subscriptions: the add / edit dialog, loading,
 * deleting, switching entries and which groups are open. Selection, health checks and messages stay with the caller.
 * [onCollection] and [onLoaded] are those of [SubscriptionSync].
 */
class SubscriptionManager(
    repository: SubscriptionRepository,
    loader: SubscriptionLoader,
    initial: List<Subscription> = emptyList(),
    onCollection: (added: Int, skipped: Int) -> Unit,
    onLoaded: () -> Unit = {},
) : SubscriptionFields {
    val book = SubscriptionBook(repository, initial)
    val entries: List<Subscription> get() = book.entries
    val loads = SubscriptionLoads<VodConfigException.Kind>()

    override var showSubscriptionDialog by mutableStateOf(false)
        private set
    /** Id of the subscription open in the dialog; null while adding a new one. */
    override var editingSubscriptionId by mutableStateOf<Long?>(null)
        private set
    override var subscriptionName by mutableStateOf("")
    override var subscriptionAddress by mutableStateOf("")

    /** The subscription waiting for the delete confirmation. */
    var pendingDelete by mutableStateOf<Subscription?>(null)

    /** Subscription cards expanded to show their sites / IPTV lists. */
    var expanded by mutableStateOf<Set<Long>>(emptySet())
        private set
    /** Subscriptions whose group is opened in the 站点 tab; every group starts folded. */
    var openSiteGroups by mutableStateOf<Set<Long>>(emptySet())
        private set
    /** Ordinals of the type groups folded in the 订阅 tab; every group starts expanded. */
    var foldedKinds by mutableStateOf<Set<Int>>(emptySet())
        private set

    private val sync = SubscriptionSync(
        book, loads, loader,
        onCollection = { added, skipped, replaced ->
            if (replaced != null) expanded = expanded - replaced
            onCollection(added, skipped)
        },
        onLoaded = onLoaded,
    )

    fun toggleExpanded(id: Long) { expanded = expanded.toggled(id) }
    fun toggleSiteGroup(id: Long) { openSiteGroups = openSiteGroups.toggled(id) }
    fun toggleKind(ordinal: Int) { foldedKinds = foldedKinds.toggled(ordinal) }
    private fun <T> Set<T>.toggled(value: T): Set<T> = if (value in this) this - value else this + value

    /** Opens the dialog, empty to add or filled in to edit [entry]. */
    fun openDialog(entry: Subscription? = null) {
        editingSubscriptionId = entry?.id
        subscriptionName = entry?.name.orEmpty()
        subscriptionAddress = entry?.address.orEmpty()
        showSubscriptionDialog = true
    }

    override fun closeSubscriptionDialog() {
        showSubscriptionDialog = false
        editingSubscriptionId = null
        subscriptionName = ""
        subscriptionAddress = ""
    }

    /** Closes the edit dialog and asks for confirmation before deleting. */
    override fun requestDeleteSubscription() {
        val id = editingSubscriptionId ?: return
        pendingDelete = entries.firstOrNull { it.id == id }
        closeSubscriptionDialog()
    }

    fun confirmDelete() {
        val target = pendingDelete ?: return
        delete(setOf(target.id))
        pendingDelete = null
    }

    fun delete(ids: Set<Long>) {
        ids.forEach { loads.cancel(it) }
        expanded = expanded - ids
        book.remove(ids)
    }

    /** See [SubscriptionSync.save]; the caller closes the dialog when this returns true. */
    fun save(
        scope: CoroutineScope,
        jsonName: String,
        iptvName: String,
        audioName: String,
        audio: Boolean = false,
        onUpdated: (Subscription) -> Unit = {},
        onFailed: (Subscription) -> Unit = {},
    ): Boolean = sync.save(scope, this, jsonName, iptvName, audioName, audio, onUpdated, onFailed)

    fun reload(
        scope: CoroutineScope,
        id: Long,
        onUpdated: (Subscription) -> Unit = {},
        onFailed: (Subscription) -> Unit = {},
    ) = sync.reload(scope, id, onUpdated = onUpdated, onFailed = onFailed)

    fun move(id: Long, targetId: Long) = book.move(id, targetId)

    /** Turning a subscription on loads it again; turning one off only stops a running load. */
    fun setEnabled(scope: CoroutineScope, id: Long, on: Boolean) {
        book.setEnabled(setOf(id), on)
        reload(scope, id)
    }

    fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) = book.setSiteEnabled(id, site, on)
    fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) = book.setLiveEnabled(id, live, on)
    fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) = book.setPluginEnabled(id, plugin, on)
}
