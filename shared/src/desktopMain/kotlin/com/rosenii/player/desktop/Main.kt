package com.rosenii.player.desktop

import com.rosenii.player.ui.pages.SourceStatus
import com.rosenii.player.ui.pages.NetworkKey
import com.rosenii.player.ui.pages.subscriptionSearchGroups
import com.rosenii.player.ui.pages.SubscriptionSearchResults
import com.rosenii.player.network.toggleId
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.VodProvider
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.ui.Alignment
import com.rosenii.player.ui.pages.AppHomeAction
import androidx.compose.ui.unit.Dp
import com.rosenii.player.ui.HomeSwitcherSheet
import com.rosenii.player.ui.HomePages
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.channels.Channel
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import com.rosenii.player.AppLog
import com.rosenii.player.ui.pages.DebugScreen
import com.rosenii.player.ui.pages.ImagesScreen
import com.rosenii.player.ui.LocalMediaImageLoader
import com.rosenii.player.ui.ImageViewerScreen
import com.rosenii.player.ui.ImageViewerRequest
import com.rosenii.player.ui.ViewerImage
import com.rosenii.player.ui.LocalPlayNext
import com.rosenii.player.ui.LocalDiscoverBarHost
import com.rosenii.player.ui.DiscoverBarTrack
import com.rosenii.player.ui.DiscoverBarSearch
import com.rosenii.player.ui.DiscoverBarHost
import com.rosenii.player.ui.DiscoverFloatingBar
import com.rosenii.player.ui.rememberShellMusicBar
import com.rosenii.player.ui.SearchResultsWithFloatingBar
import com.rosenii.player.ui.LocalMusicHomeBar
import com.rosenii.player.ui.FloatingBarClearance
import com.rosenii.player.ui.AiSearchHelpSheet
import com.rosenii.player.ui.LocalMusicCache
import com.rosenii.player.ui.PlaylistAddSheet
import com.rosenii.player.ui.pages.PlaylistDetailScreen
import com.rosenii.player.ui.pages.PlaylistsScreen
import com.rosenii.player.ui.pages.PlaylistImportFailure
import com.rosenii.player.ui.pages.PlaylistImportResult
import com.rosenii.player.library.PlaylistStore
import com.rosenii.player.ui.pages.FavoritesScreen
import com.rosenii.player.ui.pages.HomeSearchResults
import com.rosenii.player.ui.pages.ListenHistoryScreen
import com.rosenii.player.ui.ShellSearchOverlay
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.rememberShellSearchState
import com.rosenii.player.library.RecentPlay
import com.rosenii.player.library.toListenRecord
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import java.awt.EventQueue
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.rosenii.player.AppInfo
import com.rosenii.player.AppLanguage
import com.rosenii.player.DesktopStore
import com.rosenii.player.SharedBuildInfo
import com.rosenii.player.library.HiddenMedia
import com.rosenii.player.library.PrivateHideStore
import com.rosenii.player.ui.pages.HiddenPrivatePage
import com.rosenii.player.ui.pages.HiddenRow
import com.rosenii.player.resources.private_title
import com.rosenii.player.library.LibraryKind
import top.yukonga.miuix.kmp.basic.TextButton
import com.rosenii.player.library.AppHistoryState
import com.rosenii.player.backup.BackupManager
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.ui.pages.BackupScreen
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.player.MpvUserConfig
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.ProSettings
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.pages.MpvConfigScreen
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.SkipSettings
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
import com.rosenii.player.ui.pages.GlassAppearanceScreen
import com.rosenii.player.ui.pages.HomePage
import com.rosenii.player.ui.pages.LibraryScreenCore
import com.rosenii.player.ui.pages.CacheDownloadsScreen
import com.rosenii.player.ui.LocalVideoDownloads
import com.rosenii.player.ui.pages.SubscriptionOverlays
import com.rosenii.player.ui.pages.LibraryMusicHost
import com.rosenii.player.ui.MusicBindSheet
import com.rosenii.player.backup.BackupSlot
import com.rosenii.player.ui.pages.NetworkAddMenu
import com.rosenii.player.ui.pages.NetworkMoreMenu
import com.rosenii.player.ui.pages.NetworkSelectionActions
import com.rosenii.player.ui.pages.NetworkTabs
import com.rosenii.player.ui.pages.rememberNetworkPageState
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.EmbyProvider
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.resources.*
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.pages.toPluginSheet
import com.rosenii.player.network.audioSiteKeyOf
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.AudioSources
import androidx.compose.runtime.SideEffect
import com.rosenii.player.ui.AdaptiveNavigation
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.LocalWideNav
import com.rosenii.player.ui.WideNav
import com.rosenii.player.ui.ShellNetworkActions
import com.rosenii.player.ui.ShellTopBar
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import org.jetbrains.compose.resources.getString
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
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
import java.time.format.FormatStyle
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.Instant
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val KEY_HOME_EMBY_SOURCE = "home_emby_source"
private const val KEY_LANGUAGE = "language"
private const val KEY_THEME = "theme_mode"

private const val KEY_FOLDER = "library_folder"
private const val KEY_FOLDERS = "library_folders"
internal const val KEY_CHANNEL_MODE = "audio_channel_mode"
internal const val KEY_SKIP = "skip_intro_outro"
internal const val KEY_RESUME = "resume_playback"
internal const val KEY_FILTER_SHORT = "filter_short_audio"

internal enum class Page { Shell, Library, Favorites, History, Playlists, PlaylistDetail, Folders, Images, Pro, Glass, Mpv, Backup, Debug, About, Licenses, Discover, Downloads, Private }

private val systemLocale: Locale = Locale.getDefault()

private fun applyLocale(language: AppLanguage) =
    Locale.setDefault(if (language == AppLanguage.System) systemLocale else Locale.forLanguageTag(language.tag))

/**
 * The video controls are a see-through window over mpv's picture ([PlayerOverlay]). Skiko's default on Windows,
 * Direct3D, makes such a window in a different way from its other renderers; the controls not showing is put down to that.
 * Skiko reads this once, so it is set before the first window and holds for every window. SKIKO_RENDER_API or
 * -Dskiko.renderApi still override it.
 */
private fun chooseRenderer() {
    if (System.getProperty("skiko.renderApi") != null) return
    // Skiko has no OpenGL on Windows ARM64. Where OpenGL cannot start, it falls back to software by itself.
    val arm = System.getProperty("os.arch") == "aarch64"
    System.setProperty("skiko.renderApi", if (arm) "SOFTWARE_FAST" else "OPENGL")
}

@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    chooseRenderer()
    // Explorer's "Open with" hands the files over as arguments.
    val opened = args.filter { File(it).exists() }.map { File(it).absolutePath }
    // Filled by this launch and by later ones; read by the window.
    val openRequests = Channel<List<String>>(Channel.UNLIMITED)
    val local = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
    val instance = SingleInstance(File(local, "MPlayer"))
    // Before anything reads or writes the data the other instance owns.
    if (!instance.acquire(opened)) return
    installLog()
    Runtime.getRuntime().addShutdownHook(Thread {
        DesktopStore.flush()
        DesktopPlaylistStorage.flush()
    })
    // A staged restore is written before anything reads (and could write back) the old data.
    BackupManager.applyPending(DesktopBackupStorage())
    AppGlass.load(DesktopStore)
    MpvUserConfig.load(DesktopStore)
    applyLocale(AppLanguage.fromTag(DesktopStore.getString(KEY_LANGUAGE, null)))
    // Errors on the UI thread never reach the default handler on their own.
    val logUiErrors = WindowExceptionHandlerFactory {
        WindowExceptionHandler { error ->
            AppLog.crash("ui", error)
            throw error
        }
    }
    if (opened.isNotEmpty()) openRequests.trySend(opened)
    application {
        val windowState = remember { loadWindowState(DesktopStore) }
        CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides logUiErrors) {
            Window(
                onCloseRequest = {
                    saveWindowState(DesktopStore, windowState)
                    DesktopStore.flush()
                    DesktopPlaylistStorage.flush()
                    // mpv is still drawing into a child of this window: tearing that down in order can hang, and a
                    // hung process keeps the single-instance lock. Everything is on disk, so end the process here.
                    Runtime.getRuntime().halt(0)
                },
                title = "MPlayer",
                icon = rememberAppIcon(),
                state = windowState,
            ) {
                LaunchedEffect(Unit) {
                    instance.onActivate { paths ->
                        if (paths.isNotEmpty()) openRequests.trySend(paths)
                        EventQueue.invokeLater {
                            windowState.isMinimized = false
                            // Windows only lets a background app flash; this gets the window on top.
                            val onTop = window.isAlwaysOnTop
                            window.isAlwaysOnTop = true
                            window.toFront()
                            window.isAlwaysOnTop = onTop
                            window.requestFocus()
                        }
                    }
                }
                LaunchedEffect(windowState) {
                    snapshotFlow { Triple(windowState.size, windowState.position, windowState.placement) }
                        .collectLatest {
                            delay(500)
                            saveWindowState(DesktopStore, windowState)
                        }
                }
                DesktopApp(windowState, openRequests)
            }
        }
    }
}

private fun installLog() {
    val data = System.getenv("APPDATA") ?: System.getProperty("user.home")
    AppLog.install(DesktopLogStorage(File(data, "MPlayer/app-log.jsonl"), DesktopStore))
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        AppLog.crash(thread.name, error)
        previous?.uncaughtException(thread, error) ?: error.printStackTrace()
    }
    if (DesktopStore.recoveredFromBackup) {
        AppLog.other("settings.properties", "Damaged file set aside as .corrupt, backup restored")
    }
}

@Composable
private fun FrameWindowScope.DesktopApp(windowState: WindowState, openRequests: Channel<List<String>>) {
    var page by remember { mutableStateOf(Page.Shell) }
    var themeMode by remember { mutableStateOf(DesktopStore.getInt(KEY_THEME, 0)) }
    var language by remember { mutableStateOf(AppLanguage.fromTag(DesktopStore.getString(KEY_LANGUAGE, null))) }
    var layout by remember { mutableStateOf(LayoutSettings.read(DesktopStore)) }
    val info = remember {
        AppInfo(
            versionName = System.getProperty("mplayer.version") ?: "dev",
            buildNumber = System.getProperty("mplayer.versionCode") ?: "dev",
            dependencyVersions = parseDependencyVersions(SharedBuildInfo.DEPENDENCY_VERSIONS),
        )
    }

    var roots by remember {
        mutableStateOf(
            decodeFolders(DesktopStore.getString(KEY_FOLDERS, null), DesktopStore.getString(KEY_FOLDER, null)),
        )
    }
    var revision by remember { mutableStateOf(0) }
    var scanned by remember { mutableStateOf(MediaLibrary()) }
    // 私密空间 on Windows is "hide in this app only": nothing is moved or encrypted.
    val hideStore = remember { PrivateHideStore(DesktopStore) }
    var hidden by remember { mutableStateOf(hideStore.read()) }
    val library = remember(scanned, hidden) { scanned.without(hidden) }
    var privateUnlocked by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var filterShortAudio by remember { mutableStateOf(DesktopStore.getBoolean(KEY_FILTER_SHORT, false)) }
    LaunchedEffect(roots, revision, filterShortAudio) {
        loading = true
        try {
            scanned = withContext(Dispatchers.IO) {
                scanLibrary(roots.filter { it.isDirectory }, filterShortAudio) { ensureActive() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // An error that leaves this effect stops the whole window from reacting.
            AppLog.other("media scan", e)
        }
        loading = false
    }
    val saveFolders: (List<File>) -> Unit = {
        roots = it
        DesktopStore.edit().putString(KEY_FOLDERS, encodeFolders(it)).apply()
    }
    val pickFolder: () -> Unit = {
        chooseFolder()?.let { saveFolders((roots + it).distinct()) }
    }
    // Downloaded songs go to Music\MPlayer, which joins the library folders the first time.
    val latestRoots by rememberUpdatedState(roots)
    val songSaver = remember {
        DesktopSongSaver(
            folder = {
                File(System.getProperty("user.home"), "Music/MPlayer").also { target ->
                    target.mkdirs()
                    if (latestRoots.none { target.startsWith(it) }) saveFolders(latestRoots + target)
                }
            },
            onSaved = { revision++ },
        )
    }
    val favorites = remember { FavoritesStore(DesktopStore) }
    val history = remember { AppHistoryState(main = PlaybackHistory(DesktopStore)) }
    val desktop = remember { createDesktopPlayer() }
    // Where a new play starts. Positions are still recorded while the switch is off.
    fun resumeAt(saved: Long): Long = if (DesktopStore.getBoolean(KEY_RESUME, true)) saved else 0L
    // Added once and only hidden afterwards: mpv keeps drawing into this one native window.
    DisposableEffect(desktop) {
        window.layeredPane.add(desktop.canvas, JLayeredPane.PALETTE_LAYER as Any)
        onDispose { window.layeredPane.remove(desktop.canvas) }
    }
    val player = remember {
        desktop.controller.apply {
            startPositionFor = { resumeAt(history.positionFor(it.url)) }
            setSubtitleStyle(SubtitleStyle.read(DesktopStore))
            setVideoColor(VideoColor.read(DesktopStore))
            setChannelMode(DesktopStore.getInt(KEY_CHANNEL_MODE, 0))
            setSkipSettings(SkipSettings.read(DesktopStore))
            setSkipIntroOutro(DesktopStore.getBoolean(KEY_SKIP, false))
            var savedUrl = ""
            var savedAt = 0L
            // The position is reported many times a second; the settings file is rewritten every few seconds.
            onPosition = { track, position, duration ->
                val now = System.currentTimeMillis()
                if (track.url != savedUrl || now - savedAt >= 5_000) {
                    savedUrl = track.url
                    savedAt = now
                    track.resumeKey?.let { DesktopStore.edit().putLong(it, position).apply() }
                    // An address that is only asked for at play time cannot be replayed from the history.
                    if (!track.url.startsWith("lazy:")) history.recordPosition(track, position, duration, now)
                }
            }
        }
    }
    var pro by remember { mutableStateOf(ProSettings.read(DesktopStore)) }
    var showMusic by remember { mutableStateOf(false) }
    // A queue that moves from a video on to a song brings up the music page.
    LaunchedEffect(player.currentTrack?.isVideo) { showMusic = player.currentTrack?.isVideo == false }
    fun playList(list: List<MediaEntry>, start: Int) {
        val first = list.getOrNull(start) ?: return
        player.loadPlayMode(DesktopStore, music = !first.isVideo)
        showMusic = !first.isVideo
        player.playQueue(list.map { it.toPlayerItem() }, startIndex = start, startMs = resumeAt(history.positionFor(first.uri)))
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
            startMs = resumeAt(history.positionFor(address)),
        )
    }
    // Files from Explorer: videos win over songs; a subtitle dropped alone joins the playing video.
    val openFiles: (List<String>) -> Unit = { paths ->
        val found = sortOpened(paths, videoTypes, musicTypes)
        val media = found.videos.ifEmpty { found.songs }
        if (media.isNotEmpty()) {
            val video = found.videos.isNotEmpty()
            player.loadPlayMode(DesktopStore, music = !video)
            showMusic = !video
            val items = media.map {
                val uri = it.toURI().toString()
                PlayerItem(uri, uri, it.nameWithoutExtension, isVideo = video, sizeBytes = it.length(), folder = it.parent.orEmpty())
            }
            player.playQueue(items, startMs = resumeAt(history.positionFor(items.first().url)))
        } else if (player.status != PlayStatus.Idle && player.currentTrack?.isVideo == true) {
            found.subtitles.forEach { player.addExternalSubtitle(it.absolutePath) }
        }
    }
    val latestOpenFiles by rememberUpdatedState(openFiles)
    LaunchedEffect(openRequests) {
        for (paths in openRequests) latestOpenFiles(paths)
    }
    var libraryKind by remember { mutableStateOf(LibraryKind.Videos) }
    var folders by remember { mutableStateOf(emptyList<String>()) }
    var view by remember { mutableStateOf(PageView()) }
    var showAiSearchHelp by remember { mutableStateOf(false) }
    var homePages by remember { mutableStateOf(HomePages.read(DesktopStore)) }
    var showHomeSwitcher by remember { mutableStateOf(false) }
    var homeEmbySource by remember { mutableStateOf(DesktopStore.getLong(KEY_HOME_EMBY_SOURCE, -1L)) }
    // Set while a folder or picture was opened from a page shown as the Home tab, so that back returns there.
    var openedFromHome by remember { mutableStateOf(false) }
    val saveHomePages: (HomePages) -> Unit = {
        homePages = it
        it.write(DesktopStore)
    }
    val openLibrary: (LibraryKind) -> Unit = {
        if (it != LibraryKind.Images) {
            libraryKind = it
            folders = emptyList()
            openedFromHome = false
            page = Page.Library
        }
    }
    val tabs = rememberShellTabs(Destination.entries)

    val network = remember { DesktopNetwork() }
    val scope = rememberCoroutineScope()
    val networkState = rememberNetworkPageState(network, scope)
    // The browse pages opened above the shell, the last one on screen.
    val routes = remember { mutableStateListOf<Route>() }
    val playTracks: (List<PlayerItem>, Int, Long) -> Unit = { tracks, start, startMs ->
        tracks.getOrNull(start)?.let { first ->
            player.loadPlayMode(DesktopStore, music = !first.isVideo)
            showMusic = !first.isVideo
            val from = if (startMs > 0L || first.resolve != null) startMs else history.positionFor(first.url)
            player.playQueue(tracks, startIndex = start, startMs = resumeAt(from))
        }
    }
    val discover = remember { DesktopDiscoverNav() }
    val searchPlayback = remember(player) { DesktopSearchPlayback(scope, player) }
    val musicBinding = remember { DesktopShelfBinding(BackupSlot.MusicBinding) }
    var boundMusicSites by remember { mutableStateOf(emptySet<String>()) }
    var showMusicBind by remember { mutableStateOf(false) }
    // Read again on each visit to the music page: a restored backup rewrites the file.
    LaunchedEffect(page, libraryKind, homePages) {
        if ((page == Page.Library && libraryKind == LibraryKind.Music) || homePages.active == LibraryKind.Music) boundMusicSites = musicBinding.bound()
    }
    val songMeta = remember { desktopSongMetaFetcher { networkState.subscriptions } }
    val openFavorite: (FavoriteItem) -> Boolean = { item ->
        val source = networkState.sources.firstOrNull { it.id == item.sourceId }
        when (item.kind) {
            FavoriteKind.RemoteFolder, FavoriteKind.EmbyTitle -> routes.add(Route.Remote(item.sourceId, item.target))
            FavoriteKind.RemoteFile -> scope.launch {
                try {
                    val track = source?.let { favoriteTrack(network, it, item) }
                    if (track != null) playTracks(listOf(track), 0, 0L)
                    else network.message = getString(Res.string.favorite_source_missing)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    network.message = getString(Res.string.remote_play_failed)
                }
            }
            FavoriteKind.VodSite -> routes.add(Route.Vod(item.target))
            FavoriteKind.VodTitle -> routes.add(Route.Vod(item.siteKey, item.target))
            FavoriteKind.VodLive -> VodAggregate.lives(networkState.subscriptions)
                .firstOrNull { it.live.url == item.target }
                ?.let { routes.add(Route.Iptv(it.listKey)) }
            else -> Unit
        }
        item.kind != FavoriteKind.LocalFolder && item.kind != FavoriteKind.LocalMedia
    }
    // The page a full page returns to, and the tab it opens on.
    var returnPage by remember { mutableStateOf(Page.Shell) }
    var pageTab by remember { mutableStateOf(0) }
    val openPage: (Page, Int) -> Unit = { target, tab ->
        returnPage = page
        pageTab = tab
        page = target
    }
    val playRecent: (RecentPlay) -> Unit = { entry ->
        player.loadPlayMode(DesktopStore, music = !entry.isVideo)
        showMusic = !entry.isVideo
        player.playQueue(
            listOf(PlayerItem(entry.uri, entry.uri, entry.title, isVideo = entry.isVideo)),
            startMs = resumeAt(entry.positionMs),
        )
    }
    val proLocked: () -> Unit = {
        scope.launch { network.message = getString(Res.string.pro_locked_toast) }
    }
    LaunchedEffect(page) { if (page != Page.Private) privateUnlocked = false }
    fun saveHidden(next: HiddenMedia) {
        hidden = next
        hideStore.write(next)
    }
    val setPrivate: (FavoriteItem, Boolean) -> Unit = { item, private ->
        if (private && !pro.unlocked) {
            proLocked()
        } else if (item.kind == FavoriteKind.LocalFolder) {
            saveHidden(if (private) hidden.hideFolder(item.target) else hidden.unhideFolder(item.target))
        } else if (item.kind == FavoriteKind.VodSite || item.kind == FavoriteKind.VodLive) {
            HiddenSites.set(item, private)
        } else if (item.kind == FavoriteKind.LocalMedia) {
            saveHidden(if (private) hidden.copy(files = hidden.files + item.target) else hidden.unhideFile(item.target))
        }
    }
    val showFavorite: (FavoriteItem) -> Unit = { item ->
        val needsPro = item.kind == FavoriteKind.VodSite || item.kind == FavoriteKind.VodTitle ||
            item.kind == FavoriteKind.VodLive || item.kind == FavoriteKind.NetworkSong ||
            item.kind == FavoriteKind.DiscoverSheet || item.kind == FavoriteKind.DiscoverArtist
        if (needsPro && !pro.unlocked) {
            proLocked()
        } else if (item.kind == FavoriteKind.DiscoverSheet || item.kind == FavoriteKind.DiscoverArtist) {
            val source = AudioSources.list(networkState.subscriptions)
                .firstOrNull { audioSiteKeyOf(it) == item.siteKey }
            if (source == null) {
                scope.launch { network.message = getString(Res.string.favorite_source_missing) }
            } else {
                discover.open(item.toPluginSheet(source), exitTo = page)
                page = Page.Discover
            }
        } else if (item.kind == FavoriteKind.NetworkSong) {
            playTracks(listOf(onlineTrack(item) { networkState.subscriptions }), 0, 0L)
        } else if (openFavorite(item)) {
            Unit
        } else if (item.isFolder) {
            libraryKind = LibraryKind.Folders
            folders = listOf(item.target)
            openedFromHome = false
            page = Page.Library
        } else if (item.isVideo) {
            playAddress(item.target)
        } else {
            player.loadPlayMode(DesktopStore, music = true)
            showMusic = true
            player.playQueue(listOf(PlayerItem(item.target, item.target, item.name, isVideo = false)))
        }
    }
    val playlists = remember { PlaylistStore(DesktopPlaylistStorage) }
    // Where the playlists page goes back to: the music library, or Discover.
    var playlistsReturn by remember { mutableStateOf(Page.Library) }
    SideEffect { MusicCatalog.api = desktopMusicCatalog }
    val barHost = remember(player) {
        DiscoverBarHost(
            track = {
                player.currentTrack?.takeIf { player.status != PlayStatus.Idle }?.let {
                    DiscoverBarTrack(
                        title = it.title,
                        artist = it.artist,
                        coverUri = it.artworkUrl,
                        playing = player.status == PlayStatus.Playing,
                        positionMs = player.positionMs,
                        mediaUri = it.url,
                    )
                }
            },
            onHome = { page = Page.Shell },
            onOpenPlayer = { if (player.currentTrack != null) showMusic = true },
            onPlayPause = { player.toggle() },
        )
    }
    var playlistId by remember { mutableStateOf(0L) }
    var viewer by remember { mutableStateOf<ImageViewerRequest?>(null) }
    val search = rememberShellSearchState()
    val homeSetToast = stringResource(Res.string.home_page_set_toast)
    val homeUnsetToast = stringResource(Res.string.home_page_unset_toast)
    fun toggleHome(kind: LibraryKind) {
        val isHome = homePages.active == kind
        if (!isHome && !pro.unlocked) {
            proLocked()
            return
        }
        saveHomePages(if (isHome) homePages.unset(kind) else homePages.set(kind))
        network.message = if (isHome) homeUnsetToast else homeSetToast
    }
    // Only one Emby source is the Home at a time: picking another one moves it over.
    fun toggleEmbyHome(sourceId: Long) {
        val wasEmby = homePages.active == LibraryKind.Emby
        val moving = wasEmby && homeEmbySource != sourceId
        if (!wasEmby && !pro.unlocked) {
            proLocked()
            return
        }
        if (moving || !wasEmby) {
            homeEmbySource = sourceId
            DesktopStore.edit().putLong(KEY_HOME_EMBY_SOURCE, sourceId).apply()
        }
        if (moving) network.message = homeSetToast else toggleHome(LibraryKind.Emby)
    }
    fun aggregateHomeAction() = AppHomeAction(
        isAppHome = homePages.active == LibraryKind.Aggregate,
        onToggle = { toggleHome(LibraryKind.Aggregate) },
    )
    fun embyHomeAction(sourceId: Long) = AppHomeAction(
        isAppHome = homePages.active == LibraryKind.Emby && homeEmbySource == sourceId,
        onToggle = { toggleEmbyHome(sourceId) },
    )
    val searchList = rememberLazyListState()

    // No sleep while something plays here or is served to a cast device; the screen stays on for video.
    var serving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            serving = castServing()
            delay(30_000)
        }
    }
    val playingHere = player.status == PlayStatus.Playing || player.status == PlayStatus.Loading
    val awake = when {
        desktopMusicCast.playing -> Awake.System
        !playingHere -> if (serving) Awake.System else Awake.No
        player.currentTrack?.isVideo == true && !player.videoTrackDisabled -> Awake.Display
        else -> Awake.System
    }
    LaunchedEffect(awake) { keepAwake(awake) }

    // Media keys are only taken while there is something for them to control.
    val active = player.status != PlayStatus.Idle
    DisposableEffect(active) {
        val release = if (active) {
            listenMediaKeys { key ->
                EventQueue.invokeLater {
                    val casting = desktopMusicCast.device != null
                    when (key) {
                        MediaKey.PlayPause -> if (casting) {
                            scope.launch { desktopMusicCast.toggle(desktopCastSong(player)) }
                        } else {
                            player.toggle()
                        }
                        MediaKey.Next -> player.next()
                        MediaKey.Previous -> player.previous()
                        MediaKey.Stop -> player.stop()
                    }
                }
            }
        } else {
            null
        }
        onDispose { release?.invoke() }
    }

    // Emby sources are told what is playing and how far it got.
    val playing = player.currentTrack
    LaunchedEffect(playing?.embySourceId, playing?.embyItemId) {
        val itemId = playing?.embyItemId ?: return@LaunchedEffect
        val source = networkState.sources.firstOrNull { it.id == playing.embySourceId } ?: return@LaunchedEffect
        val server = network.provider(source) as? EmbyProvider ?: return@LaunchedEffect
        val session = UUID.randomUUID().toString().replace("-", "")
        var position = 0L
        suspend fun report(block: suspend () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Playback goes on without progress reporting.
            }
        }
        try {
            report { server.reportPlaying(itemId, 0L, session) }
            while (true) {
                delay(10_000)
                position = player.positionMs
                report { server.reportProgress(itemId, position, player.status != PlayStatus.Playing, session) }
            }
        } finally {
            withContext(NonCancellable) { report { server.reportStopped(itemId, position, session) } }
        }
    }

    MiuixTheme(controller = rememberThemeController(themeMode)) {
    @Composable
    fun libraryContent(kind: LibraryKind, embedded: Boolean, bottomPadding: Dp) {
                // The Music page opened on its own has the floating player bar (歌单 / now playing / search), as on Android.
                CompositionLocalProvider(LocalDiscoverBarHost provides barHost) {
                LibraryScreenCore(
                    floatingBar = { barBackdrop, openSearch ->
                        DiscoverFloatingBar(backdrop = barBackdrop, onSearch = openSearch, onPlaylists = {
                            playlistsReturn = Page.Library
                            openPage(Page.Playlists, 0)
                        })
                    },
                    kind = kind,
                    embedded = embedded,
                    bottomPadding = bottomPadding,
                    showSearchButton = !embedded || (player.currentTrack?.isVideo == false && !LocalMusicHomeBar.current),
                    onOpenSearch = { search.open(Destination.Home, null) },
                    isHomePage = homePages.active == kind,
                    onToggleHomePage = if (embedded || folders.isEmpty()) ({ toggleHome(kind) }) else null,
                    initialFolderPath = if (embedded) null else folders.lastOrNull(),
                    library = library,
                    fileLayout = layout.fileLayout,
                    view = view,
                    onViewChange = { view = it },
                    onPlayAll = playAll,
                    onPlayAllNext = { list -> player.playNext(list.map { it.toPlayerItem() }) },
                    loading = loading,
                    hasMediaPermission = roots.isNotEmpty(),
                    onRequestPermission = pickFolder,
                    onRefreshLibrary = { revision++ },
                    onBack = {
                        if (folders.isEmpty() || (openedFromHome && folders.size == 1)) page = Page.Shell
                        else folders = folders.dropLast(1)
                    },
                    onOpenFolder = {
                        if (embedded) {
                            libraryKind = kind
                            folders = listOf(it)
                            openedFromHome = true
                            page = Page.Library
                        } else {
                            folders = folders + it
                        }
                    },
                    onPlay = play,
                    onRenameMedia = { entry, name ->
                        rename(entry, name)
                        revision++
                    },
                    onDeleteMedia = {
                        trash(it)
                        revision++
                    },
                    favorites = favorites.items.filterNot { hidden.hidesFavorite(it) },
                    onSetFavorite = favorites::setFavorite,
                    privateKeys = emptySet(),
                    onSetPrivate = setPrivate,
                    favoriteMusicCount = favorites.items.count { it.kind == FavoriteKind.LocalMedia && !it.isVideo && !hidden.hidesUri(it.target) },
                    onOpenFavoriteMusic = { openPage(Page.Favorites, 0) },
                    listenHistoryCount = history.entries.count { !it.isVideo && !hidden.hidesUri(it.uri) },
                    onOpenListenHistory = { openPage(Page.History, 0) },
                    onOpenPlaylists = {
                        playlistsReturn = if (embedded) Page.Shell else Page.Library
                        openPage(Page.Playlists, 0)
                    },
                    onOpenDiscover = if (kind == LibraryKind.Music) {
                        {
                            discover.reset()
                            page = Page.Discover
                        }
                    } else {
                        null
                    },
                    musicHost = if (kind == LibraryKind.Music) {
                        object : LibraryMusicHost {
                            override val boundKeyCount: Int get() = boundMusicSites.size
                            override fun openBindSheet() {
                                showMusicBind = true
                            }
                            override fun openSubscriptionAdd() {
                                // Saved as a music source subscription.
                                networkState.subTab = 2
                                networkState.openSubscriptionAdd()
                            }
                        }
                    } else {
                        null
                    },
                    onProLocked = proLocked,
                    searchContent = if (kind == LibraryKind.Music) {
                        { query, listState, dismissInput, closeSearch ->
                            val results: @Composable () -> Unit = {
                            DesktopMusicSearchResults(
                                bottomPadding = if (embedded) 24.dp else FloatingBarClearance,
                                query = query,
                                listState = listState,
                                layout = layout.fileLayout,
                                library = library.scopedTo(LibraryKind.Music),
                                hasMediaPermission = roots.isNotEmpty(),
                                unlocked = pro.unlocked,
                                boundKeys = boundMusicSites,
                                subscriptions = networkState.subscriptions,
                                playback = searchPlayback,
                                play = { tracks, start -> playTracks(tracks, start, 0L) },
                                onMessage = { network.message = it },
                                onPlayLocal = {
                                    dismissInput()
                                    play(it)
                                },
                            )
                            }
                            if (embedded) {
                                results()
                            } else {
                                SearchResultsWithFloatingBar(
                                    onClose = closeSearch,
                                    onPlaylists = {
                                        playlistsReturn = Page.Library
                                        openPage(Page.Playlists, 0)
                                    },
                                    content = results,
                                )
                            }
                        }
                    } else {
                        null
                    },
                    overlays = { overlayBackdrop ->
                        if (kind == LibraryKind.Music) {
                            SubscriptionOverlays(networkState.subscriptionController, overlayBackdrop, scope, ::pickSubscriptionText)
                            MusicBindSheet(
                                show = showMusicBind,
                                onDismiss = { showMusicBind = false },
                                backdrop = overlayBackdrop,
                                boundKeys = boundMusicSites,
                                onConfirm = { keys ->
                                    boundMusicSites = keys
                                    musicBinding.save(keys, null)
                                    showMusicBind = false
                                },
                                subscriptions = { networkState.subscriptions.withoutHiddenSites() },
                                onMessage = { network.message = it },
                            )
                        }
                    },
                )
                }
    }

    @Composable
    fun imagesContent(embedded: Boolean, bottomPadding: Dp) {
                    val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withZone(ZoneId.systemDefault())
                    ImagesScreen(
                        library = library,
                        loading = loading,
                        hasPermission = roots.isNotEmpty(),
                        onRequestPermission = pickFolder,
                        onRefreshLibrary = { revision++ },
                        onBack = { page = returnPage },
                        embedded = embedded,
                        bottomPadding = bottomPadding,
                        isHomePage = homePages.active == LibraryKind.Images,
                        onToggleHomePage = { toggleHome(LibraryKind.Images) },
                        onOpenImage = { images, index ->
                            viewer = ImageViewerRequest(images, index)
                            openedFromHome = embedded
                            if (embedded) {
                                returnPage = Page.Shell
                                page = Page.Images
                            }
                        },
                        formatDate = { dates.format(Instant.ofEpochMilli(it)) },
                        privateEnabled = true,
                        onSetPrivate = setPrivate,
                        onRenameMedia = { entry, name ->
                            rename(entry, name)
                            revision++
                        },
                        onDeleteMedia = {
                            trash(it)
                            revision++
                        },
                        onDeleteMediaMany = { list ->
                            list.forEach(::trash)
                            revision++
                        },
                    )
    }

        CompositionLocalProvider(
            LocalMediaArtworkLoader provides DesktopArtworkLoader,
            LocalMediaImageLoader provides DesktopImageLoader,
            LocalProUnlocked provides pro.unlocked,
        ) {
        LaunchedEffect(pro.unlocked, networkState.tab) {
            if (!pro.unlocked && networkState.tab == 1) networkState.tab = 0
        }
        Box(Modifier.fillMaxSize().fileDrop(openFiles)) {
        // Strings are resolved from the default locale, so a language change rebuilds the page.
        key(language) {
            val route = routes.lastOrNull()
            if (route != null) {
                key(route) {
                    ShellHost(modifier = Modifier.fillMaxSize()) {
                        DesktopBrowsePage(
                            route = route,
                            network = network,
                            state = networkState,
                            favorites = favorites,
                            layout = layout,
                            onLayoutChange = {
                                layout = it
                                LayoutSettings.write(DesktopStore, it)
                            },
                            actions = BrowseActions(
                                open = { routes.add(it) },
                                back = { routes.removeAt(routes.lastIndex) },
                                play = playTracks,
                            ),
                            embyHomeAction = ::embyHomeAction,
                            aggregateHomeAction = aggregateHomeAction(),
                        )
                        DesktopMessage(network)
                    }
                }
            } else when (page) {
                Page.Shell -> {
                    val backdrop = rememberLayerBackdrop()
                    val scrollBehaviors = Destination.entries.map { key(it) { MiuixScrollBehavior() } }
                    val listStates = Destination.entries.map { key(it) { rememberLazyListState() } }
                    val current = tabs.destination
                    val homeKind = homePages.active?.takeIf { pro.unlocked && it in desktopHomeKinds }
                    val nowPlaying = player.currentTrack
                        ?.takeIf { !it.isVideo && player.status != PlayStatus.Idle }
                        ?.let { NowPlaying(it.url, isVideo = false, spinning = player.status == PlayStatus.Playing) }
                    val searchable = current == Destination.Home || current == Destination.Browse || current == Destination.Network
                    val sortAnchor = rememberGlassPopupAnchor()
                    // As on Android: the Music page as the Home tab shows the floating player bar while audio plays.
                    val musicHomeBar = current == Destination.Home && homeKind == LibraryKind.Music && nowPlaying != null
                    ShellHost(modifier = Modifier.fillMaxSize()) {
                    AdaptiveNavigation(Destination.entries, current, tabs::select, backdrop) {
                        val wide = LocalWideNav.current != null
                        // Folding needs the cover button of the bottom navigation bar; wide windows keep the bar open.
                        val musicBar = rememberShellMusicBar(musicHomeBar && !wide)
                        Scaffold(
                            topBar = {
                                if (current == Destination.Network) {
                                    val scrolled = listStates[current.ordinal].canScrollBackward
                                    ShellTopBar(
                                        destination = current,
                                        isContentScrolled = scrolled,
                                        backdrop = backdrop,
                                        scrollBehavior = scrollBehaviors[current.ordinal],
                                        progressiveBlur = false,
                                        sortAnchor = sortAnchor,
                                        onSort = null,
                                        onOpenSearch = null,
                                        onNetworkHelp = { showAiSearchHelp = true },
                                        network = ShellNetworkActions(
                                            addAnchor = networkState.addAnchor,
                                            onAdd = {
                                                networkState.selection.cancel()
                                                if (networkState.tab == 1) networkState.openSubscriptionAdd()
                                                else networkState.showAddMenu = true
                                            },
                                            moreAnchor = networkState.moreAnchor,
                                            onMore = { networkState.showMoreMenu = true },
                                        ),
                                        bottomContent = {
                                            NetworkTabs(
                                                networkState.tab, networkState.subTab, backdrop,
                                                if (scrolled) 1f else 0f,
                                                selectTab = {
                                                    if (it == 1 && !pro.unlocked) {
                                                        proLocked()
                                                    } else {
                                                        networkState.selection.cancel()
                                                        networkState.tab = it
                                                        if (it == 1) networkState.subTab = 0
                                                    }
                                                },
                                                selectSubTab = {
                                                    networkState.selection.cancel()
                                                    networkState.subTab = it
                                                },
                                            )
                                        },
                                    )
                                } else if (current != Destination.Home || homeKind == null) {
                                    // A page shown as the Home tab brings its own top bar.
                                    TopAppBar(
                                        title = if (LocalWideNav.current == WideNav.Capsule) "" else stringResource(current.label),
                                        scrollBehavior = scrollBehaviors[current.ordinal],
                                        // While audio plays the bottom button is the cover, so search moves up here.
                                        actions = {
                                            // Stays reachable without Pro while something is hidden, to bring it back.
                                            if (current == Destination.Home && (pro.unlocked || hidden.files.isNotEmpty() || hidden.folders.isNotEmpty() || HiddenSites.items.isNotEmpty())) {
                                                TextButton(
                                                    text = stringResource(Res.string.private_title),
                                                    onClick = { openPage(Page.Private, 0) },
                                                )
                                            }
                                            if (searchable && nowPlaying != null) {
                                                IconButton(onClick = { search.open(current, null) }) {
                                                    Icon(
                                                        imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                                        contentDescription = stringResource(Res.string.search_label),
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            },
                            bottomBar = {
                                ShellBottomBar(
                                    backdrop = backdrop,
                                    destinations = Destination.entries,
                                    selected = current,
                                    onSelect = tabs::select,
                                    nowPlaying = nowPlaying,
                                    searchAvailable = searchable,
                                    showTrailing = if (musicHomeBar) !wide && musicBar.coverInNavBar else searchable || nowPlaying != null,
                                    onOpenPlayer = { showMusic = true },
                                    onOpenSearch = { search.open(current, null) },
                                    homeSwitchEnabled = pro.unlocked && homePages.pages.isNotEmpty(),
                                    onSwitchHome = { showHomeSwitcher = true },
                                ) {
                                    if (current == Destination.Network) {
                                        NetworkSelectionActions(
                                            networkState.subscriptionController,
                                            networkState.sources.map { it.id },
                                            backdrop,
                                            { ids ->
                                                network.removeSources(ids)
                                                ids.forEach(favorites::removeSource)
                                            },
                                        )
                                    }
                                    if (musicHomeBar) {
                                        CompositionLocalProvider(LocalDiscoverBarHost provides barHost) {
                                            DiscoverFloatingBar(
                                                backdrop = backdrop,
                                                onSearch = { search.open(current, homeKind) },
                                                onPlaylists = {
                                                    playlistsReturn = Page.Shell
                                                    openPage(Page.Playlists, 0)
                                                },
                                                stacked = true,
                                                modifier = musicBar.barModifier,
                                            )
                                        }
                                    }
                                }
                            },
                        ) { padding ->
                            Box(Modifier.fillMaxSize().then(musicBar.contentModifier).layerBackdrop(backdrop)) {
                                // The glass samples this layer, so it needs an opaque page behind the cards.
                                Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                                    ShellPager(tabs) { destination ->
                                        val state = listStates[destination.ordinal]
                                        val scrollBehavior = scrollBehaviors[destination.ordinal]
                                        when (destination) {
                                            Destination.Home -> if (homeKind == LibraryKind.Images) {
                                                imagesContent(true, padding.calculateBottomPadding())
                                            } else if (homeKind == LibraryKind.Aggregate) {
                                                DesktopAggregateHome(
                                                    network, networkState, favorites,
                                                    BrowseActions(open = { routes.add(it) }, back = {}, play = playTracks),
                                                    padding.calculateBottomPadding(), aggregateHomeAction(),
                                                )
                                            } else if (homeKind == LibraryKind.Emby) {
                                                val emby = networkState.sources.filter { it.type == NetworkSourceType.Emby }
                                                val source = emby.firstOrNull { it.id == homeEmbySource } ?: emby.firstOrNull()
                                                if (source != null) {
                                                    DesktopEmbyHome(
                                                        source, network, favorites,
                                                        BrowseActions(open = { routes.add(it) }, back = {}, play = playTracks),
                                                        padding.calculateBottomPadding(), embyHomeAction(source.id),
                                                    )
                                                } else {
                                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                        Text(stringResource(Res.string.settings_custom_home_no_emby))
                                                    }
                                                }
                                            } else if (homeKind != null) {
                                                CompositionLocalProvider(LocalMusicHomeBar provides musicHomeBar) {
                                                    libraryContent(homeKind, true, padding.calculateBottomPadding())
                                                }
                                            } else HomePage(
                                                state = state,
                                                scrollBehavior = scrollBehavior,
                                                contentPadding = padding,
                                                layout = layout,
                                                recent = history.entries.filterNot { hidden.hidesUri(it.uri) },
                                                library = library,
                                                libraryLoading = loading,
                                                hasMediaPermission = roots.isNotEmpty(),
                                                onRequestPermission = pickFolder,
                                                onOpenLibrary = openLibrary,
                                                onPlayRecent = playRecent,
                                                onRemoveRecent = { history.remove(it.uri) },
                                                onPlayMedia = play,
                                                favorites = favorites.items.filterNot { hidden.hidesFavorite(it) },
                                                onOpenFavorite = showFavorite,
                                                onOpenAllFavorites = { openPage(Page.Favorites, 0) },
                                                onOpenPlayHistory = { openPage(Page.History, 0) },
                                                // Long press removes the favorite.
                                                onManageFavorite = { favorites.remove(it.key) },
                                            )

                                            Destination.Browse -> BrowsePage(
                                                state = state,
                                                scrollBehavior = scrollBehavior,
                                                contentPadding = padding,
                                                library = library,
                                                libraryLoading = loading,
                                                hasMediaPermission = roots.isNotEmpty(),
                                                onRequestPermission = pickFolder,
                                                // The page's refresh is also the way to manage the folders.
                                                onRefreshLibrary = { openPage(Page.Folders, 0) },
                                                onOpenLibrary = openLibrary,
                                                onOpenImages = { openPage(Page.Images, 0) },
                                                onOpenFile = { chooseFile()?.let { playAddress(it.toURI().toString()) } },
                                                onPlayStream = playAddress,
                                            )

                                            Destination.Network -> Box(Modifier.fillMaxSize()) {
                                                DesktopNetworkPage(
                                                    network = networkState,
                                                    listState = state,
                                                    scrollBehavior = scrollBehavior,
                                                    contentPadding = padding,
                                                    backdrop = backdrop,
                                                    layout = layout,
                                                    favorites = favorites,
                                                    open = { routes.add(it) },
                                                )
                                            }

                                            Destination.Settings -> DesktopSettingsPage(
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
                                                player = player,
                                                audioEngine = desktop.core,
                                                activeHome = homePages.active,
                                                onPickAppHome = {
                                                    saveHomePages(if (it == null) homePages.select(null) else homePages.set(it))
                                                },
                                                proUnlocked = pro.unlocked,
                                                onOpenPro = { page = Page.Pro },
                                                onProLocked = proLocked,
                                                filterShortAudio = filterShortAudio,
                                                onFilterShortAudioChange = {
                                                    filterShortAudio = it
                                                    DesktopStore.edit().putBoolean(KEY_FILTER_SHORT, it).apply()
                                                },
                                                onOpenGlassAppearance = { page = Page.Glass },
                                                onOpenAbout = { page = Page.About },
                                                onOpenBackup = { page = Page.Backup },
                                                onOpenFolders = { openPage(Page.Folders, 0) },
                                                onOpenMpvConfig = { page = Page.Mpv },
                                                onOpenDebug = { page = Page.Debug },
                                                onOpenDownloads = { page = Page.Downloads },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ShellSearchOverlay(
                        expanded = search.expanded,
                        onDismissRequest = search::close,
                        target = search.target,
                        kind = search.kind,
                        list = searchList,
                        blurEnabled = isRuntimeShaderSupported(),
                        tabbed = search.target == Destination.Network,
                    ) { query ->
                        if (search.target == Destination.Network) {
                            // 订阅源 search: the sites that passed the health check, minus those in the private space.
                            val model = networkState.subscriptionController
                            SubscriptionSearchResults(
                                query = query,
                                state = searchList,
                                groups = subscriptionSearchGroups(
                                    subscriptions = model.entries,
                                    siteStatus = { site ->
                                        model.siteHealth[NetworkKey(site.subscriptionId, site.site.toggleId)]?.let { status ->
                                            when (status) {
                                                SourceStatus.Connected -> VodSiteStatus.Available
                                                SourceStatus.Failed -> VodSiteStatus.Unavailable
                                            }
                                        }
                                    },
                                    privateKeys = HiddenSites.keys,
                                ),
                                providerFor = { site, labels ->
                                    VodProvider(DesktopSourcePlatform, site.site, site.spider, labels)
                                },
                                onOpen = { site, item ->
                                    search.close()
                                    routes.add(Route.Vod(site.name, item.id))
                                },
                            )
                            return@ShellSearchOverlay
                        }
                        HomeSearchResults(
                            query = query,
                            state = searchList,
                            layout = layout,
                            library = library,
                            recent = history.entries.filterNot { hidden.hidesUri(it.uri) },
                            favorites = favorites.items.filterNot { hidden.hidesFavorite(it) },
                            hasMediaPermission = roots.isNotEmpty(),
                            onPlayRecent = {
                                search.close()
                                playRecent(it)
                            },
                            onRemoveRecent = { history.remove(it.uri) },
                            onOpenFavorite = {
                                search.close()
                                showFavorite(it)
                            },
                            onPlayMedia = {
                                search.close()
                                play(it)
                            },
                        )
                    }
                    HomeSwitcherSheet(
                        show = showHomeSwitcher,
                        onDismissRequest = { showHomeSwitcher = false },
                        backdrop = backdrop,
                        pages = homePages.pages.filter { it in desktopHomeKinds },
                        current = homeKind,
                        onSelect = {
                            showHomeSwitcher = false
                            saveHomePages(homePages.select(it))
                            tabs.select(Destination.Home)
                        },
                    )
                    if (current == Destination.Network) {
                        NetworkMoreMenu(
                            networkState.moreAnchor, backdrop, networkState.showMoreMenu, networkState.tab,
                            networkState.selectionMode, networkState.hideInvalid, networkState.groupSites,
                            networkState.hideNonMedia, { networkState.showMoreMenu = false },
                            networkState::toggleHideInvalid, networkState::toggleGroupSites,
                            networkState::toggleHideNonMedia,
                            toggleSelectionMode = networkState::toggleSelectionMode,
                            refresh = networkState::refresh,
                        )
                        AiSearchHelpSheet(
                            show = showAiSearchHelp,
                            onDismiss = { showAiSearchHelp = false },
                            backdrop = backdrop,
                            onCopy = { prompt ->
                                runCatching {
                                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(prompt), null)
                                }.onSuccess {
                                    scope.launch { network.message = getString(Res.string.ai_search_copied) }
                                }
                            },
                        )
                        NetworkAddMenu(
                            networkState.addAnchor, backdrop, networkState.showAddMenu, NetworkSourceType.entries,
                            onDismiss = { networkState.showAddMenu = false },
                            onChoose = {
                                networkState.showAddMenu = false
                                networkState.openConfig(it)
                            },
                            onScan = {
                                networkState.showAddMenu = false
                                networkState.showDiscovery = true
                            },
                        )
                    }
                    DesktopMessage(network)
                    }
                }

                Page.Library -> libraryContent(libraryKind, false, 0.dp)

                Page.Playlists -> {
                    val defaultName = stringResource(Res.string.playlist_import_default_name)
                    val importer = remember(defaultName) {
                        DesktopPlaylistImport({ networkState.subscriptions }, defaultName)
                    }
                    PlaylistsScreen(
                    playlists = playlists.playlists.map { it.without(hidden) },
                    fileLayout = layout.layoutFor(ViewPage.Playlists),
                    view = layout.view(ViewPage.Playlists),
                    onViewChange = {
                        layout = layout.withView(ViewPage.Playlists, it)
                        LayoutSettings.write(DesktopStore, layout)
                    },
                    onBack = { page = playlistsReturn },
                    onOpen = {
                        playlistId = it.id
                        page = Page.PlaylistDetail
                    },
                    onCreate = {
                        playlistId = playlists.create(it).id
                        page = Page.PlaylistDetail
                    },
                    // Online songs need M Pro, so does bringing them in.
                    importer = importer.takeIf { pro.unlocked },
                    onImported = { result ->
                        val added = playlists.add(result.name, result.coverUrl, result.songs, result.sourceUrl)
                        scope.launch { network.message = getString(Res.string.playlists_import_done, added.songs.size) }
                    },
                    onRefresh = { playlist, result ->
                        when (result) {
                            is PlaylistImportResult.Success -> {
                                playlists.refreshImported(playlist.id, result.coverUrl, result.songs, result.sourceUrl)
                                scope.launch {
                                    network.message = getString(Res.string.playlists_import_done, result.songs.size)
                                }
                            }
                            is PlaylistImportResult.Failed -> scope.launch {
                                network.message = getString(
                                    when (result.reason) {
                                        PlaylistImportFailure.NoLink -> Res.string.playlists_import_no_link
                                        PlaylistImportFailure.NoSource -> Res.string.playlists_import_no_source
                                        PlaylistImportFailure.NoSongs -> Res.string.playlists_import_no_songs
                                    },
                                )
                            }
                        }
                    },
                    onRename = playlists::rename,
                    onDelete = playlists::delete,
                    )
                }

                Page.Discover -> DesktopDiscover(
                    nav = discover,
                    barHost = barHost,
                    player = player,
                    favorites = favorites,
                    scope = scope,
                    subscriptions = { networkState.subscriptions.withoutHiddenSites() },
                    play = { tracks, start -> playTracks(tracks, start, 0L) },
                    openRoute = { routes.add(it) },
                    openPlaylists = {
                        playlistsReturn = Page.Discover
                        openPage(Page.Playlists, 0)
                    },
                    onMessage = { network.message = it },
                    // A favorite opened from another page goes back there.
                    onExit = { page = discover.exitTo },
                )

                Page.PlaylistDetail -> {
                    val playlist = playlists.get(playlistId)?.without(hidden)
                    val local = library.items.associateBy { it.uri }
                    fun track(item: FavoriteItem): PlayerItem? =
                        if (item.kind == FavoriteKind.LocalMedia && (item.target in local || File(item.target).isFile)) {
                            PlayerItem(item.target, item.target, item.name, isVideo = false)
                        } else if (item.kind == FavoriteKind.NetworkSong && pro.unlocked) {
                            onlineTrack(item) { networkState.subscriptions }
                        } else {
                            null
                        }
                    fun playSongs(queue: List<FavoriteItem>, start: FavoriteItem) {
                        val tracks = queue.mapNotNull { item -> track(item)?.let { item.key to it } }
                        val index = tracks.indexOfFirst { it.first == start.key }
                        if (index >= 0) playTracks(tracks.map { it.second }, index, 0L)
                    }
                    CompositionLocalProvider(
                        LocalDiscoverBarHost provides barHost,
                        LocalPlayNext provides { entry ->
                            player.playNext(listOf(PlayerItem(entry.uri, entry.uri, entry.title, isVideo = entry.isVideo)))
                        },
                    ) {
                        PlaylistDetailScreen(
                            playlist = playlist,
                            library = library,
                            onBack = { page = Page.Playlists },
                            onPlay = ::playSongs,
                            onNewQueue = { queue ->
                                queue.firstOrNull { track(it) != null }?.let { playSongs(queue, it) }
                            },
                            onPlayNext = { item -> track(item)?.let { player.playNext(listOf(it)) } },
                            canPlayNext = { it.kind == FavoriteKind.NetworkSong && pro.unlocked },
                            onRemoveSong = { playlists.removeSong(playlistId, it) },
                            importSheet = { show, backdrop, dismiss ->
                                val songs = playlist?.songs.orEmpty()
                                PlaylistAddSheet(
                                    show = show,
                                    onDismiss = dismiss,
                                    backdrop = backdrop,
                                    library = library,
                                    favorites = favorites.items.filterNot { hidden.hidesFavorite(it) },
                                    sources = remember(networkState.subscriptions) {
                                        AudioSources.list(networkState.subscriptions)
                                    },
                                    existingKeys = songs.mapTo(HashSet()) { it.key },
                                    onAdd = { picked ->
                                        dismiss()
                                        val fresh = picked.count { pick -> songs.none { it.key == pick.key } }
                                        playlists.addSongs(playlistId, picked)
                                        scope.launch {
                                            network.message = getString(Res.string.playlists_add_done, fresh)
                                        }
                                    },
                                )
                            },
                            bottomBar = { backdrop, listSearch ->
                                DiscoverFloatingBar(
                                    backdrop = backdrop,
                                    onSearch = listSearch.onOpen,
                                    inlineSearch = DiscoverBarSearch(
                                        active = listSearch.active,
                                        query = listSearch.query,
                                        hint = listSearch.hint,
                                        onQueryChange = listSearch.onQueryChange,
                                        onClose = listSearch.onClose,
                                    ),
                                )
                            },
                            onRename = { playlists.rename(playlistId, it) },
                            onDelete = {
                                page = Page.Playlists
                                playlists.delete(playlistId)
                            },
                        )
                    }
                }

                Page.Private -> if (!privateUnlocked) {
                    DesktopPrivateGate(onUnlock = { privateUnlocked = true }, onBack = { page = Page.Shell })
                } else HiddenPrivatePage(
                    rows = hidden.folders.map { HiddenRow(it, File(it).name, it, isFolder = true) } +
                        hidden.files.map { uri ->
                            val file = runCatching { File(java.net.URI(uri)) }.getOrNull()
                            HiddenRow(uri, file?.name ?: uri, file?.parent.orEmpty(), isFolder = false)
                        } +
                        HiddenSites.items.map { HiddenRow(it.key, it.name, it.target, isFolder = false) },
                    onOpen = { row ->
                        val image = scanned.images.firstOrNull { it.uri == row.key }
                        val media = scanned.items.firstOrNull { it.uri == row.key }
                        val site = HiddenSites.items.firstOrNull { it.key == row.key }
                        when {
                            site != null -> showFavorite(site.item())
                            // A hidden folder opens in Explorer.
                            row.isFolder -> runCatching { java.awt.Desktop.getDesktop().open(File(row.key)) }
                            image != null -> viewer = ImageViewerRequest(listOf(ViewerImage(image.fileName, image.uri)), 0)
                            media != null -> play(media)
                        }
                    },
                    onRestore = { row ->
                        if (row.key in HiddenSites.keys) HiddenSites.remove(row.key)
                        else saveHidden(if (row.isFolder) hidden.unhideFolder(row.key) else hidden.unhideFile(row.key))
                    },
                    onBack = { page = Page.Shell },
                )

                Page.Favorites -> FavoritesScreen(
                    favorites = favorites.items.filterNot { hidden.hidesFavorite(it) },
                    library = library,
                    fileLayout = layout.layoutFor(ViewPage.Home),
                    privateKeys = emptySet(),
                    onSetPrivate = setPrivate,
                    // Only what Windows can hide gets the switch.
                    canSetPrivate = {
                        it.kind == FavoriteKind.LocalFolder || it.kind == FavoriteKind.LocalMedia ||
                            it.kind == FavoriteKind.VodSite || it.kind == FavoriteKind.VodLive
                    },
                    onBack = { page = returnPage },
                    onOpenFavorite = showFavorite,
                    onPlayMusicQueue = { queue, start ->
                        val songs = queue.filter { it.kind == FavoriteKind.LocalMedia && !it.isVideo }
                        val index = songs.indexOfFirst { it.key == start.key }
                        if (index < 0) {
                            showFavorite(start)
                        } else {
                            val tracks = songs.map { PlayerItem(it.target, it.target, it.name, isVideo = false) }
                            playTracks(tracks, index, 0L)
                        }
                    },
                    onSetFavorite = favorites::setFavorite,
                    initialTab = pageTab,
                    showMusicSubTabs = false,
                )

                Page.History -> ListenHistoryScreen(
                    records = history.entries.filterNot { hidden.hidesUri(it.uri) }.map { it.toListenRecord() },
                    library = library,
                    fileLayout = layout.layoutFor(ViewPage.ListenHistory),
                    view = layout.view(ViewPage.ListenHistory),
                    onViewChange = {
                        layout = layout.withView(ViewPage.ListenHistory, it)
                        LayoutSettings.write(DesktopStore, layout)
                    },
                    onBack = { page = returnPage },
                    onPlay = { entry ->
                        playTracks(listOf(entry.toPlayerItem()), 0, history.positionFor(entry.uri))
                    },
                    onPlayMusicQueue = { queue, start ->
                        val index = queue.indexOfFirst { it.uri == start.uri }.coerceAtLeast(0)
                        playTracks(queue.map { it.toPlayerItem() }, index, 0L)
                    },
                    onRemove = { history.remove(it) },
                    onClear = { videos ->
                        history.entries.filter { it.isVideo == videos && !hidden.hidesUri(it.uri) }.forEach { history.remove(it.uri) }
                    },
                    initialTab = pageTab,
                )

                Page.Pro -> DesktopProPage(
                    unlocked = pro.unlocked,
                    onUnlockedChange = {
                        pro = ProSettings(it)
                        ProSettings.write(DesktopStore, pro)
                    },
                    onBack = { page = Page.Shell },
                )
                Page.Glass -> GlassAppearanceScreen(onBack = { page = Page.Shell })
                Page.Images -> Box(Modifier.fillMaxSize()) {
                    imagesContent(false, 0.dp)
                    // Drawn over the grid, which keeps its scroll position underneath.
                    viewer?.let {
                        ImageViewerScreen(it, onBack = {
                            viewer = null
                            if (openedFromHome) {
                                openedFromHome = false
                                page = Page.Shell
                            }
                        })
                    }
                }
                Page.Folders -> DesktopFoldersPage(
                    folders = roots,
                    onAdd = pickFolder,
                    onRemove = { saveFolders(roots - it) },
                    onBack = { page = Page.Shell },
                )
                Page.Mpv -> MpvConfigScreen(onBack = { page = Page.Shell })
                Page.Backup -> BackupScreen(remember { DesktopBackupPlatform() }, onBack = { page = Page.Shell })
                Page.Downloads -> CompositionLocalProvider(
                    LocalVideoDownloads provides DesktopVideoDownloads,
                    LocalMusicCache provides DesktopMusicCacheList,
                ) {
                    CacheDownloadsScreen(
                        onBack = { page = Page.Shell },
                        onPlayDownload = { uri, title ->
                            playTracks(listOf(PlayerItem(uri, uri, title, isVideo = true)), 0, 0L)
                        },
                        onPlayCached = { song ->
                            song.streamUrl?.let { url ->
                                val item = PlayerItem(song.key, url, song.title, artist = song.artist, isVideo = false)
                                playTracks(listOf(item), 0, 0L)
                            }
                        },
                        onMessage = { network.message = it },
                    )
                }

                Page.Debug -> DebugScreen(
                    onBack = { page = Page.Shell },
                    onCopy = { text ->
                        runCatching {
                            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                        }.onSuccess {
                            scope.launch { network.message = getString(Res.string.debug_copied) }
                        }
                    },
                )
                Page.About -> AboutScreen(
                    info = info,
                    onBack = { page = Page.Shell },
                    onOpenThirdParty = { page = Page.Licenses },
                    belowVersion = { DesktopUpdateCheck(info.versionName) },
                )

                Page.Licenses -> ThirdPartyLicensesScreen(
                    libs = CommonAboutLibs,
                    versions = info.dependencyVersions,
                    onBack = { page = Page.About },
                )
            }
        }
        if (page == Page.Downloads || page == Page.Library || page == Page.Discover || page == Page.Debug || page == Page.PlaylistDetail || page == Page.Favorites || page == Page.Playlists) Box(Modifier.fillMaxSize()) { DesktopMessage(network) }
        if (showMusic && player.status != PlayStatus.Idle && player.currentTrack?.isVideo == false) {
            DesktopMusicScreen(player, favorites, layout.musicEffects, songMeta, pro.unlocked, songSaver, onMessage = { network.message = it }) {
                showMusic = false
            }
            Box(Modifier.fillMaxSize()) { DesktopMessage(network) }
        }
        DesktopCastEffects(player) { network.message = it }
        PlayerOverlay(window, windowState, desktop, themeMode, pro.unlocked, openFiles)
        }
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
