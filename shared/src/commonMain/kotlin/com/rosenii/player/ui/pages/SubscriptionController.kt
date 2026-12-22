package com.rosenii.player.ui.pages

import androidx.compose.runtime.*
import com.rosenii.player.KeyValueStore
import com.rosenii.player.network.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class SubscriptionController(
    private val store: KeyValueStore,
    private val fetch: suspend (String) -> String,
    private val resolve: (String, String) -> String,
) : SubscriptionFields {
    val selection = NetworkSelection()
    fun disableSelected(keys: Set<NetworkKey>) {
        if (keys.isEmpty()) return
        val groups = keys.groupBy { it.id }
        commit(entries.map { entry ->
            val children = groups[entry.id]?.mapNotNull { it.child } ?: return@map entry
            if (subTab == 0) entry.copy(disabledSites = entry.disabledSites + children)
            else entry.copy(disabledLives = entry.disabledLives + children)
        })
    }
    fun deleteEntries(ids: Set<Long>) {
        ids.forEach { id ->
            loading.remove(id)?.cancel()
            expanded.remove(id); failures.remove(id)
        }
        commit(entries.filterNot { it.id in ids })
    }
    val cms = CmsBrowser(fetch)
    var tab by mutableIntStateOf(0)
    var subTab by mutableIntStateOf(0)
    var showMore by mutableStateOf(false)
    var refreshVersion by mutableIntStateOf(0)
    var hideInvalid by mutableStateOf(store.getBoolean("hide_invalid", false))
    /** Site / channel groups the user has unfolded; every group starts folded, as on Android. */
    val expandedSiteGroups = androidx.compose.runtime.mutableStateMapOf<Long, Boolean>()
    var groupSites by mutableStateOf(store.getBoolean("group_sites", false))
    var hideNonMedia by mutableStateOf(store.getBoolean("hide_non_media", false))
    fun persistView() {
        store.edit().putBoolean("hide_invalid", hideInvalid).putBoolean("group_sites", groupSites)
            .putBoolean("hide_non_media", hideNonMedia).apply()
    }
    var chooseSource by mutableStateOf(false)
    private val key = "network_subscriptions_v1"
    var entries by mutableStateOf(restore())
        private set
    var pendingDelete by mutableStateOf<Subscription?>(null)
    var fileError by mutableStateOf(false)
    override var showSubscriptionDialog by mutableStateOf(false)
    override var editingSubscriptionId by mutableStateOf<Long?>(null)
    override var subscriptionName by mutableStateOf("")
    override var subscriptionAddress by mutableStateOf("")
    val loading = mutableStateMapOf<Long, Job>()
    val failures = mutableStateMapOf<Long, Boolean>()
    val expanded = mutableStateMapOf<Long, Boolean>()
    private fun restore() = runCatching { SubscriptionJson.decode(store.getString(key, null) ?: "[]") }.getOrDefault(emptyList())
    private fun commit(next: List<Subscription>) {
        store.edit().putString(key, SubscriptionJson.encode(next)).apply()
        entries = next
    }
    fun change(id: Long, transform: (Subscription) -> Subscription) {
        commit(entries.map { if (it.id == id) transform(it) else it })
    }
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
    private val downloads = Semaphore(4)
    var collectionResult by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    private fun addCollection(scope: CoroutineScope, items: List<SubscriptionContent.CollectionItem>, replace: Long? = null) {
        val existing = entries.filterNot { it.id == replace }
        val known = existing.mapTo(hashSetOf()) { it.address }
        var lastId = entries.maxOfOrNull { it.id } ?: 0L
        val added = items.filter { known.add(it.address) }.map { item ->
            val name = item.name.ifBlank { item.address.substringAfter("://").substringBefore('/').substringAfterLast('@') }
            Subscription(++lastId, name, item.address)
        }
        commit(existing + added)
        collectionResult = added.size to (items.size - added.size)
        if (replace != null) { expanded.remove(replace); failures.remove(replace) }
        added.forEach { reload(scope, it) }
    }

    fun save(scope: CoroutineScope, json: String, iptv: String, music: String) {
        val input = subscriptionAddress.trim()
        collectionResult = null
        val adding = editingSubscriptionId == null
        if (adding && !SubscriptionContent.remote(input)) {
            val items = SubscriptionContent.collection(input, null, resolve)
            if (items.isNotEmpty()) {
                addCollection(scope, items)
                closeSubscriptionDialog()
                subTab = 2
                return
            }
        }
        val name = subscriptionName.trim().ifEmpty {
            when {
                SubscriptionContent.remote(input) -> input.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
                SubscriptionContent.script(input) || "\"plugins\"" in input -> music
                SubscriptionContent.playlist(input) -> iptv
                else -> json
            }
        }
        val entry = entryForSave(entries, name, false) ?: return
        if (editingSubscriptionId == null) commit(entries + entry) else change(entry.id) { entry }
        closeSubscriptionDialog()
        subTab = 2
        reload(scope, entry, expand = adding)
    }
    var liveSession by mutableStateOf<LiveSession?>(null)
    var liveError by mutableStateOf(false)
    var liveLoading by mutableStateOf(false)
    private var liveTask: Job? = null

    suspend fun readChannels(live: VodLive): List<LiveChannel> {
        val raw = live.raw.trim()
        return withContext(Dispatchers.Default) {
            val inline = if (raw.startsWith('{')) IptvParser.parseInline(raw) else emptyList()
            val list = when {
                inline.isNotEmpty() -> inline
                SubscriptionContent.playlist(raw) -> IptvParser.parse(raw)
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
                val body = fetch(CmsCatalog.url(site.api, 1))
                val page = withContext(Dispatchers.Default) { CmsCatalog.parse(body, 1) }
                page.categories.isNotEmpty() || page.videos.isNotEmpty()
            }
        }
    }

    fun openLive(scope: CoroutineScope, live: VodLive) {
        liveTask?.cancel()
        liveError = false
        liveSession = null
        liveLoading = true
        liveTask = scope.launch {
            try {
                val channels = readChannels(live)
                ensureActive()
                require(channels.isNotEmpty())
                liveSession = LiveSession(live.name, channels, -1)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                liveError = true
            } finally {
                if (isActive) liveLoading = false
            }
        }
    }

    fun reload(scope: CoroutineScope, entry: Subscription, expand: Boolean = false) {
        val id = entry.id
        loading.remove(id)?.cancel()
        failures.remove(id)
        if (!entry.enabled) return
        val task = scope.launch(start = CoroutineStart.LAZY) {
            val base = entry.address.takeIf(SubscriptionContent::remote)
            var downloading = base != null
            try {
                val text = if (base != null) downloads.withPermit { fetch(base) } else entry.address
                downloading = false
                if (expand && base != null) {
                    val items = withContext(Dispatchers.Default) { SubscriptionContent.collection(text, base, resolve) }
                    ensureActive()
                    if (items.isNotEmpty()) {
                        addCollection(scope, items, replace = id)
                        return@launch
                    }
                }
                val config = withContext(Dispatchers.Default) { SubscriptionContent.parse(text, base, resolve) }
                ensureActive()
                change(id) { it.withConfig(config) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failures[id] = downloading
            } finally {
                if (loading[id] === coroutineContext[Job]) loading.remove(id)
            }
        }
        loading[id] = task
        task.start()
    }
}
