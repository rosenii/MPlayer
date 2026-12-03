package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.rosenii.player.ui.pages.BrowsePage
import com.rosenii.player.ui.pages.HomePage
import com.rosenii.player.ui.pages.SearchResults
import com.rosenii.player.ui.pages.SettingsPage

/**
 * Main shell: glass top bar + page content + floating glass navigation bar with a round search
 * button, and the full-screen glass search overlay.
 */
@Composable
fun MainShell(
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    renderMode: Int,
    onRenderModeChange: (Int) -> Unit,
    onOpenFile: () -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()

    // Records the page content so the glass bars can sample it.
    val backdrop = rememberLayerBackdrop()

    var selected by rememberSaveable { mutableIntStateOf(Destination.Home.ordinal) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val openSearch: () -> Unit = remember { { searchExpanded = true } }

    // One scroll behavior + list state per tab so scroll position survives tab switches.
    val homeScroll = MiuixScrollBehavior()
    val browseScroll = MiuixScrollBehavior()
    val settingsScroll = MiuixScrollBehavior()
    val homeList = rememberLazyListState()
    val browseList = rememberLazyListState()
    val settingsList = rememberLazyListState()

    val destination = Destination.entries[selected]
    val scrollBehavior = when (destination) {
        Destination.Home -> homeScroll
        Destination.Browse -> browseScroll
        Destination.Settings -> settingsScroll
    }
    val listState = when (destination) {
        Destination.Home -> homeList
        Destination.Browse -> browseList
        Destination.Settings -> settingsList
    }
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    val navLabels = Destination.entries.map { stringResource(it.label) }
    val navItems = remember(navLabels) {
        Destination.entries.mapIndexed { i, d -> GlassNavigationItem(d.icon, navLabels[i]) }
    }
    val searchDescription = stringResource(R.string.action_search)
    val searchIcon = MiuixIcons.Symbol.Search.toImageVector()

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(destination.label),
                    isContentScrolled = contentUnderTopBar.value,
                    contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = true,
                    style = style,
                    actions = {
                        GlassIconButton(onClick = openSearch) {
                            Icon(
                                imageVector = searchIcon,
                                contentDescription = searchDescription,
                                modifier = Modifier.size(28.dp),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                )
            },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GlassNavigationBar(
                        items = navItems,
                        selectedIndex = selected,
                        onSelect = { selected = it },
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth(),
                        style = style,
                        trailingAction = {
                            GlassIconButton(
                                onClick = openSearch,
                                backdrop = backdrop,
                                size = GlassNavigationBarDefaults.Height,
                                style = style,
                                shadow = GlassShadows.Float,
                            ) {
                                Icon(
                                    imageVector = searchIcon,
                                    contentDescription = searchDescription,
                                    modifier = Modifier.size(28.dp),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    when (destination) {
                        Destination.Home -> HomePage(homeList, homeScroll, innerPadding)
                        Destination.Browse -> BrowsePage(browseList, browseScroll, innerPadding, onOpenFile)
                        Destination.Settings -> SettingsPage(
                            state = settingsList,
                            scrollBehavior = settingsScroll,
                            contentPadding = innerPadding,
                            backdrop = backdrop,
                            themeMode = themeMode,
                            onThemeModeChange = onThemeModeChange,
                            renderMode = renderMode,
                            onRenderModeChange = onRenderModeChange,
                        )
                    }
                }
            }
        }

        GlassSearchOverlay(
            expanded = searchExpanded,
            onDismissRequest = { searchExpanded = false },
            scrollMaterialThreshold = 0.dp,
            blurEnabled = blurEnabled,
            style = style,
            searchIcon = searchIcon,
            closeIcon = MiuixIcons.Symbol.Close1.toImageVector(),
        ) { query ->
            SearchResults(query)
        }
    }
}

/** Outer Scaffold keeps the popup host outside the page that the glass bars record. */
@Composable
private fun ShellHost(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Scaffold(modifier = modifier, contentWindowInsets = WindowInsets(0)) {
        Box(modifier = Modifier.fillMaxSize(), content = content)
    }
}
