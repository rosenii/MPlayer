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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.rosenii.player.network.isAudio
import com.rosenii.player.network.pluginKey
import com.rosenii.player.network.createRemoteProvider
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.sortedFor
import com.rosenii.player.ui.PageHorizontalPadding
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
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Card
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme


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
) : NetworkSourceEditor(), SubscriptionFields {
    var sources by mutableStateOf<List<NetworkSource>>(emptyList())
        private set
    /** 0 = 网络源 (the configured servers), 1 = 订阅源 (subscriptions). */
    var tab by mutableIntStateOf(0)
    /** Under 订阅源: 0 = 站点, 1 = IPTV, 2 = 订阅 (where imported subscriptions live). */
    var subTab by mutableIntStateOf(SUBTAB_SITES)
    /** The「聚合」card's picker menu: which section's menu is open (null = closed); the capsule it unfolds from is [aggregateAnchor]. */
    var aggregateMenu by mutableStateOf<AggregateKind?>(null)
    /** The menus' content, kept here by the page for [NetworkPageOverlays] (which has no private-item set of its own). */
    var aggregateSiteGroups by mutableStateOf<List<AggregateGroup>>(emptyList())
    var aggregateLiveGroups by mutableStateOf<List<AggregateGroup>>(emptyList())
    var subscriptions by mutableStateOf<List<Subscription>>(emptyList())
        private set
    /** What a 站点 card shows: green / red dot, or "暂不支持" for site types this app cannot run. */
    fun siteStatus(entry: VodSiteEntry): VodSiteStatus = SourceHealth.siteStatus(entry)

    /** What an IPTV card shows; same marks as [siteStatus]. */
    fun liveStatus(entry: VodLiveEntry): VodSiteStatus = SourceHealth.liveStatus(entry)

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
    var groupSites by mutableStateOf(viewPrefs.getBoolean("group_sites", false))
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

    fun toggleSiteGroup(id: Long) {
        expandedSiteGroups = if (id in expandedSiteGroups) expandedSiteGroups - id else expandedSiteGroups + id
    }

    /** Ordinals of the [SubscriptionKind] groups folded in the 订阅 tab; every group starts expanded. */
    var collapsedSubscriptionKinds by mutableStateOf<Set<Int>>(emptySet())
        private set

    fun toggleSubscriptionKind(ordinal: Int) {
        collapsedSubscriptionKinds =
            if (ordinal in collapsedSubscriptionKinds) collapsedSubscriptionKinds - ordinal else collapsedSubscriptionKinds + ordinal
    }

    /** Moves subscription [id] to where [targetId] is in the saved order, which is the 站点 tab's group order. */
    fun moveSubscription(id: Long, targetId: Long) {
        val list = subscriptions.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = list.indexOfFirst { it.id == targetId }
        if (from < 0 || to < 0 || from == to) return
        list.add(to, list.removeAt(from))
        subscriptions = list
        subscriptionStore.save(list)
    }

    override var showSubscriptionDialog by mutableStateOf(false)
        private set
    /** Id of the subscription open in the dialog; null while adding a new one. */
    override var editingSubscriptionId by mutableStateOf<Long?>(null)
        private set
    override var subscriptionName by mutableStateOf("")
    override var subscriptionAddress by mutableStateOf("")
    var deletingSubscription by mutableStateOf<Subscription?>(null)
        private set
    /** Subscriptions being downloaded / parsed right now. */
    var loadingSubscriptions by mutableStateOf<Set<Long>>(emptySet())
        private set
    /** Why the last load of a subscription failed (absent when it succeeded). */
    val subscriptionIssues = mutableStateMapOf<Long, VodConfigException.Kind>()
    var showAddMenu by mutableStateOf(false)
    var showMoreMenu by mutableStateOf(false)
    var selectionMode by mutableStateOf(false)
        private set
    var selectedIds by mutableStateOf<Set<Long>>(emptySet())
        private set
    /** Selected subscriptions (the 订阅源 tab's 订阅 list). */
    var selectedSubscriptionIds by mutableStateOf<Set<Long>>(emptySet())
        private set
    /** True while the 全部删除 confirmation of the selected network sources is up. */
    var confirmingDeleteSelected by mutableStateOf(false)
        private set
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
        if (subscriptions.isEmpty()) subscriptions = stored.second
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
        if (stored != subscriptions) subscriptions = stored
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
    fun openSubscriptionAdd() {
        subscriptionName = ""
        subscriptionAddress = ""
        showAddMenu = false
        showSubscriptionDialog = true
    }

    /** Long press on a subscription: the same dialog as adding, filled in, with Delete and Save. */
    fun openSubscriptionEdit(subscription: Subscription) {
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
        val address = subscriptionAddress.trim()
        if (address.isEmpty()) return
        // A pasted / file collection ({"urls": [{"name", "url"}, …]}) becomes one subscription per entry, named after it.
        if (editingSubscriptionId == null) {
            val entries = VodConfigParser.collectionEntries(address)
            if (entries != null) {
                addCollection(entries, audio)
                closeSubscriptionDialog()
                return
            }
        }
        val name = subscriptionName.trim().ifEmpty {
            when {
                VodConfigParser.looksLikeMusicPlugins(address) -> audioName
                VodConfigParser.looksLikeJson(address) -> jsonName
                VodConfigParser.looksLikeIptv(address) -> iptvName
                else -> address.substringAfter("://").substringBefore('/').substringBefore('?').ifBlank { address }
            }
        }
        val editing = editingSubscriptionId
        val entry = entryForSave(subscriptions, name, audio) ?: return
        val id = entry.id
        subscriptions = if (editing != null) subscriptions.map { if (it.id == id) entry else it } else subscriptions + entry
        subscriptionStore.save(subscriptions)
        if (editing == null && VodConfigParser.isRemote(address)) {
            // A URL may turn out to be a collection: then it is replaced by one subscription per entry.
            loadingSubscriptions = loadingSubscriptions + id
            scope.launch {
                val entries = try {
                    VodConfigParser.fetchCollection(address)
                } finally {
                    loadingSubscriptions = loadingSubscriptions - id
                }
                if (entries != null) {
                    subscriptions = subscriptions.filterNot { it.id == id }
                    addCollection(entries, audio)
                } else {
                    loadSubscription(id, toastResult = notify)
                }
            }
        } else {
            loadSubscription(id, toastResult = notify)
        }
        // Imported subscriptions are listed under 订阅, so show them there.
        subTab = SUBTAB_SUBSCRIPTIONS
        closeSubscriptionDialog()
    }

    /** Adds every entry of a collection as its own subscription; addresses that are already subscribed are skipped. */
    private fun addCollection(entries: List<VodConfigParser.CollectionEntry>, audio: Boolean = false) {
        val known = subscriptions.map { it.address.trim() }.toMutableSet()
        var nextId = (subscriptions.maxOfOrNull { it.id } ?: 0L) + 1L
        val added = ArrayList<Subscription>()
        for (entry in entries) {
            if (!known.add(entry.url)) continue
            val name = entry.name.ifEmpty {
                entry.url.substringAfter("://").substringBefore('/').substringBefore('?').ifBlank { entry.url }
            }
            added += Subscription(nextId++, name, entry.url, audio = audio)
        }
        if (added.isNotEmpty()) {
            subscriptions = subscriptions + added
            subscriptionStore.save(subscriptions)
            added.forEach { loadSubscription(it.id) }
        }
        subTab = SUBTAB_SUBSCRIPTIONS
        Toast.makeText(
            appContext,
            appContext.getString(R.string.subscription_collection_added, added.size, entries.size - added.size),
            Toast.LENGTH_SHORT,
        ).show()
    }

    /**
     * Reads the subscription's URL / JSON: `lives` and `sites` replace what it had before. Pasted or file
     * JSON is parsed at once, a URL is downloaded in the background.
     */
    fun loadSubscription(id: Long, toastResult: Boolean = false) {
        val subscription = subscriptions.firstOrNull { it.id == id } ?: return
        // A switched-off subscription is neither downloaded nor parsed.
        if (!subscription.enabled) return
        if (id in loadingSubscriptions) return
        loadingSubscriptions = loadingSubscriptions + id
        subscriptionIssues.remove(id)
        scope.launch {
            try {
                val config = VodConfigParser.load(subscription.address)
                updateSubscription(id) {
                    // Plugins found: a music-source subscription; otherwise whatever hint the entry was added with is dropped.
                    it.withConfig(config)
                }
                // A new or changed subscription: check the sites / IPTV lists it brought in (others keep their result).
                SourceHealth.checkMissing(appContext, subscriptions)
                if (toastResult) {
                    Toast.makeText(appContext, appContext.getString(R.string.subscription_updated, subscription.name), Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: VodConfigException) {
                subscriptionIssues[id] = e.kind
                if (toastResult) failedToast(subscription.name)
            } catch (_: Exception) {
                subscriptionIssues[id] = VodConfigException.Kind.Parse
                if (toastResult) failedToast(subscription.name)
            } finally {
                loadingSubscriptions = loadingSubscriptions - id
            }
        }
    }

    private fun failedToast(name: String) {
        Toast.makeText(appContext, appContext.getString(R.string.subscription_update_failed, name), Toast.LENGTH_SHORT).show()
    }

    /** Subscription cards currently expanded to show their sites / IPTV lists. */
    var expandedSubscriptions by mutableStateOf<Set<Long>>(emptySet())
        private set

    fun toggleSubscriptionExpanded(id: Long) {
        expandedSubscriptions = if (id in expandedSubscriptions) expandedSubscriptions - id else expandedSubscriptions + id
    }

    /** The card's top-left switch. Turning one on loads it again; turning one off drops its sites / lists. */
    fun setSubscriptionEnabled(id: Long, on: Boolean) {
        updateSubscription(id) { it.copy(enabled = on) }
        if (on) loadSubscription(id) else subscriptionIssues.remove(id)
        SourceHealth.checkMissing(appContext, subscriptions)
    }

    fun setSiteEnabled(id: Long, site: VodSite, on: Boolean) {
        updateSubscription(id) { it.withSite(site, on) }
        SourceHealth.checkMissing(appContext, subscriptions)
    }

    fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) {
        updateSubscription(id) { it.withLive(live, on) }
        SourceHealth.checkMissing(appContext, subscriptions)
    }

    fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean) {
        updateSubscription(id) { it.withPlugin(plugin, on) }
    }

    private fun updateSubscription(id: Long, transform: (Subscription) -> Subscription) {
        subscriptions = subscriptions.map { if (it.id == id) transform(it) else it }
        subscriptionStore.save(subscriptions)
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
        subscriptions = subscriptions.filterNot { it.id == target.id }
        subscriptionStore.save(subscriptions)
        deletingSubscription = null
    }

    fun toggleSelectionMode() {
        selectionMode = !selectionMode
        if (!selectionMode) {
            selectedIds = emptySet()
            selectedSubscriptionIds = emptySet()
            selectedSiteOrders = emptySet()
            selectedLiveOrders = emptySet()
        }
    }

    fun toggleSelection(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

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
        subscriptions = subscriptions.map { if (it.id in ids) it.copy(enabled = false) else it }
        ids.forEach { subscriptionIssues.remove(it) }
        subscriptionStore.save(subscriptions)
        SourceHealth.checkMissing(appContext, subscriptions)
        Toast.makeText(appContext, appContext.getString(R.string.selection_disabled_toast, ids.size), Toast.LENGTH_SHORT).show()
        clearSelection()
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

    /** Selected 站点 / IPTV cards, by their stable order number. */
    var selectedSiteOrders by mutableStateOf<Set<Long>>(emptySet())
        private set
    var selectedLiveOrders by mutableStateOf<Set<Long>>(emptySet())
        private set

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

    fun toggleSubscriptionSelection(id: Long) {
        selectedSubscriptionIds =
            if (id in selectedSubscriptionIds) selectedSubscriptionIds - id else selectedSubscriptionIds + id
    }

    fun toggleSiteSelection(order: Long) {
        selectedSiteOrders = if (order in selectedSiteOrders) selectedSiteOrders - order else selectedSiteOrders + order
    }

    fun toggleLiveSelection(order: Long) {
        selectedLiveOrders = if (order in selectedLiveOrders) selectedLiveOrders - order else selectedLiveOrders + order
    }

    fun selectAll() {
        when (selectionKind) {
            SelectionKind.Sources -> selectedIds = sources.mapTo(HashSet()) { it.id }
            SelectionKind.Sites -> selectedSiteOrders = selectableSites.mapTo(HashSet()) { it.order }
            SelectionKind.Lives -> selectedLiveOrders = selectableLives.mapTo(HashSet()) { it.order }
            SelectionKind.Subscriptions -> selectedSubscriptionIds = subscriptions.mapTo(HashSet()) { it.id }
        }
    }

    fun invertSelection() {
        when (selectionKind) {
            SelectionKind.Sources -> selectedIds = sources.mapTo(HashSet()) { it.id } - selectedIds
            SelectionKind.Sites -> selectedSiteOrders = selectableSites.mapTo(HashSet()) { it.order } - selectedSiteOrders
            SelectionKind.Lives -> selectedLiveOrders = selectableLives.mapTo(HashSet()) { it.order } - selectedLiveOrders
            SelectionKind.Subscriptions -> selectedSubscriptionIds = subscriptions.mapTo(HashSet()) { it.id } - selectedSubscriptionIds
        }
    }

    /** The select bar's last button: switches 站点 / IPTV cards off at once, asks before deleting anything else. */
    fun requestDeleteSelected() {
        if (selectedCount == 0) return
        if (selectionDisables) disableSelected() else confirmingDeleteSelected = true
    }

    fun cancelDeleteSelected() {
        confirmingDeleteSelected = false
    }

    /** Same as turning each selected card's switch off in its subscription, then leaves selection mode. */
    private fun disableSelected() {
        val count = selectedCount
        if (selectionKind == SelectionKind.Sites) {
            val chosen = selectableSites.filter { it.order in selectedSiteOrders }.groupBy { it.subscriptionId }
            subscriptions = subscriptions.map { sub ->
                val ids = chosen[sub.id]?.map { it.site.toggleId } ?: return@map sub
                sub.copy(disabledSites = sub.disabledSites + ids)
            }
        } else {
            val chosen = selectableLives.filter { it.order in selectedLiveOrders }.groupBy { it.subscriptionId }
            subscriptions = subscriptions.map { sub ->
                val ids = chosen[sub.id]?.map { it.live.toggleId } ?: return@map sub
                sub.copy(disabledLives = sub.disabledLives + ids)
            }
        }
        subscriptionStore.save(subscriptions)
        SourceHealth.checkMissing(appContext, subscriptions)
        Toast.makeText(appContext, appContext.getString(R.string.selection_disabled_toast, count), Toast.LENGTH_SHORT).show()
        clearSelection()
    }

    private fun clearSelection() {
        selectedIds = emptySet()
        selectedSubscriptionIds = emptySet()
        selectedSiteOrders = emptySet()
        selectedLiveOrders = emptySet()
        selectionMode = false
    }

    /** Removes every selected source (or subscription, on the 订阅 list) and leaves selection mode. */
    fun confirmDeleteSelected() {
        confirmingDeleteSelected = false
        if (selectionKind == SelectionKind.Subscriptions) {
            val ids = selectedSubscriptionIds
            if (ids.isNotEmpty()) {
                subscriptions = subscriptions.filterNot { it.id in ids }
                subscriptionStore.save(subscriptions)
            }
        } else {
            val ids = selectedIds
            if (ids.isNotEmpty()) {
                commit(sources.filterNot { it.id in ids })
                ids.forEach { statuses.remove(it) }
            }
        }
        clearSelection()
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
        selectedIds = selectedIds - target.id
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
    // The top bar's sort menu orders the subscriptions too (ids grow with each add, so id = added order).
    val shownSubscriptions = remember(state.subscriptions, view) {
        state.subscriptions.sortedFor(view, added = { it.id }, name = { it.name })
    }

    // 全选 / 反选 of the select bar act on the 站点 / IPTV cards that are on screen.
    SideEffect {
        state.selectableSites = shownSites
        state.selectableLives = shownLives
    }

    // 站点 tab: the visible sites grouped by subscription, groups in the saved subscription order.
    val siteGroups = if (!state.groupSites) emptyList() else run {
        val bySubscription = shownSites.groupBy { it.subscriptionId }
        state.subscriptions.mapNotNull { sub -> bySubscription[sub.id]?.let { SiteGroup(sub.id, sub.name, it) } }
    }
    val latestGroupIds by rememberUpdatedState(siteGroups.map { it.id })
    var draggingGroup by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragStartTop by remember { mutableStateOf<Int?>(null) }
    val groupPitchPx = with(LocalDensity.current) { SiteGroupHeaderHeight.toPx() }
    val haptic = LocalHapticFeedback.current
    // Folding every group at drag start moves the dragged header; shift the drag so it stays under the finger.
    LaunchedEffect(draggingGroup) {
        val id = draggingGroup ?: return@LaunchedEffect
        val before = dragStartTop ?: return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val after = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "site-group-$id" }?.offset
        if (after != null) dragOffset += (before - after).toFloat()
    }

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
            if (state.subTab == 0) {
                // 站点: the `sites` of every subscription; repeated names get _1, _2, …
                if (shownSites.isEmpty()) {
                    item(key = "subscription-sites-empty") { SubscriptionEmptyCard() }
                } else {
                    if (!state.groupSites) {
                        subscriptionItems(columns = gridColumns,
                            entries = shownSites,
                            grid = layout == FileLayout.Grid,
                            keyOf = { "site-${it.order}" },
                            title = { it.name },
                            summary = { it.source },
                            onClick = onOpenSite,
                            onLongPress = { onManage(siteFavorite(it)) },
                            sourceOf = { vodSiteModifier(it) },
                            overlay = { SiteStatusBadge(state.siteStatus(it)) },
                            titleReserve = { if (state.siteStatus(it) == VodSiteStatus.Unsupported) 60.dp else 14.dp },
                            selectionMode = state.selectionMode,
                            isSelected = { it.order in state.selectedSiteOrders },
                            onToggle = { state.toggleSiteSelection(it.order) },
                        )
                    }
                    // Grouped by subscription, in the saved subscription order (long-press the handle to reorder).
                    siteGroups.forEach { group ->
                        val sid = group.id
                        // While a group is being dragged every group is folded, so all headers have the same height.
                        val folded = draggingGroup != null || sid !in state.expandedSiteGroups
                        item(key = "site-group-$sid") {
                            val dragging = draggingGroup == sid
                            SiteGroupHeader(
                                name = group.name,
                                count = group.entries.size,
                                dot = siteGroupColor(group.entries.map { state.siteStatus(it) }),
                                folded = folded,
                                onToggle = { state.toggleSiteGroup(sid) },
                                onLongClick = {
                                    state.subscriptions.firstOrNull { it.id == sid }?.let { state.openSubscriptionEdit(it) }
                                },
                                handle = Modifier.pointerInput(sid) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            dragStartTop = listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == "site-group-$sid" }?.offset
                                            draggingGroup = sid
                                            dragOffset = 0f
                                        },
                                        onDragEnd = {
                                            draggingGroup = null
                                            dragOffset = 0f
                                        },
                                        onDragCancel = {
                                            draggingGroup = null
                                            dragOffset = 0f
                                        },
                                    ) { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                        val ids = latestGroupIds
                                        val from = ids.indexOf(sid)
                                        if (from >= 0) {
                                            if (dragOffset > groupPitchPx / 2 && from < ids.size - 1) {
                                                state.moveSubscription(sid, ids[from + 1])
                                                dragOffset -= groupPitchPx
                                            } else if (dragOffset < -groupPitchPx / 2 && from > 0) {
                                                state.moveSubscription(sid, ids[from - 1])
                                                dragOffset += groupPitchPx
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .then(if (dragging) Modifier else Modifier.animateItem())
                                    .zIndex(if (dragging) 1f else 0f)
                                    .graphicsLayer { translationY = if (dragging) dragOffset else 0f },
                            )
                        }
                        if (!folded) {
                            subscriptionItems(columns = gridColumns,
                                entries = group.entries,
                                grid = layout == FileLayout.Grid,
                                keyOf = { "site-${it.order}" },
                                title = { it.name },
                                summary = { it.source },
                                onClick = onOpenSite,
                                onLongPress = { onManage(siteFavorite(it)) },
                                sourceOf = { vodSiteModifier(it) },
                                overlay = { SiteStatusBadge(state.siteStatus(it)) },
                                titleReserve = { if (state.siteStatus(it) == VodSiteStatus.Unsupported) 60.dp else 14.dp },
                                selectionMode = state.selectionMode,
                                isSelected = { it.order in state.selectedSiteOrders },
                                onToggle = { state.toggleSiteSelection(it.order) },
                            )
                        }
                    }
                }
            } else if (state.subTab == 1) {
                // IPTV: the `lives` of every subscription.
                if (shownLives.isEmpty()) {
                    item(key = "subscription-lives-empty") { SubscriptionEmptyCard() }
                } else {
                    subscriptionItems(columns = gridColumns,
                        entries = shownLives,
                        grid = layout == FileLayout.Grid,
                        keyOf = { "live-${it.order}" },
                        title = { it.name },
                        summary = { it.source },
                        onClick = { entry ->
                            if (state.liveStatus(entry) == VodSiteStatus.Unsupported) {
                                Toast.makeText(context, unsupportedMessage, Toast.LENGTH_SHORT).show()
                            } else {
                                onOpenLive(entry)
                            }
                        },
                        onLongPress = { onManage(liveFavorite(it)) },
                        sourceOf = { iptvListModifier(it) },
                        overlay = { SiteStatusBadge(state.liveStatus(it)) },
                        titleReserve = { if (state.liveStatus(it) == VodSiteStatus.Unsupported) 60.dp else 14.dp },
                        selectionMode = state.selectionMode,
                        isSelected = { it.order in state.selectedLiveOrders },
                        onToggle = { state.toggleLiveSelection(it.order) },
                    )
                }
            } else if (state.subscriptions.isEmpty()) {
                item(key = "subscription-empty") {
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                        BasicComponent(
                            title = stringResource(R.string.subscription_empty),
                            summary = stringResource(R.string.subscription_empty_summary),
                        )
                    }
                }
            } else {
                // Grouped by type (VOD / IPTV / 音源), folded the same way as the 站点 tab's groups.
                // Same list / grid choice as everywhere else. In grid layout an expanded card takes a whole row
                // (its site rows need the width); the collapsed ones keep pairing up around it.
                val expandedIds = state.expandedSubscriptions
                val grid = layout == FileLayout.Grid
                val byKind = shownSubscriptions.groupBy { it.kind() }
                SubscriptionKind.entries.forEach { kind ->
                    val list = byKind[kind].orEmpty()
                    val folded = kind.ordinal in state.collapsedSubscriptionKinds
                    item(key = "subscription-kind-${kind.name}") {
                        SiteGroupHeader(
                            name = stringResource(kind.label),
                            count = list.size,
                            dot = when (kind) {
                                SubscriptionKind.Vod ->
                                    siteGroupColor(VodAggregate.sites(list).map { state.siteStatus(it) })
                                SubscriptionKind.Iptv ->
                                    siteGroupColor(VodAggregate.lives(list).map { state.liveStatus(it) })
                                SubscriptionKind.Audio -> siteGroupColor(emptyList())
                            },
                            folded = folded,
                            onToggle = { state.toggleSubscriptionKind(kind.ordinal) },
                            handle = Modifier,
                            showHandle = false,
                            modifier = Modifier.animateItem(),
                        )
                    }
                    if (!folded) {
                        items(subscriptionRows(list, grid, expandedIds, gridColumns), key = { row -> "subscription-${row.joinToString("|") { it.id.toString() }}" }) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PageHorizontalPadding)
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                row.forEach { subscription ->
                                    SubscriptionCard(
                                        state = state,
                                        subscription = subscription,
                                        compact = grid && subscription.id !in expandedIds,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (grid && row.first().id !in expandedIds) repeat(gridColumns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }

    }
}


private class SiteGroup(val id: Long, val name: String, val entries: List<VodSiteEntry>)

/** The groups of the 订阅 tab. 音源订阅 holds the MusicFree plugin subscriptions (see [Subscription.isAudio]). */
private enum class SubscriptionKind(val label: Int) {
    Vod(R.string.subscription_group_vod),
    Iptv(R.string.subscription_group_iptv),
    Audio(R.string.subscription_group_audio),
}

private fun Subscription.kind(): SubscriptionKind = when {
    isAudio -> SubscriptionKind.Audio
    VodConfigParser.looksLikeIptv(address) || (sites.isEmpty() && lives.isNotEmpty()) -> SubscriptionKind.Iptv
    else -> SubscriptionKind.Vod
}

private val SiteGroupHeaderHeight: Dp = 56.dp

/** Green: every runnable site works; red: none does; yellow: some work or are still being checked; grey: nothing runnable. */
private fun siteGroupColor(statuses: List<VodSiteStatus>): Color {
    val usable = statuses.filter { it != VodSiteStatus.Unsupported }
    val available = usable.count { it == VodSiteStatus.Available }
    return when {
        usable.isEmpty() -> Color(0xFF9E9E9E)
        available == usable.size -> Color(0xFF34C759)
        available == 0 && usable.none { it == VodSiteStatus.Pending } -> Color(0xFFFF3B30)
        else -> Color(0xFFFFCC33)
    }
}

/**
 * Header of one subscription's group in the 站点 tab: drag handle (long press, then drag to reorder), status dot,
 * name, site count, and a round button with a chevron. The whole row folds / unfolds the group.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteGroupHeader(
    name: String,
    count: Int,
    dot: Color,
    folded: Boolean,
    onToggle: () -> Unit,
    handle: Modifier,
    modifier: Modifier = Modifier,
    /** The 订阅 tab's type groups have a fixed order, so they show no drag handle. */
    showHandle: Boolean = true,
    /** Long press on the title row; null = none. The 站点 tab's groups open the subscription's edit dialog with it. */
    onLongClick: (() -> Unit)? = null,
) {
    val dotColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val haptic = LocalHapticFeedback.current
    val rotation by animateFloatAsState(if (folded) 0f else 90f, label = "siteGroupChevron")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(SiteGroupHeaderHeight)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLongClick?.let { action ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                },
                onClick = onToggle,
            )
            .padding(horizontal = PageHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showHandle) {
            Canvas(modifier = handle.size(40.dp)) {
                val radius = 2.dp.toPx()
                val gap = 7.dp.toPx()
                val cx = size.width / 2
                val cy = size.height / 2
                for (dx in listOf(-gap / 2, gap / 2)) for (dy in listOf(-gap, 0f, gap)) {
                    drawCircle(dotColor, radius, Offset(cx + dx, cy + dy))
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
        }
        Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(dot))
        Spacer(modifier = Modifier.width(10.dp))
        // Name and count take the free width, so the round button always sits at the far right.
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = count.toString(),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
            )
        }
        Box(
            modifier = Modifier.size(42.dp).clip(CircleShape).background(MiuixTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(14.dp).rotate(rotation)) {
                val stroke = 2.dp.toPx()
                val w = size.width
                val h = size.height
                drawLine(dotColor, Offset(w * 0.3f, h * 0.1f), Offset(w * 0.75f, h * 0.5f), stroke, StrokeCap.Round)
                drawLine(dotColor, Offset(w * 0.75f, h * 0.5f), Offset(w * 0.3f, h * 0.9f), stroke, StrokeCap.Round)
            }
        }
    }
}



/** "48 sites · 4 live lists", or that the subscription is loading / could not be read. */
@Composable
private fun subscriptionSummary(state: NetworkPageState, subscription: Subscription): String {
    val found = if (subscription.plugins.isNotEmpty()) {
        stringResource(R.string.subscription_summary_plugins, subscription.plugins.size)
    } else if (subscription.sites.isNotEmpty() || subscription.lives.isNotEmpty()) {
        stringResource(R.string.subscription_summary, subscription.sites.size, subscription.lives.size)
    } else {
        null
    }
    val issue = state.subscriptionIssues[subscription.id]?.let {
        stringResource(if (it == VodConfigException.Kind.Fetch) R.string.subscription_fetch_failed else R.string.subscription_parse_failed)
    }
    return when {
        subscription.id in state.loadingSubscriptions -> stringResource(R.string.subscription_loading)
        issue != null -> if (found != null) "$issue · $found" else issue
        found != null -> found
        else -> subscription.address.lines().first().take(120)
    }
}

/**
 * Type icon: OpenList and Emby show their own logo drawable (full colour, not tinted); the generic
 * protocols use Miuix symbols tinted with [tint].
 */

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

/**
 * Top-right mark of a 站点 card: a green dot when the site answers, red when it does not (unreachable,
 * invalid address, bad response, …), grey while it is being checked, and "暂不支持" for site types
 * this app cannot run (script sites).
 */
@Composable
private fun SubscriptionCard(
    state: NetworkPageState,
    subscription: Subscription,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val id = subscription.id
    SharedSubscriptionCard(
        subscription = subscription, compact = compact, modifier = modifier,
        description = subscriptionSummary(state, subscription),
        expanded = id in state.expandedSubscriptions,
        remote = VodConfigParser.isRemote(subscription.address),
        playlist = VodConfigParser.looksLikeIptv(subscription.address),
        loading = id in state.loadingSubscriptions,
        selecting = state.selectionMode, selected = id in state.selectedSubscriptionIds,
        onSelect = { state.toggleSubscriptionSelection(id) },
        onExpand = { state.toggleSubscriptionExpanded(id) },
        onEdit = { state.openSubscriptionEdit(subscription) },
        onUpdate = { state.loadSubscription(id, toastResult = true) },
        onEnabled = { state.setSubscriptionEnabled(id, it) },
        onSite = { site, on -> state.setSiteEnabled(id, site, on) },
        onLive = { live, on -> state.setLiveEnabled(id, live, on) },
        onPlugin = { plugin, on -> state.setPluginEnabled(id, plugin, on) },
    )
}

@Composable
private fun BoxScope.SiteStatusBadge(status: VodSiteStatus) {
    if (status == VodSiteStatus.Unsupported) {
        Text(
            text = stringResource(R.string.network_status_unsupported),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = MiuixTheme.textStyles.footnote1.fontSize,
            maxLines = 1,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 14.dp),
        )
        return
    }
    val description = when (status) {
        VodSiteStatus.Available -> stringResource(R.string.network_status_connected)
        VodSiteStatus.Unavailable -> stringResource(R.string.network_status_failed)
        else -> null
    }
    val color = when (status) {
        VodSiteStatus.Available -> Color(0xFF34C759)
        VodSiteStatus.Unavailable -> Color(0xFFFF3B30)
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 12.dp, end = 14.dp)
            .size(8.dp)
            .clip(CircleShape)
            .background(color)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
    )
}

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
