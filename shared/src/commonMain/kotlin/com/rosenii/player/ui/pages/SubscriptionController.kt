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
    /** Android's own persisted subscription list and loader (iOS keeps the default KeyValue store). */
    externalRepository: SubscriptionRepository? = null,
    externalLoader: SubscriptionLoader? = null,
    initialSubscriptions: List<Subscription>? = null,
) : SubscriptionFields {
    private val repository = externalRepository ?: KeyValueSubscriptionRepository(store, "network_subscriptions_v1")
    private val manager: SubscriptionManager = SubscriptionManager(
        repository, externalLoader ?: SubscriptionLoader(fetch, resolve), initialSubscriptions ?: repository.load(),
        onCollection = { added, skipped ->
            collectionResult = added to skipped
            onCollectionExternal?.invoke(added, skipped)
        },
        onLoaded = { onLoadedExternal?.invoke() },
    )
    /** Set by a shared page state; notified when a collection was imported / a subscription finished loading. */
    var onCollectionExternal: ((Int, Int) -> Unit)? = null
    var onLoadedExternal: (() -> Unit)? = null

    /** Stored subscriptions, read off the main thread by pages that defer the first read. */
    fun storedSubscriptions(): List<Subscription> = repository.load()

    /** Takes over subscriptions that were just read from storage, without writing them back. */
    fun adoptStored(list: List<Subscription>) = manager.book.adopt(list)

    val selection = NetworkSelection()
    fun disableSelected(keys: Set<NetworkKey>) {
        if (keys.isEmpty()) return
        val sites = keys.filter { it.child?.startsWith(NETWORK_KEY_SITE_PREFIX) == true }
            .groupBy({ it.id }, { it.child!!.removePrefix(NETWORK_KEY_SITE_PREFIX) })
        val lives = keys.filter { it.child?.startsWith(NETWORK_KEY_LIVE_PREFIX) == true }
            .groupBy({ it.id }, { it.child!!.removePrefix(NETWORK_KEY_LIVE_PREFIX) })
        if (sites.isNotEmpty()) manager.book.disableChildren(sites, live = false)
        if (lives.isNotEmpty()) manager.book.disableChildren(lives, live = true)
    }
    fun disableSubscriptions(ids: Set<Long>) {
        if (ids.isEmpty()) return
        manager.book.setEnabled(ids, false)
        ids.forEach { manager.loads.clearFailure(it) }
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

    fun save(
        scope: CoroutineScope,
        json: String,
        iptv: String,
        music: String,
        audio: Boolean = false,
        onUpdated: (Subscription) -> Unit = {},
        onFailed: (Subscription) -> Unit = {},
    ): Boolean {
        collectionResult = null
        if (!manager.save(scope, json, iptv, music, audio, onUpdated, onFailed)) return false
        closeSubscriptionDialog()
        subTab = 2
        return true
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

    fun reload(
        scope: CoroutineScope,
        entry: Subscription,
        onUpdated: (Subscription) -> Unit = {},
        onFailed: (Subscription) -> Unit = {},
    ) = manager.reload(scope, entry.id, onUpdated = onUpdated, onFailed = onFailed)

    fun reload(
        scope: CoroutineScope,
        id: Long,
        onUpdated: (Subscription) -> Unit = {},
        onFailed: (Subscription) -> Unit = {},
    ) = manager.reload(scope, id, onUpdated = onUpdated, onFailed = onFailed)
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

    private fun healthKey(entry: VodSiteEntry) = NetworkKey(entry.subscriptionId, entry.site.toggleId)
    private fun healthKey(entry: VodLiveEntry) = NetworkKey(entry.subscriptionId, entry.live.toggleId)
    private fun SourceStatus?.mark() = when (this) {
        SourceStatus.Connected -> VodSiteStatus.Available
        SourceStatus.Failed -> VodSiteStatus.Unavailable
        null -> null
    }

    override fun siteStatus(entry: VodSiteEntry) = model.siteHealth[healthKey(entry)].mark()
    override fun liveStatus(entry: VodLiveEntry) = model.liveHealth[healthKey(entry)].mark()
    override fun isSiteSelected(entry: VodSiteEntry) = networkSiteKey(entry) in model.selection.keys
    override fun toggleSiteSelection(entry: VodSiteEntry) = model.selection.toggle(networkSiteKey(entry))
    override fun isLiveSelected(entry: VodLiveEntry) = networkLiveKey(entry) in model.selection.keys
    override fun toggleLiveSelection(entry: VodLiveEntry) = model.selection.toggle(networkLiveKey(entry))
    override fun isSubscriptionSelected(id: Long) = networkSubscriptionKey(id) in model.selection.keys
    override fun toggleSubscriptionSelection(id: Long) = model.selection.toggle(networkSubscriptionKey(id))

    override fun openSubscriptionAdd() = model.open()
    override fun openSubscriptionEdit(subscription: Subscription) = model.open(subscription)
    override fun updateSubscription(id: Long) = model.reload(scope, id)
    override fun setSubscriptionEnabled(id: Long, on: Boolean) = model.setEnabled(scope, id, on)
    override fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) = model.setSiteEnabled(id, site, on)
    override fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) = model.setLiveEnabled(id, live, on)
    override fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) = model.setPluginEnabled(id, plugin, on)
}
