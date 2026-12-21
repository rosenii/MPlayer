package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.AppLanguage
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.home_favorites
import com.rosenii.player.resources.home_library
import com.rosenii.player.resources.home_recent
import com.rosenii.player.resources.home_recent_added
import com.rosenii.player.resources.settings_about
import com.rosenii.player.resources.settings_appearance
import com.rosenii.player.resources.settings_file_grid
import com.rosenii.player.resources.settings_file_list
import com.rosenii.player.resources.settings_file_style
import com.rosenii.player.resources.settings_hidden
import com.rosenii.player.resources.settings_home_added_value
import com.rosenii.player.resources.settings_home_content
import com.rosenii.player.resources.settings_home_content_hint
import com.rosenii.player.resources.settings_home_content_summary
import com.rosenii.player.resources.settings_home_favorites_value
import com.rosenii.player.resources.settings_home_library_value
import com.rosenii.player.resources.settings_home_recent_value
import com.rosenii.player.resources.settings_language
import com.rosenii.player.resources.settings_language_system
import com.rosenii.player.resources.settings_layout
import com.rosenii.player.resources.settings_nav_content
import com.rosenii.player.resources.settings_nav_content_hint
import com.rosenii.player.resources.settings_nav_keep_one
import com.rosenii.player.resources.settings_shown
import com.rosenii.player.resources.settings_show_count
import com.rosenii.player.resources.settings_theme
import com.rosenii.player.resources.settings_theme_dark
import com.rosenii.player.resources.settings_theme_light
import com.rosenii.player.resources.settings_theme_system
import com.rosenii.player.resources.settings_version
import com.rosenii.player.resources.glass_entry_summary
import com.rosenii.player.resources.glass_title
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.Destination
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The part of Settings that exists on every platform: 外观 (theme, language, 高级材质), 布局 (file style, Home and
 * bottom-bar content) and 关于. A platform puts what only it has into the slots: [header] above everything (Android: M Pro),
 * [layoutExtras] inside the 布局 card, [homeContentExtras] inside the Home-content sheet, [middle] between 布局 and 关于
 * (Android: 播放 / 音乐 / 高级) and [dialogs] for the dialogs those rows open.
 */
@Composable
fun CommonSettingsPage(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    versionName: String,
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    header: LazyListScope.() -> Unit = {},
    layoutExtras: @Composable ColumnScope.() -> Unit = {},
    homeContentExtras: @Composable ColumnScope.() -> Unit = {},
    middle: LazyListScope.() -> Unit = {},
    dialogs: @Composable () -> Unit = {},
) {
    val themeItems = listOf(
        stringResource(Res.string.settings_theme_system),
        stringResource(Res.string.settings_theme_light),
        stringResource(Res.string.settings_theme_dark),
    )
    val systemLanguageLabel = stringResource(Res.string.settings_language_system)
    val languageItems = AppLanguage.entries.map { it.nativeName ?: systemLanguageLabel }
    val fileLayoutItems = listOf(
        stringResource(Res.string.settings_file_list),
        stringResource(Res.string.settings_file_grid),
    )
    var showHomeContentSheet by remember { mutableStateOf(false) }
    var showNavContentSheet by remember { mutableStateOf(false) }

    val hidden = stringResource(Res.string.settings_hidden)
    fun limitText(limit: Int, shown: String): String = if (limit == 0) hidden else shown
    val recentValue = limitText(layout.homeRecentLimit, stringResource(Res.string.settings_show_count, layout.homeRecentLimit))
    val addedValue = limitText(layout.homeAddedLimit, stringResource(Res.string.settings_show_count, layout.homeAddedLimit))
    val favoritesValue = limitText(layout.homeFavoritesLimit, stringResource(Res.string.settings_show_count, layout.homeFavoritesLimit))
    val libraryValue = if (layout.homeLibraryVisible) stringResource(Res.string.settings_shown) else hidden
    val navLabels = Destination.entries.associateWith { stringResource(it.label) }
    val navContentSummary = Destination.entries
        .filter { it != Destination.Settings && layout.navVisible(it) }
        .joinToString(" · ") { navLabels.getValue(it) }
        .ifEmpty { hidden }
    val homeContentSummary = stringResource(
        Res.string.settings_home_content_summary,
        stringResource(Res.string.settings_home_recent_value, recentValue),
        stringResource(Res.string.settings_home_favorites_value, favoritesValue),
        stringResource(Res.string.settings_home_added_value, addedValue),
        stringResource(Res.string.settings_home_library_value, libraryValue),
    )

    // Keep controls within reading distance without narrowing the scroll gesture area.
    val side = ((com.rosenii.player.ui.usableWindowWidth() - 800.dp) / 2).coerceAtLeast(0.dp)
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val settingsPadding = PaddingValues(
        start = contentPadding.calculateStartPadding(direction) + side,
        end = contentPadding.calculateEndPadding(direction) + side,
        top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding(),
    )
    PageList(state, scrollBehavior, settingsPadding) {
        header()
        item(key = "appearance-title") { SmallTitle(text = stringResource(Res.string.settings_appearance)) }
        item(key = "appearance") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                GlassDropdownPreference(
                    title = stringResource(Res.string.settings_theme),
                    items = themeItems,
                    selectedIndex = themeMode,
                    onSelectedIndexChange = onThemeModeChange,
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(Res.string.settings_language),
                    items = languageItems,
                    selectedIndex = language.ordinal,
                    onSelectedIndexChange = { onLanguageChange(AppLanguage.entries[it]) },
                    backdrop = backdrop,
                )
                ArrowPreference(
                    title = stringResource(Res.string.glass_title),
                    summary = stringResource(Res.string.glass_entry_summary),
                    onClick = onOpenGlassAppearance,
                )
            }
        }
        item(key = "layout-title") { SmallTitle(text = stringResource(Res.string.settings_layout)) }
        item(key = "layout") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                GlassDropdownPreference(
                    title = stringResource(Res.string.settings_file_style),
                    items = fileLayoutItems,
                    selectedIndex = layout.fileLayout.ordinal,
                    onSelectedIndexChange = { index ->
                        onLayoutChange(layout.withFileLayout(FileLayout.entries[index]))
                    },
                    backdrop = backdrop,
                )
                layoutExtras()
                ArrowPreference(
                    title = stringResource(Res.string.settings_home_content),
                    summary = homeContentSummary,
                    onClick = { showHomeContentSheet = true },
                )
                ArrowPreference(
                    title = stringResource(Res.string.settings_nav_content),
                    summary = navContentSummary,
                    onClick = { showNavContentSheet = true },
                )
            }
        }
        middle()
        item(key = "about-title") { SmallTitle(text = stringResource(Res.string.settings_about)) }
        item(key = "about") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                ArrowPreference(
                    title = stringResource(Res.string.settings_version),
                    summary = versionName,
                    onClick = onOpenAbout,
                )
            }
        }
    }

    dialogs()
    HomeContentSheet(
        show = showHomeContentSheet,
        layout = layout,
        onLayoutChange = onLayoutChange,
        onDismiss = { showHomeContentSheet = false },
        backdrop = backdrop,
        extras = homeContentExtras,
    )
    NavContentSheet(
        show = showNavContentSheet,
        layout = layout,
        onLayoutChange = onLayoutChange,
        onDismiss = { showNavContentSheet = false },
        backdrop = backdrop,
    )
}

/** Which of Home / Media / Network the bottom bar shows (Settings always stays, and one of the three must remain). */
@Composable
private fun NavContentSheet(
    show: Boolean,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
) {
    val visibilityLabels = listOf(
        stringResource(Res.string.settings_shown),
        stringResource(Res.string.settings_hidden),
    )
    val tabs = listOf(Destination.Home, Destination.Browse, Destination.Network)
    // Hiding the last tab is refused; the hint under the card says so (a toast would not exist on every platform).
    var refusedLast by remember(show) { mutableStateOf(false) }
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.settings_nav_content),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(bottom = 24.dp),
        ) {
            Card {
                tabs.forEach { tab ->
                    GlassDropdownPreference(
                        title = stringResource(tab.label),
                        items = visibilityLabels,
                        selectedIndex = if (layout.navVisible(tab)) 0 else 1,
                        onSelectedIndexChange = { index ->
                            val visible = index == 0
                            val next = layout.withNavVisible(tab, visible)
                            if (tabs.any { next.navVisible(it) }) {
                                refusedLast = false
                                onLayoutChange(next)
                            } else {
                                refusedLast = true
                            }
                        },
                        backdrop = backdrop,
                    )
                }
            }
            Text(
                text = stringResource(if (refusedLast) Res.string.settings_nav_keep_one else Res.string.settings_nav_content_hint),
                color = if (refusedLast) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                modifier = Modifier.padding(start = 12.dp, top = 16.dp),
            )
        }
    }
}

@Composable
private fun HomeContentSheet(
    show: Boolean,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    extras: @Composable ColumnScope.() -> Unit,
) {
    // Option order: show 2 / 4 / 6, then hidden (limit 0).
    val limits = listOf(2, 4, 6, 0)
    val limitLabels = limits.map { limit ->
        if (limit == 0) stringResource(Res.string.settings_hidden) else stringResource(Res.string.settings_show_count, limit)
    }
    val visibilityLabels = listOf(
        stringResource(Res.string.settings_shown),
        stringResource(Res.string.settings_hidden),
    )
    val recentIndex = limits.indexOf(layout.homeRecentLimit).takeIf { it >= 0 } ?: limits.indexOf(LayoutSettings.DEFAULT_LIMIT)
    val favoritesIndex = limits.indexOf(layout.homeFavoritesLimit).takeIf { it >= 0 } ?: limits.indexOf(LayoutSettings.DEFAULT_LIMIT)
    val addedIndex = limits.indexOf(layout.homeAddedLimit).takeIf { it >= 0 } ?: limits.indexOf(LayoutSettings.DEFAULT_LIMIT)

    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.settings_home_content),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(bottom = 24.dp),
        ) {
            Card {
                GlassDropdownPreference(
                    title = stringResource(Res.string.home_recent),
                    items = limitLabels,
                    selectedIndex = recentIndex,
                    onSelectedIndexChange = { onLayoutChange(layout.copy(homeRecentLimit = limits[it])) },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(Res.string.home_favorites),
                    items = limitLabels,
                    selectedIndex = favoritesIndex,
                    onSelectedIndexChange = { onLayoutChange(layout.copy(homeFavoritesLimit = limits[it])) },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(Res.string.home_recent_added),
                    items = limitLabels,
                    selectedIndex = addedIndex,
                    onSelectedIndexChange = { onLayoutChange(layout.copy(homeAddedLimit = limits[it])) },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(Res.string.home_library),
                    items = visibilityLabels,
                    selectedIndex = if (layout.homeLibraryVisible) 0 else 1,
                    onSelectedIndexChange = { onLayoutChange(layout.copy(homeLibraryVisible = it == 0)) },
                    backdrop = backdrop,
                )
                extras()
            }
            Text(
                text = stringResource(Res.string.settings_home_content_hint),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                modifier = Modifier.padding(start = 12.dp, top = 16.dp),
            )
        }
    }
}
