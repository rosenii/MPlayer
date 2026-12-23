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
    val selection = NetworkSelection()
    fun disableSelected(keys: Set<NetworkKey>) {
        if (keys.isEmpty()) return
        val groups = keys.groupBy { it.id }
        val children = keys.filter { it.child != null }.groupBy({ it.id }, { it.child!! })
        book.disableChildren(children, live = subTab != 0)
    }
    fun deleteEntries(ids: Set<Long>) {
        ids.forEach { id ->
            loads.cancel(id)
            expanded.remove(id)
        }
        book.remove(ids)
    }
    var tab by mutableIntStateOf(0)
    var subTab by mutableIntStateOf(0)
    var showMore by mutableStateOf(false)
    var refreshVersion by mutableIntStateOf(0)
    var hideInvalid by mutableStateOf(store.getBoolean("hide_invalid", false))
    /** Site / channel groups the user has unfolded; every group starts folded, as on Android. */
    val expandedSiteGroups = androidx.compose.runtime.mutableStateMapOf<Long, Boolean>()
    var groupSites by mutableStateOf(store.getBoolean("group_sites", false))
    /** Type groups of the 订阅 tab that are folded; every group starts unfolded. */
    var collapsedKinds by mutableStateOf<Set<Int>>(emptySet())
    var hideNonMedia by mutableStateOf(store.getBoolean("hide_non_media", false))
    fun persistView() {
        store.edit().putBoolean("hide_invalid", hideInvalid).putBoolean("group_sites", groupSites)
            .putBoolean("hide_non_media", hideNonMedia).apply()
    }
    var chooseSource by mutableStateOf(false)
    private val key = "network_subscriptions_v1"
    private val book = SubscriptionBook(
        object : SubscriptionRepository {
            override fun load() = restore()
            override fun save(list: List<Subscription>) = store.edit().putString(key, SubscriptionJson.encode(list)).apply()
        },
        restore(),
    )
    val entries: List<Subscription> get() = book.entries
    var pendingDelete by mutableStateOf<Subscription?>(null)
    var fileError by mutableStateOf(false)
    override var showSubscriptionDialog by mutableStateOf(false)
    override var editingSubscriptionId by mutableStateOf<Long?>(null)
    override var subscriptionName by mutableStateOf("")
    override var subscriptionAddress by mutableStateOf("")
    val loads = SubscriptionLoads<VodConfigException.Kind>()
    val expanded = mutableStateMapOf<Long, Boolean>()
    private fun restore() = runCatching { SubscriptionJson.decode(store.getString(key, null) ?: "[]") }.getOrDefault(emptyList())
    fun change(id: Long, transform: (Subscription) -> Subscription) = book.change(id, transform)
    fun move(id: Long, targetId: Long) = book.move(id, targetId)
    fun open(entry: Subscription? = null) {
        editingSubscriptionId = entry?.id
        subscriptionName = entry?.name.orEmpty()
        subscriptionAddress = entry?.address.orEmpty()
        fileError = false
        showSubscriptionDialog = true
    }
    override fun closeSubscriptionDialog() {
        showSubscriptionDialog = false
        editingSubscriptionId = null
        subscriptionAddress = ""
        subscriptionName = ""
        fileError = false
    }
    override fun requestDeleteSubscription() {
        pendingDelete = entries.firstOrNull { it.id == editingSubscriptionId }
        closeSubscriptionDialog()
    }
    fun delete() {
        val id = pendingDelete?.id ?: return
        deleteEntries(setOf(id))
        pendingDelete = null
    }
    var collectionResult by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    private val sync = SubscriptionSync(
        book, loads, SubscriptionLoader(fetch, resolve),
        onCollection = { added, skipped, replaced ->
            collectionResult = added to skipped
            if (replaced != null) expanded.remove(replaced)
        },
    )

    fun save(scope: CoroutineScope, json: String, iptv: String, music: String) {
        collectionResult = null
        if (!sync.save(scope, this, json, iptv, music)) return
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

    fun reload(scope: CoroutineScope, entry: Subscription) = sync.reload(scope, entry.id)
    fun reload(scope: CoroutineScope, id: Long) = sync.reload(scope, id)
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
    override fun isSiteGroupOpen(id: Long) = model.expandedSiteGroups[id] == true
    override fun toggleSiteGroup(id: Long) { model.expandedSiteGroups[id] = !isSiteGroupOpen(id) }
    override fun moveSubscription(id: Long, targetId: Long) = model.move(id, targetId)
    override fun isKindFolded(ordinal: Int) = ordinal in model.collapsedKinds
    override fun toggleSubscriptionKind(ordinal: Int) {
        model.collapsedKinds = if (isKindFolded(ordinal)) model.collapsedKinds - ordinal else model.collapsedKinds + ordinal
    }
    override val expandedSubscriptions: Set<Long> get() = model.expanded.filterValues { it }.keys
    override fun toggleSubscriptionExpanded(id: Long) { model.expanded[id] = model.expanded[id] != true }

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
    override fun setSubscriptionEnabled(id: Long, on: Boolean) {
        model.change(id) { it.copy(enabled = on) }
        model.reload(scope, id)
    }
    override fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) = model.change(id) { it.withSite(site, on) }
    override fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) = model.change(id) { it.withLive(live, on) }
    override fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) = model.change(id) { it.withPlugin(plugin, on) }
}
