package com.rosenii.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.library.pickMediaFiles
import com.rosenii.player.library.pickPhotoVideos
import com.rosenii.player.resources.media_import
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.ios_tab_pending
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.Destination
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.ThemeMode
import com.rosenii.player.ui.pages.AboutScreen
import com.rosenii.player.ui.pages.CommonAboutLibs
import com.rosenii.player.ui.pages.CommonSettingsPage
import com.rosenii.player.ui.pages.GlassAppearanceScreen
import com.rosenii.player.ui.pages.ThirdPartyLicensesScreen
import com.rosenii.player.ui.pages.parseDependencyVersions
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSBundle
import platform.Foundation.NSUserDefaults
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private const val KEY_THEME_MODE = "theme_mode"
private const val KEY_LANGUAGE = "language"

/** What the About page shows: the bundle's version and the versions [:shared] was built with (generated into SharedBuildInfo). */
private fun bundleAppInfo(): AppInfo {
    val info = NSBundle.mainBundle.infoDictionary
    return AppInfo(
        versionName = info?.get("CFBundleShortVersionString") as? String ?: "-",
        buildNumber = info?.get("CFBundleVersion") as? String ?: "-",
        dependencyVersions = parseDependencyVersions(SharedBuildInfo.DEPENDENCY_VERSIONS),
    )
}

/** iOS wants `zh-Hans` / `zh-Hant` where the Android-style tags say `zh-CN` / `zh-TW`. */
private fun AppLanguage.appleTag(): String = when (this) {
    AppLanguage.SimplifiedChinese -> "zh-Hans-CN"
    AppLanguage.TraditionalChinese -> "zh-Hant-TW"
    else -> tag
}

private val keepPagesBelowTransition: NavTransition = object : NavTransition by NavTransitions.MiuixDefault {
    override val opaqueDepth: Float = 2f
}

/**
 * The iOS app. Batch 1 has the shell (theme, glass navigation bar, back stack) and the pages that are shared already:
 * Settings → 外观 / 布局 / 关于, 高级材质, third-party licenses. Home, Media and Network are placeholders until later batches.
 */
@Composable
fun IosApp() {
    val store = rememberSettingsStore()
    var themeMode by remember { mutableIntStateOf(store.getInt(KEY_THEME_MODE, ThemeMode.System)) }
    var language by remember { mutableStateOf(AppLanguage.fromTag(store.getString(KEY_LANGUAGE, null))) }
    var layout by remember { mutableStateOf(LayoutSettings.read(store)) }
    val info = remember { bundleAppInfo() }
    // The imported files (Documents/Media); re-scanned after every import / delete. `playing` is what the player page shows.
    var library by remember { mutableStateOf(MediaStorage.scan(store)) }
    val reloadLibrary: () -> Unit = { library = MediaStorage.scan(store) }
    var playing by remember { mutableStateOf<LocalMedia?>(null) }
    val controller = remember(themeMode) {
        ThemeController(
            when (themeMode) {
                ThemeMode.Light -> ColorSchemeMode.Light
                ThemeMode.Dark -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.System
            },
        )
    }

    MiuixTheme(controller = controller) {
        val backStack = remember { navBackStackOf(Route.Main) }
        val openRoute: (Route) -> Unit = { route -> if (route !in backStack) backStack.add(route) }
        val popRoute: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

        NavDisplay(
            backStack = backStack,
            modifier = Modifier.fillMaxSize(),
            onBack = popRoute,
            transition = keepPagesBelowTransition,
            effects = NavDisplayEffects(
                // iOS already rounds the window itself; clipping to a second "system radius" left black strips at the edges.
                cornerClipRadius = 0.dp,
                backdropColor = MiuixTheme.colorScheme.surface,
            ),
        ) {
            entry<Route.Main> {
                IosMainShell(
                    layout = layout,
                    onLayoutChange = {
                        layout = it
                        LayoutSettings.write(store, it)
                    },
                    themeMode = themeMode,
                    onThemeModeChange = {
                        themeMode = it
                        store.edit().putInt(KEY_THEME_MODE, it).apply()
                    },
                    language = language,
                    onLanguageChange = {
                        language = it
                        store.edit().putString(KEY_LANGUAGE, it.tag).apply()
                        // iOS picks the app's language when the app starts, so the change shows after the next launch.
                        val defaults = NSUserDefaults.standardUserDefaults
                        if (it == AppLanguage.System) {
                            defaults.removeObjectForKey("AppleLanguages")
                        } else {
                            defaults.setObject(listOf(it.appleTag()), "AppleLanguages")
                        }
                    },
                    versionName = info.versionName,
                    onOpenGlassAppearance = { openRoute(Route.GlassAppearance) },
                    onOpenAbout = { openRoute(Route.About) },
                    library = library,
                    onImportFiles = { pickMediaFiles(reloadLibrary) },
                    onImportPhotos = { pickPhotoVideos(reloadLibrary) },
                    onOpenMedia = {
                        playing = it
                        openRoute(Route.Player)
                    },
                    onDeleteMedia = {
                        MediaStorage.delete(it)
                        reloadLibrary()
                    },
                )
            }
            entry<Route.Player> { playing?.let { IosPlayerScreen(media = it, onBack = popRoute) } }
            entry<Route.GlassAppearance> { GlassAppearanceScreen(onBack = popRoute) }
            entry<Route.About> {
                AboutScreen(
                    info = info,
                    onBack = popRoute,
                    onOpenThirdParty = { openRoute(Route.ThirdPartyLicenses) },
                )
            }
            entry<Route.ThirdPartyLicenses> {
                ThirdPartyLicensesScreen(libs = CommonAboutLibs, versions = info.dependencyVersions, onBack = popRoute)
            }
        }
    }
}

/** The tabbed shell: a glass top bar, the page of the selected tab and the glass navigation bar (Home / Media / Network / Settings). */
@Composable
private fun IosMainShell(
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    versionName: String,
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    library: List<LocalMedia>,
    onImportFiles: () -> Unit,
    onImportPhotos: () -> Unit,
    onOpenMedia: (LocalMedia) -> Unit,
    onDeleteMedia: (LocalMedia) -> Unit,
) {
    var showImport by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<LocalMedia?>(null) }
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    // Records the page content so the glass bars can sample it.
    val backdrop = rememberLayerBackdrop()

    // Home / Media / Network can be hidden in Settings; Settings itself always stays.
    val visible = Destination.entries.filter { layout.navVisible(it) }
    var selected by rememberSaveable { mutableIntStateOf(Destination.Home.ordinal) }
    val destination = Destination.entries[selected].takeIf { it in visible } ?: visible.first()

    // One list state and one collapsing-bar behaviour per tab, so each keeps its own scroll position.
    val listStates = listOf(rememberLazyListState(), rememberLazyListState(), rememberLazyListState(), rememberLazyListState())
    val scrolls = listOf(MiuixScrollBehavior(), MiuixScrollBehavior(), MiuixScrollBehavior(), MiuixScrollBehavior())
    val listState = listStates[destination.ordinal]
    val scrollBehavior = scrolls[destination.ordinal]
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    val navLabels = visible.map { stringResource(it.label) }
    val navItems = remember(navLabels, visible) {
        visible.mapIndexed { i, d -> GlassNavigationItem(d.icon, navLabels[i]) }
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(destination.label),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    material = AppGlass.buttonMaterial(),
                    stroke = AppGlass.buttonStroke(),
                    buttonShadow = AppGlass.buttonShadow(),
                    buttonShape = AppGlass.buttonShape(),
                    actions = {
                        if (destination == Destination.Browse) {
                            GlassIconButton(onClick = { showImport = true }) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                                    contentDescription = stringResource(Res.string.media_import),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    },
                )
            },
            bottomBar = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GlassNavigationBar(
                        items = navItems,
                        selectedIndex = visible.indexOf(destination).coerceAtLeast(0),
                        onSelect = { selected = visible[it].ordinal },
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth(),
                        style = style,
                        trailingAction = null,
                        stroke = AppGlass.navStroke(),
                        shadow = AppGlass.shadow(GlassShadows.Float),
                        material = AppGlass.navMaterial(),
                        shape = AppGlass.shapePercent(50),
                    )
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    when (destination) {
                        Destination.Settings -> CommonSettingsPage(
                            state = listState,
                            scrollBehavior = scrollBehavior,
                            contentPadding = innerPadding,
                            backdrop = backdrop,
                            layout = layout,
                            onLayoutChange = onLayoutChange,
                            themeMode = themeMode,
                            onThemeModeChange = onThemeModeChange,
                            language = language,
                            onLanguageChange = onLanguageChange,
                            versionName = versionName,
                            onOpenGlassAppearance = onOpenGlassAppearance,
                            onOpenAbout = onOpenAbout,
                        )
                        Destination.Browse -> PageList(listState, scrollBehavior, innerPadding) {
                            mediaLibraryItems(library, onOpen = onOpenMedia, onDelete = { deleteTarget = it })
                        }
                        else -> PageList(listState, scrollBehavior, innerPadding) {
                            item(key = "pending") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 12.dp)) {
                                    BasicComponent(title = stringResource(Res.string.ios_tab_pending))
                                }
                            }
                        }
                    }
                }
            }
        }

        MediaImportSheet(
            show = showImport,
            backdrop = backdrop,
            onDismiss = { showImport = false },
            onFiles = onImportFiles,
            onPhotos = onImportPhotos,
        )
        MediaDeleteSheet(
            target = deleteTarget,
            backdrop = backdrop,
            onDismiss = { deleteTarget = null },
            onConfirm = onDeleteMedia,
        )
    }
}
