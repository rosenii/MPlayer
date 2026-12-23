package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.KeyValueStore
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.EmbyImage
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.Route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 订阅源 → 站点 / IPTV 的「聚合」: one rounded card per section whose background is a collage of the big covers of the
 * chosen site, a「选择站点」capsule in its corner, and the same capsule next to the back button on a site's home page.
 */
enum class AggregateKind(val prefKey: String) {
    Site("aggregate_site"),
    Iptv("aggregate_iptv"),
}

/** The site / IPTV list the aggregate card (and 聚合 as the app's Home) shows. Observable, so they follow. */
object AggregateSelection {
    private val keys = mutableStateMapOf<AggregateKind, String>()
    private val loaded = HashSet<AggregateKind>()

    fun get(store: KeyValueStore, kind: AggregateKind): String? {
        if (loaded.add(kind)) store.getString(kind.prefKey, null)?.let { keys[kind] = it }
        return keys[kind]
    }

    fun set(store: KeyValueStore, kind: AggregateKind, key: String) {
        loaded.add(kind)
        keys[kind] = key
        store.edit().putString(kind.prefKey, key).apply()
    }
}

/** The choice to show: the saved one while it still exists, otherwise the first of the first group. */
fun List<AggregateGroup>.resolve(savedKey: String?): AggregateChoice? {
    val all = flatMap { it.choices }
    return all.firstOrNull { it.key == savedKey } ?: all.firstOrNull()
}

/** The first big covers of a site's home page, with the provider that has to fetch them (pinned certificates, headers). */
class AggregateCover(val provider: EmbyBackend, val urls: List<String>, val fit: Boolean)

private val coverCache = HashMap<String, AggregateCover>()
private const val COVER_COUNT = 4
private const val COVER_TIMEOUT_MS = 30_000L

/** A VOD site's covers. The site's home lists its latest updates first and takes its big covers from them. */
suspend fun loadSiteCover(provider: EmbyBackend): AggregateCover? {
    val items = withTimeoutOrNull(COVER_TIMEOUT_MS) { provider.childrenPage("c:0", 1) }.orEmpty()
    val urls = items.mapNotNull { provider.imageUrl(it, EmbyImageType.Backdrop) ?: provider.imageUrl(it, EmbyImageType.Primary) }
        .distinct().take(COVER_COUNT)
    return urls.takeIf { it.isNotEmpty() }?.let { AggregateCover(provider, it, fit = false) }
}

/** An IPTV list's channel logos: small and mostly transparent, so shown whole on a tile instead of cropped. */
suspend fun loadLiveCover(provider: EmbyBackend): AggregateCover? {
    val home = withTimeoutOrNull(COVER_TIMEOUT_MS) { provider.home() } ?: return null
    val urls = home.featured.mapNotNull { provider.imageUrl(it, EmbyImageType.Backdrop) }.distinct().take(COVER_COUNT)
    return urls.takeIf { it.isNotEmpty() }?.let { AggregateCover(provider, it, fit = true) }
}

/** The covers under [key]; null while loading or when there are none. Kept for the session once found. */
@Composable
fun rememberAggregateCover(key: String?, load: suspend () -> AggregateCover?): State<AggregateCover?> =
    produceState<AggregateCover?>(initialValue = key?.let { coverCache[it] }, key) {
        if (key == null) {
            value = null
            return@produceState
        }
        coverCache[key]?.let { value = it; return@produceState }
        value = null
        val loaded = try {
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (loaded != null) coverCache[key] = loaded
        value = loaded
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
                    text = stringResource(Res.string.aggregate_title),
                    color = Color.White,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Text(
                    text = groupName ?: stringResource(Res.string.aggregate_none),
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            SelectSiteCapsule(
                label = if (noSubscription) stringResource(Res.string.aggregate_add_subscription) else siteName ?: stringResource(Res.string.aggregate_select_site),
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
