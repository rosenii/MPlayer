package com.rosenii.player.ui.pages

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
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodConfigException
import com.rosenii.player.network.VodConfigParser
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.VodLiveChecker
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.createRemoteProvider
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.sortedFor
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.PageList
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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

/** Icon of a source type: OpenList and Emby use their own logo drawable, the rest a Miuix symbol. */
@DrawableRes
private fun NetworkSourceType.iconRes(): Int? = when (this) {
    NetworkSourceType.OpenList -> R.drawable.ic_source_openlist
    NetworkSourceType.Emby -> R.drawable.ic_source_emby
    else -> null
}

private fun NetworkSourceType.symbol(): VariableSymbol? = when (this) {
    NetworkSourceType.WebDav -> MiuixIcons.Symbol.CloudFill
    NetworkSourceType.Smb -> MiuixIcons.Symbol.Computer
    NetworkSourceType.Ftp -> MiuixIcons.Symbol.Router
    else -> null
}

/** Result of the last connection check of a source; a source without an entry has not been checked yet. */
enum class SourceStatus { Connected, Failed }

/**
 * UI state for the Network destination. Sources are persisted by [NetworkSourceStore]; types that
 * have a remote provider (see [NetworkSourceType.isBrowsable]) can be opened and browsed.
 */
class NetworkPageState(
    val addAnchor: GlassPopupAnchor,
    val moreAnchor: GlassPopupAnchor,
    private val store: NetworkSourceStore,
    private val subscriptionStore: SubscriptionStore,
    private val scope: CoroutineScope,
    private val appContext: Context,
) {
    var sources by mutableStateOf(store.load())
        private set
    /** 0 = 网络源 (the configured servers), 1 = 订阅源 (subscriptions). */
    var tab by mutableIntStateOf(0)
    /** Under 订阅源: 0 = 站点, 1 = IPTV, 2 = 订阅 (where imported subscriptions live). */
    var subTab by mutableIntStateOf(SUBTAB_SITES)
    var subscriptions by mutableStateOf(subscriptionStore.load())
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

    var showSubscriptionDialog by mutableStateOf(false)
        private set
    /** Id of the subscription open in the dialog; null while adding a new one. */
    var editingSubscriptionId by mutableStateOf<Long?>(null)
        private set
    var subscriptionName by mutableStateOf("")
    var subscriptionAddress by mutableStateOf("")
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
    var configType by mutableStateOf<NetworkSourceType?>(null)
        private set
    var editingId by mutableStateOf<Long?>(null)
        private set
    var deletingSource by mutableStateOf<NetworkSource?>(null)
        private set
    var configName by mutableStateOf("")
    var configAddress by mutableStateOf("")
    var configUsername by mutableStateOf("")
    var configPassword by mutableStateOf("")
    /** Fingerprint of the server certificate trusted for the source being edited; "" when none. */
    var configCertSha256 by mutableStateOf("")
    var configRoot by mutableStateOf("/")
    var refreshing by mutableStateOf(false)
    var refreshGeneration by mutableIntStateOf(0)
        private set
    val statuses = mutableStateMapOf<Long, SourceStatus>()

    private var seenRevision = NetworkSourceStore.revision

    init {
        NetworkAuthRegistry.update(sources)
        // Once per cold start, in the background: check every site and IPTV list that was saved.
        SourceHealth.checkOnColdStart(appContext, subscriptions)
    }

    private fun commit(updated: List<NetworkSource>) {
        sources = updated
        store.save(updated)
        seenRevision = NetworkSourceStore.revision
        NetworkAuthRegistry.update(updated)
    }

    /** Picks up sources changed elsewhere, for example a certificate trusted from the remote browser. */
    fun syncWithStore() {
        val revision = NetworkSourceStore.revision
        if (revision == seenRevision) return
        seenRevision = revision
        sources = store.load()
        NetworkAuthRegistry.update(sources)
    }

    /** Checks every browsable source in parallel; each status dot appears as soon as its check finishes. */
    suspend fun checkConnections() {
        val current = sources
        statuses.keys.retainAll(current.map { it.id }.toSet())
        coroutineScope {
            current.forEach { source ->
                val provider = createRemoteProvider(source) ?: return@forEach
                launch {
                    val connected = try {
                        provider.checkConnection()
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                    statuses[source.id] = if (connected) SourceStatus.Connected else SourceStatus.Failed
                }
            }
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

    fun closeSubscriptionDialog() {
        showSubscriptionDialog = false
        editingSubscriptionId = null
        subscriptionName = ""
        subscriptionAddress = ""
    }

    /** Adds the subscription; a blank name falls back to the URL's host, or [jsonName] / [iptvName] for pasted content. */
    fun saveSubscription(jsonName: String, iptvName: String) {
        val address = subscriptionAddress.trim()
        if (address.isEmpty()) return
        val name = subscriptionName.trim().ifEmpty {
            when {
                VodConfigParser.looksLikeJson(address) -> jsonName
                VodConfigParser.looksLikeIptv(address) -> iptvName
                else -> address.substringAfter("://").substringBefore('/').substringBefore('?').ifBlank { address }
            }
        }
        val editing = editingSubscriptionId
        val id = editing ?: ((subscriptions.maxOfOrNull { it.id } ?: 0L) + 1L)
        // The sites and lives found earlier stay until the new address has been parsed successfully.
        val previous = subscriptions.firstOrNull { it.id == id }
        // Editing keeps the parsed sites / lists and every on / off switch.
        val entry = previous?.copy(name = name, address = address) ?: Subscription(id, name, address)
        subscriptions = if (editing != null) subscriptions.map { if (it.id == id) entry else it } else subscriptions + entry
        subscriptionStore.save(subscriptions)
        loadSubscription(id)
        // Imported subscriptions are listed under 订阅, so show them there.
        subTab = SUBTAB_SUBSCRIPTIONS
        closeSubscriptionDialog()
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
                updateSubscription(id) { it.copy(spider = config.spider, sites = config.sites, lives = config.lives) }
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
        updateSubscription(id) { it.copy(disabledSites = if (on) it.disabledSites - site.toggleId else it.disabledSites + site.toggleId) }
        SourceHealth.checkMissing(appContext, subscriptions)
    }

    fun setLiveEnabled(id: Long, live: VodLive, on: Boolean) {
        updateSubscription(id) { it.copy(disabledLives = if (on) it.disabledLives - live.toggleId else it.disabledLives + live.toggleId) }
        SourceHealth.checkMissing(appContext, subscriptions)
    }

    private fun updateSubscription(id: Long, transform: (Subscription) -> Subscription) {
        subscriptions = subscriptions.map { if (it.id == id) transform(it) else it }
        subscriptionStore.save(subscriptions)
    }

    /** Closes the edit dialog and asks the user to confirm deleting the subscription being edited. */
    fun requestDeleteSubscription() {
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
        if (!selectionMode) selectedIds = emptySet()
    }

    fun toggleSelection(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun openConfig(type: NetworkSourceType) {
        editingId = null
        configType = type
        configName = type.label
        configAddress = ""
        configUsername = ""
        configPassword = ""
        configCertSha256 = ""
        configRoot = "/"
        showAddMenu = false
    }

    fun openEdit(source: NetworkSource) {
        editingId = source.id
        configType = source.type
        configName = source.name
        configAddress = source.address
        configUsername = source.username
        configPassword = source.password
        configCertSha256 = source.trustedCertSha256
        configRoot = source.rootPath
        showAddMenu = false
        showMoreMenu = false
    }

    fun closeConfig() {
        editingId = null
        configType = null
        configName = ""
        configAddress = ""
        configUsername = ""
        configPassword = ""
        configCertSha256 = ""
        configRoot = "/"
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
        val type = configType ?: return
        if (configAddress.isBlank()) return
        val name = configName.ifBlank { type.label }
        val address = configAddress.trim()
        val username = configUsername.trim()
        val password = configPassword
        val certSha256 = configCertSha256
        val rootPath = "/" + configRoot.trim().trim('/')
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

@Composable
fun rememberNetworkPageState(): NetworkPageState {
    val context = LocalContext.current
    val addAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    val scope = rememberCoroutineScope()
    // The shell is taken out of the composition while pages are stacked two or more deep on top of it (a VOD
    // site's second-level page). Without saved tabs it came back on 网络源, so the 站点 card the VOD page
    // collapses into did not exist any more and the page just slid away.
    var savedTab by rememberSaveable { mutableIntStateOf(0) }
    var savedSubTab by rememberSaveable { mutableIntStateOf(SUBTAB_SITES) }
    val state = remember {
        NetworkPageState(addAnchor, moreAnchor, NetworkSourceStore(context), SubscriptionStore(context), scope, context.applicationContext)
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
    val revision = NetworkSourceStore.revision
    LaunchedEffect(revision) { state.syncWithStore() }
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
    // Source ids grow with each added source, so the id doubles as the "added" order.
    val shownSources = remember(state.sources, view) {
        state.sources.sortedFor(view, added = { it.id }, name = { it.name })
    }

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
    val shownLives = sortedLives.sortedBy { state.liveStatus(it).ordinal }
    // The top bar's sort menu orders the subscriptions too (ids grow with each add, so id = added order).
    val shownSubscriptions = remember(state.subscriptions, view) {
        state.subscriptions.sortedFor(view, added = { it.id }, name = { it.name })
    }

    PageList(listState, scrollBehavior, contentPadding) {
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
            if (state.subTab == 0) {
                // 站点: the `sites` of every subscription; repeated names get _1, _2, …
                if (shownSites.isEmpty()) {
                    item(key = "subscription-sites-empty") { SubscriptionEmptyCard() }
                } else {
                    subscriptionItems(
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
                    )
                }
            } else if (state.subTab == 1) {
                // IPTV: the `lives` of every subscription.
                if (shownLives.isEmpty()) {
                    item(key = "subscription-lives-empty") { SubscriptionEmptyCard() }
                } else {
                    subscriptionItems(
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
                // Same list / grid choice as everywhere else. In grid layout an expanded card takes a whole row
                // (its site rows need the width); the collapsed ones keep pairing up around it.
                val expandedIds = state.expandedSubscriptions
                val rows = if (layout == FileLayout.Grid) {
                    buildList<List<Subscription>> {
                        var pending: Subscription? = null
                        for (subscription in shownSubscriptions) {
                            if (subscription.id in expandedIds) {
                                pending?.let { add(listOf(it)) }
                                pending = null
                                add(listOf(subscription))
                            } else if (pending == null) {
                                pending = subscription
                            } else {
                                add(listOf(pending, subscription))
                                pending = null
                            }
                        }
                        pending?.let { add(listOf(it)) }
                    }
                } else {
                    shownSubscriptions.map { listOf(it) }
                }
                val grid = layout == FileLayout.Grid
                items(rows, key = { row -> "subscription-${row.joinToString("|") { it.id.toString() }}" }) { row ->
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
                        if (grid && row.size < 2 && row.first().id !in expandedIds) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            return@PageList
        }
        item(key = "network-title") { SmallTitle(text = stringResource(R.string.network_title)) }
        if (state.refreshing) {
            item(key = "network-refreshing") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                    BasicComponent(
                        title = stringResource(R.string.network_refreshing),
                        endActions = { InfiniteProgressIndicator() },
                    )
                }
            }
        }
        if (state.sources.isEmpty()) {
            item(key = "network-empty") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                    BasicComponent(
                        title = stringResource(R.string.network_empty),
                        summary = stringResource(R.string.network_empty_summary),
                    )
                }
            }
        } else if (layout == FileLayout.Grid) {
            items(
                items = shownSources.chunked(2),
                key = { chunk -> "network-${chunk.joinToString("|") { it.id.toString() }}" },
            ) { chunk ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chunk.forEach { source ->
                        NetworkGridCard(
                            source = source,
                            status = state.statuses[source.id],
                            selectionMode = state.selectionMode,
                            selected = source.id in state.selectedIds,
                            onClick = { openSource(source) },
                            onLongClick = { state.openEdit(source) },
                            onToggleSelection = { state.toggleSelection(source.id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (chunk.size < 2) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(shownSources, key = { it.id }) { source ->
                Card(
                    modifier = Modifier
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 8.dp)
                        .then(networkSourceModifier(source)),
                    onClick = { openSource(source) },
                    onLongPress = { state.openEdit(source) },
                ) {
                    NetworkSourceRow(
                        source = source,
                        status = state.statuses[source.id],
                        selectionMode = state.selectionMode,
                        selected = source.id in state.selectedIds,
                        onToggleSelection = { state.toggleSelection(source.id) },
                    )
                }
            }
        }
    }
}

/**
 * The cards of one 订阅源 section (站点 / IPTV / 订阅): one per row in list layout, two per row in grid
 * layout, following the same 网格 / 列表 choice as the 网络源 tab.
 */
private fun <T> LazyListScope.subscriptionItems(
    entries: List<T>,
    grid: Boolean,
    keyOf: (T) -> String,
    title: (T) -> String,
    summary: @Composable (T) -> String,
    onLongPress: ((T) -> Unit)? = null,
    onClick: ((T) -> Unit)? = null,
    sourceOf: @Composable (T) -> Modifier = { Modifier },
    /** Drawn over the card's top-right corner (a status dot or label). */
    overlay: @Composable BoxScope.(T) -> Unit = {},
    /** Space kept free at the end of a card's title for the [overlay] (grid cards). */
    titleReserve: @Composable (T) -> androidx.compose.ui.unit.Dp = { 0.dp },
    /** Same, for the list layout (where the [overlay] sits over the card's [BasicComponent]). */
    listTitleReserve: @Composable (T) -> androidx.compose.ui.unit.Dp = { 0.dp },
) {
    if (!grid) {
        items(entries, key = keyOf) { entry ->
            Card(
                modifier = Modifier
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(bottom = 8.dp)
                    .then(sourceOf(entry)),
                onClick = onClick?.let { { it(entry) } },
                onLongPress = onLongPress?.let { { it(entry) } },
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        modifier = Modifier.padding(end = listTitleReserve(entry)),
                        title = title(entry),
                        summary = summary(entry),
                    )
                    overlay(entry)
                }
            }
        }
        return
    }
    items(items = entries.chunked(2), key = { chunk -> chunk.joinToString("|", transform = keyOf) }) { chunk ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PageHorizontalPadding)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chunk.forEach { entry ->
                Card(
                    modifier = Modifier.weight(1f).then(sourceOf(entry)),
                    onClick = onClick?.let { { it(entry) } },
                    onLongPress = onLongPress?.let { { it(entry) } },
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(
                                text = title(entry),
                                color = MiuixTheme.colorScheme.onBackground,
                                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(end = titleReserve(entry)),
                            )
                            Text(
                                text = summary(entry),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        overlay(entry)
                    }
                }
            }
            if (chunk.size < 2) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SubscriptionEmptyCard() {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
        BasicComponent(
            title = stringResource(R.string.subscription_category_empty),
            summary = stringResource(R.string.subscription_category_empty_summary),
        )
    }
}

/** "48 sites · 4 live lists", or that the subscription is loading / could not be read. */
@Composable
private fun subscriptionSummary(state: NetworkPageState, subscription: Subscription): String {
    val found = if (subscription.sites.isNotEmpty() || subscription.lives.isNotEmpty()) {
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
@Composable
private fun SourceTypeIcon(
    type: NetworkSourceType,
    tint: Color,
    modifier: Modifier = Modifier,
    logoSize: androidx.compose.ui.unit.Dp = 28.dp,
) {
    val res = type.iconRes()
    val symbol = type.symbol()
    // WebDAV is always drawn in the theme's blue, like the full-colour OpenList and Emby logos.
    val iconTint = if (type == NetworkSourceType.WebDav) MiuixTheme.colorScheme.primary else tint
    if (res != null) {
        Image(
            painter = painterResource(res),
            contentDescription = null,
            modifier = modifier.size(logoSize),
        )
    } else if (symbol != null) {
        Icon(
            imageVector = symbol.toImageVector(),
            contentDescription = null,
            tint = iconTint,
            modifier = modifier,
        )
    }
}

/** Green when the last connection check succeeded, red when it failed. */
@Composable
private fun StatusDot(status: SourceStatus, modifier: Modifier = Modifier) {
    val connected = status == SourceStatus.Connected
    val description = stringResource(
        if (connected) R.string.network_status_connected else R.string.network_status_failed,
    )
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (connected) Color(0xFF34C759) else Color(0xFFFF3B30))
            .semantics { contentDescription = description },
    )
}

private fun siteFavorite(entry: VodSiteEntry): FavoriteItem =
    FavoriteItem(kind = FavoriteKind.VodSite, name = entry.name, target = entry.name)

private fun liveFavorite(entry: VodLiveEntry): FavoriteItem =
    FavoriteItem(kind = FavoriteKind.VodLive, name = entry.name, target = entry.live.url)

/**
 * Top-right mark of a 站点 card: a green dot when the site answers, red when it does not (unreachable,
 * invalid address, bad response, …), grey while it is being checked, and "暂不支持" for site types
 * this app cannot run (script sites).
 */
/** The refresh button in a subscription card's bottom-right corner; a spinner while that subscription loads. */
@Composable
private fun SubscriptionUpdateButton(loading: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled && !loading, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            InfiniteProgressIndicator(modifier = Modifier.size(20.dp))
        } else {
            Icon(
                imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                contentDescription = stringResource(R.string.subscription_update),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * One subscription. List / expanded: title top left, enable switch top right, update button bottom right.
 * Collapsed grid cell: type icon top left, update button and switch top right, title and summary below. Tapping the card
 * expands it downwards into its sites and IPTV lists, each with its own switch.
 */
@Composable
private fun SubscriptionCard(
    state: NetworkPageState,
    subscription: Subscription,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val expanded = subscription.id in state.expandedSubscriptions
    val enabled = subscription.enabled
    val remote = VodConfigParser.isRemote(subscription.address)
    val summary = subscriptionSummary(state, subscription).let {
        if (enabled) it else stringResource(R.string.subscription_disabled) + " · " + it
    }
    val titleColor = MiuixTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else 0.5f)
    Card(
        modifier = modifier,
        onClick = { state.toggleSubscriptionExpanded(subscription.id) },
        onLongPress = { state.openSubscriptionEdit(subscription) },
    ) {
        Column(modifier = Modifier.fillMaxWidth().animateContentSize()) {
            if (compact) {
                // Grid cell: type icon top left, update button and switch top right, title and summary below.
                val iptv = VodConfigParser.looksLikeIptv(subscription.address) ||
                    (subscription.sites.isEmpty() && subscription.lives.isNotEmpty())
                Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = (if (iptv) MiuixIcons.Symbol.Tv else MiuixIcons.Symbol.ShortVideo).toImageVector(),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (enabled) 1f else 0.5f),
                            modifier = Modifier.padding(start = 4.dp).size(28.dp),
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        if (remote) {
                            SubscriptionUpdateButton(
                                loading = subscription.id in state.loadingSubscriptions,
                                enabled = enabled,
                                onClick = { state.loadSubscription(subscription.id, toastResult = true) },
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { state.setSubscriptionEnabled(subscription.id, it) },
                        )
                    }
                    Spacer(modifier = Modifier.padding(top = 6.dp))
                    Text(
                        text = subscription.name,
                        color = titleColor,
                        fontSize = MiuixTheme.textStyles.headline1.fontSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = summary,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            } else {
            Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = if (remote && !expanded) 6.dp else 14.dp)) {
                // Title top left, enable switch top right (expanded: update button just left of the switch).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = subscription.name,
                        color = titleColor,
                        fontSize = MiuixTheme.textStyles.headline1.fontSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    if (remote && expanded) {
                        SubscriptionUpdateButton(
                            loading = subscription.id in state.loadingSubscriptions,
                            enabled = enabled,
                            onClick = { state.loadSubscription(subscription.id, toastResult = true) },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { state.setSubscriptionEnabled(subscription.id, it) },
                    )
                }
                Text(
                    text = summary,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 4.dp),
                )
                // Update button bottom right when collapsed (only subscriptions that have an address to download again).
                if (remote && !expanded) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        SubscriptionUpdateButton(
                            loading = subscription.id in state.loadingSubscriptions,
                            enabled = enabled,
                            onClick = { state.loadSubscription(subscription.id, toastResult = true) },
                        )
                    }
                }
            }
            }
            if (expanded) {
                if (subscription.sites.isEmpty() && subscription.lives.isEmpty()) {
                    Text(
                        text = stringResource(R.string.subscription_category_empty),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    )
                }
                if (subscription.sites.isNotEmpty()) {
                    SubscriptionSectionLabel(stringResource(R.string.network_subtab_sites))
                    subscription.sites.forEach { site ->
                        SubscriptionToggleRow(
                            title = site.name,
                            checked = site.toggleId !in subscription.disabledSites,
                            enabled = enabled,
                            onCheckedChange = { state.setSiteEnabled(subscription.id, site, it) },
                        )
                    }
                }
                if (subscription.lives.isNotEmpty()) {
                    SubscriptionSectionLabel(stringResource(R.string.network_subtab_iptv))
                    subscription.lives.forEach { live ->
                        SubscriptionToggleRow(
                            title = live.name,
                            checked = live.toggleId !in subscription.disabledLives,
                            enabled = enabled,
                            onCheckedChange = { state.setLiveEnabled(subscription.id, live, it) },
                        )
                    }
                }
                Spacer(modifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }
}

@Composable
private fun SubscriptionSectionLabel(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.footnote1.fontSize,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
    )
}

/** One site / IPTV row inside an expanded subscription: its name and an on / off switch. */
@Composable
private fun SubscriptionToggleRow(title: String, checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else 0.4f),
            fontSize = MiuixTheme.textStyles.body1.fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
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
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "vod-site-${entry.name}",
    )

/** Lets an IPTV card expand into its list page (and collapse back into the card), like a 站点 card. */
@Composable
private fun iptvListModifier(entry: VodLiveEntry): Modifier =
    Modifier.navTransitionSource(
        route = Route.Iptv(VodLiveChecker.key(entry)),
        cornerRadius = CardDefaults.CornerRadius,
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        sourceKey = "iptv-list-${VodLiveChecker.key(entry)}",
    )

@Composable
private fun networkSourceModifier(source: NetworkSource): Modifier =
    if (source.type.isBrowsable) {
        Modifier.navTransitionSource(
            route = Route.Remote(source.id),
            cornerRadius = CardDefaults.CornerRadius,
            containerColor = MiuixTheme.colorScheme.surfaceContainer,
            sourceKey = "network-source-${source.id}",
        )
    } else {
        Modifier
    }

@Composable
private fun NetworkSourceRow(
    source: NetworkSource,
    status: SourceStatus?,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelection: () -> Unit,
) {
    val showDot = !selectionMode && status != null && source.type.isBrowsable
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceTypeIcon(source.type, MiuixTheme.colorScheme.primary, Modifier.padding(end = 16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = if (showDot) 12.dp else 0.dp),
                )
                // A long address is cut off with an ellipsis instead of wrapping onto more lines.
                Text(
                    text = stringResource(R.string.network_summary, source.type.label, source.address),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selectionMode) {
                Checkbox(
                    state = if (selected) ToggleableState.On else ToggleableState.Off,
                    onClick = onToggleSelection,
                    modifier = Modifier.padding(start = 8.dp),
                )
            } else if (!source.type.isBrowsable) {
                Text(
                    text = stringResource(R.string.network_status_unsupported),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (showDot && status != null) {
            StatusDot(status, Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 14.dp))
        }
    }
}

@Composable
private fun NetworkGridCard(
    source: NetworkSource,
    status: SourceStatus?,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.then(networkSourceModifier(source)),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceTypeIcon(source.type, MiuixTheme.colorScheme.primary, Modifier.size(32.dp), logoSize = 32.dp)
                    Spacer(modifier = Modifier.weight(1f))
                    if (selectionMode) {
                        Checkbox(
                            state = if (selected) ToggleableState.On else ToggleableState.Off,
                            onClick = onToggleSelection,
                        )
                    } else if (!source.type.isBrowsable) {
                        Text(
                            text = stringResource(R.string.network_status_unsupported),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = source.name,
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    text = stringResource(R.string.network_summary, source.type.label, source.address),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!selectionMode && status != null && source.type.isBrowsable) {
                StatusDot(status, Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 14.dp))
            }
        }
    }
}

/** Menus and the configuration sheet for the Network destination. */
@Composable
fun BoxScope.NetworkPageOverlays(
    state: NetworkPageState,
    backdrop: Backdrop,
) {
    val addEntries = remember {
        listOf(
            DropdownEntry(
                NetworkSourceType.entries.map { type ->
                    DropdownItem(
                        text = type.label,
                        icon = { modifier ->
                            SourceTypeIcon(type, MiuixTheme.colorScheme.onSurface, modifier)
                        },
                        onClick = { state.openConfig(type) },
                    )
                },
            ),
        )
    }
    val selectLabel = stringResource(R.string.network_select)
    val refreshLabel = stringResource(R.string.network_refresh)
    val moreEntries = remember(state.selectionMode, selectLabel, refreshLabel) {
        listOf(
            DropdownEntry(
                listOf(
                    DropdownItem(
                        text = selectLabel,
                        selected = state.selectionMode,
                        onClick = {
                            state.toggleSelectionMode()
                            state.showMoreMenu = false
                        },
                    ),
                    DropdownItem(
                        text = refreshLabel,
                        onClick = { state.refresh() },
                    ),
                ),
            ),
        )
    }

    GlassIconDropdownMenu(
        show = state.showAddMenu,
        onDismissRequest = { state.showAddMenu = false },
        anchor = state.addAnchor,
        anchorContent = {
            Icon(
                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(26.dp),
            )
        },
        entries = addEntries,
        backdrop = backdrop,
        collapseOnSelection = true,
    )
    GlassIconDropdownMenu(
        show = state.showMoreMenu,
        onDismissRequest = { state.showMoreMenu = false },
        anchor = state.moreAnchor,
        anchorContent = {
            Icon(
                imageVector = MiuixIcons.Symbol.More.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(26.dp),
            )
        },
        entries = moreEntries,
        backdrop = backdrop,
        collapseOnSelection = true,
    )

    val type = state.configType
    val dialogTitle = when {
        type == null -> ""
        state.editingId != null -> stringResource(R.string.network_edit_title, type.label)
        else -> stringResource(R.string.network_add_title, type.label)
    }
    GlassDialog(
        show = type != null,
        onDismissRequest = { state.closeConfig() },
        backdrop = backdrop,
        title = dialogTitle,
        summary = when {
            type == null -> null
            !type.isBrowsable -> stringResource(R.string.network_demo_note)
            type == NetworkSourceType.OpenList -> stringResource(R.string.network_hint_openlist)
            type == NetworkSourceType.Smb -> stringResource(R.string.network_hint_smb)
            type == NetworkSourceType.Ftp -> stringResource(R.string.network_hint_ftp)
            type == NetworkSourceType.Emby -> stringResource(R.string.network_hint_emby)
            else -> null
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            NetworkTextField(
                label = stringResource(R.string.network_name),
                value = state.configName,
                onValueChange = { state.configName = it },
            )
            NetworkTextField(
                label = stringResource(R.string.network_address),
                value = state.configAddress,
                onValueChange = { state.configAddress = it },
                keyboardType = KeyboardType.Uri,
            )
            // Emby always starts at the user's libraries, so it has no filesystem root to configure.
            if (type?.isBrowsable == true && type != NetworkSourceType.Emby) {
                NetworkTextField(
                    label = stringResource(R.string.network_root),
                    value = state.configRoot,
                    onValueChange = { state.configRoot = it },
                    keyboardType = KeyboardType.Uri,
                )
            }
            NetworkTextField(
                label = stringResource(R.string.network_username),
                value = state.configUsername,
                onValueChange = { state.configUsername = it },
            )
            NetworkTextField(
                label = stringResource(R.string.network_password),
                value = state.configPassword,
                onValueChange = { state.configPassword = it },
                password = true,
            )
            if (state.configCertSha256.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Text(
                        text = stringResource(R.string.network_cert_trusted),
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                    )
                    Text(
                        text = CertFingerprint.pretty(state.configCertSha256).take(23) + "…",
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                    )
                    TextButton(
                        text = stringResource(R.string.network_cert_remove),
                        onClick = { state.configCertSha256 = "" },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.editingId != null) {
                    GlassDialogButton(
                        onClick = { state.requestDelete() },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Destructive,
                    ) {
                        Text(
                            text = stringResource(R.string.media_delete),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                } else {
                    GlassDialogButton(
                        onClick = { state.closeConfig() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
                GlassDialogButton(
                    onClick = { state.saveConfig() },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = state.configAddress.isNotBlank(),
                ) {
                    Text(
                        text = stringResource(R.string.network_save),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }

    val context = LocalContext.current
    val readFailed = stringResource(R.string.subscription_read_failed)
    val pickJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = readTextLimited(context, uri)
            if (text.isNullOrBlank()) {
                Toast.makeText(context, readFailed, Toast.LENGTH_SHORT).show()
            } else {
                state.subscriptionAddress = text.trim()
            }
        }
    }
    val jsonName = stringResource(R.string.subscription_json_name)
    val iptvName = stringResource(R.string.subscription_iptv_name)
    GlassDialog(
        show = state.showSubscriptionDialog,
        onDismissRequest = { state.closeSubscriptionDialog() },
        backdrop = backdrop,
        title = stringResource(
            if (state.editingSubscriptionId != null) R.string.subscription_edit_title else R.string.subscription_add_title,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            NetworkTextField(
                label = stringResource(R.string.network_name),
                value = state.subscriptionName,
                onValueChange = { state.subscriptionName = it },
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(R.string.subscription_name_hint))
            NetworkTextField(
                label = stringResource(R.string.subscription_address),
                value = state.subscriptionAddress,
                onValueChange = { state.subscriptionAddress = it },
                keyboardType = KeyboardType.Uri,
                singleLine = !state.subscriptionAddress.contains('\n'),
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(R.string.subscription_address_hint))
            GlassDialogButton(
                onClick = { pickJson.launch(arrayOf("application/json", "text/plain", "audio/x-mpegurl", "application/vnd.apple.mpegurl", "*/*")) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Text(
                    text = stringResource(
                        if (state.editingSubscriptionId != null) R.string.subscription_update_file else R.string.subscription_add_json,
                    ),
                    style = MiuixTheme.textStyles.button,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.editingSubscriptionId != null) {
                    GlassDialogButton(
                        onClick = { state.requestDeleteSubscription() },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Destructive,
                    ) {
                        Text(text = stringResource(R.string.media_delete), style = MiuixTheme.textStyles.button)
                    }
                } else {
                    GlassDialogButton(
                        onClick = { state.closeSubscriptionDialog() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                }
                GlassDialogButton(
                    onClick = { state.saveSubscription(jsonName, iptvName) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = state.subscriptionAddress.isNotBlank(),
                ) {
                    Text(
                        text = stringResource(
                            if (state.editingSubscriptionId != null) R.string.network_save else R.string.network_add,
                        ),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }

    val deletingSubscription = state.deletingSubscription
    GlassDialog(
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

    val deleting = state.deletingSource
    GlassDialog(
        show = deleting != null,
        onDismissRequest = { state.cancelDelete() },
        backdrop = backdrop,
        title = stringResource(R.string.network_delete_title),
        summary = stringResource(R.string.network_delete_summary, deleting?.name.orEmpty()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassDialogButton(
                onClick = { state.cancelDelete() },
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    style = MiuixTheme.textStyles.button,
                )
            }
            GlassDialogButton(
                onClick = { state.confirmDelete() },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(
                    text = stringResource(R.string.media_delete),
                    style = MiuixTheme.textStyles.button,
                )
            }
        }
    }
}

@Composable
private fun NetworkTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    singleLine: Boolean = true,
    bottomPadding: androidx.compose.ui.unit.Dp = 12.dp,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 6,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = bottomPadding),
    )
}

/** Small grey explanation under a dialog field. */
@Composable
private fun NetworkFieldHint(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.footnote1.fontSize,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 12.dp),
    )
}

/** Index of the 站点 tab under 订阅源 (the one shown when 订阅源 is opened). */
const val SUBTAB_SITES = 0

/** Index of the 订阅 tab under 订阅源. */
const val SUBTAB_SUBSCRIPTIONS = 2

private const val MAX_SUBSCRIPTION_BYTES = 2 * 1024 * 1024

/** Text of a picked file, at most 2 MB; null when it cannot be read or is larger than that. */
private fun readTextLimited(context: android.content.Context, uri: Uri): String? = runCatching {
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
