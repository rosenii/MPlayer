package com.rosenii.player.ui.pages

import androidx.compose.runtime.*
import com.rosenii.player.KeyValueStore
import com.rosenii.player.network.*
import kotlinx.coroutines.*

class SubscriptionController(
    private val store: KeyValueStore,
    private val fetch: suspend (String) -> String,
    private val resolve: (String, String) -> String,
    /** Whether a site answers; platforms with [com.rosenii.player.network.VodProvider] pass its probe. */
    private val probeSite: (suspend (VodSite) -> Boolean)? = null,
) : SubscriptionFields {
    private val repository = KeyValueSubscriptionRepository(store, "network_subscriptions_v1")
    private val manager: SubscriptionManager = SubscriptionManager(
        repository, SubscriptionLoader(fetch, resolve), repository.load(),
        onCollection = { added, skipped -> collectionResult = added to skipped },
    )
    val selection = NetworkSelection()
    fun disableSelected(keys: Set<NetworkKey>) {
        if (keys.isEmpty()) return
        val groups = keys.groupBy { it.id }
        val children = keys.filter { it.child != null }.groupBy({ it.id }, { it.child!! })
        manager.book.disableChildren(children, live = subTab != 0)
    }
    fun deleteEntries(ids: Set<Long>) = manager.delete(ids)
    var tab by mutableIntStateOf(0)
    var subTab by mutableIntStateOf(0)
    var showMore by mutableStateOf(false)
    var refreshVersion by mutableIntStateOf(0)
    var hideInvalid by mutableStateOf(store.getBoolean("hide_invalid", false))
    var groupSites by mutableStateOf(store.getBoolean("group_sites", false))
    var hideNonMedia by mutableStateOf(store.getBoolean("hide_non_media", false))
    fun persistView() {
        store.edit().putBoolean("hide_invalid", hideInvalid).putBoolean("group_sites", groupSites)
            .putBoolean("hide_non_media", hideNonMedia).apply()
    }
    var chooseSource by mutableStateOf(false)
    val entries: List<Subscription> get() = manager.entries
    var pendingDelete: Subscription?
        get() = manager.pendingDelete
        set(value) { manager.pendingDelete = value }
    var fileError by mutableStateOf(false)
    override val showSubscriptionDialog get() = manager.showSubscriptionDialog
    override val editingSubscriptionId get() = manager.editingSubscriptionId
    override var subscriptionName: String
        get() = manager.subscriptionName
        set(value) { manager.subscriptionName = value }
    override var subscriptionAddress: String
        get() = manager.subscriptionAddress
        set(value) { manager.subscriptionAddress = value }
    val loads get() = manager.loads
    val expanded: Set<Long> get() = manager.expanded
    fun toggleExpanded(id: Long) = manager.toggleExpanded(id)
    val collapsedKinds: Set<Int> get() = manager.foldedKinds
    fun toggleKind(ordinal: Int) = manager.toggleKind(ordinal)
    fun isSiteGroupOpen(id: Long) = id in manager.openSiteGroups
    fun toggleSiteGroup(id: Long) = manager.toggleSiteGroup(id)
    fun move(id: Long, targetId: Long) = manager.move(id, targetId)
    fun setEnabled(scope: CoroutineScope, id: Long, on: Boolean) = manager.setEnabled(scope, id, on)
    fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) = manager.setSiteEnabled(id, site, on)
    fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) = manager.setLiveEnabled(id, live, on)
    fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) = manager.setPluginEnabled(id, plugin, on)
    fun open(entry: Subscription? = null) {
        fileError = false
        manager.openDialog(entry)
    }
    override fun closeSubscriptionDialog() {
        manager.closeSubscriptionDialog()
        fileError = false
    }
    override fun requestDeleteSubscription() {
        manager.requestDeleteSubscription()
        fileError = false
    }
    fun delete() = manager.confirmDelete()
    var collectionResult by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    fun save(scope: CoroutineScope, json: String, iptv: String, music: String) {
        collectionResult = null
        if (!manager.save(scope, json, iptv, music)) return
        closeSubscriptionDialog()
        subTab = 2
    }
    suspend fun readChannels(live: VodLive): List<LiveChannel> {
        val raw = live.raw.trim()
        return withContext(Dispatchers.Default) {
            val pasted = SubscriptionContent.pastedPlaylist(live)
            val inline = if (raw.startsWith('{')) IptvParser.parseInline(raw) else emptyList()
            val list = when {
                inline.isNotEmpty() -> inline
                pasted != null -> IptvParser.parse(pasted)
                SubscriptionContent.remote(live.url) -> IptvParser.parse(fetch(live.url))
                else -> emptyList()
            }
            list.mapNotNull { channel ->
                val urls = channel.urls.filter(SubscriptionContent::remote)
                if (urls.isEmpty()) null else channel.copy(urls = urls)
            }
        }
    }

    val siteHealth = mutableStateMapOf<NetworkKey, SourceStatus>()
    val liveHealth = mutableStateMapOf<NetworkKey, SourceStatus>()
    fun visible(key: NetworkKey, live: Boolean): Boolean = !hideInvalid ||
        (if (live) liveHealth else siteHealth)[key] != SourceStatus.Failed

    suspend fun probeSubscriptions(live: Boolean) {
        val enabled = entries.filter { it.enabled }
        if (live) {
            val targets = enabled.flatMap { entry -> entry.lives.filterNot { it.toggleId in entry.disabledLives }
                .map { NetworkKey(entry.id, it.toggleId) to it } }.distinctBy { it.first }
            checkSourceConnections(targets, liveHealth, { it.first }) { readChannels(it.second).isNotEmpty() }
        } else {
            val targets = enabled.flatMap { entry -> entry.sites.filterNot { it.toggleId in entry.disabledSites }
                .map { NetworkKey(entry.id, it.toggleId) to it } }.distinctBy { it.first }
            checkSourceConnections(targets, siteHealth, { it.first }) { (_, site) ->
                probeSite?.let { return@checkSourceConnections it(site) }
                val body = fetch(CmsCatalog.url(site.api, 1))
                val page = withContext(Dispatchers.Default) { CmsCatalog.parse(body, 1) }
                page.categories.isNotEmpty() || page.videos.isNotEmpty()
            }
        }
    }

    fun reload(scope: CoroutineScope, entry: Subscription) = manager.reload(scope, entry.id)
    fun reload(scope: CoroutineScope, id: Long) = manager.reload(scope, id)
}

/**
 * [SubscriptionController] behind the shared 订阅源 list. Only what a check has answered is marked: sites are not
 * probed unless asked for.
 */
class ControllerListState(
    private val model: SubscriptionController,
    private val scope: CoroutineScope,
) : SubscriptionListState {
    override val subTab get() = model.subTab
    override val entries get() = model.entries
    override val loads get() = model.loads
    override val selectionMode get() = model.selection.active
    override val groupSites get() = model.groupSites
    override fun isSiteGroupOpen(id: Long) = model.isSiteGroupOpen(id)
    override fun toggleSiteGroup(id: Long) = model.toggleSiteGroup(id)
    override fun moveSubscription(id: Long, targetId: Long) = model.move(id, targetId)
    override fun isKindFolded(ordinal: Int) = ordinal in model.collapsedKinds
    override fun toggleSubscriptionKind(ordinal: Int) = model.toggleKind(ordinal)
    override val expandedSubscriptions: Set<Long> get() = model.expanded
    override fun toggleSubscriptionExpanded(id: Long) = model.toggleExpanded(id)

    private fun key(entry: VodSiteEntry) = NetworkKey(entry.subscriptionId, entry.site.toggleId)
    private fun key(entry: VodLiveEntry) = NetworkKey(entry.subscriptionId, entry.live.toggleId)
    private fun SourceStatus?.mark() = when (this) {
        SourceStatus.Connected -> VodSiteStatus.Available
        SourceStatus.Failed -> VodSiteStatus.Unavailable
        null -> null
    }

    override fun siteStatus(entry: VodSiteEntry) = model.siteHealth[key(entry)].mark()
    override fun liveStatus(entry: VodLiveEntry) = model.liveHealth[key(entry)].mark()
    override fun isSiteSelected(entry: VodSiteEntry) = key(entry) in model.selection.keys
    override fun toggleSiteSelection(entry: VodSiteEntry) = model.selection.toggle(key(entry))
    override fun isLiveSelected(entry: VodLiveEntry) = key(entry) in model.selection.keys
    override fun toggleLiveSelection(entry: VodLiveEntry) = model.selection.toggle(key(entry))
    override fun isSubscriptionSelected(id: Long) = NetworkKey(id) in model.selection.keys
    override fun toggleSubscriptionSelection(id: Long) = model.selection.toggle(NetworkKey(id))

    override fun openSubscriptionAdd() = model.open()
    override fun openSubscriptionEdit(subscription: Subscription) = model.open(subscription)
    override fun updateSubscription(id: Long) = model.reload(scope, id)
    override fun setSubscriptionEnabled(id: Long, on: Boolean) = model.setEnabled(scope, id, on)
    override fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) = model.setSiteEnabled(id, site, on)
    override fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) = model.setLiveEnabled(id, live, on)
    override fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) = model.setPluginEnabled(id, plugin, on)
}
