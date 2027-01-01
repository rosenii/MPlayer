package com.rosenii.player.ui.pages

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.MusicPlugin
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodSite
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.toggleId
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.sortedFor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor

/**
 * Everything the Network destination needs from a platform: where its sources / subscriptions are stored, how HTTP
 * and health checks work, and how a message is shown. The shared [NetworkPageState] owns the page's state and
 * operations; only this backend stays platform-specific.
 */
interface NetworkPagePlatform {
    /** True when sources must be read off the main thread after the first frame (Android). */
    val deferSourceLoad: Boolean

    /** True when stored subscriptions must be read after the first frame (Android). */
    val deferSubscriptionLoad: Boolean

    /** Dispatcher for blocking storage reads (Android uses IO; iOS's in-memory stores need no special one). */
    val backgroundDispatcher: CoroutineDispatcher get() = Dispatchers.Default

    /** What is known synchronously when the page state is made (iOS already has its in-memory stores). */
    fun currentSources(): List<NetworkSource>

    suspend fun loadSourcesInitial(): List<NetworkSource>

    /** Reads the stored sources on the caller's thread; used when another page changed them. */
    fun loadSourcesNow(): List<NetworkSource>

    fun saveSources(sources: List<NetworkSource>)

    val sourceRevision: Int

    val subscriptionRevision: Int

    fun loadStoredSubscriptions(): List<Subscription>

    fun createSubscriptions(): SubscriptionController

    fun afterInitialLoad(sources: List<NetworkSource>, subscriptions: List<Subscription>)

    /** Turns the address typed in the add/edit dialog into the stored address (iOS adds a scheme). */
    fun normalizeAddress(type: NetworkSourceType, raw: String): String = raw

    fun newSourceId(sources: List<NetworkSource>): Long = (sources.maxOfOrNull { it.id } ?: 0L) + 1L

    fun onSourcesChanged(sources: List<NetworkSource>) {}

    fun onSubscriptionsChanged(subscriptions: List<Subscription>) {}

    fun showCollectionToast(added: Int, skipped: Int) {}

    fun showSubscriptionUpdated(name: String) {}

    fun showSubscriptionUpdateFailed(name: String) {}

    fun showSelectionDisabled(count: Int) {}

    fun siteStatus(entry: VodSiteEntry): VodSiteStatus

    fun liveStatus(entry: VodLiveEntry): VodSiteStatus

    /** Runs the health probes of the 站点 / IPTV tab. */
    suspend fun probeHealth(live: Boolean, subscriptions: List<Subscription>)

    /** Probes one network source for the connection dot of the 网络源 tab. */
    suspend fun checkSourceConnection(source: NetworkSource): Boolean
}

/** The 订阅源 → 站点的 favorite; also used by the shared ManageDialog. */
fun siteFavoriteOf(entry: VodSiteEntry): FavoriteItem = siteFavorite(entry)

/** The 订阅源 → IPTV favorite. */
fun liveFavorite(entry: VodLiveEntry): FavoriteItem =
    FavoriteItem(kind = FavoriteKind.VodLive, name = entry.name, target = entry.live.url)

/**
 * The state and operations of the Network destination, shared by Android and iOS. The source editor, the
 * subscription list/dialog/loading, selection, health checks, refresh, device-source connections and the page's
 * tabs/menus all live here; [platform] supplies storage, HTTP probes and messages.
 */
@Stable
class NetworkPageState(
    val addAnchor: GlassPopupAnchor,
    val moreAnchor: GlassPopupAnchor,
    val aggregateAnchor: GlassPopupAnchor,
    private val platform: NetworkPagePlatform,
    private val scope: CoroutineScope,
) : NetworkSourceEditor(), SubscriptionFields, SubscriptionListState {

    val subscriptionController: SubscriptionController = platform.createSubscriptions().also { controller ->
        controller.onCollectionExternal = { added, skipped ->
            subTab = SUBTAB_SUBSCRIPTIONS
            platform.showCollectionToast(added, skipped)
        }
        controller.onLoadedExternal = { platform.onSubscriptionsChanged(controller.entries) }
    }

    // A restored backup carries remote subscriptions without their lists: load those once they are read.
    init {
        scope.launch {
            snapshotFlow { subscriptionController.entries }.first { it.isNotEmpty() }
                .filter {
                    it.address.startsWith("http", ignoreCase = true) &&
                        it.sites.isEmpty() && it.lives.isEmpty() && it.plugins.isEmpty()
                }
                .forEach { subscriptionController.reload(scope, it) }
        }
    }

    var sources by mutableStateOf(if (platform.deferSourceLoad) emptyList() else platform.currentSources())
        private set

    /** 0 = 网络源 (the configured servers), 1 = 订阅源 (subscriptions). */
    var tab: Int
        get() = subscriptionController.tab
        set(value) { subscriptionController.tab = value }

    /** Under 订阅源: 0 = 站点, 1 = IPTV, 2 = 订阅 (where imported subscriptions live). */
    override var subTab: Int
        get() = subscriptionController.subTab
        set(value) { subscriptionController.subTab = value }

    /** The「聚合」card's picker menu: which section's menu is open (null = closed). */
    var aggregateMenu by mutableStateOf<AggregateKind?>(null)

    /** The menus' content, kept here by the page for its overlays. */
    var aggregateSiteGroups by mutableStateOf<List<AggregateGroup>>(emptyList())
    var aggregateLiveGroups by mutableStateOf<List<AggregateGroup>>(emptyList())

    val subscriptions: List<Subscription> get() = subscriptionController.entries
    override val entries: List<Subscription> get() = subscriptions

    override fun siteStatus(entry: VodSiteEntry): VodSiteStatus = platform.siteStatus(entry)

    override fun liveStatus(entry: VodLiveEntry): VodSiteStatus = platform.liveStatus(entry)

    /** Switches the top tab; entering 订阅源 always lands on its 站点 section. */
    fun selectTab(index: Int) {
        if (index == tab) return
        tab = index
        if (index == 1) subTab = SUBTAB_SITES
    }

    /** 网络源 → 隐藏非媒体文件: the file browser lists video and audio files only. On by default. */
    val hideNonMedia: Boolean get() = subscriptionController.hideNonMedia

    fun toggleHideNonMedia() {
        subscriptionController.hideNonMedia = !subscriptionController.hideNonMedia
        subscriptionController.persistView()
    }

    /** 订阅源 → 隐藏无效源: only sites and IPTV lists with a green dot are listed. Off by default. */
    val hideInvalid: Boolean get() = subscriptionController.hideInvalid

    /** 订阅源 → 站点分组: the 站点 tab is grouped by subscription. Off by default. */
    override val groupSites: Boolean get() = subscriptionController.groupSites

    fun toggleHideInvalid() {
        subscriptionController.hideInvalid = !subscriptionController.hideInvalid
        subscriptionController.persistView()
    }

    fun toggleGroupSites() {
        subscriptionController.groupSites = !subscriptionController.groupSites
        subscriptionController.persistView()
    }

    override fun isSiteGroupOpen(id: Long): Boolean = subscriptionController.isSiteGroupOpen(id)

    override fun toggleSiteGroup(id: Long) = subscriptionController.toggleSiteGroup(id)

    override fun isKindFolded(ordinal: Int): Boolean = ordinal in subscriptionController.collapsedKinds

    override fun toggleSubscriptionKind(ordinal: Int) = subscriptionController.toggleKind(ordinal)

    override fun moveSubscription(id: Long, targetId: Long) = subscriptionController.move(id, targetId)

    override val showSubscriptionDialog: Boolean get() = subscriptionController.showSubscriptionDialog

    override val editingSubscriptionId: Long? get() = subscriptionController.editingSubscriptionId

    override var subscriptionName: String
        get() = subscriptionController.subscriptionName
        set(value) { subscriptionController.subscriptionName = value }

    override var subscriptionAddress: String
        get() = subscriptionController.subscriptionAddress
        set(value) { subscriptionController.subscriptionAddress = value }

    val deletingSubscription: Subscription? get() = subscriptionController.pendingDelete
    override val loads get() = subscriptionController.loads

    var showAddMenu by mutableStateOf(false)
    var showMoreMenu by mutableStateOf(false)

    /** The select mode, shared with the source / site / IPTV / subscription lists. */
    val selection get() = subscriptionController.selection
    override val selectionMode: Boolean get() = selection.active

    private fun chosen(prefix: String?): Set<Long> =
        selection.keys.mapNotNullTo(HashSet()) { key ->
            if (prefix == null) key.id
            else if (key.child != null && key.child.startsWith(prefix)) key.id
            else null
        }

    val selectedIds: Set<Long> by derivedStateOf { chosen(NETWORK_KEY_SOURCE) }
    val selectedSubscriptionIds: Set<Long> by derivedStateOf { chosen(NETWORK_KEY_SUBSCRIPTION) }
    val confirmingDeleteSelected: Boolean get() = selection.confirmation.isNotEmpty()

    var deletingSource by mutableStateOf<NetworkSource?>(null)
        private set
    var refreshing by mutableStateOf(false)
    var refreshGeneration by mutableIntStateOf(0)
        private set

    val statuses = mutableStateMapOf<Long, SourceStatus>()

    private var seenRevision = platform.sourceRevision
    private var seenSubscriptionRevision = platform.subscriptionRevision

    /** True once the stored sources and subscriptions were read (see [loadInitial]). */
    private var loaded = false

    /**
     * Reads the stored sources and subscriptions. Nothing of this is needed for the first frame, and parsing them
     * waits for it; on Android the subscription read also runs off the main thread.
     */
    suspend fun loadInitial() {
        if (loaded) return
        withFrameNanos { }
        val sourceRevision = platform.sourceRevision
        val subscriptionRevision = platform.subscriptionRevision
        val storedSources = if (platform.deferSourceLoad) {
            withContext(platform.backgroundDispatcher) { platform.loadSourcesInitial() }
        } else {
            sources
        }
        val storedSubscriptions = if (platform.deferSubscriptionLoad) {
            withContext(platform.backgroundDispatcher) { platform.loadStoredSubscriptions() }
        } else {
            null
        }
        if (loaded) return
        loaded = true
        if (sources.isEmpty()) sources = storedSources
        if (storedSubscriptions != null && subscriptions.isEmpty()) subscriptionController.adoptStored(storedSubscriptions)
        seenRevision = sourceRevision
        seenSubscriptionRevision = subscriptionRevision
        platform.afterInitialLoad(sources, subscriptions)
    }

    private fun commit(updated: List<NetworkSource>) {
        sources = updated
        platform.saveSources(updated)
        seenRevision = platform.sourceRevision
        platform.onSourcesChanged(updated)
    }

    /** Picks up sources changed elsewhere, for example a certificate trusted from the remote browser. */
    fun syncWithStore() {
        val revision = platform.sourceRevision
        if (revision == seenRevision) return
        seenRevision = revision
        sources = platform.loadSourcesNow()
        platform.onSourcesChanged(sources)
    }

    /** Another page (the music page's 添加音源订阅) may have saved subscriptions: pick them up. */
    fun syncSubscriptions() {
        val revision = platform.subscriptionRevision
        if (revision == seenSubscriptionRevision) return
        seenSubscriptionRevision = revision
        val stored = platform.loadStoredSubscriptions()
        if (stored != subscriptions) {
            subscriptionController.adoptStored(stored)
            platform.onSubscriptionsChanged(subscriptions)
        }
    }

    /** Checks every browsable source in parallel; each status dot appears as soon as its check finishes. */
    suspend fun checkConnections() {
        checkSourceConnections(sources.filter { it.type.isBrowsable }, statuses, { it.id }) { source ->
            platform.checkSourceConnection(source)
        }
    }

    /** Runs the health probes of the 站点 / IPTV tab when it is shown. */
    suspend fun ensureHealth() {
        if (tab == 1 && subTab != SUBTAB_SUBSCRIPTIONS) {
            platform.probeHealth(live = subTab != 0, subscriptions = subscriptions)
        }
    }

    override fun openSubscriptionAdd() {
        showAddMenu = false
        subscriptionController.open()
    }

    override fun openSubscriptionEdit(subscription: Subscription) {
        showAddMenu = false
        subscriptionController.open(subscription)
    }

    override fun closeSubscriptionDialog() = subscriptionController.closeSubscriptionDialog()

    /**
     * Adds the subscription; a blank name falls back to the URL's host, or [jsonName] / [iptvName] / [audioName] for
     * pasted content. [audio]: the dialog was opened from the music page, so the entry is listed under 音源订阅 at
     * once; [notify] shows a message when its first load has finished (the music page has no list to watch).
     */
    fun saveSubscription(
        jsonName: String,
        iptvName: String,
        audioName: String = jsonName,
        audio: Boolean = false,
        notify: Boolean = false,
    ) {
        val saved = subscriptionController.save(
            scope, jsonName, iptvName, audioName, audio,
            onUpdated = { if (notify) platform.showSubscriptionUpdated(it.name) },
            onFailed = { if (notify) platform.showSubscriptionUpdateFailed(it.name) },
        )
        if (!saved) return
        subTab = SUBTAB_SUBSCRIPTIONS
        closeSubscriptionDialog()
    }

    /** Reads the subscription's URL / JSON again: `lives` and `sites` replace what it had before. */
    fun loadSubscription(id: Long, toastResult: Boolean = false) {
        subscriptionController.reload(
            scope, id,
            onUpdated = { if (toastResult) platform.showSubscriptionUpdated(it.name) },
            onFailed = { if (toastResult) platform.showSubscriptionUpdateFailed(it.name) },
        )
    }

    override fun updateSubscription(id: Long) = loadSubscription(id, toastResult = true)

    override val expandedSubscriptions: Set<Long> get() = subscriptionController.expanded

    override fun toggleSubscriptionExpanded(id: Long) = subscriptionController.toggleExpanded(id)

    override fun setSubscriptionEnabled(id: Long, on: Boolean) {
        subscriptionController.setEnabled(scope, id, on)
        platform.onSubscriptionsChanged(subscriptions)
    }

    override fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) {
        subscriptionController.setSiteEnabled(id, site, on)
        platform.onSubscriptionsChanged(subscriptions)
    }

    override fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) {
        subscriptionController.setLiveEnabled(id, live, on)
        platform.onSubscriptionsChanged(subscriptions)
    }

    override fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) {
        subscriptionController.setPluginEnabled(id, plugin, on)
    }

    override fun requestDeleteSubscription() = subscriptionController.requestDeleteSubscription()

    fun cancelDeleteSubscription() {
        subscriptionController.pendingDelete = null
    }

    fun confirmDeleteSubscription() = subscriptionController.delete()

    fun toggleSelectionMode() = selection.toggleMode()

    fun toggleSelection(id: Long) = selection.toggle(networkSourceKey(id))

    private enum class SelectionKind { Sources, Sites, Lives, Subscriptions }

    private val selectionKind: SelectionKind
        get() = when {
            tab == 0 -> SelectionKind.Sources
            subTab == SUBTAB_SITES -> SelectionKind.Sites
            subTab == SUBTAB_SUBSCRIPTIONS -> SelectionKind.Subscriptions
            else -> SelectionKind.Lives
        }

    /** 站点 and IPTV cards are switched off by the select bar's last button instead of being deleted. */
    val selectionDisables: Boolean
        get() = selectionKind == SelectionKind.Sites || selectionKind == SelectionKind.Lives

    /** True on the 订阅 list: the select bar's last button is 全部停用 there, instead of 取消. */
    val selectionOnSubscriptions: Boolean
        get() = selectionKind == SelectionKind.Subscriptions

    /** Switches every selected subscription off (like each card's own switch), then leaves selection mode. */
    fun disableSelectedSubscriptions() {
        val ids = selectedSubscriptionIds
        if (ids.isEmpty()) return
        subscriptionController.disableSubscriptions(ids)
        platform.onSubscriptionsChanged(subscriptions)
        platform.showSelectionDisabled(ids.size)
        selection.cancel()
    }

    /** Whether the 管理 dialog of [item] offers the 停用 switch: only 站点 and IPTV cards do. */
    fun canDisable(item: FavoriteItem): Boolean = item.kind == FavoriteKind.VodSite || item.kind == FavoriteKind.VodLive

    /** The 管理 dialog's 停用 switch: the card is switched off in its subscription (and so leaves the list). */
    fun disableManaged(item: FavoriteItem) {
        when (item.kind) {
            FavoriteKind.VodSite ->
                VodAggregate.sites(subscriptions).firstOrNull { it.name == item.target }
                    ?.let { setSiteEnabled(it.subscriptionId, it.site, false) }
            FavoriteKind.VodLive ->
                VodAggregate.lives(subscriptions).firstOrNull { it.live.url == item.target }
                    ?.let { setLiveEnabled(it.subscriptionId, it.live, false) }
            else -> Unit
        }
    }

    /** The 站点 / IPTV cards on screen (after filtering); set by the page so 全选 / 反选 act on exactly these. */
    var selectableSites: List<VodSiteEntry> = emptyList()
    var selectableLives: List<VodLiveEntry> = emptyList()

    /** How many cards of the list on screen are selected. */
    val selectedCount: Int
        get() = when (selectionKind) {
            SelectionKind.Sources -> selectedIds.size
            SelectionKind.Sites -> selectableSites.count { networkSiteKey(it) in selection.keys }
            SelectionKind.Lives -> selectableLives.count { networkLiveKey(it) in selection.keys }
            SelectionKind.Subscriptions -> selectedSubscriptionIds.size
        }

    override fun isSubscriptionSelected(id: Long): Boolean = networkSubscriptionKey(id) in selection.keys

    override fun toggleSubscriptionSelection(id: Long) = selection.toggle(networkSubscriptionKey(id))

    override fun isSiteSelected(entry: VodSiteEntry): Boolean = networkSiteKey(entry) in selection.keys

    override fun toggleSiteSelection(entry: VodSiteEntry) = selection.toggle(networkSiteKey(entry))

    override fun isLiveSelected(entry: VodLiveEntry): Boolean = networkLiveKey(entry) in selection.keys

    override fun toggleLiveSelection(entry: VodLiveEntry) = selection.toggle(networkLiveKey(entry))

    private fun shownKeys(): Set<NetworkKey> = when (selectionKind) {
        SelectionKind.Sources -> sources.mapTo(HashSet()) { networkSourceKey(it.id) }
        SelectionKind.Sites -> selectableSites.mapTo(HashSet()) { networkSiteKey(it) }
        SelectionKind.Lives -> selectableLives.mapTo(HashSet()) { networkLiveKey(it) }
        SelectionKind.Subscriptions -> subscriptions.mapTo(HashSet()) { networkSubscriptionKey(it.id) }
    }

    private fun keysElsewhere(): Set<NetworkKey> {
        val prefix = when (selectionKind) {
            SelectionKind.Sources -> NETWORK_KEY_SOURCE
            SelectionKind.Sites -> NETWORK_KEY_SITE_PREFIX
            SelectionKind.Lives -> NETWORK_KEY_LIVE_PREFIX
            SelectionKind.Subscriptions -> NETWORK_KEY_SUBSCRIPTION
        }
        return selection.keys.filterTo(HashSet()) { it.child == null || !it.child.startsWith(prefix) }
    }

    fun selectAll() = selection.select(keysElsewhere() + shownKeys(), invert = false)

    fun invertSelection() = selection.select(keysElsewhere() + (shownKeys() - selection.keys), invert = false)

    /** The select bar's last button: switches 站点 / IPTV cards off at once, asks before deleting anything else. */
    fun requestDeleteSelected() {
        if (selectedCount == 0) return
        if (selectionDisables) disableSelected() else selection.request(selection.keys)
    }

    fun cancelDeleteSelected() = selection.dismiss()

    /** Same as turning each selected card's switch off in its subscription, then leaves selection mode. */
    private fun disableSelected() {
        val count = selectedCount
        val keys = when (selectionKind) {
            SelectionKind.Sites -> selection.keys.filter { it.child?.startsWith(NETWORK_KEY_SITE_PREFIX) == true }.toSet()
            SelectionKind.Lives -> selection.keys.filter { it.child?.startsWith(NETWORK_KEY_LIVE_PREFIX) == true }.toSet()
            else -> emptySet()
        }
        subscriptionController.disableSelected(keys)
        platform.onSubscriptionsChanged(subscriptions)
        platform.showSelectionDisabled(count)
        selection.cancel()
    }

    /** Removes every selected source (or subscription, on the 订阅 list) and leaves selection mode. */
    fun confirmDeleteSelected() {
        if (selectionKind == SelectionKind.Subscriptions) {
            val ids = selectedSubscriptionIds
            if (ids.isNotEmpty()) subscriptionController.deleteEntries(ids)
        } else {
            val ids = selectedIds
            if (ids.isNotEmpty()) {
                commit(sources.filterNot { it.id in ids })
                ids.forEach { statuses.remove(it) }
            }
        }
        selection.cancel()
    }

    override fun openConfig(type: NetworkSourceType) {
        super.openConfig(type)
        showAddMenu = false
    }

    override fun openEdit(source: NetworkSource) {
        super.openEdit(source)
        showAddMenu = false
        showMoreMenu = false
    }

    /** Closes the edit dialog and asks the user to confirm deleting the source being edited. */
    fun requestDelete() {
        val id = editingId ?: return
        deletingSource = sources.firstOrNull { it.id == id }
        closeConfig()
    }

    fun cancelDelete() {
        deletingSource = null
    }

    fun confirmDelete() {
        val target = deletingSource ?: return
        commit(sources.filterNot { it.id == target.id })
        if (networkSourceKey(target.id) in selection.keys) selection.toggle(networkSourceKey(target.id))
        deletingSource = null
    }

    /** Saves the source being added or edited; no connection is made until it is opened. */
    fun saveConfig() {
        val sourceDraft = draft() ?: return
        val type = sourceDraft.type
        val name = sourceDraft.name
        val address = platform.normalizeAddress(type, sourceDraft.address)
        val username = sourceDraft.username
        val password = sourceDraft.password
        val certSha256 = sourceDraft.trustedCertSha256
        val rootPath = sourceDraft.rootPath
        val editId = editingId
        if (editId != null) statuses.remove(editId)
        commit(
            if (editId != null) {
                sources.map { source ->
                    if (source.id == editId) {
                        source.copy(
                            type = type,
                            name = name,
                            address = address,
                            username = username,
                            password = password,
                            trustedCertSha256 = certSha256,
                            rootPath = rootPath,
                        )
                    } else {
                        source
                    }
                }
            } else {
                sources + NetworkSource(
                    id = platform.newSourceId(sources),
                    type = type,
                    name = name,
                    address = address,
                    username = username,
                    password = password,
                    trustedCertSha256 = certSha256,
                    rootPath = rootPath,
                )
            },
        )
        closeConfig()
    }

    fun refresh() {
        showMoreMenu = false
        // On the subscription tab refreshing downloads every subscription again.
        if (tab == 1) subscriptions.forEach { loadSubscription(it.id) }
        refreshing = true
        refreshGeneration++
        scope.launch {
            delay(900)
            refreshing = false
        }
    }

    /** The 站点 cards the page shows: private ones and (with 隐藏无效源) invalid ones left out, usable first. */
    fun shownSites(view: PageView, privateKeys: Set<String>): List<VodSiteEntry> =
        VodAggregate.sites(subscriptions)
            .filter { siteFavorite(it).key !in privateKeys && (!hideInvalid || siteStatus(it) == VodSiteStatus.Available) }
            .sortedFor(view, added = { it.order }, name = { it.name })
            .sortedBy { siteStatus(it).ordinal }

    /** Same for the IPTV cards. */
    fun shownLives(view: PageView, privateKeys: Set<String>): List<VodLiveEntry> =
        VodAggregate.lives(subscriptions)
            .filter { liveFavorite(it).key !in privateKeys && (!hideInvalid || liveStatus(it) == VodSiteStatus.Available) }
            .sortedFor(view, added = { it.order }, name = { it.name })
            .sortedBy { liveStatus(it).ordinal }
}

/** Creates the shared Network page state and runs its first read / revision follows. */
@Composable
fun rememberNetworkPageState(platform: NetworkPagePlatform, scope: CoroutineScope): NetworkPageState {
    val addAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    val aggregateAnchor = rememberGlassPopupAnchor()
    val state = remember(platform, scope) {
        NetworkPageState(addAnchor, moreAnchor, aggregateAnchor, platform, scope)
    }
    LaunchedEffect(state) { state.loadInitial() }
    LaunchedEffect(platform.sourceRevision) { state.syncWithStore() }
    LaunchedEffect(platform.subscriptionRevision) { state.syncSubscriptions() }
    return state
}

/** Index of the 站点 tab under 订阅源 (the one shown when 订阅源 is opened). */
const val SUBTAB_SITES = 0

/** Index of the 订阅 tab under 订阅源. */
const val SUBTAB_SUBSCRIPTIONS = 2
