package com.rosenii.player.ui.pages

import androidx.compose.foundation.shape.RoundedCornerShape
import com.rosenii.player.ui.AppGlass
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import com.rosenii.player.R
import com.rosenii.player.network.CertFingerprint
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceStore
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.favoriteKey
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodLive
import com.rosenii.player.network.VodSite
import com.rosenii.player.network.toggleId
import com.rosenii.player.network.SourceHealth
import com.rosenii.player.network.NetworkBrowseSettings
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodConfigException
import com.rosenii.player.network.VodConfigParser
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.VodLiveChecker
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.MusicPlugin
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.pluginKey
import com.rosenii.player.network.createRemoteProvider
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.sortedFor
import com.rosenii.player.ui.SelectionDeleteDialog
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.PageList
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.ShortVideo
import top.yukonga.miuix.kmp.icon.symbol.Tv
import androidx.compose.foundation.clickable
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme


private const val KEY_SUBSCRIPTION = "subscription"
private const val KEY_SITE = "site"
private const val KEY_LIVE = "live"

/**
 * UI state for the Network destination. Sources are persisted by [NetworkSourceStore]; types that
 * have a remote provider (see [NetworkSourceType.isBrowsable]) can be opened and browsed.
 */
class NetworkPageState(
    val addAnchor: GlassPopupAnchor,
    val moreAnchor: GlassPopupAnchor,
    /** The anchor the「聚合」card's capsule gives its picker menu (made by [rememberGlassPopupAnchor], which animates its value fade). */
    val aggregateAnchor: GlassPopupAnchor,
    private val store: NetworkSourceStore,
    private val subscriptionStore: SubscriptionStore,
    private val scope: CoroutineScope,
    private val appContext: Context,
) : NetworkSourceEditor(), SubscriptionFields, SubscriptionListState {
    var sources by mutableStateOf<List<NetworkSource>>(emptyList())
        private set
    /** 0 = 网络源 (the configured servers), 1 = 订阅源 (subscriptions). */
    var tab by mutableIntStateOf(0)
    /** Under 订阅源: 0 = 站点, 1 = IPTV, 2 = 订阅 (where imported subscriptions live). */
    override var subTab by mutableIntStateOf(SUBTAB_SITES)
    /** The「聚合」card's picker menu: which section's menu is open (null = closed); the capsule it unfolds from is [aggregateAnchor]. */
    var aggregateMenu by mutableStateOf<AggregateKind?>(null)
    /** The menus' content, kept here by the page for [NetworkPageOverlays] (which has no private-item set of its own). */
    var aggregateSiteGroups by mutableStateOf<List<AggregateGroup>>(emptyList())
    var aggregateLiveGroups by mutableStateOf<List<AggregateGroup>>(emptyList())
    /** Every edit of the subscriptions goes through the book, which is shared with iOS. */
    private val book = SubscriptionBook(
        object : SubscriptionRepository {
            override fun load() = subscriptionStore.load()
            override fun save(list: List<Subscription>) = subscriptionStore.save(list)
        },
    )
    val subscriptions: List<Subscription> get() = book.entries
    override val entries: List<Subscription> get() = book.entries
    /** What a 站点 card shows: green / red dot, or "暂不支持" for site types this app cannot run. */
    override fun siteStatus(entry: VodSiteEntry): VodSiteStatus = SourceHealth.siteStatus(entry)

    /** What an IPTV card shows; same marks as [siteStatus]. */
    override fun liveStatus(entry: VodLiveEntry): VodSiteStatus = SourceHealth.liveStatus(entry)

    /** Switches the top tab; entering 订阅源 always lands on its 站点 section. */
    fun selectTab(index: Int) {
        if (index == tab) return
        tab = index
        if (index == 1) subTab = SUBTAB_SITES
    }

    private val viewPrefs = appContext.getSharedPreferences("network_subscription_view", Context.MODE_PRIVATE)

    /** 网络源 → 隐藏非媒体文件: the file browser lists video and audio files only. On by default. */
    var hideNonMedia by mutableStateOf(NetworkBrowseSettings.hideNonMedia(appContext))
        private set

    fun toggleHideNonMedia() {
        hideNonMedia = !hideNonMedia
        NetworkBrowseSettings.setHideNonMedia(appContext, hideNonMedia)
    }

    /** 订阅源 → 隐藏无效源: only sites and IPTV lists with a green dot are listed. Off by default. */
    val hideInvalid: Boolean get() = HideInvalidSources.get(appContext)

    /** 订阅源 → 站点分组: the 站点 tab is grouped by subscription. Off by default. */
    override var groupSites by mutableStateOf(viewPrefs.getBoolean("group_sites", false))
        private set

    fun toggleHideInvalid() {
        HideInvalidSources.set(appContext, !hideInvalid)
    }

    fun toggleGroupSites() {
        groupSites = !groupSites
        viewPrefs.edit().putBoolean("group_sites", groupSites).apply()
    }

    /** Subscription ids whose group is opened in the 站点 tab; every group starts folded. */
    var expandedSiteGroups by mutableStateOf<Set<Long>>(emptySet())
        private set

    override fun isSiteGroupOpen(id: Long): Boolean = id in expandedSiteGroups

    override fun toggleSiteGroup(id: Long) {
        expandedSiteGroups = if (id in expandedSiteGroups) expandedSiteGroups - id else expandedSiteGroups + id
    }

    /** Ordinals of the [SubscriptionKind] groups folded in the 订阅 tab; every group starts expanded. */
    var collapsedSubscriptionKinds by mutableStateOf<Set<Int>>(emptySet())
        private set

    override fun isKindFolded(ordinal: Int): Boolean = ordinal in collapsedSubscriptionKinds

    override fun toggleSubscriptionKind(ordinal: Int) {
        collapsedSubscriptionKinds =
            if (ordinal in collapsedSubscriptionKinds) collapsedSubscriptionKinds - ordinal else collapsedSubscriptionKinds + ordinal
    }

    /** Moves subscription [id] to where [targetId] is in the saved order, which is the 站点 tab's group order. */
    override fun moveSubscription(id: Long, targetId: Long) = book.move(id, targetId)

    override var showSubscriptionDialog by mutableStateOf(false)
        private set
    /** Id of the subscription open in the dialog; null while adding a new one. */
    override var editingSubscriptionId by mutableStateOf<Long?>(null)
        private set
    override var subscriptionName by mutableStateOf("")
    override var subscriptionAddress by mutableStateOf("")
    var deletingSubscription by mutableStateOf<Subscription?>(null)
        private set
    /** What is being downloaded / parsed right now and why a last load failed (shared with iOS). */
    val subscriptionLoads = SubscriptionLoads<VodConfigException.Kind>()
    override val loads get() = subscriptionLoads
    var showAddMenu by mutableStateOf(false)
    var showMoreMenu by mutableStateOf(false)
    /**
     * The select mode, shared with iOS. One key set holds all four kinds of card, told apart by [NetworkKey.child],
     * so a selection made on one list survives a look at another.
     */
    private val selection = NetworkSelection()
    override val selectionMode: Boolean get() = selection.active
    private fun chosen(kind: String?): Set<Long> =
        selection.keys.mapNotNullTo(HashSet()) { if (it.child == kind) it.id else null }
    val selectedIds: Set<Long> by derivedStateOf { chosen(null) }
    /** Selected subscriptions (the 订阅源 tab's 订阅 list). */
    val selectedSubscriptionIds: Set<Long> by derivedStateOf { chosen(KEY_SUBSCRIPTION) }
    /** Selected 站点 / IPTV cards, by their stable order number. */
    val selectedSiteOrders: Set<Long> by derivedStateOf { chosen(KEY_SITE) }
    val selectedLiveOrders: Set<Long> by derivedStateOf { chosen(KEY_LIVE) }
    /** True while the 全部删除 confirmation of the selected network sources is up. */
    val confirmingDeleteSelected: Boolean get() = selection.confirmation.isNotEmpty()
    var deletingSource by mutableStateOf<NetworkSource?>(null)
        private set
    var refreshing by mutableStateOf(false)
    var refreshGeneration by mutableIntStateOf(0)
        private set
    val statuses = mutableStateMapOf<Long, SourceStatus>()

    private var seenRevision = NetworkSourceStore.revision

    /** True once the stored sources and subscriptions were read (see [loadInitial]). */
    private var loaded = false

    /**
     * Reads the stored sources and subscriptions. Nothing of this is needed for the first frame (the Network tab is
     * not the one on display), and parsing them (a subscription holds every site's configuration) took part of the
     * cold start, so it waits for the first frame and runs on a background thread. The check of the saved sites and
     * IPTV lists is scheduled from here too, and waits a few seconds more ([SourceHealth.checkOnColdStart]).
     */
    suspend fun loadInitial() {
        if (loaded) return
        withFrameNanos { }
        val sourceRevision = NetworkSourceStore.revision
        val subscriptionRevision = SubscriptionStore.revision
        val stored = withContext(Dispatchers.IO) { store.load() to subscriptionStore.load() }
        if (loaded) return
        loaded = true
        // Whatever was changed on this page in the meantime (it takes a tap) is newer than what was read.
        if (sources.isEmpty()) sources = stored.first
        if (subscriptions.isEmpty()) book.adopt(stored.second)
        seenRevision = sourceRevision
        seenSubscriptionRevision = subscriptionRevision
        NetworkAuthRegistry.update(sources)
        SourceHealth.checkOnColdStart(appContext, subscriptions)
    }

    private fun commit(updated: List<NetworkSource>) {
        sources = updated
        store.save(updated)
        seenRevision = NetworkSourceStore.revision
        NetworkAuthRegistry.update(updated)
    }

    /** Picks up sources changed elsewhere, for example a certificate trusted from the remote browser. */
    private var seenSubscriptionRevision = SubscriptionStore.revision

    /** Another page (the music page's 添加音源订阅) may have saved subscriptions: pick them up. */
    fun syncSubscriptions() {
        val revision = SubscriptionStore.revision
        if (revision == seenSubscriptionRevision) return
        seenSubscriptionRevision = revision
        val stored = subscriptionStore.load()
        if (stored != subscriptions) book.adopt(stored)
    }

    fun syncWithStore() {
        val revision = NetworkSourceStore.revision
        if (revision == seenRevision) return
        seenRevision = revision
        sources = store.load()
        NetworkAuthRegistry.update(sources)
    }

    /** Checks every browsable source in parallel; each status dot appears as soon as its check finishes. */
    suspend fun checkConnections() {
        checkSourceConnections(sources.filter { it.type.isBrowsable }, statuses, { it.id }) { source ->
            val provider = createRemoteProvider(source) ?: return@checkSourceConnections false
            provider.checkConnection()
            true
        }
    }

    /** The top bar's "+" on the subscription tab: straight to the add-subscription dialog. */
    override fun openSubscriptionAdd() {
        subscriptionName = ""
        subscriptionAddress = ""
        showAddMenu = false
        showSubscriptionDialog = true
    }

    /** Long press on a subscription: the same dialog as adding, filled in, with Delete and Save. */
    override fun openSubscriptionEdit(subscription: Subscription) {
        editingSubscriptionId = subscription.id
        subscriptionName = subscription.name
        subscriptionAddress = subscription.address
        showAddMenu = false
        showSubscriptionDialog = true
    }

    override fun closeSubscriptionDialog() {
        showSubscriptionDialog = false
        editingSubscriptionId = null
        subscriptionName = ""
        subscriptionAddress = ""
    }

    private val sync = SubscriptionSync(
        book, subscriptionLoads, VodConfigParser.loader,
        onCollection = { added, skipped, _ ->
            subTab = SUBTAB_SUBSCRIPTIONS
            Toast.makeText(
                appContext,
                appContext.getString(R.string.subscription_collection_added, added, skipped),
                Toast.LENGTH_SHORT,
            ).show()
        },
        // A new or changed subscription: check the sites / IPTV lists it brought in (others keep their result).
        onLoaded = { SourceHealth.checkMissing(appContext, subscriptions) },
    )

    /**
     * Adds the subscription; a blank name falls back to the URL's host, or [jsonName] / [iptvName] / [audioName] for
     * pasted content. [audio]: the dialog was opened from the music page, so the entry is listed under 音源订阅 at
     * once; [notify] shows a toast when its first load has finished (the music page has no list to watch).
     */
    fun saveSubscription(
        jsonName: String,
        iptvName: String,
        audioName: String = jsonName,
        audio: Boolean = false,
        notify: Boolean = false,
    ) {
        val saved = sync.save(
            scope, this, jsonName, iptvName, audioName, audio,
            onUpdated = { if (notify) updatedToast(it.name) },
            onFailed = { if (notify) failedToast(it.name) },
        )
        if (!saved) return
        // Imported subscriptions are listed under 订阅, so show them there.
        subTab = SUBTAB_SUBSCRIPTIONS
        closeSubscriptionDialog()
    }

    /** Reads the subscription's URL / JSON again: `lives` and `sites` replace what it had before. */
    fun loadSubscription(id: Long, toastResult: Boolean = false) {
        sync.reload(
            scope, id,
            onUpdated = { if (toastResult) updatedToast(it.name) },
            onFailed = { if (toastResult) failedToast(it.name) },
        )
    }

    override fun updateSubscription(id: Long) = loadSubscription(id, toastResult = true)

    private fun updatedToast(name: String) {
        Toast.makeText(appContext, appContext.getString(R.string.subscription_updated, name), Toast.LENGTH_SHORT).show()
    }

    private fun failedToast(name: String) {
        Toast.makeText(appContext, appContext.getString(R.string.subscription_update_failed, name), Toast.LENGTH_SHORT).show()
    }

    /** Subscription cards currently expanded to show their sites / IPTV lists. */
    override var expandedSubscriptions by mutableStateOf<Set<Long>>(emptySet())
        private set

    override fun toggleSubscriptionExpanded(id: Long) {
        expandedSubscriptions = if (id in expandedSubscriptions) expandedSubscriptions - id else expandedSubscriptions + id
    }

    /** The card's top-left switch. Turning one on loads it again; turning one off drops its sites / lists. */
    override fun setSubscriptionEnabled(id: Long, on: Boolean) {
        book.setEnabled(setOf(id), on)
        loadSubscription(id)
        SourceHealth.checkMissing(appContext, subscriptions)
    }

    override fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) {
        book.setSiteEnabled(id, site, on)
        SourceHealth.checkMissing(appContext, subscriptions)
    }

    override fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) {
        book.setLiveEnabled(id, live, on)
        SourceHealth.checkMissing(appContext, subscriptions)
    }

    override fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) {
        book.setPluginEnabled(id, plugin, on)
    }


    /** Closes the edit dialog and asks the user to confirm deleting the subscription being edited. */
    override fun requestDeleteSubscription() {
        val id = editingSubscriptionId ?: return
        deletingSubscription = subscriptions.firstOrNull { it.id == id }
        closeSubscriptionDialog()
    }

    fun cancelDeleteSubscription() {
        deletingSubscription = null
    }

    fun confirmDeleteSubscription() {
        val target = deletingSubscription ?: return
        subscriptionLoads.cancel(target.id)
        book.remove(setOf(target.id))
        deletingSubscription = null
    }

    fun toggleSelectionMode() = selection.toggleMode()

    fun toggleSelection(id: Long) = selection.toggle(NetworkKey(id))

    /** The cards the select bar acts on, by what the page shows: 网络源 / 站点 / IPTV / 订阅. */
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

    /** True on the 订阅 list: the select bar's last capsule is 全部停用 there, instead of 取消. */
    val selectionOnSubscriptions: Boolean
        get() = selectionKind == SelectionKind.Subscriptions

    /** Switches every selected subscription off (like each card's own switch), then leaves selection mode. */
    fun disableSelectedSubscriptions() {
        val ids = selectedSubscriptionIds
        if (ids.isEmpty()) return
        book.setEnabled(ids, false)
        ids.forEach { subscriptionLoads.clearFailure(it) }
        SourceHealth.checkMissing(appContext, subscriptions)
        Toast.makeText(appContext, appContext.getString(R.string.selection_disabled_toast, ids.size), Toast.LENGTH_SHORT).show()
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
            SelectionKind.Sites -> selectedSiteOrders.size
            SelectionKind.Lives -> selectedLiveOrders.size
            SelectionKind.Subscriptions -> selectedSubscriptionIds.size
        }

    override fun isSubscriptionSelected(id: Long): Boolean = id in selectedSubscriptionIds

    override fun toggleSubscriptionSelection(id: Long) = selection.toggle(NetworkKey(id, KEY_SUBSCRIPTION))

    override fun isSiteSelected(entry: VodSiteEntry): Boolean = entry.order in selectedSiteOrders

    override fun toggleSiteSelection(entry: VodSiteEntry) = selection.toggle(NetworkKey(entry.order, KEY_SITE))

    override fun isLiveSelected(entry: VodLiveEntry): Boolean = entry.order in selectedLiveOrders

    override fun toggleLiveSelection(entry: VodLiveEntry) = selection.toggle(NetworkKey(entry.order, KEY_LIVE))

    /** Every card of the list on screen, as selection keys. */
    private fun shownKeys(): Set<NetworkKey> = when (selectionKind) {
        SelectionKind.Sources -> sources.mapTo(HashSet()) { NetworkKey(it.id) }
        SelectionKind.Sites -> selectableSites.mapTo(HashSet()) { NetworkKey(it.order, KEY_SITE) }
        SelectionKind.Lives -> selectableLives.mapTo(HashSet()) { NetworkKey(it.order, KEY_LIVE) }
        SelectionKind.Subscriptions -> subscriptions.mapTo(HashSet()) { NetworkKey(it.id, KEY_SUBSCRIPTION) }
    }

    /** The selection made on the other lists, which 全选 / 反选 leave alone. */
    private fun keysElsewhere(): Set<NetworkKey> {
        val kind = when (selectionKind) {
            SelectionKind.Sources -> null
            SelectionKind.Sites -> KEY_SITE
            SelectionKind.Lives -> KEY_LIVE
            SelectionKind.Subscriptions -> KEY_SUBSCRIPTION
        }
        return selection.keys.filterTo(HashSet()) { it.child != kind }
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
        if (selectionKind == SelectionKind.Sites) {
            val chosen = selectableSites.filter { it.order in selectedSiteOrders }
                .groupBy({ it.subscriptionId }, { it.site.toggleId })
            book.disableChildren(chosen, live = false)
        } else {
            val chosen = selectableLives.filter { it.order in selectedLiveOrders }
                .groupBy({ it.subscriptionId }, { it.live.toggleId })
            book.disableChildren(chosen, live = true)
        }
        SourceHealth.checkMissing(appContext, subscriptions)
        Toast.makeText(appContext, appContext.getString(R.string.selection_disabled_toast, count), Toast.LENGTH_SHORT).show()
        selection.cancel()
    }

    /** Removes every selected source (or subscription, on the 订阅 list) and leaves selection mode. */
    fun confirmDeleteSelected() {
        if (selectionKind == SelectionKind.Subscriptions) {
            val ids = selectedSubscriptionIds
            if (ids.isNotEmpty()) {
                ids.forEach { subscriptionLoads.cancel(it) }
                book.remove(ids)
            }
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
        if (target.id in selectedIds) selection.toggle(NetworkKey(target.id))
        deletingSource = null
    }

    /** Saves the source being added or edited; no connection is made until it is opened. */
    fun saveConfig() {
        val sourceDraft = draft() ?: return
        val type = sourceDraft.type
        val name = sourceDraft.name
        val address = sourceDraft.address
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
                    id = (sources.maxOfOrNull { it.id } ?: 0L) + 1L,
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
    }
}

/** Scope of subscription work started from a page that may be left right after (see [rememberNetworkPageState]). */
private val AppSubscriptionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

@Composable
fun rememberNetworkPageState(appScope: Boolean = false): NetworkPageState {
    val context = LocalContext.current
    val addAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    val aggregateAnchor = rememberGlassPopupAnchor()
    val composeScope = rememberCoroutineScope()
    // The music page adds subscriptions from a dialog that closes at once: their download must outlive that page.
    val scope = if (appScope) AppSubscriptionScope else composeScope
    // The shell is taken out of the composition while pages are stacked two or more deep on top of it (a VOD
    // site's second-level page). Without saved tabs it came back on 网络源, so the 站点 card the VOD page
    // collapses into did not exist any more and the page just slid away.
    var savedTab by rememberSaveable { mutableIntStateOf(0) }
    var savedSubTab by rememberSaveable { mutableIntStateOf(SUBTAB_SITES) }
    val state = remember {
        NetworkPageState(addAnchor, moreAnchor, aggregateAnchor, NetworkSourceStore(context), SubscriptionStore(context), scope, context.applicationContext)
            .also {
                it.tab = savedTab
                it.subTab = savedSubTab
            }
    }
    // SideEffect would only run when this caller recomposes, which a tab change does not cause (only the lambdas
    // that read the tab do), so the saved values were stale. Follow the state itself instead.
    LaunchedEffect(state) {
        snapshotFlow { state.tab to state.subTab }.collect { (tab, subTab) ->
            savedTab = tab
            savedSubTab = subTab
        }
    }
    // The stored sources and subscriptions are read after the first frame, off the main thread.
    LaunchedEffect(state) { state.loadInitial() }
    val revision = NetworkSourceStore.revision
    LaunchedEffect(revision) { state.syncWithStore() }
    // Read inside the effect (not here) so a save does not recompose every caller.
    LaunchedEffect(state) { snapshotFlow { SubscriptionStore.revision }.collect { state.syncSubscriptions() } }
    return state
}

@Composable
fun NetworkPage(
    state: NetworkPageState,
    layout: FileLayout,
    view: PageView = PageView(),
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onOpenSource: (NetworkSource) -> Unit,
    onOpenSite: (VodSiteEntry) -> Unit = {},
    onOpenLive: (VodLiveEntry) -> Unit = {},
    /** Keys of favorites / private items; private sites and IPTV lists are hidden here. */
    privateKeys: Set<String> = emptySet(),
    /** Long press on a 站点 / IPTV card: opens the shared "Manage" dialog for it. */
    onManage: (FavoriteItem) -> Unit = {},
) {
    val context = LocalContext.current
    val unsupportedMessage = stringResource(R.string.network_unsupported)
    val openSource: (NetworkSource) -> Unit = { source ->
        when {
            state.selectionMode -> state.toggleSelection(source.id)
            source.type.isBrowsable -> onOpenSource(source)
            else -> Toast.makeText(context, unsupportedMessage, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(state.refreshGeneration) {
        if (state.refreshGeneration > 0) {
            delay(900)
            state.refreshing = false
        }
    }

    LaunchedEffect(state.sources, state.refreshGeneration) { state.checkConnections() }
    // Each tab starts at the top; the first composition keeps the scroll position it came back with.
    var shownTab by remember { mutableIntStateOf(state.tab) }
    LaunchedEffect(state.tab) {
        if (shownTab != state.tab) {
            shownTab = state.tab
            listState.scrollToItem(0)
        }
    }

    val siteEntries = remember(state.subscriptions, privateKeys) {
        VodAggregate.sites(state.subscriptions).filter { siteFavorite(it).key !in privateKeys }
    }
    val liveEntries = remember(state.subscriptions, privateKeys) {
        VodAggregate.lives(state.subscriptions).filter { liveFavorite(it).key !in privateKeys }
    }
    val sortedSites = remember(siteEntries, view) { siteEntries.sortedFor(view, added = { it.order }, name = { it.name }) }
    val sortedLives = remember(liveEntries, view) { liveEntries.sortedFor(view, added = { it.order }, name = { it.name }) }
    // Usable first, then pending, broken and unsupported ones; the top bar's sort orders each group
    // (the sort below is stable, so it keeps the order the top bar chose inside a group).
    val shownSites = sortedSites.sortedBy { state.siteStatus(it).ordinal }
        .filter { !state.hideInvalid || state.siteStatus(it) == VodSiteStatus.Available }
    val shownLives = sortedLives.sortedBy { state.liveStatus(it).ordinal }
        .filter { !state.hideInvalid || state.liveStatus(it) == VodSiteStatus.Available }
    // 全选 / 反选 of the select bar act on the 站点 / IPTV cards that are on screen.
    SideEffect {
        state.selectableSites = shownSites
        state.selectableLives = shownLives
    }

    val groupDrag = rememberSiteGroupDrag(state, listState)

    // 聚合: the usable sites / IPTV lists by subscription, for the card's menu.
    val aggregateSites = if (state.tab == 1 && state.subTab == SUBTAB_SITES) siteAggregateGroups(state.subscriptions, privateKeys, state.hideInvalid) else emptyList()
    val aggregateLives = if (state.tab == 1 && state.subTab == 1) liveAggregateGroups(state.subscriptions, privateKeys, state.hideInvalid) else emptyList()
    SideEffect {
        state.aggregateSiteGroups = aggregateSites
        state.aggregateLiveGroups = aggregateLives
    }

    val gridColumns = com.rosenii.player.ui.windowGridColumns()
    SharedNetworkPage(listState, scrollBehavior, contentPadding, state.tab, state.sources, view, layout,
        openSource, state::openEdit, state.refreshing, state.statuses, state.selectionMode, state.selectedIds,
        state::toggleSelection) {
        if (state.tab == 1) {
            item(key = "subscription-title") {
                SmallTitle(
                    text = stringResource(
                        when (state.subTab) {
                            0 -> R.string.network_subtab_sites
                            1 -> R.string.network_subtab_iptv
                            else -> R.string.network_subtab_subscriptions
                        },
                    ),
                )
            }
            if (state.subTab == 0 && (aggregateSites.isNotEmpty() || state.subscriptions.isEmpty()) && !state.selectionMode) {
                item(key = "aggregate-site") {
                    val choice = aggregateSites.resolve(AggregateSelection.get(context, AggregateKind.Site))
                    val entry = choice?.let { c -> siteEntries.firstOrNull { it.name == c.key } }
                    val cover by rememberSiteCover(entry)
                    AggregateCard(
                        siteName = choice?.name,
                        groupName = aggregateSites.firstOrNull { g -> g.choices.any { it.key == choice?.key } }?.name,
                        cover = cover,
                        onClick = { entry?.let(onOpenSite) },
                        noSubscription = state.subscriptions.isEmpty(),
                        onAddSubscription = { state.openSubscriptionAdd() },
                        onPick = { state.aggregateMenu = AggregateKind.Site },
                        anchor = state.aggregateAnchor,
                        sourceRoute = entry?.let { Route.Vod(it.name) },
                        sourceKey = "aggregate-site",
                    )
                }
            } else if (state.subTab == 1 && (aggregateLives.isNotEmpty() || state.subscriptions.isEmpty()) && !state.selectionMode) {
                item(key = "aggregate-iptv") {
                    val choice = aggregateLives.resolve(AggregateSelection.get(context, AggregateKind.Iptv))
                    val entry = choice?.let { c -> liveEntries.firstOrNull { VodLiveChecker.key(it) == c.key } }
                    val cover by rememberLiveCover(entry)
                    AggregateCard(
                        siteName = choice?.name,
                        groupName = aggregateLives.firstOrNull { g -> g.choices.any { it.key == choice?.key } }?.name,
                        cover = cover,
                        onClick = { entry?.let(onOpenLive) },
                        noSubscription = state.subscriptions.isEmpty(),
                        onAddSubscription = { state.openSubscriptionAdd() },
                        onPick = { state.aggregateMenu = AggregateKind.Iptv },
                        anchor = state.aggregateAnchor,
                        sourceRoute = entry?.let { Route.Iptv(VodLiveChecker.key(it)) },
                        sourceKey = "aggregate-iptv",
                    )
                }
            }
            subscriptionList(
                state, groupDrag, shownSites, shownLives, view,
                grid = layout == FileLayout.Grid, columns = gridColumns,
                onOpenSite = onOpenSite,
                onOpenLive = { entry ->
                    if (state.liveStatus(entry) == VodSiteStatus.Unsupported) {
                        Toast.makeText(context, unsupportedMessage, Toast.LENGTH_SHORT).show()
                    } else {
                        onOpenLive(entry)
                    }
                },
                onLongPressSite = { onManage(siteFavorite(it)) },
                onLongPressLive = { onManage(liveFavorite(it)) },
                siteModifier = { vodSiteModifier(it) },
                liveModifier = { iptvListModifier(it) },
            )
        }

    }
}


internal fun siteFavorite(entry: VodSiteEntry): FavoriteItem =
    FavoriteItem(kind = FavoriteKind.VodSite, name = entry.name, target = entry.name)

/**
 * The groups of the 订阅源 search: the enabled subscriptions in their saved order, each with its valid sites (a green
 * dot; private sites are left out). A subscription without a valid site is not a group.
 */
fun subscriptionSearchGroups(state: NetworkPageState, privateKeys: Set<String>): List<SearchSiteGroup> {
    val valid = VodAggregate.sites(state.subscriptions)
        .filter { siteFavorite(it).key !in privateKeys && state.siteStatus(it) == VodSiteStatus.Available }
        .sortedBy { it.order }
        .groupBy { it.subscriptionId }
    return state.subscriptions.mapNotNull { sub -> valid[sub.id]?.let { SearchSiteGroup(sub.id, sub.name, it) } }
}

internal fun liveFavorite(entry: VodLiveEntry): FavoriteItem =
    FavoriteItem(kind = FavoriteKind.VodLive, name = entry.name, target = entry.live.url)

/** Lets a 站点 card expand into its VOD page (and collapse back into the card) like a network source. */
@Composable
private fun vodSiteModifier(entry: VodSiteEntry): Modifier =
    Modifier.navTransitionSource(
        route = Route.Vod(entry.name),
        cornerRadius = CardDefaults.CornerRadius,
        // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
        shape = RoundedCornerShape(CardDefaults.CornerRadius),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "vod-site-${entry.name}",
    )

/** Lets an IPTV card expand into its list page (and collapse back into the card), like a 站点 card. */
@Composable
private fun iptvListModifier(entry: VodLiveEntry): Modifier =
    Modifier.navTransitionSource(
        route = Route.Iptv(VodLiveChecker.key(entry)),
        cornerRadius = CardDefaults.CornerRadius,
        // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
        shape = RoundedCornerShape(CardDefaults.CornerRadius),
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "iptv-list-${VodLiveChecker.key(entry)}",
    )


/** Menus and the configuration sheet for the Network destination. */
@Composable
fun BoxScope.NetworkPageOverlays(
    state: NetworkPageState,
    backdrop: Backdrop,
) {
    NetworkAddMenu(state.addAnchor, backdrop, state.showAddMenu, NetworkSourceType.entries,
        onDismiss = { state.showAddMenu = false }, onChoose = state::openConfig)
    NetworkMoreMenu(state.moreAnchor, backdrop, state.showMoreMenu, state.tab, state.selectionMode,
        state.hideInvalid, state.groupSites, state.hideNonMedia, { state.showMoreMenu = false },
        state::toggleHideInvalid, state::toggleGroupSites, state::toggleHideNonMedia,
        state::toggleSelectionMode, state::refresh)

    NetworkSourceDialog(state, backdrop, state::requestDelete, state::saveConfig) { CertFingerprint.pretty(it) }

    SubscriptionDialog(state = state, backdrop = backdrop)

    val deletingSubscription = state.deletingSubscription
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = deletingSubscription != null,
        onDismissRequest = { state.cancelDeleteSubscription() },
        backdrop = backdrop,
        title = stringResource(R.string.subscription_delete_title),
        summary = stringResource(R.string.subscription_delete_summary, deletingSubscription?.name.orEmpty()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassDialogButton(
                onClick = { state.cancelDeleteSubscription() },
                modifier = Modifier.weight(1f),
            ) {
                Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = { state.confirmDeleteSubscription() },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(text = stringResource(R.string.media_delete), style = MiuixTheme.textStyles.button)
            }
        }
    }

    DeleteSourceDialog(state.deletingSource?.name, backdrop, state::cancelDelete, confirm = state::confirmDelete)

    SelectionDeleteDialog(
        show = state.confirmingDeleteSelected,
        backdrop = backdrop,
        summary = stringResource(
            if (state.tab == 1) R.string.selection_delete_subscription_summary else R.string.selection_delete_network_summary,
            state.selectedCount,
        ),
        onConfirm = { state.confirmDeleteSelected() },
        onDismiss = { state.cancelDeleteSelected() },
    )

    // 聚合 card's「选择站点」menu. The kind is kept while the menu folds away, so its rows do not change mid-animation.
    val aggregateContext = LocalContext.current
    var aggregateKind by remember { mutableStateOf(AggregateKind.Site) }
    state.aggregateMenu?.let { aggregateKind = it }
    AggregateMenu(
        show = state.aggregateMenu != null,
        onDismissRequest = { state.aggregateMenu = null },
        anchor = state.aggregateAnchor,
        backdrop = backdrop,
        groups = if (aggregateKind == AggregateKind.Iptv) state.aggregateLiveGroups else state.aggregateSiteGroups,
        selectedKey = (if (aggregateKind == AggregateKind.Iptv) state.aggregateLiveGroups else state.aggregateSiteGroups)
            .resolve(AggregateSelection.get(aggregateContext, aggregateKind))?.key,
        onSelect = { choice -> AggregateSelection.set(aggregateContext, aggregateKind, choice.key) },
        label = (if (aggregateKind == AggregateKind.Iptv) state.aggregateLiveGroups else state.aggregateSiteGroups)
            .resolve(AggregateSelection.get(aggregateContext, aggregateKind))?.name,
    )
}



/** Index of the 站点 tab under 订阅源 (the one shown when 订阅源 is opened). */
const val SUBTAB_SITES = 0

/** Index of the 订阅 tab under 订阅源. */
const val SUBTAB_SUBSCRIPTIONS = 2

private const val MAX_SUBSCRIPTION_BYTES = 2 * 1024 * 1024

/** Text of a picked file, at most 2 MB; null when it cannot be read or is larger than that. */
internal fun readTextLimited(context: android.content.Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_SUBSCRIPTION_BYTES) return@use null
        }
        out.toString(Charsets.UTF_8.name())
    }
}.getOrNull()
