package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.toFavorite
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.audioSiteKeyOf
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.playlists_add_already
import com.rosenii.player.resources.playlists_add_button
import com.rosenii.player.resources.playlists_add_empty_favorites
import com.rosenii.player.resources.playlists_add_empty_local
import com.rosenii.player.resources.playlists_add_load_more
import com.rosenii.player.resources.playlists_add_no_source
import com.rosenii.player.resources.playlists_add_search_failed
import com.rosenii.player.resources.playlists_add_search_hint
import com.rosenii.player.resources.playlists_add_search_none
import com.rosenii.player.resources.playlists_add_search_prompt
import com.rosenii.player.resources.playlists_add_source
import com.rosenii.player.resources.playlists_add_tab_favorites
import com.rosenii.player.resources.playlists_add_tab_local
import com.rosenii.player.resources.playlists_add_tab_search
import com.rosenii.player.resources.playlists_add_title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val TAB_LOCAL = 0
private const val TAB_FAVORITES = 1
private const val TAB_SEARCH = 2

/** How long typing pauses before the music source is asked. */
private const val SEARCH_DEBOUNCE_MS = 600L

/** The area under the tabs, tall enough for a list yet leaving the sheet's handle and button in reach. */
private val ListHeight = 340.dp

/** A song of a music source as a playlist song (same shape the URL import stores). */
private fun AudioSong.toPlaylistSong() = FavoriteItem(
    kind = FavoriteKind.NetworkSong,
    name = title,
    target = id,
    thumbnailUri = coverUrl,
    siteKey = audioSiteKeyOf(source),
    artist = artist,
    extra = raw,
)

/**
 * 导入 (a playlist's More menu): a glass bottom sheet with three tabs to take songs from: 本地 (the device's music),
 * 收藏 (the favorite songs) and 搜索 (a music source's search, whose field appears under the tabs). Ticks are kept
 * while switching tabs; the button at the bottom adds everything ticked. Songs the playlist already holds are shown
 * ticked and cannot be picked again.
 *
 * Shared by Android and iOS; the platform supplies the enabled music sources and the media library. The search uses
 * the shared [MusicCatalog], so both platforms resolve the same plugin results.
 */
@Composable
fun PlaylistAddSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    library: MediaLibrary,
    favorites: List<FavoriteItem>,
    sources: List<AudioSource>,
    /** [FavoriteItem.key]s of the songs the playlist already has. */
    existingKeys: Set<String>,
    onAdd: (List<FavoriteItem>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val proUnlocked = LocalProUnlocked.current
    val enabledSources = if (proUnlocked) sources else emptyList()

    var tab by remember { mutableIntStateOf(TAB_LOCAL) }
    val picked = remember { mutableStateMapOf<String, FavoriteItem>() }
    LaunchedEffect(show) {
        if (show) {
            tab = TAB_LOCAL
            picked.clear()
        }
    }

    // The two lists are built once per change; a library can hold thousands of songs.
    val localSongs = remember(library) { library.music.map { it.toFavorite() } }
    val favoriteSongs = remember(favorites) {
        favorites.filter { (it.kind == FavoriteKind.LocalMedia && !it.isVideo) || it.kind == FavoriteKind.NetworkSong }
    }

    // Search state: read when the tab is opened.
    var sourceIndex by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AudioSong>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var isEnd by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val searchJob = remember { arrayOfNulls<Job>(1) }
    val source = enabledSources.getOrNull(sourceIndex.coerceIn(0, (enabledSources.size - 1).coerceAtLeast(0)))

    suspend fun runSearch(from: AudioSource, text: String, wanted: Int) {
        searching = true
        failed = false
        try {
            val answer = MusicCatalog.search(from, text, wanted)
            results = if (wanted == 1) answer.songs else (results + answer.songs).distinctBy { it.entry.uri }
            page = wanted
            isEnd = answer.isEnd || answer.songs.isEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            if (wanted == 1) results = emptyList()
        } finally {
            searching = false
        }
    }

    // A new word or source starts over, once typing has paused.
    LaunchedEffect(query, source, tab) {
        if (tab != TAB_SEARCH) return@LaunchedEffect
        val from = source ?: return@LaunchedEffect
        val text = query.trim()
        if (text.isEmpty()) {
            results = emptyList()
            isEnd = true
            failed = false
            searching = false
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        runSearch(from, text, 1)
    }

    GlassBottomSheet(
        material = AppGlass.sheetMaterial(),
        stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.playlists_add_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            GlassTabRow(
                tabs = listOf(
                    stringResource(Res.string.playlists_add_tab_local),
                    stringResource(Res.string.playlists_add_tab_favorites),
                    stringResource(Res.string.playlists_add_tab_search),
                ),
                selectedIndex = tab,
                onSelect = { tab = it },
                backdrop = backdrop,
                surfaceAlpha = 1f,
                height = GlassTabRowDefaults.NeutralHeight,
                colors = GlassTabRowDefaults.neutralColors(),
            )
            Spacer(Modifier.height(12.dp))

            when (tab) {
                TAB_LOCAL -> SongPickList(
                    songs = localSongs,
                    emptyText = stringResource(Res.string.playlists_add_empty_local),
                    picked = picked,
                    existingKeys = existingKeys,
                )

                TAB_FAVORITES -> SongPickList(
                    songs = favoriteSongs,
                    emptyText = stringResource(Res.string.playlists_add_empty_favorites),
                    picked = picked,
                    existingKeys = existingKeys,
                )

                else -> {
                    // The search field slides in under the tabs.
                    val list = enabledSources
                    when {
                        list.isEmpty() || source == null -> Box(
                            modifier = Modifier.fillMaxWidth().height(ListHeight),
                            contentAlignment = Alignment.Center,
                        ) { HintText(stringResource(Res.string.playlists_add_no_source)) }

                        else -> {
                            if (list.size > 1) {
                                Card(modifier = Modifier.padding(bottom = 8.dp)) {
                                    GlassDropdownPreference(
                                        title = stringResource(Res.string.playlists_add_source),
                                        items = list.map { it.name },
                                        selectedIndex = list.indexOf(source),
                                        onSelectedIndexChange = { sourceIndex = it },
                                        backdrop = backdrop,
                                    )
                                }
                            }
                            TextField(
                                value = query,
                                onValueChange = { query = it },
                                label = stringResource(Res.string.playlists_add_search_hint),
                                singleLine = true,
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            )
                            val resultHeight = if (list.size > 1) ListHeight - 120.dp else ListHeight - 64.dp
                            when {
                                results.isEmpty() && searching -> Box(
                                    modifier = Modifier.fillMaxWidth().height(resultHeight),
                                    contentAlignment = Alignment.Center,
                                ) { InfiniteProgressIndicator() }

                                results.isEmpty() -> Box(
                                    modifier = Modifier.fillMaxWidth().height(resultHeight),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    HintText(
                                        stringResource(
                                            when {
                                                failed -> Res.string.playlists_add_search_failed
                                                query.isBlank() -> Res.string.playlists_add_search_prompt
                                                else -> Res.string.playlists_add_search_none
                                            },
                                        ),
                                    )
                                }

                                else -> LazyColumn(modifier = Modifier.fillMaxWidth().height(resultHeight)) {
                                    items(results, key = { it.entry.uri }) { song ->
                                        val item = remember(song) { song.toPlaylistSong() }
                                        PickRow(
                                            title = song.title,
                                            summary = song.artist,
                                            cover = song.coverUrl,
                                            showCover = true,
                                            item = item,
                                            picked = picked,
                                            existingKeys = existingKeys,
                                        )
                                    }
                                    if (!isEnd) {
                                        item(key = "more") {
                                            Box(
                                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (searching) {
                                                    InfiniteProgressIndicator()
                                                } else {
                                                    TextButton(
                                                        text = stringResource(Res.string.playlists_add_load_more),
                                                        onClick = {
                                                            val from = source
                                                            searchJob[0]?.cancel()
                                                            searchJob[0] = scope.launch { runSearch(from, query.trim(), page + 1) }
                                                        },
                                                    )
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

            Spacer(Modifier.height(12.dp))
            TextButton(
                text = stringResource(Res.string.playlists_add_button, picked.size),
                onClick = {
                    val chosen = picked.values.toList()
                    if (chosen.isNotEmpty()) onAdd(chosen)
                },
                enabled = picked.isNotEmpty(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}

/** A tickable list of songs (the local or the favorite ones). */
@Composable
private fun SongPickList(
    songs: List<FavoriteItem>,
    emptyText: String,
    picked: MutableMap<String, FavoriteItem>,
    existingKeys: Set<String>,
) {
    if (songs.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().height(ListHeight), contentAlignment = Alignment.Center) {
            HintText(emptyText)
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxWidth().height(ListHeight)) {
        items(songs, key = { it.key }) { item ->
            PickRow(
                title = item.name,
                summary = item.artist,
                cover = item.thumbnailUri,
                showCover = item.kind == FavoriteKind.NetworkSong,
                item = item,
                picked = picked,
                existingKeys = existingKeys,
            )
        }
    }
}

@Composable
private fun PickRow(
    title: String,
    summary: String?,
    cover: String?,
    showCover: Boolean,
    item: FavoriteItem,
    picked: MutableMap<String, FavoriteItem>,
    existingKeys: Set<String>,
) {
    val key = item.key
    val already = key in existingKeys
    val checked = already || key in picked
    val toggle = {
        if (!already) {
            if (key in picked) picked.remove(key) else picked[key] = item
        }
    }
    val start: (@Composable () -> Unit)? = if (showCover) {
        { RemoteImage(url = cover, modifier = Modifier.padding(end = 12.dp).size(44.dp), cornerRadius = 8.dp) }
    } else {
        null
    }
    BasicComponent(
        title = title,
        summary = if (already) stringResource(Res.string.playlists_add_already) else summary,
        startAction = start,
        endActions = {
            Checkbox(state = if (checked) ToggleableState.On else ToggleableState.Off, onClick = { toggle() })
        },
        onClick = { toggle() },
    )
}
