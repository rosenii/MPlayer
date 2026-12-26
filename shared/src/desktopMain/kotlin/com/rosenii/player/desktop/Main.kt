package com.rosenii.player.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.rosenii.player.AppInfo
import com.rosenii.player.AppLanguage
import com.rosenii.player.DesktopStore
import com.rosenii.player.SharedBuildInfo
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.AppHistoryState
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.ui.NowPlaying
import com.rosenii.player.ui.LocalMediaArtworkLoader
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.VideoColor
import com.rosenii.player.ui.folderSiblings
import javax.swing.JLayeredPane
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.rememberAppIcon
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.Destination
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.ShellBottomBar
import com.rosenii.player.ui.ShellPager
import com.rosenii.player.ui.pages.AboutScreen
import com.rosenii.player.ui.pages.BrowsePage
import com.rosenii.player.ui.pages.CommonAboutLibs
import com.rosenii.player.ui.pages.CommonSettingsPage
import com.rosenii.player.ui.pages.GlassAppearanceScreen
import com.rosenii.player.ui.pages.HomePage
import com.rosenii.player.ui.pages.LibraryScreenCore
import com.rosenii.player.ui.pages.SharedNetworkPage
import com.rosenii.player.ui.pages.ThirdPartyLicensesScreen
import com.rosenii.player.ui.pages.parseDependencyVersions
import com.rosenii.player.ui.rememberShellTabs
import com.rosenii.player.ui.rememberThemeController
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val KEY_LANGUAGE = "language"
private const val KEY_THEME = "theme_mode"

private const val KEY_FOLDER = "library_folder"
internal const val KEY_CHANNEL_MODE = "audio_channel_mode"
internal const val KEY_SKIP = "skip_intro_outro"

private enum class Page { Shell, Library, Glass, About, Licenses }

private val systemLocale: Locale = Locale.getDefault()

private fun applyLocale(language: AppLanguage) =
    Locale.setDefault(if (language == AppLanguage.System) systemLocale else Locale.forLanguageTag(language.tag))

fun main() {
    AppGlass.load(DesktopStore)
    applyLocale(AppLanguage.fromTag(DesktopStore.getString(KEY_LANGUAGE, null)))
    application {
        val windowState = rememberWindowState(size = DpSize(960.dp, 720.dp))
        Window(
            onCloseRequest = ::exitApplication,
            title = "MPlayer",
            icon = rememberAppIcon(),
            state = windowState,
        ) {
            DesktopApp(windowState)
        }
    }
}

@Composable
private fun FrameWindowScope.DesktopApp(windowState: WindowState) {
    var page by remember { mutableStateOf(Page.Shell) }
    var themeMode by remember { mutableStateOf(DesktopStore.getInt(KEY_THEME, 0)) }
    var language by remember { mutableStateOf(AppLanguage.fromTag(DesktopStore.getString(KEY_LANGUAGE, null))) }
    var layout by remember { mutableStateOf(LayoutSettings.read(DesktopStore)) }
    val info = remember {
        AppInfo(
            versionName = System.getProperty("mplayer.version") ?: "dev",
            buildNumber = "windows",
            dependencyVersions = parseDependencyVersions(SharedBuildInfo.DEPENDENCY_VERSIONS),
        )
    }

    var root by remember { mutableStateOf(DesktopStore.getString(KEY_FOLDER, null)?.let(::File)?.takeIf { it.isDirectory }) }
    var revision by remember { mutableStateOf(0) }
    var library by remember { mutableStateOf(MediaLibrary()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(root, revision) {
        val folder = root ?: return@LaunchedEffect
        loading = true
        library = withContext(Dispatchers.IO) { scanLibrary(folder) }
        loading = false
    }
    val pickFolder: () -> Unit = {
        chooseFolder()?.let {
            root = it
            DesktopStore.edit().putString(KEY_FOLDER, it.absolutePath).apply()
        }
    }
    val favorites = remember { FavoritesStore(DesktopStore) }
    val history = remember { AppHistoryState(main = PlaybackHistory(DesktopStore)) }
    val desktop = remember { createDesktopPlayer() }
    // Added once and only hidden afterwards: mpv keeps drawing into this one native window.
    DisposableEffect(desktop) {
        window.layeredPane.add(desktop.canvas, JLayeredPane.PALETTE_LAYER as Any)
        onDispose { window.layeredPane.remove(desktop.canvas) }
    }
    val player = remember {
        desktop.controller.apply {
            startPositionFor = { history.positionFor(it.url) }
            setSubtitleStyle(SubtitleStyle.read(DesktopStore))
            setVideoColor(VideoColor.read(DesktopStore))
            setChannelMode(DesktopStore.getInt(KEY_CHANNEL_MODE, 0))
            setSkipIntroOutro(DesktopStore.getBoolean(KEY_SKIP, false))
            var savedUrl = ""
            var savedAt = 0L
            // The position is reported many times a second; the settings file is rewritten every few seconds.
            onPosition = { track, position, duration ->
                val now = System.currentTimeMillis()
                if (track.url != savedUrl || now - savedAt >= 5_000) {
                    savedUrl = track.url
                    savedAt = now
                    history.recordPosition(track, position, duration, now)
                }
            }
        }
    }
    var showMusic by remember { mutableStateOf(false) }
    // A queue that moves from a video on to a song brings up the music page.
    LaunchedEffect(player.currentTrack?.isVideo) { showMusic = player.currentTrack?.isVideo == false }
    fun playList(list: List<MediaEntry>, start: Int) {
        val first = list.getOrNull(start) ?: return
        player.loadPlayMode(DesktopStore, music = !first.isVideo)
        showMusic = !first.isVideo
        player.playQueue(list.map { it.toPlayerItem() }, startIndex = start, startMs = history.positionFor(first.uri))
    }
    val playAll: (List<MediaEntry>) -> Unit = { playList(it, 0) }
    // A tapped library video plays among the videos of its folder, so the page can switch between them.
    val play: (MediaEntry) -> Unit = { entry ->
        val siblings = if (entry.isVideo) {
            folderSiblings(library.videos, entry, { it.folderPath }, { it.fileName })
        } else {
            emptyList()
        }
        val index = siblings.indexOfFirst { it.uri == entry.uri }
        if (index >= 0) playList(siblings, index) else playList(listOf(entry), 0)
    }
    val playAddress: (String) -> Unit = { address ->
        player.loadPlayMode(DesktopStore, music = false)
        val name = address.substringAfterLast('/').ifEmpty { address }
        player.playQueue(
            listOf(PlayerItem(id = address, url = address, title = name, isVideo = true)),
            startMs = history.positionFor(address),
        )
    }
    var libraryKind by remember { mutableStateOf(LibraryKind.Videos) }
    var folders by remember { mutableStateOf(emptyList<String>()) }
    var view by remember { mutableStateOf(PageView()) }
    val openLibrary: (LibraryKind) -> Unit = {
        if (it != LibraryKind.Images) {
            libraryKind = it
            folders = emptyList()
            page = Page.Library
        }
    }
    val tabs = rememberShellTabs(Destination.entries)

    MiuixTheme(controller = rememberThemeController(themeMode)) {
        CompositionLocalProvider(LocalMediaArtworkLoader provides DesktopArtworkLoader) {
        // Strings are resolved from the default locale, so a language change rebuilds the page.
        key(language) {
            when (page) {
                Page.Shell -> {
                    val backdrop = rememberLayerBackdrop()
                    val scrollBehaviors = Destination.entries.map { key(it) { MiuixScrollBehavior() } }
                    val listStates = Destination.entries.map { key(it) { rememberLazyListState() } }
                    val current = tabs.destination
                    val nowPlaying = player.currentTrack
                        ?.takeIf { !it.isVideo && player.status != PlayStatus.Idle }
                        ?.let { NowPlaying(it.url, isVideo = false, spinning = player.status == PlayStatus.Playing) }
                    Scaffold(
                        topBar = {
                            TopAppBar(
                                title = stringResource(current.label),
                                scrollBehavior = scrollBehaviors[current.ordinal],
                            )
                        },
                        bottomBar = {
                            ShellBottomBar(
                                backdrop = backdrop,
                                destinations = Destination.entries,
                                selected = current,
                                onSelect = tabs::select,
                                nowPlaying = nowPlaying,
                                searchAvailable = false,
                                showTrailing = nowPlaying != null,
                                onOpenPlayer = { showMusic = true },
                                onOpenSearch = {},
                                homeSwitchEnabled = false,
                                onSwitchHome = {},
                            )
                        },
                    ) { padding ->
                        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                            ShellPager(tabs) { destination ->
                                val state = listStates[destination.ordinal]
                                val scrollBehavior = scrollBehaviors[destination.ordinal]
                                when (destination) {
                                    Destination.Home -> HomePage(
                                        state = state,
                                        scrollBehavior = scrollBehavior,
                                        contentPadding = padding,
                                        layout = layout,
                                        recent = history.entries,
                                        library = library,
                                        libraryLoading = loading,
                                        hasMediaPermission = root != null,
                                        onRequestPermission = pickFolder,
                                        onOpenLibrary = openLibrary,
                                        onPlayRecent = { entry ->
                                            player.loadPlayMode(DesktopStore, music = !entry.isVideo)
                                            showMusic = !entry.isVideo
                                            player.playQueue(
                                                listOf(PlayerItem(entry.uri, entry.uri, entry.title, isVideo = entry.isVideo)),
                                                startMs = entry.positionMs,
                                            )
                                        },
                                        onRemoveRecent = { history.remove(it.uri) },
                                        onPlayMedia = play,
                                        favorites = favorites.items,
                                        onOpenFavorite = { item ->
                                            if (item.isFolder) {
                                                libraryKind = LibraryKind.Folders
                                                folders = listOf(item.target)
                                                page = Page.Library
                                            } else if (item.isVideo) {
                                                playAddress(item.target)
                                            } else {
                                                player.loadPlayMode(DesktopStore, music = true)
                                                showMusic = true
                                                player.playQueue(
                                                    listOf(PlayerItem(item.target, item.target, item.name, isVideo = false)),
                                                )
                                            }
                                        },
                                        // Long press removes the favorite.
                                        onManageFavorite = { favorites.remove(it.key) },
                                    )

                                    Destination.Browse -> BrowsePage(
                                        state = state,
                                        scrollBehavior = scrollBehavior,
                                        contentPadding = padding,
                                        library = library,
                                        libraryLoading = loading,
                                        hasMediaPermission = root != null,
                                        onRequestPermission = pickFolder,
                                        // The page's refresh is also the way to move to another folder.
                                        onRefreshLibrary = pickFolder,
                                        onOpenLibrary = openLibrary,
                                        onOpenFile = { chooseFile()?.let { playAddress(it.toURI().toString()) } },
                                        onPlayStream = playAddress,
                                    )

                                    // No source storage on Windows yet: the shared page with an empty list.
                                    Destination.Network -> SharedNetworkPage(
                                        listState = state,
                                        scrollBehavior = scrollBehavior,
                                        contentPadding = padding,
                                        tab = 0,
                                        sources = emptyList(),
                                        view = PageView(),
                                        layout = layout.fileLayout,
                                        openSource = {},
                                        openEdit = {},
                                        refreshing = false,
                                        statuses = emptyMap(),
                                        selectionMode = false,
                                        selectedIds = emptySet(),
                                        toggleSelection = {},
                                        subscriptionContent = {},
                                    )

                                    Destination.Settings -> CommonSettingsPage(
                                        state = state,
                                        scrollBehavior = scrollBehavior,
                                        contentPadding = padding,
                                        backdrop = backdrop,
                                        layout = layout,
                                        onLayoutChange = {
                                            layout = it
                                            LayoutSettings.write(DesktopStore, it)
                                        },
                                        themeMode = themeMode,
                                        onThemeModeChange = {
                                            themeMode = it
                                            DesktopStore.edit().putInt(KEY_THEME, it).apply()
                                        },
                                        language = language,
                                        onLanguageChange = {
                                            applyLocale(it)
                                            language = it
                                            DesktopStore.edit().putString(KEY_LANGUAGE, it.tag).apply()
                                        },
                                        versionName = info.versionName,
                                        onOpenGlassAppearance = { page = Page.Glass },
                                        onOpenAbout = { page = Page.About },
                                    )
                                }
                            }
                        }
                    }
                }

                Page.Library -> LibraryScreenCore(
                    kind = libraryKind,
                    initialFolderPath = folders.lastOrNull(),
                    library = library,
                    fileLayout = layout.fileLayout,
                    view = view,
                    onViewChange = { view = it },
                    onPlayAll = playAll,
                    onPlayAllNext = { list -> player.playNext(list.map { it.toPlayerItem() }) },
                    loading = loading,
                    hasMediaPermission = root != null,
                    onRequestPermission = pickFolder,
                    onRefreshLibrary = { revision++ },
                    onBack = { if (folders.isEmpty()) page = Page.Shell else folders = folders.dropLast(1) },
                    onOpenFolder = { folders = folders + it },
                    onPlay = play,
                    onRenameMedia = { entry, name ->
                        rename(entry, name)
                        revision++
                    },
                    onDeleteMedia = {
                        trash(it)
                        revision++
                    },
                    favorites = favorites.items,
                    onSetFavorite = favorites::setFavorite,
                    privateKeys = emptySet(),
                    onSetPrivate = { _, _ -> },
                )

                Page.Glass -> GlassAppearanceScreen(onBack = { page = Page.Shell })
                Page.About -> AboutScreen(
                    info = info,
                    onBack = { page = Page.Shell },
                    onOpenThirdParty = { page = Page.Licenses },
                )

                Page.Licenses -> ThirdPartyLicensesScreen(
                    libs = CommonAboutLibs,
                    versions = info.dependencyVersions,
                    onBack = { page = Page.About },
                )
            }
        }
        if (showMusic && player.status != PlayStatus.Idle && player.currentTrack?.isVideo == false) {
            DesktopMusicScreen(player, favorites, layout.musicEffects) { showMusic = false }
        }
        PlayerOverlay(window, windowState, desktop, themeMode)
        }
    }
}

private fun MediaEntry.toPlayerItem() = PlayerItem(
    id = uri,
    url = uri,
    title = title,
    isVideo = isVideo,
    sizeBytes = sizeBytes,
    folder = folderPath,
)
