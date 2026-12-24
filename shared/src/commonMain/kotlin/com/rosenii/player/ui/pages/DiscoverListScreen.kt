package com.rosenii.player.ui.pages

import com.rosenii.player.ui.AppGlass
import top.yukonga.miuix.kmp.blur.Backdrop
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import org.jetbrains.compose.resources.stringResource
import com.rosenii.player.resources.*
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.rosenii.player.network.AudioSong
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.ShuffleIcon
import com.rosenii.player.ui.StarFillIcon
import com.rosenii.player.ui.StarOutlineIcon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Play
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.ui.AudioSearch
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.LocalMusicNetworkSearch
import com.rosenii.player.ui.DiscoverBarSearch
import com.rosenii.player.ui.RemoteImage
import com.rosenii.player.ui.MoreResults
import com.rosenii.player.ui.NetworkInfoCard
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.audioSourceResults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The songs of one chart or playlist; tapping one plays it like a music source's search result. */
@Composable
fun DiscoverListScreen(
    sheet: PluginSheet?,
    onBack: () -> Unit,
    /** Whether the page that is shown (the plugin's own artist once it is looked up) is a favorite. */
    isFavorite: (PluginSheet) -> Boolean = { false },
    /** Adds / removes the shown page from the favorites; null hides the star. */
    onSetFavorite: ((PluginSheet, Boolean) -> Unit)? = null,
    onMessage: (String) -> Unit = {},
    backHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> },
    bottomBar: @Composable (Backdrop, () -> Unit, DiscoverBarSearch) -> Unit = { _, _, _ -> },
    /** Rebuilds the page after process death, when the opened sheet is gone from [DiscoverCache]. */
    recoverSheet: (suspend () -> PluginSheet?)? = null,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val network = LocalMusicNetworkSearch.current
    val scope = rememberCoroutineScope()
    val favoriteAdded = stringResource(Res.string.favorite_added)
    val favoriteRemoved = stringResource(Res.string.favorite_removed)
    var state by remember(sheet) { mutableStateOf<AudioSearch>(AudioSearch.Loading) }
    // The floating bar's search filters the songs of this page (the ones loaded so far; more pages keep arriving).
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val closeSearch = { searching = false; searchQuery = "" }
    backHandler(searching) { closeSearch() }
    val shownState = remember(state, searchQuery) {
        val done = state as? AudioSearch.Done
        val needle = searchQuery.trim()
        if (done == null || needle.isEmpty()) {
            state
        } else {
            done.copy(
                songs = done.songs.filter {
                    it.title.contains(needle, ignoreCase = true) || it.artist.orEmpty().contains(needle, ignoreCase = true) ||
                        it.album.orEmpty().contains(needle, ignoreCase = true)
                },
            )
        }
    }
    val searchHint = stringResource(Res.string.discover_bar_list_search_hint)
    val barSearch = remember(searching, searchQuery, searchHint) {
        DiscoverBarSearch(
            active = searching,
            query = searchQuery,
            hint = searchHint,
            onQueryChange = { searchQuery = it },
            onClose = { searching = false; searchQuery = "" },
        )
    }
    // An artist opened by name only (from the player) is looked up in the plugin here, behind the already shown page.
    var shown by remember(sheet) { mutableStateOf(sheet) }

    LaunchedEffect(sheet) {
        var target = sheet
        if (target == null) {
            target = try {
                recoverSheet?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (target == null) return@LaunchedEffect
        if (target.isArtist && target.raw.isBlank()) {
            target = try {
                MusicCatalog.artistSheet(target.source, target.title)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                target
            }
        }
        shown = target
        state = try {
            val first = MusicCatalog.sheetSongs(target, 1)
            AudioSearch.Done(first.songs, if (first.isEnd) MoreResults.End else MoreResults.Idle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AudioSearch.Failed(e.message.orEmpty())
        }
    }

    fun loadMore() {
        val current = state as? AudioSearch.Done ?: return
        val target = shown
        if (target == null || current.more == MoreResults.Loading || current.more == MoreResults.End) return
        state = current.copy(more = MoreResults.Loading)
        scope.launch {
            state = try {
                val next = MusicCatalog.sheetSongs(target, current.page + 1)
                val known = current.songs.mapTo(HashSet()) { it.id }
                val fresh = next.songs.filter { it.id !in known }
                // A page with nothing new ends the list (some plugins ignore the page number).
                val more = if (next.isEnd || fresh.isEmpty()) MoreResults.End else MoreResults.Idle
                AudioSearch.Done(current.songs + fresh, more, current.page + 1)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.copy(more = MoreResults.Failed)
            }
        }
    }

    // Play / "+" take the whole list: the pages that are not loaded yet are fetched in the background and queued behind
    // the songs that start now (the app does that, so it goes on after this page is left for the player).
    fun queueRemainingPages(played: List<AudioSong>) {
        val target = shown ?: return
        val done = state as? AudioSearch.Done ?: return
        // A search filter on this page plays only the songs that match it: the other pages are not part of that.
        if (done.more == MoreResults.End || searchQuery.isNotBlank()) return
        network?.queueRemainingPages?.invoke(target, done.page, played)
    }

    // The next page is asked for as the end of the list comes into view.
    LaunchedEffect(listState, sheet) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            (state as? AudioSearch.Done)?.more == MoreResults.Idle && last >= info.totalItemsCount - 3
        }.collect { if (it) loadMore() }
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                bottomBar(backdrop, { searching = true }, barSearch)
            },
            topBar = {
                // No title here: the header under the bar carries it.
                GlassTopAppBar(
                    title = "",
                    expandable = false,
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = isRuntimeShaderSupported(),
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(Res.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    actions = {
                        // The star: saves this chart / playlist / artist page to the favorites.
                        val current = shown ?: sheet
                        if (current != null && onSetFavorite != null) {
                            val favorite = isFavorite(current)
                            GlassIconButton(
                                onClick = {
                                    onSetFavorite(current, !favorite)
                                    onMessage(if (favorite) favoriteRemoved else favoriteAdded)
                                },
                            ) {
                                Icon(
                                    imageVector = if (favorite) StarFillIcon else StarOutlineIcon,
                                    contentDescription = stringResource(Res.string.manage_favorite),
                                    tint = MiuixTheme.colorScheme.onSurface.copy(alpha = if (favorite) 1f else 0.7f),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        val currentSheet = shown ?: sheet
                        if (currentSheet == null || network == null) {
                            item(key = "gone") { NetworkInfoCard(stringResource(Res.string.discover_failed)) }
                        } else {
                            item(key = "header") {
                                SheetHeader(
                                    sheet = currentSheet,
                                    songs = (state as? AudioSearch.Done)?.songs.orEmpty(),
                                    hasMore = (state as? AudioSearch.Done)?.more.let { it != null && it != MoreResults.End },
                                    onPlay = { songs, shuffle ->
                                        network.playAllAudio(songs, shuffle)
                                        queueRemainingPages(songs)
                                    },
                                    onNewQueue = { songs ->
                                        network.queueAllAudio(songs)
                                        queueRemainingPages(songs)
                                    },
                                )
                            }
                            audioSourceResults(currentSheet.source, shownState, FileLayout.List, network, ::loadMore) { song, siblings ->
                                network.playAudio(song, siblings)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Cover, title, main artists, size of the list and the shuffle / play / add buttons. */
@Composable
private fun SheetHeader(
    sheet: PluginSheet,
    songs: List<AudioSong>,
    hasMore: Boolean,
    onPlay: (List<AudioSong>, Boolean) -> Unit,
    onNewQueue: (List<AudioSong>) -> Unit,
) {
    val onSurface = MiuixTheme.colorScheme.onBackground
    // The artists with the most songs in the list.
    val artists = remember(songs) {
        songs.mapNotNull { it.artist }.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.take(4).joinToString("、") { it.key }
    }
    val totalMs = remember(songs) { songs.sumOf { it.durationMs } }
    val kind = stringResource(
        when {
            sheet.isArtist -> Res.string.discover_artist
            sheet.isAlbum -> Res.string.discover_album
            sheet.isTopList -> Res.string.discover_chart
            else -> Res.string.discover_playlist
        },
    )
    val count = stringResource(Res.string.discover_track_count, "${songs.size}" + if (hasMore) "+" else "")
    val minutes = (totalMs / 60_000L).toInt()
    val duration = when {
        minutes <= 0 -> null
        minutes < 60 -> stringResource(Res.string.discover_duration_m, minutes)
        else -> stringResource(Res.string.discover_duration_hm, minutes / 60, minutes % 60)
    }

    // An artist page is already titled with the name; the other lists show their main artists.
    val subtitle = if (sheet.isArtist) "" else if (sheet.isAlbum) sheet.author.orEmpty() else artists.ifEmpty { sheet.author.orEmpty() }
    SongListHeader(
        cover = { modifier ->
            RemoteImage(
                url = sheet.coverUrl ?: songs.firstOrNull()?.coverUrl,
                modifier = modifier,
                cornerRadius = 20.dp,
            )
        },
        title = sheet.title,
        subtitle = subtitle,
        info = listOfNotNull(kind, count.takeIf { songs.isNotEmpty() }, duration).joinToString(" · "),
        enabled = songs.isNotEmpty(),
        onShuffle = { onPlay(songs, true) },
        onPlay = { onPlay(songs, false) },
        onNewQueue = { onNewQueue(songs) },
    )
}
