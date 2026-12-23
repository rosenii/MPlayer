package com.rosenii.player.ui.pages

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.rosenii.player.network.*
import com.rosenii.player.resources.*
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.sortedFor
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * What the 订阅源 list shows and what can be done with it. Each platform supplies its own health checks,
 * selection keys and dialogs.
 */
interface SubscriptionListState {
    /** 0 = 站点, 1 = IPTV, 2 = 订阅. */
    val subTab: Int
    val entries: List<Subscription>
    val loads: SubscriptionLoads<VodConfigException.Kind>
    val selectionMode: Boolean
    val groupSites: Boolean
    fun isSiteGroupOpen(id: Long): Boolean
    fun toggleSiteGroup(id: Long)
    /** Moves subscription [id] to where [targetId] is in the saved order, which is the 站点 tab's group order. */
    fun moveSubscription(id: Long, targetId: Long)
    /** The 订阅 tab's type groups, by ordinal. */
    fun isKindFolded(ordinal: Int): Boolean
    fun toggleSubscriptionKind(ordinal: Int)
    val expandedSubscriptions: Set<Long>
    fun toggleSubscriptionExpanded(id: Long)

    /** Null: not checked and not being checked, so no mark. */
    fun siteStatus(entry: VodSiteEntry): VodSiteStatus?
    fun liveStatus(entry: VodLiveEntry): VodSiteStatus?

    fun isSiteSelected(entry: VodSiteEntry): Boolean
    fun toggleSiteSelection(entry: VodSiteEntry)
    fun isLiveSelected(entry: VodLiveEntry): Boolean
    fun toggleLiveSelection(entry: VodLiveEntry)
    fun isSubscriptionSelected(id: Long): Boolean
    fun toggleSubscriptionSelection(id: Long)

    fun openSubscriptionAdd()
    fun openSubscriptionEdit(subscription: Subscription)
    fun updateSubscription(id: Long)
    fun setSubscriptionEnabled(id: Long, on: Boolean)
    fun setSiteEnabled(id: Long, site: VodSite, on: Boolean)
    fun setLiveEnabled(id: Long, live: VodLive, on: Boolean)
    fun setPluginEnabled(id: Long, plugin: MusicPlugin, on: Boolean)
}

/** The 站点 tab's group being dragged to a new place. */
class SiteGroupDrag internal constructor(
    private val state: SubscriptionListState,
    private val listState: LazyListState,
    private val haptic: HapticFeedback,
    internal val pitchPx: Float,
) {
    var dragging by mutableStateOf<Long?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
    internal var startTop: Int? = null
    /** The groups on screen, in order. */
    internal var ids: List<Long> = emptyList()

    fun handle(id: Long): Modifier = Modifier.pointerInput(this, id) {
        detectDragGesturesAfterLongPress(
            onDragStart = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                startTop = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "site-group-$id" }?.offset
                dragging = id
                offset = 0f
            },
            onDragEnd = ::stop,
            onDragCancel = ::stop,
        ) { change, amount ->
            change.consume()
            offset += amount.y
            val from = ids.indexOf(id)
            if (from >= 0) {
                if (offset > pitchPx / 2 && from < ids.size - 1) {
                    state.moveSubscription(id, ids[from + 1])
                    offset -= pitchPx
                } else if (offset < -pitchPx / 2 && from > 0) {
                    state.moveSubscription(id, ids[from - 1])
                    offset += pitchPx
                }
            }
        }
    }

    private fun stop() {
        dragging = null
        offset = 0f
    }
}

@Composable
fun rememberSiteGroupDrag(state: SubscriptionListState, listState: LazyListState): SiteGroupDrag {
    val haptic = LocalHapticFeedback.current
    val pitch = with(LocalDensity.current) { SiteGroupHeaderHeight.toPx() }
    val drag = remember(state, listState, haptic, pitch) { SiteGroupDrag(state, listState, haptic, pitch) }
    // Folding every group at drag start moves the dragged header; shift the drag so it stays under the finger.
    LaunchedEffect(drag, drag.dragging) {
        val id = drag.dragging ?: return@LaunchedEffect
        val before = drag.startTop ?: return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val after = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "site-group-$id" }?.offset
        if (after != null) drag.offset += (before - after).toFloat()
    }
    return drag
}

/**
 * The cards of 订阅源 → 站点 / IPTV / 订阅. [sites] and [lives] are the cards to show, already filtered and
 * ordered by the platform.
 */
fun LazyListScope.subscriptionList(
    state: SubscriptionListState,
    drag: SiteGroupDrag,
    sites: List<VodSiteEntry>,
    lives: List<VodLiveEntry>,
    view: PageView,
    grid: Boolean,
    columns: Int,
    onOpenSite: (VodSiteEntry) -> Unit,
    onOpenLive: (VodLiveEntry) -> Unit,
    onLongPressSite: (VodSiteEntry) -> Unit,
    onLongPressLive: (VodLiveEntry) -> Unit,
    siteModifier: @Composable (VodSiteEntry) -> Modifier = { Modifier },
    liveModifier: @Composable (VodLiveEntry) -> Modifier = { Modifier },
) {
    fun siteItems(entries: List<VodSiteEntry>) = subscriptionItems(
        columns = columns,
        entries = entries,
        grid = grid,
        keyOf = { "site-${it.order}" },
        title = { it.name },
        summary = { it.source },
        onClick = onOpenSite,
        onLongPress = onLongPressSite,
        sourceOf = siteModifier,
        overlay = { entry -> state.siteStatus(entry)?.let { SiteStatusBadge(it) } },
        titleReserve = { if (state.siteStatus(it) == VodSiteStatus.Unsupported) 60.dp else 14.dp },
        selectionMode = state.selectionMode,
        isSelected = state::isSiteSelected,
        onToggle = state::toggleSiteSelection,
    )
    if (state.subTab == 0) {
        // 站点: the `sites` of every subscription; repeated names get _1, _2, …
        if (sites.isEmpty()) {
            item(key = "subscription-sites-empty") { SubscriptionEmptyCard() }
        } else if (!state.groupSites) {
            siteItems(sites)
        } else {
            // Grouped by subscription, in the saved subscription order (long-press the handle to reorder).
            val bySubscription = sites.groupBy { it.subscriptionId }
            val groups = state.entries.mapNotNull { sub -> bySubscription[sub.id]?.let { sub to it } }
            drag.ids = groups.map { it.first.id }
            groups.forEach { (subscription, members) ->
                val sid = subscription.id
                // While a group is being dragged every group is folded, so all headers have the same height.
                val folded = drag.dragging != null || !state.isSiteGroupOpen(sid)
                item(key = "site-group-$sid") {
                    val dragging = drag.dragging == sid
                    SiteGroupHeader(
                        name = subscription.name,
                        count = members.size,
                        dot = siteGroupColor(members.map { state.siteStatus(it) }),
                        folded = folded,
                        onToggle = { state.toggleSiteGroup(sid) },
                        onLongClick = {
                            state.entries.firstOrNull { it.id == sid }?.let { state.openSubscriptionEdit(it) }
                        },
                        handle = drag.handle(sid),
                        modifier = Modifier
                            .then(if (dragging) Modifier else Modifier.animateItem())
                            .zIndex(if (dragging) 1f else 0f)
                            .graphicsLayer { translationY = if (dragging) drag.offset else 0f },
                    )
                }
                if (!folded) siteItems(members)
            }
        }
    } else if (state.subTab == 1) {
        // IPTV: the `lives` of every subscription.
        if (lives.isEmpty()) {
            item(key = "subscription-lives-empty") { SubscriptionEmptyCard() }
        } else {
            subscriptionItems(
                columns = columns,
                entries = lives,
                grid = grid,
                keyOf = { "live-${it.order}" },
                title = { it.name },
                summary = { it.source },
                onClick = onOpenLive,
                onLongPress = onLongPressLive,
                sourceOf = liveModifier,
                overlay = { entry -> state.liveStatus(entry)?.let { SiteStatusBadge(it) } },
                titleReserve = { if (state.liveStatus(it) == VodSiteStatus.Unsupported) 60.dp else 14.dp },
                selectionMode = state.selectionMode,
                isSelected = state::isLiveSelected,
                onToggle = state::toggleLiveSelection,
            )
        }
    } else if (state.entries.isEmpty()) {
        item(key = "subscription-empty") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                BasicComponent(
                    title = stringResource(Res.string.subscription_empty),
                    summary = stringResource(Res.string.subscription_empty_summary),
                    onClick = state::openSubscriptionAdd,
                )
            }
        }
    } else {
        // Grouped by type (VOD / IPTV / 音源), folded the same way as the 站点 tab's groups.
        // In grid layout an expanded card takes a whole row (its site rows need the width); the collapsed ones
        // keep pairing up around it.
        val expandedIds = state.expandedSubscriptions
        // The top bar's sort menu orders the subscriptions too (ids grow with each add, so id = added order).
        val byKind = state.entries.sortedFor(view, added = { it.id }, name = { it.name }).groupBy { it.kind() }
        SubscriptionKind.entries.forEach { kind ->
            val list = byKind[kind].orEmpty()
            val folded = state.isKindFolded(kind.ordinal)
            item(key = "subscription-kind-${kind.name}") {
                SiteGroupHeader(
                    name = stringResource(kind.label),
                    count = list.size,
                    dot = when (kind) {
                        SubscriptionKind.Vod -> siteGroupColor(VodAggregate.sites(list).map { state.siteStatus(it) })
                        SubscriptionKind.Iptv -> siteGroupColor(VodAggregate.lives(list).map { state.liveStatus(it) })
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
                items(subscriptionRows(list, grid, expandedIds, columns), key = { row -> "subscription-${row.joinToString("|") { it.id.toString() }}" }) { row ->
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
                        if (grid && row.first().id !in expandedIds) repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** The groups of the 订阅 tab. 音源订阅 holds the MusicFree plugin subscriptions (see [Subscription.isAudio]). */
private enum class SubscriptionKind(val label: StringResource) {
    Vod(Res.string.subscription_group_vod),
    Iptv(Res.string.subscription_group_iptv),
    Audio(Res.string.subscription_group_audio),
}

private fun Subscription.kind(): SubscriptionKind = when {
    isAudio -> SubscriptionKind.Audio
    SubscriptionContent.playlist(address) || (sites.isEmpty() && lives.isNotEmpty()) -> SubscriptionKind.Iptv
    else -> SubscriptionKind.Vod
}

@Composable
private fun SubscriptionCard(
    state: SubscriptionListState,
    subscription: Subscription,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val id = subscription.id
    SharedSubscriptionCard(
        subscription = subscription, compact = compact, modifier = modifier,
        description = subscriptionSummary(state, subscription),
        expanded = id in state.expandedSubscriptions,
        remote = SubscriptionContent.remote(subscription.address.trim()),
        playlist = SubscriptionContent.playlist(subscription.address),
        loading = state.loads.isLoading(id),
        selecting = state.selectionMode, selected = state.isSubscriptionSelected(id),
        onSelect = { state.toggleSubscriptionSelection(id) },
        onExpand = { state.toggleSubscriptionExpanded(id) },
        onEdit = { state.openSubscriptionEdit(subscription) },
        onUpdate = { state.updateSubscription(id) },
        onEnabled = { state.setSubscriptionEnabled(id, it) },
        onSite = { site, on -> state.setSiteEnabled(id, site, on) },
        onLive = { live, on -> state.setLiveEnabled(id, live, on) },
        onPlugin = { plugin, on -> state.setPluginEnabled(id, plugin, on) },
    )
}

/** "48 sites · 4 live lists", or that the subscription is loading / could not be read. */
@Composable
private fun subscriptionSummary(state: SubscriptionListState, subscription: Subscription): String {
    val found = if (subscription.plugins.isNotEmpty()) {
        stringResource(Res.string.subscription_summary_plugins, subscription.plugins.size)
    } else if (subscription.sites.isNotEmpty() || subscription.lives.isNotEmpty()) {
        stringResource(Res.string.subscription_summary, subscription.sites.size, subscription.lives.size)
    } else {
        null
    }
    val issue = state.loads.failure(subscription.id)?.let {
        stringResource(if (it == VodConfigException.Kind.Fetch) Res.string.subscription_fetch_failed else Res.string.subscription_parse_failed)
    }
    return when {
        state.loads.isLoading(subscription.id) -> stringResource(Res.string.subscription_loading)
        issue != null -> if (found != null) "$issue · $found" else issue
        found != null -> found
        else -> subscription.address.lines().first().take(120)
    }
}

private val SiteGroupHeaderHeight: Dp = 56.dp

/** Green: every runnable site works; red: none does; yellow: some work or are still being checked; grey: nothing runnable. */
private fun siteGroupColor(statuses: List<VodSiteStatus?>): Color {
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

@Composable
fun SubscriptionOverlays(state: SubscriptionController, backdrop: Backdrop, scope: CoroutineScope,
                         pick: ((String?) -> Unit) -> Unit) {
    SubscriptionEditor(state, backdrop, pickFile = {
        pick { text ->
            state.fileError = text.isNullOrBlank()
            if (!text.isNullOrBlank()) state.subscriptionAddress = text
        }
    }, save = { json, iptv, music -> state.save(scope, json, iptv, music) }, readFailed = state.fileError)
    DeleteSourceDialog(state.pendingDelete?.name, backdrop, { state.pendingDelete = null }, subscription = true, confirm = state::delete)
}

@Composable
fun SubscriptionEmptyCard() {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
        BasicComponent(
            title = stringResource(Res.string.subscription_category_empty),
            summary = stringResource(Res.string.subscription_category_empty_summary),
        )
    }
}

/**
 * Top-right mark of a 站点 / IPTV card: a green dot when it answers, red when it does not, grey while it is being
 * checked, and "暂不支持" for site types this app cannot run (script sites).
 */
@Composable
private fun BoxScope.SiteStatusBadge(status: VodSiteStatus) {
    if (status == VodSiteStatus.Unsupported) {
        Text(
            text = stringResource(Res.string.network_status_unsupported),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = MiuixTheme.textStyles.footnote1.fontSize,
            maxLines = 1,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 14.dp),
        )
        return
    }
    val description = when (status) {
        VodSiteStatus.Available -> stringResource(Res.string.network_status_connected)
        VodSiteStatus.Unavailable -> stringResource(Res.string.network_status_failed)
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
