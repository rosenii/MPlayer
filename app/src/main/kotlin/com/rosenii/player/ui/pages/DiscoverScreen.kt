package com.rosenii.player.ui.pages

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.NetworkInfoCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import com.rosenii.player.ui.CoverUrlImage
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class DiscoverArtist(val name: String, val songCount: Int, val coverUrl: String? = null)

data class DiscoverVideo(val title: String, val author: String, val coverUrl: String? = null)

// Not connected yet: popular artists, and music videos (to come from VOD sites).
private val PlaceholderArtists = List(8) { DiscoverArtist("歌手 ${it + 1}", 3) }
private val PlaceholderVideos = List(12) { DiscoverVideo("音乐视频标题 ${it + 1}", "频道名称") }

/** One row's data. [Unsupported] rows are hidden: the plugin has no such method. */
private sealed interface SheetRow {
    data object Loading : SheetRow
    data object Unsupported : SheetRow
    data class Failed(val message: String) : SheetRow
    data class Done(val sheets: List<PluginSheet>) : SheetRow
}

/** Kept while the app runs, so coming back to the page does not ask the plugin again. */
object DiscoverCache {
    var sourceKey: String? = null
    internal val topLists = HashMap<String, List<PluginSheet>>()
    internal val sheets = HashMap<String, List<PluginSheet>>()
    private val openedSheets = HashMap<String, PluginSheet>()

    fun open(sheet: PluginSheet) {
        openedSheets["${sheet.source.key}|${sheet.isTopList}|${sheet.id}"] = sheet
    }

    fun opened(sourceKey: String, topList: Boolean, id: String): PluginSheet? = openedSheets["$sourceKey|$topList|$id"]
}

private suspend fun loadRow(
    source: AudioSource,
    cache: HashMap<String, List<PluginSheet>>,
    load: suspend (AudioSource) -> List<PluginSheet>?,
): SheetRow {
    cache[source.key]?.let { return SheetRow.Done(it) }
    return try {
        val sheets = load(source)
        if (sheets == null) {
            SheetRow.Unsupported
        } else {
            if (sheets.isNotEmpty()) cache[source.key] = sheets
            SheetRow.Done(sheets)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SheetRow.Failed(e.message.orEmpty())
    }
}

private val SheetRow.hasData: Boolean get() = this is SheetRow.Done && sheets.isNotEmpty()

/** "发现": charts and recommended playlists of a music source, plus the artist and music video rows. */
@Composable
fun DiscoverScreen(
    onBack: () -> Unit,
    onOpenList: (PluginSheet) -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    // Card sizes follow the screen width, capped so landscape and tablets don't get giant cards.
    val base = minOf(LocalConfiguration.current.screenWidthDp, 480).dp
    val context = LocalContext.current
    val comingSoon = stringResource(R.string.discover_coming_soon)
    val notReady = { Toast.makeText(context, comingSoon, Toast.LENGTH_SHORT).show() }

    // Music sources are subscriptions, which M Pro gates.
    val unlocked = LocalProUnlocked.current
    val sources by produceState<List<AudioSource>?>(null, unlocked) {
        value = if (unlocked) {
            withContext(Dispatchers.IO) { AudioSources.list(SubscriptionStore(context).load()) }
        } else {
            emptyList()
        }
    }
    var chosenKey by rememberSaveable { mutableStateOf(DiscoverCache.sourceKey) }
    var current by remember { mutableStateOf<AudioSource?>(null) }
    var picks by remember { mutableStateOf<SheetRow>(SheetRow.Loading) }
    var playlists by remember { mutableStateOf<SheetRow>(SheetRow.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(sources, chosenKey, attempt) {
        val all = sources ?: return@LaunchedEffect
        // Until a source is picked, take the first one that has something to show.
        val candidates = all.firstOrNull { it.key == chosenKey }?.let { listOf(it) } ?: all
        for (source in candidates) {
            current = source
            picks = SheetRow.Loading
            playlists = SheetRow.Loading
            coroutineScope {
                launch { picks = loadRow(source, DiscoverCache.topLists, MusicPluginEngine::topLists) }
                launch { playlists = loadRow(source, DiscoverCache.sheets, MusicPluginEngine::recommendSheets) }
            }
            if (picks.hasData || playlists.hasData) {
                DiscoverCache.sourceKey = source.key
                break
            }
        }
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.discover_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        val all = sources
                        if (all != null && all.isEmpty()) {
                            item(key = "no-source") {
                                NetworkInfoCard(
                                    stringResource(if (unlocked) R.string.discover_no_source else R.string.discover_locked),
                                )
                            }
                        }
                        if (all != null && all.size > 1) {
                            item(key = "sources") {
                                SectionRow {
                                    items(all) { source ->
                                        TextButton(
                                            text = source.name,
                                            onClick = {
                                                chosenKey = source.key
                                                DiscoverCache.sourceKey = source.key
                                            },
                                            colors = if (source.key == current?.key) {
                                                ButtonDefaults.textButtonColorsPrimary()
                                            } else {
                                                ButtonDefaults.textButtonColors()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (all == null || all.isNotEmpty()) {
                            if (picks == SheetRow.Unsupported && playlists == SheetRow.Unsupported) {
                                item(key = "unsupported") {
                                    NetworkInfoCard(stringResource(R.string.discover_unsupported))
                                }
                            }
                            sheetRow("picks", R.string.discover_for_you, picks, { attempt++ }) { sheet ->
                                PickCard(sheet, base * 0.6f) { onOpenList(sheet) }
                            }
                            sheetRow("playlists", R.string.discover_playlists, playlists, { attempt++ }) { sheet ->
                                PlaylistCard(sheet, base * 0.37f) { onOpenList(sheet) }
                            }
                        }
                        item(key = "artists") {
                            SectionTitle(stringResource(R.string.discover_artists), onViewAll = notReady)
                            SectionRow {
                                items(PlaceholderArtists) { ArtistCard(it, base * 0.37f, notReady) }
                            }
                        }
                        item(key = "videos") {
                            SectionTitle(stringResource(R.string.discover_videos))
                            // Four rows per column; a swipe snaps to the next column, which peeks in from the right.
                            val videoState = rememberLazyListState()
                            LazyRow(
                                state = videoState,
                                flingBehavior = rememberSnapFlingBehavior(videoState),
                                contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(bottom = 16.dp),
                            ) {
                                items(PlaceholderVideos.chunked(4)) { column ->
                                    Column(
                                        modifier = Modifier.width(base * 0.86f),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        column.forEach { VideoRow(it, notReady) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.sheetRow(
    key: String,
    titleRes: Int,
    row: SheetRow,
    onRetry: () -> Unit,
    card: @Composable (PluginSheet) -> Unit,
) {
    if (row == SheetRow.Unsupported) return
    item(key = key) {
        SectionTitle(stringResource(titleRes))
        when (row) {
            SheetRow.Loading -> NetworkInfoCard(stringResource(R.string.discover_loading), loading = true)
            is SheetRow.Failed -> Box(Modifier.clickable(onClick = onRetry)) {
                NetworkInfoCard(stringResource(R.string.discover_failed) + "\n" + row.message)
            }
            is SheetRow.Done -> if (row.sheets.isEmpty()) {
                NetworkInfoCard(stringResource(R.string.search_empty))
            } else {
                SectionRow { items(row.sheets, key = { it.id }) { card(it) } }
            }
            SheetRow.Unsupported -> Unit
        }
    }
}

@Composable
private fun SectionTitle(title: String, onViewAll: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (onViewAll != null) {
            Text(
                text = stringResource(R.string.emby_view_all),
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                modifier = Modifier.clickable(onClick = onViewAll),
            )
        }
    }
}

@Composable
private fun SectionRow(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(bottom = 16.dp),
        content = content,
    )
}

/** A cover: a tinted placeholder until there is an address to load. */
@Composable
private fun DiscoverCover(url: String?, modifier: Modifier, cornerRadius: Dp = 0.dp) {
    if (url != null) {
        CoverUrlImage(url = url, modifier = modifier, cornerRadius = cornerRadius)
    } else {
        val primary = MiuixTheme.colorScheme.primary
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(cornerRadius))
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .background(Brush.linearGradient(listOf(primary.copy(alpha = 0.35f), primary.copy(alpha = 0.1f)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Music1.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Hairline edge that keeps dark covers apart from a black page. */
@Composable
private fun Modifier.coverEdge(radius: Dp): Modifier = this
    .clip(RoundedCornerShape(radius))
    .border(1.dp, MiuixTheme.colorScheme.onBackground.copy(alpha = 0.1f), RoundedCornerShape(radius))

@Composable
private fun PickCard(sheet: PluginSheet, width: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(0.75f)
            .coverEdge(18.dp)
            .clickable(onClick = onClick),
    ) {
        DiscoverCover(sheet.coverUrl, Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.4f to Color.Black.copy(alpha = 0.4f),
                        1f to Color.Black.copy(alpha = 0.6f),
                    ),
                )
                .padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 16.dp),
        ) {
            if (sheet.group.isNotBlank()) {
                Text(text = sheet.group, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
            }
            Text(
                text = sheet.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CardCaption(title: String, summary: String) {
    Text(
        text = title,
        color = MiuixTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
    Text(
        text = summary,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PlaylistCard(sheet: PluginSheet, width: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.width(width).clickable(onClick = onClick)) {
        // A playlist list carries one cover each; a collage would need every playlist's songs.
        DiscoverCover(sheet.coverUrl, Modifier.width(width).aspectRatio(1f).coverEdge(14.dp))
        val plays = if (sheet.playCount > 0) {
            if (sheet.playCount >= 10_000) "${sheet.playCount / 10_000}万" else sheet.playCount.toString()
        } else {
            null
        }
        CardCaption(sheet.title, listOfNotNull(sheet.author, plays).joinToString(" • "))
    }
}

@Composable
private fun ArtistCard(artist: DiscoverArtist, width: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.width(width).clickable(onClick = onClick)) {
        DiscoverCover(artist.coverUrl, Modifier.width(width).aspectRatio(1f).coverEdge(14.dp))
        CardCaption(artist.name, pluralStringResource(R.plurals.media_count_music, artist.songCount, artist.songCount))
    }
}

@Composable
private fun VideoRow(video: DiscoverVideo, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DiscoverCover(video.coverUrl, Modifier.width(100.dp).height(56.dp).coverEdge(10.dp))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = video.title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = video.author,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onClick) {
            Icon(
                imageVector = MiuixIcons.Symbol.More.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp).rotate(90f),
            )
        }
    }
}
