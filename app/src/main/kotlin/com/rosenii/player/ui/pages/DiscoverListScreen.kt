package com.rosenii.player.ui.pages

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.ui.AudioSearch
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.LocalMusicNetworkSearch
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
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The songs of one chart or playlist; tapping one plays it like a music source's search result. */
@Composable
fun DiscoverListScreen(sheet: PluginSheet?, onBack: () -> Unit) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val network = LocalMusicNetworkSearch.current
    val scope = rememberCoroutineScope()
    var state by remember(sheet) { mutableStateOf<AudioSearch>(AudioSearch.Loading) }

    LaunchedEffect(sheet) {
        if (sheet == null) return@LaunchedEffect
        state = try {
            val first = MusicPluginEngine.sheetSongs(sheet, 1)
            AudioSearch.Done(first.songs, if (first.isEnd) MoreResults.End else MoreResults.Idle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AudioSearch.Failed(e.message.orEmpty())
        }
    }

    fun loadMore() {
        val shown = state as? AudioSearch.Done ?: return
        if (sheet == null || shown.more == MoreResults.Loading || shown.more == MoreResults.End) return
        state = shown.copy(more = MoreResults.Loading)
        scope.launch {
            state = try {
                val next = MusicPluginEngine.sheetSongs(sheet, shown.page + 1)
                val known = shown.songs.mapTo(HashSet()) { it.id }
                val fresh = next.songs.filter { it.id !in known }
                // A page with nothing new ends the list (some plugins ignore the page number).
                val more = if (next.isEnd || fresh.isEmpty()) MoreResults.End else MoreResults.Idle
                AudioSearch.Done(shown.songs + fresh, more, shown.page + 1)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                shown.copy(more = MoreResults.Failed)
            }
        }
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
            topBar = {
                GlassTopAppBar(
                    title = sheet?.title ?: stringResource(R.string.discover_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = isRuntimeShaderSupported(),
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
                        if (sheet == null || network == null) {
                            item(key = "gone") { NetworkInfoCard(stringResource(R.string.discover_failed)) }
                        } else {
                            audioSourceResults(sheet.source, state, FileLayout.List, network, ::loadMore) { song, siblings ->
                                network.playAudio(song, siblings)
                            }
                        }
                    }
                }
            }
        }
    }
}
