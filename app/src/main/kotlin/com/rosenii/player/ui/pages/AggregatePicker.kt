package com.rosenii.player.ui.pages

import android.content.Context
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.IptvProvider
import com.rosenii.player.network.SourceHealth
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodLiveChecker
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.ui.EmbyImage
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.Route
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 订阅源 → 站点 / IPTV 的「聚合」: one rounded card per section whose background is a collage of the big covers of the
 * chosen site, a「选择站点」capsule in its corner, and the same capsule next to the back button on a site's home page.
 */
enum class AggregateKind(val prefKey: String) {
    Site("aggregate_site"),
    Iptv("aggregate_iptv"),
}

/** One site (or IPTV list) in the picker: [key] is the site's unique name, or `name|url` of an IPTV list. */
@Immutable
class AggregateChoice(val key: String, val name: String)

/** The sites of one subscription, as a first-level entry of the picker menu. */
@Immutable
class AggregateGroup(val id: Long, val name: String, val choices: List<AggregateChoice>)

/** What a site's home page needs to offer the picker: the groups, the site it shows and what choosing one does. */
@Immutable
class SiteSwitcher(
    val groups: List<AggregateGroup>,
    val selectedKey: String?,
    val onSelect: (AggregateChoice) -> Unit,
)

/** The site / IPTV list the aggregate card shows. Kept in the settings preferences; observable, so the card follows. */
object AggregateSelection {
    private const val PREFS = "settings"
    private val keys = mutableStateMapOf<AggregateKind, String>()
    private var loaded = false

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        AggregateKind.entries.forEach { kind -> prefs.getString(kind.prefKey, null)?.let { keys[kind] = it } }
        loaded = true
    }

    fun get(context: Context, kind: AggregateKind): String? {
        ensureLoaded(context)
        return keys[kind]
    }

    fun set(context: Context, kind: AggregateKind, key: String) {
        ensureLoaded(context)
        keys[kind] = key
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(kind.prefKey, key).apply()
    }
}

/**
 * 订阅源 → 隐藏无效源, shared by the 订阅源 lists and the picker menus of the 聚合 cards: on, only sites / IPTV lists with a
 * green dot are listed; off, all of them. Kept in the Network page's view preferences; observable, so the menus follow.
 */
object HideInvalidSources {
    private const val PREFS = "network_subscription_view"
    private const val KEY = "hide_invalid"
    private val state = mutableStateOf(false)
    private var loaded = false

    fun get(context: Context): Boolean {
        if (!loaded) {
            state.value = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
            loaded = true
        }
        return state.value
    }

    fun set(context: Context, value: Boolean) {
        get(context)
        state.value = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}

private fun listed(status: VodSiteStatus, hideInvalid: Boolean): Boolean = !hideInvalid || status == VodSiteStatus.Available

private fun siteKeyOf(entry: VodSiteEntry): String =
    FavoriteItem(kind = FavoriteKind.VodSite, name = entry.name, target = entry.name).key

private fun liveKeyOf(entry: VodLiveEntry): String =
    FavoriteItem(kind = FavoriteKind.VodLive, name = entry.name, target = entry.live.url).key

/** The sites (only the valid ones with [hideInvalid]; never private ones) grouped by subscription, in the saved subscription order. */
fun siteAggregateGroups(subscriptions: List<Subscription>, privateKeys: Set<String>, hideInvalid: Boolean): List<AggregateGroup> {
    val bySubscription = VodAggregate.sites(subscriptions)
        .filter { siteKeyOf(it) !in privateKeys && listed(SourceHealth.siteStatus(it), hideInvalid) }
        .sortedWith(compareBy({ SourceHealth.siteStatus(it).ordinal }, { it.order }))
        .groupBy { it.subscriptionId }
    return subscriptions.mapNotNull { sub ->
        bySubscription[sub.id]?.let { list -> AggregateGroup(sub.id, sub.name, list.map { AggregateChoice(it.name, it.name) }) }
    }
}

/** Same for IPTV lists; a list is identified by [VodLiveChecker.key]. */
fun liveAggregateGroups(subscriptions: List<Subscription>, privateKeys: Set<String>, hideInvalid: Boolean): List<AggregateGroup> {
    val bySubscription = VodAggregate.lives(subscriptions)
        .filter { liveKeyOf(it) !in privateKeys && listed(SourceHealth.liveStatus(it), hideInvalid) }
        .sortedWith(compareBy({ SourceHealth.liveStatus(it).ordinal }, { it.order }))
        .groupBy { it.subscriptionId }
    return subscriptions.mapNotNull { sub ->
        bySubscription[sub.id]?.let { list ->
            AggregateGroup(sub.id, sub.name, list.map { AggregateChoice(VodLiveChecker.key(it), it.name) })
        }
    }
}

/** The choice to show: the saved one while it still exists, otherwise the first of the first group. */
fun List<AggregateGroup>.resolve(savedKey: String?): AggregateChoice? {
    val all = flatMap { it.choices }
    return all.firstOrNull { it.key == savedKey } ?: all.firstOrNull()
}

// ---- Covers --------------------------------------------------------------------------------------

/** The first big covers of a site's home page, with the provider that has to fetch them (pinned certificates, headers). */
class AggregateCover(val provider: EmbyBackend, val urls: List<String>, val fit: Boolean)

private object AggregateCovers {
    val cache = HashMap<String, AggregateCover>()
    const val COUNT = 4
    const val TIMEOUT_MS = 30_000L
}

private suspend fun loadSiteCover(context: Context, entry: VodSiteEntry): AggregateCover? {
    val provider = VodProvider(context, entry.site, entry.spider, VodLabels("", "", "", ""))
    // The site's home lists its latest updates first and takes its big covers from them: the same first page.
    val items = withTimeoutOrNull(AggregateCovers.TIMEOUT_MS) { provider.childrenPage("c:0", 1) }.orEmpty()
    val urls = items.mapNotNull { provider.imageUrl(it, EmbyImageType.Backdrop) ?: provider.imageUrl(it, EmbyImageType.Primary) }
        .distinct().take(AggregateCovers.COUNT)
    return urls.takeIf { it.isNotEmpty() }?.let { AggregateCover(provider, it, fit = false) }
}

private suspend fun loadLiveCover(entry: VodLiveEntry, ungrouped: String): AggregateCover? {
    val provider = IptvProvider(entry.live, ungrouped)
    val home = withTimeoutOrNull(AggregateCovers.TIMEOUT_MS) { provider.home() } ?: return null
    val urls = home.featured.mapNotNull { provider.imageUrl(it, EmbyImageType.Backdrop) }
        .distinct().take(AggregateCovers.COUNT)
    // Channel logos are small and mostly transparent: shown whole on a tile instead of cropped.
    return urls.takeIf { it.isNotEmpty() }?.let { AggregateCover(provider, it, fit = true) }
}

/** The covers of [entry]; null while loading or when the site lists none. Kept for the session once found. */
@Composable
fun rememberSiteCover(entry: VodSiteEntry?): State<AggregateCover?> {
    val context = LocalContext.current
    val key = entry?.let { "site|${it.name}|${it.site.raw.hashCode()}" }
    return produceState<AggregateCover?>(initialValue = key?.let { AggregateCovers.cache[it] }, key) {
        if (entry == null || key == null) {
            value = null
            return@produceState
        }
        AggregateCovers.cache[key]?.let { value = it; return@produceState }
        value = null
        val loaded = try {
            withContext(Dispatchers.IO) { loadSiteCover(context.applicationContext, entry) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (loaded != null) AggregateCovers.cache[key] = loaded
        value = loaded
    }
}

@Composable
fun rememberLiveCover(entry: VodLiveEntry?): State<AggregateCover?> {
    val ungrouped = stringResource(R.string.iptv_ungrouped)
    val key = entry?.let { "live|${VodLiveChecker.key(it)}" }
    return produceState<AggregateCover?>(initialValue = key?.let { AggregateCovers.cache[it] }, key) {
        if (entry == null || key == null) {
            value = null
            return@produceState
        }
        AggregateCovers.cache[key]?.let { value = it; return@produceState }
        value = null
        val loaded = try {
            withContext(Dispatchers.IO) { loadLiveCover(entry, ungrouped) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (loaded != null) AggregateCovers.cache[key] = loaded
        value = loaded
    }
}

// ---- Card ----------------------------------------------------------------------------------------

/** Two list rows tall: a list card (title + summary) is about 73 dp, and the cards are 8 dp apart. */
private val AggregateCardHeight = 154.dp

/** Tilt and vertical shift of each of the four covers; together they fan out like spread photos. */
private val CoverTilts = floatArrayOf(-7f, 4f, -3f, 6f)
private val CoverShifts = floatArrayOf(-0.10f, 0.04f, -0.04f, 0.08f)

/**
 * The「聚合」card: a collage of the chosen site's first covers as the background, its name over a scrim on the left
 * and the「选择站点」capsule at the bottom right. Tapping the card opens the site; the capsule opens the picker.
 */
@Composable
fun AggregateCard(
    siteName: String?,
    /** The subscription the chosen site belongs to; shown under the title at the top left. */
    groupName: String?,
    cover: AggregateCover?,
    onClick: () -> Unit,
    onPick: () -> Unit,
    anchor: GlassPopupAnchor,
    modifier: Modifier = Modifier,
    /** No subscription at all: the capsule reads「添加订阅」and opens the add dialog ([onAddSubscription]). */
    noSubscription: Boolean = false,
    onAddSubscription: () -> Unit = {},
    /**
     * The page the card opens (the site's / IPTV list's home): it expands out of the card in one continuous motion
     * (一镜到底) and folds back into it. Null (nothing chosen) = no transition.
     */
    sourceRoute: Route? = null,
    sourceKey: String? = null,
) {
    val shape = RoundedCornerShape(CardDefaults.CornerRadius)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp)
            .height(AggregateCardHeight)
            .then(
                if (sourceRoute != null) {
                    Modifier.navTransitionSource(
                        route = sourceRoute,
                        cornerRadius = CardDefaults.CornerRadius,
                        // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
                        shape = shape,
                        containerColor = MiuixTheme.colorScheme.surfaceContainer,
                        sourceKey = sourceKey,
                    )
                } else {
                    Modifier
                },
            ),
        onClick = onClick,
    ) {
        // The capsule is glass: it samples the collage and scrims below it.
        val backdrop = rememberLayerBackdrop()
        Box(modifier = Modifier.fillMaxSize().clip(shape)) {
            val primary = MiuixTheme.colorScheme.primary
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.linearGradient(listOf(primary.copy(alpha = 0.55f), primary.copy(alpha = 0.18f))),
                    ),
                )
                if (cover != null) CoverCollage(cover)
                // A scrim keeps the white text readable over any cover: dark on the left and at the bottom.
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.12f))),
                    ),
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.38f))),
                    ),
                )
            }
            Column(modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp).fillMaxWidth(0.62f)) {
                Text(
                    text = stringResource(R.string.aggregate_title),
                    color = Color.White,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Text(
                    text = groupName ?: stringResource(R.string.aggregate_none),
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            SelectSiteCapsule(
                label = if (noSubscription) stringResource(R.string.aggregate_add_subscription) else siteName ?: stringResource(R.string.aggregate_select_site),
                onClick = if (noSubscription) onAddSubscription else onPick,
                anchor = anchor,
                backdrop = backdrop,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp),
            )
        }
    }
}

/** The covers laid out like spread photos: slightly tilted, staggered and overlapping across the whole card. */
@Composable
private fun CoverCollage(cover: AggregateCover) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val tileH = maxHeight * 1.16f
        val tileW = tileH * 0.62f
        val count = cover.urls.size
        val step: Dp = if (count > 1) (maxWidth - tileW * 0.9f) / (count - 1) else 0.dp
        val first = if (count > 1) -tileW * 0.05f else (maxWidth - tileW) / 2
        cover.urls.forEachIndexed { index, url ->
            val tile = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .offset(x = first + step * index, y = maxHeight * CoverShifts[index % CoverShifts.size])
                    .size(tileW, tileH)
                    .graphicsLayer { rotationZ = CoverTilts[index % CoverTilts.size] }
                    .shadow(6.dp, tile)
                    .clip(tile)
                    .background(Color.White.copy(alpha = if (cover.fit) 0.9f else 0.12f)),
            ) {
                EmbyImage(
                    provider = cover.provider,
                    url = url,
                    modifier = Modifier.fillMaxSize().padding(if (cover.fit) 10.dp else 0.dp),
                    cornerRadius = 0.dp,
                    contentScale = if (cover.fit) ContentScale.Fit else ContentScale.Crop,
                    transparentBackground = true,
                )
            }
        }
    }
}

/** The「选择站点」capsule in the card's bottom-right corner; it is the anchor the picker menu unfolds from. */
@Composable
fun SelectSiteCapsule(
    label: String,
    onClick: () -> Unit,
    anchor: GlassPopupAnchor,
    modifier: Modifier = Modifier,
    /** What the glass samples: the card's collage. */
    backdrop: Backdrop? = null,
) {
    // Always the dark glass: the capsule sits on the card's dark scrim, whatever the app theme is.
    val style = remember { AppGlass.style(true) }
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop,
        style = style,
        size = 32.dp,
        modifier = modifier
            .width((label.length * 14 + 28).dp.coerceIn(88.dp, 160.dp))
            .height(32.dp)
            .glassPopupAnchor(anchor, cornerRadius = 16.dp, floating = true),
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape((32.dp) / 2),
        ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp).glassPopupAnchorContent(anchor),
        )
    }
}

/** The same capsule as a glass button, for the top bar of a site's home page (right of the back button). */
@Composable
fun SelectSiteTopBarButton(label: String, onClick: () -> Unit, anchor: GlassPopupAnchor, modifier: Modifier = Modifier) {
    val size = GlassTopAppBarDefaults.ButtonSize
    GlassIconButton(
        onClick = onClick,
        modifier = modifier
            .width((label.length * 14 + 32).dp.coerceIn(size + 24.dp, 168.dp))
            .height(size)
            .glassPopupAnchor(anchor, cornerRadius = size / 2, floating = true),
    ) {
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp).glassPopupAnchorContent(anchor),
        )
    }
}

// ---- Menu ----------------------------------------------------------------------------------------

/** Groups shown at first, and added by each「点击加载更多」. */
private const val GROUP_PAGE = 30

/**
 * The picker menu: the first 30 subscriptions as rows, the last row「点击加载更多」adds the next 30; a subscription opens a
 * second-level menu with its sites. Must sit in the same root box as the capsule that anchors it.
 */
@Composable
fun BoxScope.AggregateMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    backdrop: Backdrop,
    groups: List<AggregateGroup>,
    selectedKey: String?,
    onSelect: (AggregateChoice) -> Unit,
    /** The text of the capsule the menu unfolds from: the chosen site's name. */
    label: String? = null,
) {
    var limit by remember { mutableIntStateOf(GROUP_PAGE) }
    LaunchedEffect(show) { if (!show) limit = GROUP_PAGE }
    // The rows are remembered, so they must call the latest callbacks rather than the ones of the first composition.
    val dismiss by rememberUpdatedState(onDismissRequest)
    val select by rememberUpdatedState(onSelect)
    val moreLabel = stringResource(R.string.aggregate_load_more)
    val anchorLabel = label ?: stringResource(R.string.aggregate_select_site)
    val entries = remember(groups, selectedKey, limit, moreLabel) {
        val rows = buildList {
            groups.filter { it.choices.isNotEmpty() }.take(limit).forEach { group ->
                add(
                    DropdownItem(
                        text = group.name,
                        summary = group.choices.size.toString(),
                        selected = group.choices.any { it.key == selectedKey },
                        children = group.choices.map { choice ->
                            DropdownItem(
                                text = choice.name,
                                selected = choice.key == selectedKey,
                                onClick = {
                                    dismiss()
                                    select(choice)
                                },
                            )
                        },
                    ),
                )
            }
            if (groups.count { it.choices.isNotEmpty() } > limit) {
                // Stays open (collapseOnSelection is off): the menu just grows by the next page.
                add(DropdownItem(text = moreLabel, onClick = { limit += GROUP_PAGE }))
            }
        }
        listOf(DropdownEntry(rows))
    }
    GlassIconDropdownMenu(
        visuals = AppGlass.popupVisuals(),
        show = show,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        anchorContent = {
            Text(text = anchorLabel, color = MiuixTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        },
        entries = entries,
        backdrop = backdrop,
        collapseOnSelection = false,
    )
}
