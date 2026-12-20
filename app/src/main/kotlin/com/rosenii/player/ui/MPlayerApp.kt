package com.rosenii.player.ui

import com.rosenii.player.ui.LocalDiscoverBarHost
import com.rosenii.player.ui.DiscoverBarHost
import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.runtime.SideEffect
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import com.rosenii.player.AppLocale
import com.rosenii.player.AppLog
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.library.PlaylistStore
import com.rosenii.player.library.favoriteKey
import com.rosenii.player.library.networkSongKey
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.library.PRIVATE_ROOT
import com.rosenii.player.library.PrivateSpaceStore
import com.rosenii.player.library.StagedMove
import com.rosenii.player.library.RecentPlay
import com.rosenii.player.library.toFavorite
import com.rosenii.player.library.toListenRecord
import com.rosenii.player.library.hasMediaPermission
import com.rosenii.player.library.hasPermission
import com.rosenii.player.library.mediaPermissionSteps
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.rememberMediaLibrary
import com.rosenii.player.network.EmbyProvider
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.IptvProvider
import com.rosenii.player.network.LiveSession
import com.rosenii.player.network.VodLiveChecker
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.NetworkSourceStore
import com.rosenii.player.network.createRemoteProvider
import com.rosenii.player.player.QueueItem
import com.rosenii.player.player.appendAll
import com.rosenii.player.network.AudioFeed
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.PlayHeaders
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.SearchSongInfo
import com.rosenii.player.network.LazySong
import com.rosenii.player.network.SearchSongs
import com.rosenii.player.network.SongDownloader
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.MusicBindingStore
import com.rosenii.player.network.bindKey
import com.rosenii.player.network.resolveBoundSites
import com.rosenii.player.player.playInQueue
import com.rosenii.player.player.playNext
import com.rosenii.player.player.replaceCurrent
import com.rosenii.player.player.playNextAll
import com.rosenii.player.player.playQueue
import com.rosenii.player.player.playUri
import com.rosenii.player.player.rememberMediaController
import com.rosenii.player.ui.pages.AboutScreen
import com.rosenii.player.ui.pages.AggregateKind
import com.rosenii.player.ui.pages.HideInvalidSources
import com.rosenii.player.ui.pages.AppHomeAction
import com.rosenii.player.ui.pages.DetailSiteMatch
import com.rosenii.player.ui.pages.DetailSites
import com.rosenii.player.ui.pages.normalizeVodTitle
import com.rosenii.player.ui.pages.resolve
import com.rosenii.player.ui.pages.AggregateSelection
import com.rosenii.player.ui.pages.SiteSwitcher
import com.rosenii.player.ui.pages.liveAggregateGroups
import com.rosenii.player.ui.pages.siteAggregateGroups
import com.rosenii.player.ui.pages.CacheDownloadsScreen
import com.rosenii.player.ui.pages.ImagesScreen
import com.rosenii.player.ui.pages.DebugScreen
import com.rosenii.player.ui.pages.ThirdPartyLicensesScreen
import com.rosenii.player.ui.pages.FavoritesScreen
import com.rosenii.player.ui.pages.ArtistDirectoryScreen
import com.rosenii.player.ui.pages.DiscoverCache
import com.rosenii.player.ui.pages.toDiscoverFavorite
import com.rosenii.player.ui.pages.toPluginSheet
import com.rosenii.player.ui.pages.DiscoverListScreen
import com.rosenii.player.ui.pages.DiscoverScreen
import com.rosenii.player.ui.pages.ListenHistoryScreen
import com.rosenii.player.ui.pages.PlaylistDetailScreen
import com.rosenii.player.ui.pages.PlaylistsScreen
import com.rosenii.player.ui.pages.GestureSettingsScreen
import com.rosenii.player.ui.pages.GlassAppearanceScreen
import com.rosenii.player.ui.pages.Media3SettingsScreen
import com.rosenii.player.ui.pages.ProScreen
import com.rosenii.player.player.ProSettings
import com.rosenii.player.player.Media3Settings
import com.rosenii.player.player.AudioOutputSettings
import com.rosenii.player.player.applyAudioOutput
import com.rosenii.player.ui.pages.AudioOutputScreen
import com.rosenii.player.ui.pages.UsbExclusiveScreen
import com.rosenii.player.player.applyMedia3Settings
import com.rosenii.player.ui.pages.LibraryScreen
import com.rosenii.player.ui.pages.PrivateSpaceScreen
import com.rosenii.player.ui.pages.EmbyBrowseScreen
import com.rosenii.player.ui.pages.RemoteBrowserScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.UUID
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private val MUSIC_EXTENSIONS = setOf(
    "mp3", "flac", "m4a", "aac", "wav", "ogg", "oga", "opus", "wma", "ape", "aif", "aiff", "amr", "mka", "alac",
)

/** True for audio-only items: library songs, audio file names/URLs, Emby `/Audio/` streams, audio MIME types. */
private fun isMusicUri(context: Context, uri: String, library: MediaLibrary): Boolean {
    if (LazySong.isLazy(uri)) return true
    if (library.music.any { it.uri == uri }) return true
    val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return false
    if (parsed.pathSegments.any { it.equals("Audio", ignoreCase = true) } &&
        parsed.pathSegments.lastOrNull().equals("stream", ignoreCase = true)
    ) {
        return true
    }
    val ext = parsed.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
    if (ext in MUSIC_EXTENSIONS) return true
    if (parsed.scheme == "content") {
        val type = runCatching { context.contentResolver.getType(parsed) }.getOrNull()
        if (type != null && type.startsWith("audio/")) return true
    }
    return false
}

/**
 * True when two URIs name the same media. Network URLs may differ only by query (signature, session or
 * token), so they are compared by host and path; everything else by the full string.
 */
private fun sameMedia(a: String?, b: String?): Boolean {
    if (a == null || b == null) return false
    if (a == b) return true
    val ua = runCatching { Uri.parse(a) }.getOrNull() ?: return false
    val ub = runCatching { Uri.parse(b) }.getOrNull() ?: return false
    val web = setOf("http", "https")
    return ua.scheme?.lowercase() in web && ub.scheme?.lowercase() in web &&
        ua.host.equals(ub.host, ignoreCase = true) && ua.port == ub.port && ua.path == ub.path
}

private const val LIVE_MAX_RETRIES = 6

/** The next batch of a music source is loaded when this many songs (the playing one included) are left in the queue. */
private const val AUDIO_FEED_REMAINING = 3

/** How many queued songs are handed to the player in one go when a long list is added to the play queue. */
private const val QUEUE_APPEND_CHUNK = 150

/** The most pages of a playlist that are fetched in the background to queue the whole of it. */
private const val QUEUE_MAX_PAGES = 100

/** A pending playback request, kept while the media controller is still connecting. */
private data class PlayRequest(
    val uri: Uri,
    val title: String?,
    val startPositionMs: Long,
    /** An explicit queue (play all); null = the song's folder when it comes from the library. */
    val queue: List<MediaEntry>? = null,
    /** Tapping the song that is already playing keeps it going (queue taps) instead of replacing the queue (play all). */
    val continueIfPlaying: Boolean = false,
    /** A song streamed from the network (a music source): it goes through the network music cache. */
    val networkAudio: Boolean = false,
)

/** One active Emby playback, so watch position can be written back to the server's Continue Watching. */
private data class EmbyPlaybackTarget(
    val sourceId: Long,
    val itemId: String,
    val url: String,
    val playSessionId: String,
)

/** A MediaStore write that waits for the system consent request on Android 11+. */
private sealed interface MediaWriteRequest {
    data class Rename(val uri: Uri, val newName: String) : MediaWriteRequest
    data class Delete(val uris: List<Uri>) : MediaWriteRequest

    /** Deleting the originals of files that were just copied into the private space ([folderPaths]: library folders moved whole). */
    data class MovePrivate(val move: StagedMove, val folderPaths: List<String>) : MediaWriteRequest
}

/** Work that is not needed to show the first screen (clean-ups, the update check) starts this long after it. */
private const val STARTUP_HOUSEKEEPING_DELAY_MS = 3_000L

/**
 * App root: owns theme, permission, library, playback history and the player nav page.
 *
 * [openPlayerRequest] changes whenever the media notification is tapped; each change opens the player page
 * on whatever is currently playing.
 */
@Composable
fun MPlayerApp(openPlayerRequest: Int = 0, externalOpen: com.rosenii.player.ExternalOpen? = null) {
    val context = LocalContext.current
    var themeMode by rememberSaveable { mutableIntStateOf(ThemeMode.System) }
    // Re-read on every configuration change so a language picked in system Settings is reflected here too.
    val configuration = LocalConfiguration.current
    var language by remember(configuration) { mutableStateOf(AppLocale.current(context)) }
    val controller = remember(themeMode) {
        ThemeController(
            when (themeMode) {
                ThemeMode.Light -> ColorSchemeMode.Light
                ThemeMode.Dark -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.System
            },
        )
    }
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var renderMode by remember { mutableIntStateOf(prefs.getInt("render_mode", RenderMode.Surface)) }
    var resumePlayback by remember { mutableStateOf(prefs.getBoolean("resume_playback", true)) }
    // Video keeps playing (as audio) when the app leaves the screen; off pauses it instead. Music always continues.
    var backgroundPlayback by remember { mutableStateOf(prefs.getBoolean("background_playback", true)) }
    var filterShortAudio by remember { mutableStateOf(prefs.getBoolean("filter_short_audio", false)) }
    var layoutSettings by remember { mutableStateOf(LayoutSettings.read(prefs)) }
    var gestureSettings by remember { mutableStateOf(GestureSettings.read(prefs)) }
    var media3Settings by remember { mutableStateOf(Media3Settings.read(prefs)) }
    var audioOutput by remember { mutableStateOf(AudioOutputSettings.read(prefs)) }
    var proSettings by remember { mutableStateOf(ProSettings.read(prefs)) }
    // Pages set as the app's Home from their More menu; long-pressing Home in the bottom bar switches between them.
    var homePages by remember { mutableStateOf(HomePages.read(prefs)) }
    // The Emby source whose home page is the Home tab while LibraryKind.Emby is the app's Home.
    var homeEmbySource by remember { mutableStateOf(prefs.getLong("home_emby_source", -1L)) }
    val player by rememberMediaController()
    var pendingPlay by remember { mutableStateOf<PlayRequest?>(null) }
    // A site song was tapped and its stream is being resolved: the player page is already open (so it expands
    // from the tapped card and closes back into it) and shows its black loading surface until playback is handed over.
    var resolvingPlay by remember { mutableStateOf(false) }
    // The network song that is being started: the player page shows it (cover, title, spinner) while its stream is resolved.
    var pendingMusic by remember { mutableStateOf<PendingMusic?>(null) }
    var resolveJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var embyPlayback by remember { mutableStateOf<EmbyPlaybackTarget?>(null) }

    // Pages above the tabbed shell live in a miuix-nav back stack, so they slide in/out and follow the
    // system predictive back gesture. In-memory on purpose: these pages were never restored either.
    val backStack = remember { navBackStackOf(Route.Main) }
    // The player is a normal nav page: it expands from the card/cover that opened it and pops back to it.
    val playerOpen = backStack.lastOrNull() is Route.Player
    // The source a Route.Remote shows; kept here so the route only carries the id (no password in the key).
    val remoteSources = remember { mutableStateMapOf<Long, NetworkSource>() }
    // The VOD site a Route.Vod shows, by the site's unique display name.
    val vodSites = remember { mutableStateMapOf<String, VodSiteEntry>() }
    // The IPTV list a Route.Iptv shows, by VodLiveChecker.key; and the channel list of the live playback in progress.
    val iptvLists = remember { mutableStateMapOf<String, VodLiveEntry>() }
    var liveSession by remember { mutableStateOf<LiveSession?>(null) }
    // The videos next to the one playing (its folder, or its season's episodes); the player offers them as a list.
    var videoPlaylist by remember { mutableStateOf<VideoPlaylist?>(null) }
    val liveRef = rememberUpdatedState(liveSession)
    // Idempotent push: a double tap must not push the same route twice (duplicate keys are rejected).
    val openRoute: (Route) -> Unit = { route -> if (route !in backStack) backStack.add(route) }
    val popRoute: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    // What the picture viewer shows (a folder's pictures and the one opened); set right before Route.ImageViewer is pushed.
    var imageViewerRequest by remember { mutableStateOf<ImageViewerRequest?>(null) }
    val openImageViewer: (List<ViewerImage>, Int) -> Unit = { images, index ->
        if (images.isNotEmpty()) {
            imageViewerRequest = ImageViewerRequest(images, index)
            openRoute(Route.ImageViewer)
        }
    }

    var hasMediaPermission by remember { mutableStateOf(context.hasMediaPermission()) }
    val mediaLibrary = rememberMediaLibrary(hasMediaPermission, filterShortAudio)
    val history = remember(context) { PlaybackHistory(context) }
    val favoritesStore = remember(context) { FavoritesStore(context) }
    val playlistStore = remember(context) { PlaylistStore(context) }
    // A deleted network source takes its favorites with it.
    val sourceRevision = NetworkSourceStore.revision
    val firstFavoritesCleanup = remember { booleanArrayOf(true) }
    LaunchedEffect(sourceRevision) {
        // The first pass is housekeeping: it waits until the start-up is over.
        if (firstFavoritesCleanup[0]) {
            firstFavoritesCleanup[0] = false
            kotlinx.coroutines.delay(STARTUP_HOUSEKEEPING_DELAY_MS)
        }
        val ids = withContext(Dispatchers.IO) { NetworkSourceStore(context).load().map { it.id }.toSet() }
        favoritesStore.items
            .filter {
                (it.kind == FavoriteKind.RemoteFolder || it.kind == FavoriteKind.RemoteFile || it.kind == FavoriteKind.EmbyTitle) &&
                    it.sourceId !in ids
            }
            .map { it.sourceId }
            .distinct()
            .forEach(favoritesStore::removeSource)
    }
    val privateStore = remember(context) { PrivateSpaceStore(context) }
    // Network sources that were deleted take what was imported from them out of the private space too.
    val firstPrivateCleanup = remember { booleanArrayOf(true) }
    LaunchedEffect(sourceRevision) {
        if (firstPrivateCleanup[0]) {
            firstPrivateCleanup[0] = false
            kotlinx.coroutines.delay(STARTUP_HOUSEKEEPING_DELAY_MS)
        }
        val ids = withContext(Dispatchers.IO) { NetworkSourceStore(context).load().map { it.id }.toSet() }
        privateStore.items
            .filter {
                (it.item.kind == FavoriteKind.RemoteFolder || it.item.kind == FavoriteKind.RemoteFile || it.item.kind == FavoriteKind.EmbyTitle) &&
                    it.item.sourceId !in ids
            }
            .map { it.item.sourceId }
            .distinct()
            .forEach(privateStore::removeSource)
    }

    // Everything in the private space is hidden from Home, Media, search, favorites and recents.
    val privateItems = privateStore.items
    // Read in the background: until it is there nothing is listed, so hidden items never flash on screen.
    val privateReady = privateStore.ready
    val privateKeys = remember(privateItems) { privateItems.mapTo(HashSet()) { it.item.key } }
    val hiddenFolderPaths = remember(privateItems) {
        privateItems.filter { it.item.kind == FavoriteKind.LocalFolder }.mapTo(HashSet()) { it.item.target }
    }
    val hiddenUris = remember(privateItems, mediaLibrary.library) {
        HashSet<String>().apply {
            privateItems.forEach { if (it.item.kind == FavoriteKind.LocalMedia) add(it.item.target) }
            mediaLibrary.library.items.forEach { if (it.folderPath in hiddenFolderPaths) add(it.uri) }
            mediaLibrary.library.images.forEach { if (it.folderPath in hiddenFolderPaths) add(it.uri) }
        }
    }
    val publicLibrary = remember(mediaLibrary.library, hiddenUris, hiddenFolderPaths, privateReady) {
        val full = if (privateReady) mediaLibrary.library else MediaLibrary()
        if (hiddenUris.isEmpty() && hiddenFolderPaths.isEmpty()) {
            full
        } else {
            full.copy(
                items = full.items.filter { it.uri !in hiddenUris },
                videos = full.videos.filter { it.uri !in hiddenUris },
                music = full.music.filter { it.uri !in hiddenUris },
                images = full.images.filter { it.uri !in hiddenUris },
                folders = full.folders
                    .filter { it.path !in hiddenFolderPaths }
                    .map { folder -> folder.copy(items = folder.items.filter { it.uri !in hiddenUris }) }
                    .filter { it.items.isNotEmpty() },
            )
        }
    }
    val publicFavorites = remember(favoritesStore.items, privateKeys, hiddenUris, hiddenFolderPaths, privateReady) {
        favoritesStore.items.filter {
            privateReady && it.key !in privateKeys &&
                !(it.kind == FavoriteKind.LocalMedia && it.target in hiddenUris) &&
                !(it.kind == FavoriteKind.LocalFolder && it.target in hiddenFolderPaths)
        }
    }
    val publicRecent = remember(history.entries, hiddenUris, privateReady) {
        history.entries.filter { privateReady && it.uri !in hiddenUris }
    }
    // The Play history page is another view of the same records as Home's "recently played" (so nothing is listed
    // twice); it never shows songs that were moved into the private space either.
    val publicListenRecords = remember(publicRecent) { publicRecent.map { it.toListenRecord() } }
    val scope = rememberCoroutineScope()
    // The originals of files moved into the private space are gone (or could not be deleted): tidy up.
    fun finishPrivateMove(request: MediaWriteRequest.MovePrivate) {
        request.move.files.forEach { favoritesStore.remove(favoriteKey(FavoriteKind.LocalMedia, 0L, it.source.toString())) }
        request.folderPaths.forEach { favoritesStore.remove(favoriteKey(FavoriteKind.LocalFolder, 0L, it)) }
        scope.launch {
            // A folder that was moved out whole should not stay behind empty (best effort: the system may refuse).
            withContext(Dispatchers.IO) { request.folderPaths.forEach(::deleteEmptyLibraryFolder) }
            mediaLibrary.refresh()
        }
    }

    var pendingMediaWrite by remember { mutableStateOf<MediaWriteRequest?>(null) }
    val mediaWriteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val pending = pendingMediaWrite
        pendingMediaWrite = null
        if (pending is MediaWriteRequest.MovePrivate) {
            if (result.resultCode == Activity.RESULT_OK) {
                finishPrivateMove(pending)
            } else {
                // The originals may not be deleted: the copies go out of the private space again, so nothing is doubled.
                scope.launch { privateStore.rollback(pending.move) }
                Toast.makeText(context, R.string.private_move_cancelled, Toast.LENGTH_SHORT).show()
            }
        } else if (pending != null && result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                val applied = withContext(Dispatchers.IO) { applyMediaWrite(context, pending) }
                if (applied) {
                    mediaLibrary.refresh()
                } else {
                    Toast.makeText(context, R.string.media_action_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun requestMediaWrite(request: MediaWriteRequest) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pendingIntent = when (request) {
                is MediaWriteRequest.Rename ->
                    MediaStore.createWriteRequest(context.contentResolver, listOf(request.uri))
                is MediaWriteRequest.Delete ->
                    MediaStore.createDeleteRequest(context.contentResolver, request.uris)
                is MediaWriteRequest.MovePrivate ->
                    MediaStore.createDeleteRequest(context.contentResolver, request.move.files.map { it.source })
            }
            pendingMediaWrite = request
            mediaWriteLauncher.launch(
                IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
            )
        } else {
            scope.launch {
                val applied = withContext(Dispatchers.IO) { applyMediaWrite(context, request) }
                if (applied) {
                    mediaLibrary.refresh()
                } else {
                    Toast.makeText(context, R.string.media_action_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Moving into the private space really moves: local files are copied into the app's own storage, and then the
    // originals are deleted (after the system's consent on Android 11+), so no scanner or other app can find them.
    // Network items cannot be moved; they are only marked, as before. [parentId] is where in the private space they go.
    fun movePrivate(list: List<FavoriteItem>, parentId: String) {
        if (privateStore.busy) return
        // "Hide in this app only": nothing is copied or deleted, every item is just marked and so hidden from the app's lists.
        if (com.rosenii.player.library.PrivateHideMode.mode(context) == com.rosenii.player.library.PrivateHideMode.Mode.InAppOnly) {
            privateStore.add(list, parentId)
            return
        }
        val markers = list.filter { it.kind != FavoriteKind.LocalMedia && it.kind != FavoriteKind.LocalFolder }
        if (markers.isNotEmpty()) privateStore.add(markers, parentId)
        val library = mediaLibrary.library
        val folderPaths = list.filter { it.kind == FavoriteKind.LocalFolder }.mapTo(HashSet()) { it.target }
        val fileUris = list.filter { it.kind == FavoriteKind.LocalMedia }.mapTo(HashSet()) { it.target }
        val folders = library.folders.filter { it.path in folderPaths }
        val files = library.items.filter { it.uri in fileUris && it.folderPath !in folderPaths }
        if (folders.isEmpty() && files.isEmpty()) return
        scope.launch {
            Toast.makeText(context, R.string.private_moving, Toast.LENGTH_SHORT).show()
            var move = StagedMove.None
            var failed = 0
            val loose = privateStore.stage(files, parentId)
            move += loose.move
            failed += loose.failed
            for (folder in folders) {
                val staged = privateStore.stage(folder.items, parentId, folder.name, folder.path)
                move += staged.move
                failed += staged.failed
            }
            if (failed > 0) {
                Toast.makeText(context, context.getString(R.string.private_move_failed, failed), Toast.LENGTH_LONG).show()
            }
            if (move.isEmpty) return@launch
            val request = MediaWriteRequest.MovePrivate(move, folders.map { it.path })
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, move.files.map { it.source })
                pendingMediaWrite = request
                mediaWriteLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            } else {
                val gone = withContext(Dispatchers.IO) {
                    move.files
                        .filter { runCatching { context.contentResolver.delete(it.source, null, null) }.getOrDefault(0) > 0 }
                        .mapTo(HashSet()) { it.key }
                }
                val stuck = move.files.mapTo(HashSet()) { it.key } - gone
                if (stuck.isNotEmpty()) {
                    privateStore.rollback(move, stuck)
                    Toast.makeText(context, R.string.private_move_cancelled, Toast.LENGTH_SHORT).show()
                }
                finishPrivateMove(request)
            }
        }
    }

    // Taking things out of the private space puts the files back into the media library, in the folder they came from.
    val restorePrivate: (Set<String>, List<String>) -> Unit = restore@{ keys, folderIds ->
        if (privateStore.busy) return@restore
        scope.launch {
            Toast.makeText(context, R.string.private_restoring, Toast.LENGTH_SHORT).show()
            val failed = privateStore.restore(keys, folderIds)
            mediaLibrary.refresh()
            if (failed > 0) {
                Toast.makeText(context, context.getString(R.string.private_restore_failed, failed), Toast.LENGTH_LONG).show()
            }
        }
    }

    // Private space is an M Pro feature: adding items and opening the space need the unlock; removing stays allowed.
    val setPrivateGated: (FavoriteItem, Boolean) -> Unit = { item, private ->
        if (!private) {
            privateStore.setPrivate(item, false)
        } else if (!proSettings.unlocked) {
            context.toastProLocked()
        } else {
            movePrivate(listOf(item), PRIVATE_ROOT)
        }
    }

    // Pictures are only ever hidden in this app (marked, never moved): the vault restores files into the video / audio
    // collections, so it cannot hold a picture.
    val setPrivateImage: (FavoriteItem, Boolean) -> Unit = { item, private ->
        if (!private) {
            privateStore.setPrivate(item, false)
        } else if (!proSettings.unlocked) {
            context.toastProLocked()
        } else if (!privateStore.busy) {
            privateStore.add(listOf(item), PRIVATE_ROOT)
        }
    }

    // The more menu's 加入到隐私空间 on a selection: the same gate and the same move, for all files at once.
    val setPrivateGatedMany: (List<FavoriteItem>) -> Unit = { items ->
        if (items.isEmpty()) {
            // nothing selected
        } else if (!proSettings.unlocked) {
            context.toastProLocked()
        } else {
            movePrivate(items, PRIVATE_ROOT)
        }
    }
    val setPrivateImageMany: (List<FavoriteItem>) -> Unit = { items ->
        if (items.isEmpty()) {
            // nothing selected
        } else if (!proSettings.unlocked) {
            context.toastProLocked()
        } else if (!privateStore.busy) {
            privateStore.add(items, PRIVATE_ROOT)
        }
    }

    // Steps still to ask (videos, then music on Android 14+); each result launches the next one.
    val pendingPermissionSteps = remember { mutableListOf<Array<String>>() }
    var nextPermissionStep by remember { mutableStateOf<Array<String>?>(null) }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasMediaPermission = context.hasMediaPermission()
        nextPermissionStep = pendingPermissionSteps.removeFirstOrNull()
    }
    LaunchedEffect(nextPermissionStep) {
        nextPermissionStep?.let { step ->
            nextPermissionStep = null
            if (step.any { !context.hasPermission(it) }) mediaPermissionLauncher.launch(step)
        }
    }
    val requestMediaPermission: () -> Unit = {
        if (!context.hasMediaPermission()) {
            val steps = mediaPermissionSteps()
            pendingPermissionSteps.clear()
            pendingPermissionSteps.addAll(steps.drop(1))
            mediaPermissionLauncher.launch(steps.first())
        }
    }

    // Permissions can also change in system settings while the app is in the background.
    val activity = context as? ComponentActivity
    val backgroundPlaybackNow = rememberUpdatedState(backgroundPlayback)
    val playerNow = rememberUpdatedState(player)
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMediaPermission = context.hasMediaPermission()
            } else if (event == Lifecycle.Event.ON_STOP) {
                // "Background playback" off: a video stops with the screen (home, lock, app switch).
                // Audio-only playback (music, or a video in listen-only mode) is not affected.
                if (!backgroundPlaybackNow.value) {
                    playerNow.value?.let {
                        if (it.isPlaying && it.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) it.pause()
                    }
                }
                // The private space locks again whenever the app leaves the foreground.
                val index = backStack.indexOfFirst { it is Route.Private }
                if (index >= 0) {
                    while (backStack.size > index) backStack.removeAt(backStack.lastIndex)
                }
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Needed on Android 13+ for the media notification; playback works without it.
    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingPlay = PlayRequest(uri, null, 0L)
            openRoute(Route.Player)
        }
    }

    // The media notification was tapped: show the player on the item that is playing. On a cold start the
    // controller connects a moment later, so the request is only marked handled once the player is there.
    var handledOpenRequest by remember { mutableIntStateOf(0) }
    LaunchedEffect(openPlayerRequest, player) {
        if (openPlayerRequest == handledOpenRequest) return@LaunchedEffect
        val p = player ?: return@LaunchedEffect
        handledOpenRequest = openPlayerRequest
        if (p.mediaItemCount > 0 && pendingPlay == null) openRoute(Route.Player)
    }

    // Starts playback once both the request and the service connection are available.
    LaunchedEffect(pendingPlay, player) {
        val request = pendingPlay ?: return@LaunchedEffect
        val p = player ?: return@LaunchedEffect
        // Tapping the song that is already loaded (playing or paused) must not restart or rewind it:
        // just make sure it is playing and open the player.
        val loadedUri = p.currentMediaItem?.let { (it.localConfiguration?.uri ?: it.requestMetadata.mediaUri)?.toString() }
        val loaded = p.mediaItemCount > 0 &&
            p.playbackState != Player.STATE_IDLE &&
            p.playbackState != Player.STATE_ENDED
        if ((request.queue == null || request.continueIfPlaying) && loaded &&
            sameMedia(loadedUri, request.uri.toString()) &&
            isMusicUri(context, request.uri.toString(), publicLibrary)
        ) {
            if (!p.isPlaying) p.play()
            pendingPlay = null
            return@LaunchedEffect
        }
        // Pick up changed Media3 settings first: the service swaps its player while nothing is on screen.
        p.applyMedia3Settings()
        // Whatever the previous item left on the player (video gesture speed, listen-only mode) must not
        // carry over to the next one: music and video share this player but not their settings.
        // Videos start at the default speed of the gesture settings; music and live streams always at normal speed.
        val startSpeed = if (liveRef.value != null) {
            1f
        } else if (
            isMusicUri(context, request.uri.toString(), publicLibrary) || request.networkAudio ||
            SearchSongs.find(request.uri.toString()) != null
        ) {
            audioOutput.effective(proSettings.unlocked).speed
        } else {
            gestureSettings.defaultSpeed
        }
        if (p.playbackParameters.speed != startSpeed) p.setPlaybackSpeed(startSpeed)
        if (p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)) {
            p.trackSelectionParameters = p.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                .build()
        }
        runCatching {
            // A library song plays with the other audio files of its folder as the queue.
            val current = request.uri.toString()
            val folder = request.queue ?: publicLibrary.music.firstOrNull { it.uri == current }?.let { e ->
                publicLibrary.music
                    .filter { it.folderPath == e.folderPath }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.fileName })
            }
            if (folder != null && folder.size > 1) {
                p.playQueue(
                    context = context,
                    items = folder.map { QueueItem(Uri.parse(it.uri), it.title, it.artist) },
                    startIndex = folder.indexOfFirst { it.uri == current }.coerceAtLeast(0),
                    startPositionMs = request.startPositionMs,
                )
            } else {
                // A song the app resolved before (see SearchSongs) is a network song even when it is replayed from the history.
                p.playUri(
                    context,
                    request.uri,
                    request.title,
                    request.startPositionMs,
                    networkMusic = request.networkAudio || SearchSongs.find(request.uri.toString()) != null,
                    music = isMusicUri(context, request.uri.toString(), publicLibrary) || request.networkAudio ||
                        SearchSongs.find(request.uri.toString()) != null,
                )
            }
        }
        pendingPlay = null
    }

    // A live stream that drops or ends is reconnected a few times, trying the channel's other sources in turn.
    val liveRetrying = stringResource(R.string.live_retrying)
    LaunchedEffect(player) {
        val p = player ?: return@LaunchedEffect
        var attempts = 0
        var channelKey = -1
        var retryJob: Job? = null
        fun retry() {
            val session = liveRef.value ?: return
            val channel = session.channel ?: return
            if (session.index != channelKey) {
                channelKey = session.index
                attempts = 0
            }
            if (retryJob?.isActive == true || attempts >= LIVE_MAX_RETRIES) return
            attempts++
            val round = attempts
            retryJob = launch {
                delay(minOf(2_000L * round, 8_000L))
                val now = liveRef.value ?: return@launch
                if (now.index != session.index) return@launch
                val next = if (channel.urls.size > 1) (now.sourceIndex + 1) % channel.urls.size else now.sourceIndex
                val url = channel.urls.getOrNull(next) ?: return@launch
                Toast.makeText(context, liveRetrying.format(round, LIVE_MAX_RETRIES), Toast.LENGTH_SHORT).show()
                liveSession = now.copy(sourceIndex = next)
                p.playUri(context, Uri.parse(url), channel.name, 0L)
            }
        }
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = retry()

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) attempts = 0
                // A live stream has no end: reaching it means the connection was cut.
                if (playbackState == Player.STATE_ENDED) retry()
            }
        }
        p.addListener(listener)
        try {
            awaitCancellation()
        } finally {
            retryJob?.cancel()
            p.removeListener(listener)
        }
    }

    // Keeps the playback history up to date so Home can offer continue-watching.
    LaunchedEffect(player, history) {
        val p = player ?: return@LaunchedEffect
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (liveRef.value == null) p.saveToHistory(history)
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (liveRef.value == null) p.saveToHistory(history)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) if (liveRef.value == null) p.saveToHistory(history)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    if (liveRef.value == null) p.saveToHistory(history)
                }
            }
        }
        p.addListener(listener)
        try {
            while (isActive) {
                delay(HISTORY_SAVE_INTERVAL_MS)
                if (p.isPlaying) if (liveRef.value == null) p.saveToHistory(history)
            }
        } finally {
            p.removeListener(listener)
        }
    }

    // Play history: a song or video is added when it starts playing (videos are never counted); it earns one "listen" once it has really been
    // heard (wall-clock playing time, so seeking ahead does not help) for more than PlaybackHistory.VALID_FRACTION
    // of its length. Looping or replaying the same song starts a new round.
    LaunchedEffect(player, history) {
        val p = player ?: return@LaunchedEffect
        var heardMs = 0L
        var opened = false
        var counted = false
        var trackedUri: String? = null
        fun resetRound() {
            heardMs = 0L
            opened = false
            counted = false
        }
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = resetRound()

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) resetRound()
            }
        }
        p.addListener(listener)
        try {
            var last = android.os.SystemClock.elapsedRealtime()
            while (isActive) {
                delay(LISTEN_TICK_MS)
                val now = android.os.SystemClock.elapsedRealtime()
                val elapsed = (now - last).coerceIn(0L, 2 * LISTEN_TICK_MS)
                last = now
                if (!p.isPlaying || liveRef.value != null) continue
                // The tracks of an item are unknown until it is ready. Videos are listed but never counted.
                if (p.currentTracks.isEmpty) continue
                val isVideo = p.currentTracks.containsType(C.TRACK_TYPE_VIDEO)
                val item = p.currentMediaItem ?: continue
                val uri = (item.localConfiguration?.uri ?: item.requestMetadata.mediaUri)?.toString() ?: continue
                if (uri != trackedUri) {
                    trackedUri = uri
                    resetRound()
                }
                val title = item.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
                    ?: uri.substringAfterLast('/').substringBefore('?')
                val artist = item.mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() }
                if (!opened) {
                    history.markOpened(uri, title, artist, isVideo)
                    opened = true
                }
                if (isVideo) continue
                heardMs += elapsed
                val duration = p.duration
                if (!counted && duration > 0L && heardMs > duration * PlaybackHistory.VALID_FRACTION) {
                    history.addValidListen(uri, title, artist)
                    counted = true
                }
            }
        } finally {
            p.removeListener(listener)
        }
    }

    // Writes the current position of an Emby item back to the server, so Continue Watching and played
    // states stay in sync. Direct-play URLs are opaque, so the target is armed when the Emby screen asks
    // to play an item and matched against the player's current URI.
    LaunchedEffect(player, embyPlayback) {
        val p = player ?: return@LaunchedEffect
        val target = embyPlayback ?: return@LaunchedEffect
        val source = remoteSources[target.sourceId]
        val provider = source?.let { createRemoteProvider(it) } as? EmbyProvider
        if (provider == null) {
            embyPlayback = null
            return@LaunchedEffect
        }
        var started = false
        // The last position seen while this item was the one playing: switching episodes in the player moves the
        // controller to the next item before this effect is cancelled.
        var lastPosition = 0L
        try {
            // The pending playback is handed to the controller a frame or two after the card is pressed.
            var waited = 0
            while (isActive && p.currentUriString() != target.url && waited < 60) {
                delay(500L)
                waited++
            }
            if (p.currentUriString() != target.url) {
                embyPlayback = null
                return@LaunchedEffect
            }
            while (isActive) {
                if (p.currentUriString() != target.url) {
                    embyPlayback = null
                    return@LaunchedEffect
                }
                val position = p.currentPosition.coerceAtLeast(0L)
                lastPosition = position
                val paused = !p.isPlaying
                if (!started && p.playbackState == Player.STATE_READY) {
                    reportEmbyQuietly {
                        provider.reportPlaying(target.itemId, position, target.playSessionId)
                    }
                    started = true
                } else if (started) {
                    reportEmbyQuietly {
                        provider.reportProgress(target.itemId, position, paused, target.playSessionId)
                    }
                }
                if (p.playbackState == Player.STATE_ENDED) {
                    reportEmbyQuietly {
                        provider.reportStopped(target.itemId, position, target.playSessionId)
                    }
                    started = false
                    embyPlayback = null
                    return@LaunchedEffect
                }
                delay(HISTORY_SAVE_INTERVAL_MS)
            }
        } finally {
            if (started) {
                withContext(NonCancellable) {
                    reportEmbyQuietly {
                        provider.reportStopped(
                            target.itemId,
                            if (p.currentUriString() == target.url) p.currentPosition.coerceAtLeast(0L) else lastPosition,
                            target.playSessionId,
                        )
                    }
                }
            }
        }
    }

    // Audio that is playing right now (music, or a video played as audio only) for the bottom bar's cover
    // button. Null once playback stops, so the bar goes back to its search button.
    var nowPlaying by remember { mutableStateOf<NowPlaying?>(null) }
    DisposableEffect(player) {
        val p = player
        if (p == null) {
            nowPlaying = null
            return@DisposableEffect onDispose { }
        }
        fun refresh() {
            // A streamed song's cover arrives after it started: keep it with its history entry too.
            p.currentMediaItem?.let { current ->
                val currentUri = (current.localConfiguration?.uri ?: current.requestMetadata.mediaUri)?.toString()
                val currentArt = current.mediaMetadata.artworkUri?.toString()
                if (currentUri != null && currentArt != null) history.setArtwork(currentUri, currentArt)
            }
            val active = p.mediaItemCount > 0 &&
                p.playbackState != Player.STATE_IDLE &&
                p.playbackState != Player.STATE_ENDED
            val tracks = p.currentTracks
            val hasVideo = tracks.containsType(C.TRACK_TYPE_VIDEO)
            val hasAudio = tracks.containsType(C.TRACK_TYPE_AUDIO)
            val videoOff = p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)
            val audioOnly = hasAudio && (!hasVideo || videoOff)
            val next = if (active && audioOnly) {
                val item = p.currentMediaItem
                NowPlaying(
                    uri = (item?.localConfiguration?.uri ?: item?.requestMetadata?.mediaUri)?.toString(),
                    // A streamed song's cover, put into its metadata by the playback service once it was found.
                    artwork = item?.mediaMetadata?.artworkUri?.toString(),
                    isVideo = hasVideo,
                    spinning = p.isPlaying,
                )
            } else {
                null
            }
            if (next != nowPlaying) nowPlaying = next
        }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = refresh()
        }
        p.addListener(listener)
        refresh()
        onDispose { p.removeListener(listener) }
    }

    // Where playback of [uri] starts: a remembered position, unless resuming is off or the item was watched to the end.
    fun resumeStartFor(uri: String, startPositionMs: Long, durationMs: Long): Long = when {
        // Remembered positions are for video only: music always starts from the beginning.
        isMusicUri(context, uri, publicLibrary) -> 0L
        !resumePlayback -> 0L
        startPositionMs <= 0L -> 0L
        durationMs > 0L && startPositionMs >= durationMs - RESUME_MARGIN_MS -> 0L
        else -> startPositionMs
    }

    fun startMedia(
        uri: String,
        title: String?,
        startPositionMs: Long,
        durationMs: Long = 0L,
        // Network sources hand in their own list; a library video gets the other videos of its folder.
        playlist: VideoPlaylist? = null,
    ) {
        // Starting anything other than the armed Emby item ends its progress session.
        if (embyPlayback != null && embyPlayback?.url != uri) embyPlayback = null
        val position = resumeStartFor(uri, startPositionMs, durationMs)
        videoPlaylist = playlist ?: localVideoPlaylist(publicLibrary, uri, history)
        pendingPlay = PlayRequest(Uri.parse(uri), title, position)
        // Push right away, while the pressed card is still the active expansion source; the page shows a
        // black loading surface until the pending playback has been handed to the player.
        openRoute(Route.Player)
        requestNotificationPermission()
    }

    // "Open with" / the share menu of another app: play what it handed over, once per request.
    var handledExternal by remember { mutableStateOf<com.rosenii.player.ExternalOpen?>(null) }
    LaunchedEffect(externalOpen, player) {
        val request = externalOpen ?: return@LaunchedEffect
        if (request === handledExternal || player == null) return@LaunchedEffect
        handledExternal = request
        val first = request.items.firstOrNull() ?: return@LaunchedEffect
        if (request.items.size == 1) {
            val target = first.uri.toString()
            startMedia(target, first.title, history.positionFor(target))
        } else {
            // Several shared files play one after another, starting with the first.
            val queue = request.items.mapIndexed { index, item ->
                val name = item.title ?: item.uri.lastPathSegment.orEmpty()
                MediaEntry(
                    id = -1L - index, uri = item.uri.toString(), fileName = name, title = name, artist = null, album = null,
                    durationMs = 0L, dateAddedMs = 0L, sizeBytes = 0L, mimeType = item.mime, folderPath = "", folderName = "",
                    isVideo = item.mime?.startsWith("video", ignoreCase = true) == true,
                )
            }
            if (embyPlayback != null) embyPlayback = null
            videoPlaylist = null
            pendingPlay = PlayRequest(first.uri, first.title, 0L, queue = queue)
            openRoute(Route.Player)
            requestNotificationPermission()
        }
    }


    // Pulling Home down asks for a fingerprint / face / screen lock before the private space opens.
    val authTitle = stringResource(R.string.private_auth_title)
    val authSubtitle = stringResource(R.string.private_auth_subtitle)
    val authCancel = stringResource(R.string.action_cancel)
    val authUnavailable = stringResource(R.string.private_auth_unavailable)
    var authenticating by remember { mutableStateOf(false) }
    val legacyAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        authenticating = false
        if (result.resultCode == Activity.RESULT_OK) openRoute(Route.Private())
    }
    val requestPrivateSpace: () -> Unit = request@{
        if (!proSettings.unlocked) {
            context.toastProLocked()
            return@request
        }
        if (authenticating || backStack.any { it is Route.Private }) return@request
        authenticating = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PrivateAuth.prompt(context, authTitle, authSubtitle, authCancel) { result ->
                authenticating = false
                when (result) {
                    PrivateAuthResult.Success -> openRoute(Route.Private())
                    PrivateAuthResult.Cancelled -> Unit
                    PrivateAuthResult.Unavailable ->
                        Toast.makeText(context, authUnavailable, Toast.LENGTH_LONG).show()

                    is PrivateAuthResult.Failed ->
                        Toast.makeText(context, result.message ?: authUnavailable, Toast.LENGTH_LONG).show()
                }
            }
        } else {
            val intent = PrivateAuth.legacyCredentialIntent(context, authTitle, authSubtitle)
            if (intent == null) {
                authenticating = false
                Toast.makeText(context, authUnavailable, Toast.LENGTH_LONG).show()
            } else {
                legacyAuthLauncher.launch(intent)
            }
        }
    }

    val sourceMissing = stringResource(R.string.favorite_source_missing)
    // Filled in below, once the music-site playback machinery it needs has been declared.
    val netSongOpener = remember { arrayOfNulls<(FavoriteItem, List<FavoriteItem>) -> Unit>(1) }
    // Set for one netSongOpener call that must start the queue without opening the player.
    val netSongStay = remember { booleanArrayOf(false) }
    // Uri the last network-music queue started with: what the favorites queued behind it wait for.
    val lastNetStart = remember { arrayOfNulls<String>(1) }
    // The song a search result tap started or joined (null until it is resolved), and the favorites' follower queue
    // (defined further down) that the rest of the loaded results are handed to.
    val lastSearchStart = remember { arrayOfNulls<String>(1) }
    val queueFollowersRef = remember { arrayOfNulls<(List<FavoriteItem>, String) -> Unit>(1) }
    val remotePlayFailed = stringResource(R.string.remote_play_failed)
    // Opens a favorite: local files play, local folders open the library at that folder, network
    // folders open the source at that directory and network files are resolved through their provider.
    val openFavorite: (FavoriteItem) -> Unit = { item ->
        when (item.kind) {
            FavoriteKind.LocalMedia -> if (mediaLibrary.library.images.any { it.uri == item.target }) {
                openImageViewer(listOf(ViewerImage(item.name, item.target)), 0)
            } else {
                startMedia(
                    uri = item.target,
                    title = item.name,
                    startPositionMs = history.positionFor(item.target),
                    durationMs = mediaLibrary.library.items.firstOrNull { it.uri == item.target }?.durationMs ?: 0L,
                )
            }

            FavoriteKind.LocalFolder -> openRoute(Route.Library(LibraryKind.Folders, item.target))

            FavoriteKind.NetworkSong -> if (!proSettings.unlocked) context.toastProLocked() else netSongOpener[0]?.invoke(item, emptyList())

            FavoriteKind.DiscoverSheet, FavoriteKind.DiscoverArtist -> if (!proSettings.unlocked) context.toastProLocked() else scope.launch {
                val source = withContext(Dispatchers.IO) {
                    MusicPluginEngine.sourceOf(item.siteKey, AudioSources.list(SubscriptionStore(context).load()))
                }
                if (source == null) {
                    Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                // Straight to the chart / playlist / artist page the favorite was saved from.
                val sheet = item.toPluginSheet(source)
                DiscoverCache.open(sheet)
                openRoute(Route.DiscoverList(source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum))
            }

            FavoriteKind.VodSite -> if (!proSettings.unlocked) context.toastProLocked() else scope.launch {
                val entry = withContext(Dispatchers.IO) {
                    VodAggregate.sites(SubscriptionStore(context).load()).firstOrNull { it.name == item.target }
                }
                if (entry == null) {
                    Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                vodSites[entry.name] = entry
                openRoute(Route.Vod(entry.name))
            }

            FavoriteKind.VodTitle -> if (!proSettings.unlocked) context.toastProLocked() else scope.launch {
                val entry = withContext(Dispatchers.IO) {
                    VodAggregate.sites(SubscriptionStore(context).load()).firstOrNull { it.name == item.siteKey }
                }
                if (entry == null) {
                    Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                vodSites[entry.name] = entry
                openRoute(Route.Vod(entry.name, item.target))
            }

            FavoriteKind.EmbyTitle -> scope.launch {
                val source = withContext(Dispatchers.IO) {
                    NetworkSourceStore(context).load().firstOrNull { it.id == item.sourceId }
                }
                if (source == null) {
                    Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                remoteSources[source.id] = source
                openRoute(Route.Remote(source.id, item.target))
            }

            FavoriteKind.VodLive -> if (!proSettings.unlocked) context.toastProLocked() else scope.launch {
                val entry = withContext(Dispatchers.IO) {
                    VodAggregate.lives(SubscriptionStore(context).load())
                        .firstOrNull { it.live.url == item.target && it.name == item.name }
                }
                if (entry == null) {
                    Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                iptvLists[VodLiveChecker.key(entry)] = entry
                openRoute(Route.Iptv(VodLiveChecker.key(entry)))
            }

            FavoriteKind.RemoteFolder, FavoriteKind.RemoteFile -> scope.launch {
                val source = withContext(Dispatchers.IO) {
                    NetworkSourceStore(context).load().firstOrNull { it.id == item.sourceId }
                }
                if (source == null) {
                    Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (item.kind == FavoriteKind.RemoteFolder) {
                    remoteSources[source.id] = source
                    openRoute(Route.Remote(source.id, item.target))
                } else {
                    try {
                        val provider = createRemoteProvider(source)
                            ?: throw RemoteException(RemoteException.Reason.InvalidAddress)
                        val parent = item.target.substringBeforeLast('/', "")
                        val file = provider.list(parent).firstOrNull { it.path == item.target }
                            ?: throw RemoteException(RemoteException.Reason.NotFound)
                        val url = provider.playbackUrl(file)
                        if (source.type == NetworkSourceType.Emby) {
                            embyPlayback = EmbyPlaybackTarget(
                                sourceId = source.id,
                                itemId = item.target.substringAfterLast('/'),
                                url = url,
                                playSessionId = UUID.randomUUID().toString(),
                            )
                        }
                        startMedia(url, item.name, history.positionFor(url))
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // The "+" of a music card: queue the song right after the playing one, or just play it when nothing is queued.
    val queuedNextText = stringResource(R.string.queue_added_next)
    val playNext: (MediaEntry) -> Unit = { entry ->
        val p = player
        if (p != null && p.playNext(QueueItem(Uri.parse(entry.uri), entry.title, entry.artist))) {
            Toast.makeText(context, queuedNextText, Toast.LENGTH_SHORT).show()
        } else {
            startMedia(entry.uri, entry.title, 0L, entry.durationMs)
        }
    }
    val playAll: (List<MediaEntry>) -> Unit = { list ->
        list.firstOrNull()?.let { first ->
            pendingPlay = PlayRequest(Uri.parse(first.uri), first.title, 0L, queue = list)
            openRoute(Route.Player)
            requestNotificationPermission()
        }
    }
    val playAllNext: (List<MediaEntry>) -> Unit = { list ->
        val p = player
        if (list.isNotEmpty()) {
            if (p != null && p.playNextAll(list.map { QueueItem(Uri.parse(it.uri), it.title, it.artist) })) {
                Toast.makeText(context, context.getString(R.string.queue_added_next_count, list.size), Toast.LENGTH_SHORT).show()
            } else {
                playAll(list)
            }
        }
    }

    // Network audio: the tapped file plays with the folder's other audio files queued after it.
    val playRemoteQueue: (List<MediaEntry>, MediaEntry) -> Unit = { list, start ->
        embyPlayback = null
        lastNetStart[0] = start.uri
        pendingPlay = PlayRequest(Uri.parse(start.uri), start.title, 0L, queue = list, continueIfPlaying = true, networkAudio = true)
        openRoute(Route.Player)
        requestNotificationPermission()
    }

    // Settings → Cache and downloads: a downloaded video plays like any local one; a cached song replays from the
    // network music cache (registered under its own identity so the player finds its cached audio).
    val playLocalVideo: (String, String) -> Unit = { uri, title -> startMedia(uri, title, 0L) }
    val playCachedSong: (com.rosenii.player.network.NetworkMusicCache.CachedSong) -> Unit = cached@{ song ->
        val url = song.streamUrl ?: return@cached
        if (song.siteKey.isNotBlank()) {
            SearchSongs.register(
                url,
                SearchSongInfo(
                    siteKey = song.siteKey,
                    siteName = "",
                    itemId = song.itemId,
                    title = song.title,
                    artist = song.artist.ifBlank { null },
                    coverUrl = song.coverUrl,
                    durationMs = 0L,
                    extra = song.extra,
                    quality = song.quality,
                ),
            )
        }
        val entry = MediaEntry(
            id = song.key.hashCode().toLong(),
            uri = url,
            fileName = song.title,
            title = song.title,
            artist = song.artist.ifBlank { null },
            album = null,
            durationMs = 0L,
            dateAddedMs = 0L,
            sizeBytes = 0L,
            mimeType = null,
            folderPath = "",
            folderName = "",
            isVideo = false,
        )
        playRemoteQueue(listOf(entry), entry)
    }

    // Songs resolved after the player started: queued right behind the playing one (in order). The player may
    // still be loading the first song, so a few retries.
    val appendToQueue: (List<MediaEntry>) -> Unit = { list ->
        scope.launch {
            repeat(20) {
                val p = player
                if (p != null && p.appendAll(list.map { QueueItem(Uri.parse(it.uri), it.title, it.artist) })) return@launch
                delay(500)
            }
        }
    }

    // ---- Music page ↔ bound VOD music sites (Music → More → Bind music sites) ----
    // The page's search lists the bound sites' results under the local ones; they play / queue like any network song.
    val musicBindingStore = remember { MusicBindingStore(context) }
    var musicBoundKeys by remember { mutableStateOf(musicBindingStore.load()) }
    val musicVodLabels = VodLabels(
        latest = stringResource(R.string.vod_latest),
        director = stringResource(R.string.vod_director),
        actor = stringResource(R.string.vod_actor),
        area = stringResource(R.string.vod_area),
    )
    val musicProviders = remember { HashMap<String, EmbyBackend>() }
    val musicProviderFor: (VodSiteEntry) -> EmbyBackend = { entry ->
        musicProviders.getOrPut(entry.bindKey + "|" + entry.site.api) {
            VodProvider(context, entry.site, entry.spider, musicVodLabels)
        }
    }
    // A search result is a title: its first play line is the song, resolved to a stream only when it is played.
    val resolveMusicSong: suspend (NetworkSong) -> Pair<EmbyBackend, String>? = { song ->
        val provider = musicProviderFor(song.site)
        val target = provider.firstPlayable(song.item)
        if (target == null) null else provider to (provider.immediatePlaybackUrl(target) ?: provider.playbackUrl(target))
    }
    val searchSongInfoOf: (NetworkSong, EmbyBackend, String) -> SearchSongInfo = { song, provider, title ->
        SearchSongInfo(
            siteKey = song.site.bindKey,
            siteName = song.site.name,
            itemId = song.item.id,
            title = title,
            artist = SearchSongs.artistOf(song.item),
            coverUrl = provider.imageUrl(song.item, EmbyImageType.Primary),
            durationMs = song.item.runtimeMs,
        )
    }
    // Leaves the player page that was opened ahead of the stream being resolved.
    val abandonResolving: () -> Unit = {
        resolvingPlay = false
        val index = backStack.indexOf(Route.Player)
        if (index >= 0) backStack.removeAt(index)
    }
    // Whether the player holds a queue of music that a song can join (a video or a live channel does not count).
    val queueIsMusic: (Player) -> Boolean = { p ->
        val item = p.currentMediaItem
        val uri = item?.let { (it.localConfiguration?.uri ?: it.requestMetadata.mediaUri)?.toString() }
        p.mediaItemCount > 0 && uri != null && (
            item?.requestMetadata?.extras?.getBoolean(com.rosenii.player.network.NetworkMusicCache.EXTRA) == true ||
                SearchSongs.find(uri) != null ||
                isMusicUri(context, uri, publicLibrary)
            )
    }
    // Plays a song of a search: with [join] it is added to the queue that is playing (and played), otherwise
    // (or when no music queue is playing) it starts a new queue of its own.
    val playSearchedSong: (MediaEntry, Boolean) -> Unit = { entry, join ->
        lastSearchStart[0] = entry.uri
        val p = player
        val joined = join && p != null && queueIsMusic(p) &&
            p.playInQueue(QueueItem(Uri.parse(entry.uri), entry.title, entry.artist))
        if (!joined) {
            AudioFeed.clear()
            playRemoteQueue(listOf(entry), entry)
        }
    }
    // Resolves the song's stream and plays it (the player page is already open and showing its loading surface).
    // [join]: a song tapped in the search results joins the queue instead of replacing it, and the other results
    // of its site are not queued behind it; a favorite opened on its own starts a queue as before.
    // Remembers where a VOD-site song was resolved to (next to its cached audio, like a music source's), and fetches its
    // cover for the cache: the song then replays from the cache without asking its site again, offline too.
    val keepSiteStream: suspend (SearchSongInfo, String) -> Unit = { info, url ->
        val key = com.rosenii.player.network.NetworkMusicCache.keyForSong(info)
        if (key != null) {
            withContext(Dispatchers.IO) {
                com.rosenii.player.network.NetworkMusicCache.rememberStream(
                    context,
                    key,
                    com.rosenii.player.network.PluginMedia(url, emptyMap()),
                )
            }
            com.rosenii.player.network.NetSongMeta.prefetch(context, info)
        }
    }
    val resolveAndPlay: suspend (NetworkSong, Boolean) -> Unit = resolveAndPlay@{ song, join ->
        run {
            try {
                val resolved = resolveMusicSong(song)
                if (resolved == null) {
                    Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                    abandonResolving()
                    return@resolveAndPlay
                }
                val (provider, url) = resolved
                if (provider.isAudioUrl(url)) {
                    val first = AudioFeed.entryFor(song.item, url, song.site.name)
                    val info = searchSongInfoOf(song, provider, first.title)
                    SearchSongs.register(url, info)
                    keepSiteStream(info, url)
                    playSearchedSong(first, join)
                    resolvingPlay = false
                } else {
                    // Not a music site after all: whatever it hands out plays like any other video.
                    resolvingPlay = false
                    startMedia(url, song.item.name, history.positionFor(url))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                abandonResolving()
            }
        }
    }
    // Settings → "Add search results to playlist": what a tapped result does to the play queue (see SearchQueueMode).
    // Only the tapped song joins the queue that is playing; or the loaded results are queued behind it; or a new queue
    // of the tapped song and the loaded results replaces the old one. The results after the tapped one come first, then
    // the ones before it, like the favorites' queue; they are resolved in the background and appended as they are.
    val musicSearchPlay: (NetworkSong, List<NetworkSong>) -> Unit = { song, siblings ->
        resolveJob?.cancel()
        val queueMode = com.rosenii.player.network.SearchQueueMode.mode(context)
        val followers = if (queueMode == com.rosenii.player.network.SearchQueueMode.CURRENT_ONLY) {
            emptyList()
        } else {
            val at = siblings.indexOfFirst { it.item.id == song.item.id && it.site.bindKey == song.site.bindKey }
                .coerceAtLeast(0)
            (siblings.drop(at + 1) + siblings.take(at)).map { other ->
                FavoriteItem(
                    kind = FavoriteKind.NetworkSong,
                    name = other.item.displayTitle,
                    target = other.item.id,
                    thumbnailUri = musicProviderFor(other.site).imageUrl(other.item, EmbyImageType.Primary),
                    siteKey = other.site.bindKey,
                    artist = SearchSongs.artistOf(other.item),
                )
            }
        }
        lastSearchStart[0] = null
        // Open the player right away, while the tapped card is still the active expansion source: resolving the
        // stream can take seconds, and a page pushed after that no longer collapses back into the card.
        resolvingPlay = true
        val shownTitle = song.item.displayTitle
        pendingMusic = PendingMusic(shownTitle, searchSongInfoOf(song, musicProviderFor(song.site), shownTitle))
        openRoute(Route.Player)
        resolveJob = scope.launch {
            resolveAndPlay(song, queueMode != com.rosenii.player.network.SearchQueueMode.NEW_LIST)
            if (followers.isNotEmpty()) lastSearchStart[0]?.let { queueFollowersRef[0]?.invoke(followers, it) }
        }
    }
    // What the player page shows of a music-source song before its stream is known (see [PendingMusic]).
    val pendingMusicOf: (AudioSong) -> PendingMusic = { song ->
        PendingMusic(
            song.title,
            SearchSongInfo(
                siteKey = MusicPluginEngine.siteKeyOf(song.source),
                siteName = song.source.name,
                itemId = song.id,
                title = song.title,
                artist = song.artist,
                coverUrl = song.coverUrl,
                durationMs = song.durationMs,
                extra = song.raw,
                quality = com.rosenii.player.network.NetMusicQuality.level(context),
            ),
        )
    }
    // A song of a music source (MusicFree plugin): the player opens at once, then the plugin resolves its stream.
    // Resolves the stream (from the network music cache when the song is completely in it, else through its plugin),
    // registers the song like a site search song (which is what gives its player page the favorite / download
    // buttons) and starts storing its lyrics and cover. Null when the plugin has no stream for it.
    val prepareAudio: suspend (AudioSong) -> MediaEntry? = prepareAudio@{ song ->
        val level = com.rosenii.player.network.NetMusicQuality.level(context)
        val siteKey = MusicPluginEngine.siteKeyOf(song.source)
        val cacheKey = com.rosenii.player.network.NetworkMusicCache.songKey(siteKey, song.id, level)
        // A song that is completely in the network music cache replays from it: its plugin is not asked again
        // (no wait, and it works offline). Otherwise the plugin resolves it, and the address is kept for next time.
        val media = withContext(Dispatchers.IO) {
            com.rosenii.player.network.NetworkMusicCache.cachedStream(context, cacheKey)
        } ?: MusicPluginEngine.resolve(song, null, level)?.also { resolved ->
            withContext(Dispatchers.IO) {
                com.rosenii.player.network.NetworkMusicCache.rememberStream(context, cacheKey, resolved)
            }
        }
        if (media == null) return@prepareAudio null
        // Streams and downloads of this host send the headers the plugin asked for.
        PlayHeaders.register(media.url, media.headers)
        val info = SearchSongInfo(
            siteKey = siteKey,
            siteName = song.source.name,
            itemId = song.id,
            title = song.title,
            artist = song.artist,
            coverUrl = song.coverUrl,
            durationMs = song.durationMs,
            extra = song.raw,
            quality = level,
        )
        SearchSongs.register(media.url, info)
        com.rosenii.player.network.NetSongMeta.prefetch(context, info)
        song.entry.copy(uri = media.url)
    }
    // Plays the song (the player page is already open and loading). [join]: a song tapped in the search results
    // joins the queue that is playing instead of replacing it; a favorite opened on its own starts a queue.
    val resolveAndPlayAudio: suspend (AudioSong, Boolean) -> Unit = resolveAndPlayAudio@{ song, join ->
        try {
            val entry = prepareAudio(song)
            if (entry == null) {
                Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                abandonResolving()
                return@resolveAndPlayAudio
            }
            playSearchedSong(entry, join)
            resolvingPlay = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.playbackError("Could not play the song", e)
            Toast.makeText(context, e.message?.takeIf { it.isNotBlank() } ?: remotePlayFailed, Toast.LENGTH_SHORT).show()
            abandonResolving()
        }
    }
    val musicAudioPlay: (AudioSong, List<AudioSong>) -> Unit = { song, siblings ->
        resolveJob?.cancel()
        val queueMode = com.rosenii.player.network.SearchQueueMode.mode(context)
        val followers = if (queueMode == com.rosenii.player.network.SearchQueueMode.CURRENT_ONLY) {
            emptyList()
        } else {
            val at = siblings.indexOfFirst { it.id == song.id && it.source.key == song.source.key }.coerceAtLeast(0)
            (siblings.drop(at + 1) + siblings.take(at)).map { other ->
                FavoriteItem(
                    kind = FavoriteKind.NetworkSong,
                    name = other.title,
                    target = other.id,
                    thumbnailUri = other.coverUrl,
                    siteKey = MusicPluginEngine.siteKeyOf(other.source),
                    artist = other.artist,
                    extra = other.raw,
                )
            }
        }
        lastSearchStart[0] = null
        resolvingPlay = true
        pendingMusic = pendingMusicOf(song)
        openRoute(Route.Player)
        resolveJob = scope.launch {
            resolveAndPlayAudio(song, queueMode != com.rosenii.player.network.SearchQueueMode.NEW_LIST)
            if (followers.isNotEmpty()) lastSearchStart[0]?.let { queueFollowersRef[0]?.invoke(followers, it) }
        }
    }
    // [openPlayer]: the Play / shuffle buttons open the player; a playlist's "+" builds the queue and stays on the page.
    val startAudioQueue: (List<AudioSong>, Boolean, Boolean) -> Unit = playAll@{ songs, shuffle, openPlayer ->
        val list = if (shuffle) songs.shuffled() else songs
        val first = list.firstOrNull() ?: return@playAll
        resolveJob?.cancel()
        val followers = list.drop(1).map { other ->
            FavoriteItem(
                kind = FavoriteKind.NetworkSong,
                name = other.title,
                target = other.id,
                thumbnailUri = other.coverUrl,
                siteKey = MusicPluginEngine.siteKeyOf(other.source),
                artist = other.artist,
                extra = other.raw,
            )
        }
        lastSearchStart[0] = null
        resolvingPlay = true
        pendingMusic = pendingMusicOf(first)
        if (openPlayer) openRoute(Route.Player)
        resolveJob = scope.launch {
            resolveAndPlayAudio(first, false)
            val started = lastSearchStart[0] ?: return@launch
            if (followers.isNotEmpty()) queueFollowersRef[0]?.invoke(followers, started)
            if (shuffle) {
                // Starting the queue resets the play mode, so shuffle is switched on once it is in place.
                repeat(20) {
                    val p = player
                    if (p != null && pendingPlay == null && p.currentMediaItem != null) {
                        p.shuffleModeEnabled = true
                        p.repeatMode = Player.REPEAT_MODE_ALL
                        com.rosenii.player.player.MusicPlayMode.save(context, com.rosenii.player.player.MusicPlayMode.SHUFFLE)
                        return@launch
                    }
                    delay(250)
                }
            }
        }
    }
    val musicAudioPlayAll: (List<AudioSong>, Boolean) -> Unit = { songs, shuffle -> startAudioQueue(songs, shuffle, true) }
    // The "+" of a playlist / artist page: a new play queue of all its songs; the page stays where it is.
    val musicAudioQueueAll: (List<AudioSong>) -> Unit = { songs ->
        if (songs.isNotEmpty()) {
            startAudioQueue(songs, false, false)
            Toast.makeText(context, context.getString(R.string.queue_new_list_count, songs.size), Toast.LENGTH_SHORT).show()
        }
    }
    // A favorite whose audio is completely in the network music cache: its stream entry, without asking its site / music
    // source (which is what makes it playable offline, and instant online). Null when it is not (fully) cached.
    val cachedFavoriteEntry: suspend (FavoriteItem) -> MediaEntry? = { item ->
        val plugin = MusicPluginEngine.isAudioSiteKey(item.siteKey)
        val level = com.rosenii.player.network.NetMusicQuality.level(context)
        val media = withContext(Dispatchers.IO) {
            com.rosenii.player.network.NetworkMusicCache.cachedStream(
                context,
                com.rosenii.player.network.NetworkMusicCache.keyForItem(item.siteKey, item.target, level),
            )
        }
        if (media == null) {
            null
        } else {
            PlayHeaders.register(media.url, media.headers)
            SearchSongs.register(
                media.url,
                SearchSongInfo(
                    siteKey = item.siteKey,
                    siteName = "",
                    itemId = item.target,
                    title = item.name,
                    artist = item.artist,
                    coverUrl = item.thumbnailUri,
                    durationMs = 0L,
                    extra = item.extra,
                    quality = if (plugin) level else "",
                ),
            )
            MediaEntry(
                id = item.target.hashCode().toLong(),
                uri = media.url,
                fileName = item.name,
                title = item.name,
                artist = item.artist,
                album = null,
                durationMs = 0L,
                dateAddedMs = 0L,
                sizeBytes = 0L,
                mimeType = null,
                folderPath = "",
                folderName = "",
                isVideo = false,
            )
        }
    }
    // The site song a VodTitle-style music favorite stands for (resolved to a stream only when it is played).
    val favoriteVodSong: (FavoriteItem, VodSiteEntry) -> NetworkSong = { item, site ->
        val title = EmbyItem(
            id = item.target,
            name = item.name,
            type = "Series",
            isFolder = true,
            mediaType = null,
            overview = null,
            genres = emptyList(),
            productionYear = 0,
            runtimeMs = 0L,
            officialRating = item.artist,
            communityRating = 0f,
            imageTag = item.thumbnailUri,
            backdropTag = null,
            parentId = null,
            seriesName = null,
            seasonNumber = 0,
            episodeNumber = 0,
            played = false,
            resumeMs = 0L,
            playedPercentage = 0f,
        )
        NetworkSong(
            site = site,
            item = title,
            entry = MediaEntry(
                id = item.target.hashCode().toLong(),
                uri = "netsearch:${site.bindKey}:${item.target}",
                fileName = item.name,
                title = item.name,
                artist = item.artist,
                album = null,
                durationMs = 0L,
                dateAddedMs = 0L,
                sizeBytes = 0L,
                mimeType = null,
                folderPath = site.name,
                folderName = site.name,
                isVideo = false,
            ),
            coverUrl = item.thumbnailUri,
        )
    }
    // Whether the player's queue holds the song that [uri] names.
    val queueHas: (Player, String) -> Boolean = { p, uri ->
        (0 until p.mediaItemCount).any { i ->
            val m = p.getMediaItemAt(i)
            sameMedia((m.localConfiguration?.uri ?: m.requestMetadata.mediaUri)?.toString(), uri)
        }
    }
    // The songs that follow the one that was tapped (the rest of a playlist / favorites / search results) are put into the
    // play queue all at once and WITHOUT being resolved: local songs as they are, every site / music-source song as a
    // cheap placeholder (see LazySong) that the playback service resolves only when the song is about to play. Resolving
    // them here, a few at a time, is what made a new queue slow to fill and lose the songs whose lookup failed.
    val favoriteQueueJob = remember { arrayOfNulls<Job>(1) }
    val lazyQueueItem: (FavoriteItem, String) -> QueueItem = { item, level ->
        val plugin = MusicPluginEngine.isAudioSiteKey(item.siteKey)
        QueueItem(
            LazySong.uriFor(
                SearchSongInfo(
                    siteKey = item.siteKey,
                    siteName = "",
                    itemId = item.target,
                    title = item.name,
                    artist = item.artist,
                    coverUrl = item.thumbnailUri,
                    durationMs = 0L,
                    extra = item.extra,
                    // Part of a music-source song's identity in the network music cache (see NetworkMusicCache.keyForSong).
                    quality = if (plugin) level else "",
                ),
            ),
            item.name,
            item.artist,
        )
    }
    // Adds [items] behind the playing queue once [ready] says the queue they belong to is the one that plays (the tapped
    // song has replaced the old queue). A few hundred at a time: one huge call would block the UI and the player's binder.
    val appendQueueChunks: suspend (List<QueueItem>, (Player) -> Boolean) -> Unit = append@{ items, ready ->
        for (chunk in items.chunked(QUEUE_APPEND_CHUNK)) {
            var done = false
            repeat(20) {
                if (!done) {
                    val p = player
                    if (p != null && pendingPlay == null && ready(p)) done = p.appendAll(chunk)
                    if (!done) delay(500)
                }
            }
            if (!done) return@append
            delay(20)
        }
    }
    val queueFavoriteFollowers: (List<FavoriteItem>, String) -> Unit = { followers, firstUri ->
        favoriteQueueJob[0]?.cancel()
        val list = if (proSettings.unlocked) followers else followers.filter { it.kind == FavoriteKind.LocalMedia }
        if (list.isNotEmpty()) {
            favoriteQueueJob[0] = scope.launch {
                val byUri = mediaLibrary.library.items.associateBy { it.uri }
                val level = com.rosenii.player.network.NetMusicQuality.level(context)
                val items = list.mapNotNull { item ->
                    when (item.kind) {
                        FavoriteKind.LocalMedia -> byUri[item.target]?.let { QueueItem(Uri.parse(it.uri), it.title, it.artist) }
                        FavoriteKind.NetworkSong -> lazyQueueItem(item, level)
                        else -> null
                    }
                }
                appendQueueChunks(items) { p -> queueHas(p, firstUri) }
            }
        }
    }
    // More songs of a list that was already played / queued (the playlist pages that had not been loaded yet): added behind
    // that queue, unresolved like the rest, while the song [anchor] of the list is still in the queue that plays.
    val queueHasSong: (Player, String) -> Boolean = { p, key ->
        (0 until p.mediaItemCount).any { i ->
            val m = p.getMediaItemAt(i)
            val uri = (m.localConfiguration?.uri ?: m.requestMetadata.mediaUri)?.toString()
            uri != null && SearchSongs.find(uri)?.let { "${it.siteKey}\u0000${it.itemId}" } == key
        }
    }
    val appendAudioNow: suspend (AudioSong, List<AudioSong>) -> Unit = append@{ anchor, more ->
        if (more.isEmpty()) return@append
        val anchorKey = "${MusicPluginEngine.siteKeyOf(anchor.source)}\u0000${anchor.id}"
        val level = com.rosenii.player.network.NetMusicQuality.level(context)
        val items = more.map { other ->
            lazyQueueItem(
                FavoriteItem(
                    kind = FavoriteKind.NetworkSong,
                    name = other.title,
                    target = other.id,
                    thumbnailUri = other.coverUrl,
                    siteKey = MusicPluginEngine.siteKeyOf(other.source),
                    artist = other.artist,
                    extra = other.raw,
                ),
                level,
            )
        }
        // The songs that were loaded when the list was played go in first (their job starts the moment the tapped song is
        // in the queue), so the pages that follow them keep the list's order.
        var waited = 0
        while (waited++ < 40) {
            val p = player
            if (p != null && pendingPlay == null && queueHasSong(p, anchorKey)) break
            delay(250)
        }
        favoriteQueueJob[0]?.join()
        appendQueueChunks(items) { p -> queueHasSong(p, anchorKey) }
    }
    val musicQueueRemainingPages: (PluginSheet, Int, List<AudioSong>) -> Unit = { sheet, loadedPage, played ->
        val anchor = played.firstOrNull()
        if (anchor != null) {
            scope.launch {
                val known = played.mapTo(HashSet()) { it.id }
                var page = loadedPage
                while (page < QUEUE_MAX_PAGES) {
                    page++
                    val next = try {
                        MusicPluginEngine.sheetSongs(sheet, page)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        break
                    }
                    // A page with nothing new ends the list (some plugins ignore the page number).
                    val fresh = next.songs.filter { known.add(it.id) }
                    if (fresh.isNotEmpty()) appendAudioNow(anchor, fresh)
                    if (next.isEnd || fresh.isEmpty()) break
                }
            }
        }
    }
    queueFollowersRef[0] = queueFavoriteFollowers
    // A favorited site song: the player opens at once (expanding from the tapped card), then the site is looked
    // up again and the song's stream resolved like a fresh search result.
    netSongOpener[0] = { item, followers ->
        resolveJob?.cancel()
        lastNetStart[0] = null
        resolvingPlay = true
        pendingMusic = PendingMusic(
            item.name,
            SearchSongInfo(
                siteKey = item.siteKey,
                siteName = "",
                itemId = item.target,
                title = item.name,
                artist = item.artist,
                coverUrl = item.thumbnailUri,
                durationMs = 0L,
                extra = item.extra,
                quality = if (MusicPluginEngine.isAudioSiteKey(item.siteKey)) {
                    com.rosenii.player.network.NetMusicQuality.level(context)
                } else {
                    ""
                },
            ),
        )
        if (!netSongStay[0]) openRoute(Route.Player)
        netSongStay[0] = false
        resolveJob = scope.launch {
            try {
                // Completely cached: played from the cache, no site / plugin needed (works offline).
                val cachedEntry = cachedFavoriteEntry(item)
                if (cachedEntry != null) {
                    playSearchedSong(cachedEntry, false)
                    resolvingPlay = false
                    lastNetStart[0]?.let { queueFavoriteFollowers(followers, it) }
                    return@launch
                }
                if (MusicPluginEngine.isAudioSiteKey(item.siteKey)) {
                    // A song of a music source (plugin): rebuilt from the favorite and resolved by its plugin again.
                    val source = withContext(Dispatchers.IO) {
                        MusicPluginEngine.sourceOf(item.siteKey, AudioSources.list(SubscriptionStore(context).load()))
                    }
                    if (source == null) {
                        Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                        abandonResolving()
                        return@launch
                    }
                    resolveAndPlayAudio(
                        MusicPluginEngine.songFromFavorite(source, item.target, item.name, item.artist, item.thumbnailUri, item.extra),
                        false,
                    )
                    lastNetStart[0]?.let { queueFavoriteFollowers(followers, it) }
                    return@launch
                }
                val site = withContext(Dispatchers.IO) {
                    VodAggregate.sites(SubscriptionStore(context).load()).firstOrNull { it.bindKey == item.siteKey }
                }
                if (site == null) {
                    Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                    abandonResolving()
                    return@launch
                }
                val song = favoriteVodSong(item, site)
                resolveAndPlay(song, false)
                lastNetStart[0]?.let { queueFavoriteFollowers(followers, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                abandonResolving()
            }
        }
    }

    // A song tapped in the Music tab of "My favorites": the favorites list (local, site and music-source songs alike)
    // becomes the play queue, in list order starting at the tapped song and wrapping around.
    val playFavoriteMusic: (List<FavoriteItem>, FavoriteItem) -> Unit = { items, start ->
        val index = items.indexOfFirst { it.key == start.key }
        if (index < 0 || items.size < 2) {
            openFavorite(start)
        } else {
            val ordered = items.drop(index) + items.take(index)
            if (start.kind == FavoriteKind.NetworkSong) {
                if (!proSettings.unlocked) context.toastProLocked() else netSongOpener[0]?.invoke(start, ordered.drop(1))
            } else {
                val byUri = mediaLibrary.library.items.associateBy { it.uri }
                val first = byUri[start.target]
                if (first == null) {
                    openFavorite(start)
                } else {
                    // The run of local songs at the front can be queued right away; the rest joins when resolved.
                    val leading = ordered.takeWhile { it.kind == FavoriteKind.LocalMedia }
                    val lead = leading.mapNotNull { byUri[it.target] }
                    AudioFeed.clear()
                    embyPlayback = null
                    pendingPlay = PlayRequest(Uri.parse(first.uri), first.title, 0L, queue = lead)
                    openRoute(Route.Player)
                    requestNotificationPermission()
                    queueFavoriteFollowers(ordered.drop(leading.size), first.uri)
                }
            }
        }
    }

    // The "+" of a playlist page: a new play queue of all its songs; the page stays where it is.
    val queueFavorites: (List<FavoriteItem>) -> Unit = queue@{ items ->
        val byUri = mediaLibrary.library.items.associateBy { it.uri }
        val list = items.filter {
            if (it.kind == FavoriteKind.LocalMedia) it.target in byUri else proSettings.unlocked
        }
        val start = list.firstOrNull()
        if (start == null) {
            if (items.isNotEmpty()) context.toastProLocked()
            return@queue
        }
        if (start.kind == FavoriteKind.NetworkSong) {
            netSongStay[0] = true
            netSongOpener[0]?.invoke(start, list.drop(1))
        } else {
            val first = byUri[start.target] ?: return@queue
            val leading = list.takeWhile { it.kind == FavoriteKind.LocalMedia }
            resolveJob?.cancel()
            resolvingPlay = false
            AudioFeed.clear()
            embyPlayback = null
            pendingPlay = PlayRequest(Uri.parse(first.uri), first.title, 0L, queue = leading.mapNotNull { byUri[it.target] })
            requestNotificationPermission()
            queueFavoriteFollowers(list.drop(leading.size), first.uri)
        }
        Toast.makeText(context, context.getString(R.string.queue_new_list_count, list.size), Toast.LENGTH_SHORT).show()
    }

    // A song tapped in the Music tab of the Play history: like the favorites, the history list (local songs and
    // streamed ones alike) becomes the play queue. A streamed song is recognized by the registry of resolved songs
    // (see SearchSongs) and played the favorites' way, so it is resolved again instead of replaying a stale address.
    // Entries that are neither in the library nor known as streamed songs (deleted files) are left out of the queue.
    val playHistoryMusic: (List<MediaEntry>, MediaEntry) -> Unit = { entries, tapped ->
        val byUri = mediaLibrary.library.items.associateBy { it.uri }
        fun asFavorite(entry: MediaEntry): FavoriteItem? {
            val info = SearchSongs.find(entry.uri)
            return when {
                info != null -> FavoriteItem(
                    kind = FavoriteKind.NetworkSong,
                    name = info.title.ifBlank { entry.title },
                    target = info.itemId,
                    thumbnailUri = info.coverUrl,
                    siteKey = info.siteKey,
                    artist = info.artist ?: entry.artist,
                    extra = info.extra,
                )
                byUri[entry.uri] != null -> byUri.getValue(entry.uri).toFavorite()
                else -> null
            }
        }
        val start = asFavorite(tapped)
        if (start == null) {
            startMedia(
                uri = tapped.uri,
                title = tapped.title,
                startPositionMs = history.positionFor(tapped.uri),
                durationMs = tapped.durationMs,
            )
        } else {
            playFavoriteMusic(entries.mapNotNull(::asFavorite).distinctBy { it.key }, start)
        }
    }

    // Favorite / download buttons of the music screen for a song from a bound music site.
    val downloadStartedText = stringResource(R.string.music_download_started)
    val downloadDoneText = stringResource(R.string.music_download_done)
    val downloadFailedText = stringResource(R.string.music_download_failed)
    val netSongActions = remember(favoritesStore, mediaLibrary) {
        NetSongActions(
            isFavorite = { info -> favoritesStore.isFavorite(networkSongKey(info.siteKey, info.itemId)) },
            setFavorite = { info, favorite ->
                favoritesStore.setFavorite(
                    FavoriteItem(
                        kind = FavoriteKind.NetworkSong,
                        name = info.title,
                        target = info.itemId,
                        thumbnailUri = info.coverUrl,
                        siteKey = info.siteKey,
                        artist = info.artist,
                        extra = info.extra,
                    ),
                    favorite,
                )
            },
            switchQuality = { info, level ->
                // Only a music-source (plugin) song has levels; its plugin resolves the same song again at [level].
                val p = player
                if (p == null || !MusicPluginEngine.isAudioSiteKey(info.siteKey)) {
                    false
                } else {
                    try {
                        val source = withContext(Dispatchers.IO) {
                            MusicPluginEngine.sourceOf(info.siteKey, AudioSources.list(SubscriptionStore(context).load()))
                        }
                        val cacheKey = com.rosenii.player.network.NetworkMusicCache.songKey(info.siteKey, info.itemId, level)
                        val media = withContext(Dispatchers.IO) {
                            com.rosenii.player.network.NetworkMusicCache.cachedStream(context, cacheKey)
                        } ?: source?.let {
                            MusicPluginEngine.resolve(
                                MusicPluginEngine.songFromFavorite(it, info.itemId, info.title, info.artist, info.coverUrl, info.extra),
                                level,
                            )?.also { resolved ->
                                withContext(Dispatchers.IO) {
                                    com.rosenii.player.network.NetworkMusicCache.rememberStream(context, cacheKey, resolved)
                                }
                            }
                        }
                        if (media == null) {
                            false
                        } else {
                            PlayHeaders.register(media.url, media.headers)
                            val switched = info.copy(quality = level)
                            SearchSongs.register(media.url, switched)
                            com.rosenii.player.network.NetSongMeta.prefetch(context, switched)
                            p.replaceCurrent(QueueItem(Uri.parse(media.url), info.title, info.artist), p.currentPosition)
                            true
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                }
            },
            download = { info, queuedUrl ->
                val url = LazySong.streamOf(queuedUrl)
                if (SongDownloader.statusOf(url) == SongDownloader.Status.Idle) {
                    Toast.makeText(context, downloadStartedText, Toast.LENGTH_SHORT).show()
                    scope.launch {
                        val saved = SongDownloader.download(context, url, info)
                        if (saved != null) {
                            Toast.makeText(context, downloadDoneText, Toast.LENGTH_SHORT).show()
                            // The new file joins the local music list.
                            mediaLibrary.refresh()
                        } else {
                            Toast.makeText(context, downloadFailedText, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
        )
    }
    val musicSearchPlayNext: (NetworkSong) -> Unit = { song ->
        scope.launch {
            try {
                val resolved = resolveMusicSong(song)
                if (resolved == null || !resolved.first.isAudioUrl(resolved.second)) {
                    Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val entry = AudioFeed.entryFor(song.item, resolved.second, song.site.name)
                SearchSongs.register(resolved.second, searchSongInfoOf(song, resolved.first, entry.title))
                val p = player
                if (p != null && p.playNext(QueueItem(Uri.parse(entry.uri), entry.title, entry.artist))) {
                    Toast.makeText(context, queuedNextText, Toast.LENGTH_SHORT).show()
                } else {
                    AudioFeed.clear()
                    playRemoteQueue(listOf(entry), entry)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    // The + button of a music source's result: queued right behind the playing song, or played when nothing is queued.
    val musicAudioPlayNext: (AudioSong) -> Unit = { song ->
        scope.launch {
            try {
                val entry = prepareAudio(song)
                if (entry == null) {
                    Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val p = player
                if (p != null && queueIsMusic(p) && p.playNext(QueueItem(Uri.parse(entry.uri), entry.title, entry.artist))) {
                    Toast.makeText(context, queuedNextText, Toast.LENGTH_SHORT).show()
                } else {
                    AudioFeed.clear()
                    playRemoteQueue(listOf(entry), entry)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, e.message?.takeIf { it.isNotBlank() } ?: remotePlayFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val latestMusicPlay by rememberUpdatedState(musicSearchPlay)
    val latestMusicAudioPlay by rememberUpdatedState(musicAudioPlay)
    val latestMusicPlayNext by rememberUpdatedState(musicSearchPlayNext)
    val latestMusicAudioPlayNext by rememberUpdatedState(musicAudioPlayNext)
    val latestMusicAudioPlayAll by rememberUpdatedState(musicAudioPlayAll)
    val latestMusicAudioQueueAll by rememberUpdatedState(musicAudioQueueAll)
    val latestMusicQueueRemaining by rememberUpdatedState(musicQueueRemainingPages)
    val latestMusicProviderFor by rememberUpdatedState(musicProviderFor)
    // M Pro gates subscriptions, so a locked app searches locally only (the binding itself is kept).
    val musicNetworkSearch = remember(musicBoundKeys, proSettings.unlocked) {
        val keys = musicBoundKeys
        MusicNetworkSearch(
            boundKeys = if (proSettings.unlocked) keys else emptySet(),
            setBound = { updated ->
                musicBindingStore.save(updated)
                musicBoundKeys = updated
            },
            resolveSites = { withContext(Dispatchers.IO) { resolveBoundSites(context, keys) } },
            providerFor = { entry -> latestMusicProviderFor(entry) },
            play = { song, siblings -> latestMusicPlay(song, siblings) },
            playNext = { song -> latestMusicPlayNext(song) },
            playAudio = { song, siblings -> latestMusicAudioPlay(song, siblings) },
            playNextAudio = { song -> latestMusicAudioPlayNext(song) },
            playAllAudio = { songs, shuffle -> latestMusicAudioPlayAll(songs, shuffle) },
            queueAllAudio = { songs -> latestMusicAudioQueueAll(songs) },
            queueRemainingPages = { sheet, page, played -> latestMusicQueueRemaining(sheet, page, played) },
        )
    }

    // A music source's queue is fed a batch at a time: when the songs left in the queue run low, the next batch
    // is resolved in the background and added to the end (see AudioFeed).
    DisposableEffect(player) {
        val p = player
        if (p == null) {
            onDispose { }
        } else {
            val feedIfLow = {
                val uri = p.currentMediaItem?.let { (it.localConfiguration?.uri ?: it.requestMetadata.mediaUri)?.toString() }
                if (AudioFeed.owns(uri) && p.mediaItemCount - p.currentMediaItemIndex <= AUDIO_FEED_REMAINING) {
                    AudioFeed.loadNext(appendToQueue)
                }
            }
            val listener = object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = feedIfLow()
            }
            p.addListener(listener)
            onDispose { p.removeListener(listener) }
        }
    }

    // Picking another video in the player's playlist: resolve its URL, then replace what the player is playing.
    val switchPlaylistVideo: (PlaylistEntry) -> Unit = { entry ->
        val current = videoPlaylist
        val p = player
        if (current != null && p != null && entry.key != current.currentKey) {
            scope.launch {
                val target = try {
                    current.resolve(entry)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (target == null) {
                    Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                // The player may have been closed while the URL was being resolved.
                if (videoPlaylist !== current) return@launch
                val embySource = current.embySourceId
                embyPlayback = if (embySource != null && target.embyItemId != null) {
                    EmbyPlaybackTarget(
                        sourceId = embySource,
                        itemId = target.embyItemId,
                        url = target.url,
                        playSessionId = UUID.randomUUID().toString(),
                    )
                } else {
                    null
                }
                videoPlaylist = current.copy(currentKey = entry.key)
                p.playUri(
                    context,
                    Uri.parse(target.url),
                    target.title,
                    resumeStartFor(target.url, target.startMs, target.durationMs),
                )
            }
        }
    }

    // Leaving a video pauses it; a video streamed from the network is also stopped and unloaded, because a paused
    // player keeps downloading ahead until its buffer is full. The position is saved first, so playing it again resumes.
    val stopVideoOnExit: (Player) -> Unit = { p ->
        if (p.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) {
            p.pause()
            val item = p.currentMediaItem
            val scheme = (item?.localConfiguration?.uri ?: item?.requestMetadata?.mediaUri)?.scheme?.lowercase()
            val streamed = scheme != null && scheme != "file" && scheme != "content" && scheme != "android.resource"
            if (streamed) {
                if (liveSession == null) p.saveToHistory(history)
                p.stop()
                p.clearMediaItems()
            }
        }
    }

    val closePlayer: () -> Unit = {
        // Video stops with its screen; audio keeps playing in the background service.
        player?.let(stopVideoOnExit)
        val index = backStack.indexOf(Route.Player)
        if (index >= 0) backStack.removeAt(index)
    }

    val toggleHomePage: (LibraryKind) -> Unit = toggle@{ kind ->
        // Setting a page as Home is an M Pro feature; taking one off the list never is.
        if (!proSettings.unlocked && kind != homePages.active) {
            context.toastProLocked()
            return@toggle
        }
        // Only the page that is the Home tab right now is "set"; one that another page replaced is set again
        // (and becomes the Home tab) rather than taken off the list.
        val updated = if (kind == homePages.active) homePages.unset(kind) else homePages.set(kind)
        homePages = updated
        updated.write(prefs)
        Toast.makeText(
            context,
            if (kind == updated.active) R.string.home_page_set_toast else R.string.home_page_unset_toast,
            Toast.LENGTH_SHORT,
        ).show()
    }

    // 设为应用首页 from an Emby source's home page. Only one Emby source is the Home at a time: setting another source
    // moves it; setting the one that is the Home takes it off.
    val toggleEmbyHome: (Long) -> Unit = { sourceId ->
        if (LibraryKind.Emby == homePages.active && homeEmbySource != sourceId) {
            // Another Emby source was the Home: this one takes over.
            homeEmbySource = sourceId
            prefs.edit().putLong("home_emby_source", sourceId).apply()
            Toast.makeText(context, R.string.home_page_set_toast, Toast.LENGTH_SHORT).show()
        } else if (!proSettings.unlocked && LibraryKind.Emby != homePages.active) {
            context.toastProLocked()
        } else {
            if (LibraryKind.Emby != homePages.active) {
                homeEmbySource = sourceId
                prefs.edit().putLong("home_emby_source", sourceId).apply()
            }
            toggleHomePage(LibraryKind.Emby)
        }
    }

    // 设置-布局-自定义首页: pick the page the Home tab shows (null = the regular Home). Same rules as 设为应用首页
    // in a page's More menu: Pro only, and the list of pages is kept so the bottom bar's long-press menu still works.
    val pickAppHome: (LibraryKind?) -> Unit = pick@{ kind ->
        if (kind == null) {
            val updated = homePages.select(null)
            homePages = updated
            updated.write(prefs)
            return@pick
        }
        if (!proSettings.unlocked) {
            context.toastProLocked()
            return@pick
        }
        if (kind == LibraryKind.Emby) {
            val current = NetworkSourceStore(context).load()
            val valid = current.any { it.id == homeEmbySource && it.type == NetworkSourceType.Emby }
            if (!valid) {
                val first = current.firstOrNull { it.type == NetworkSourceType.Emby }
                if (first == null) {
                    Toast.makeText(context, R.string.settings_custom_home_no_emby, Toast.LENGTH_SHORT).show()
                    return@pick
                }
                homeEmbySource = first.id
                prefs.edit().putLong("home_emby_source", first.id).apply()
            }
        }
        val updated = homePages.set(kind)
        homePages = updated
        updated.write(prefs)
    }

    // The Videos / Music / Folders page. Pushed on the nav stack from Home / Media, and, when it was set as the app's
    // Home from its More menu, embedded as the Home tab ([embedded]) above [bottomPadding] of bottom bar.
    // The library ordered by each page's own sort choice. Done here, once and on a background thread, and not inside
    // the page: sorting every list on the page's first frame held up the opening transition of Media → 音乐 (the
    // first frame is what the transition waits for), so the tap seemed to be answered half a beat late. Until the
    // first result is in the unsorted library is shown, which is only the moment right after the scan.
    val sortVideosView = layoutSettings.videosView
    val sortMusicView = layoutSettings.musicView
    val sortFoldersView = layoutSettings.foldersView
    val sortOpenedAt = remember(history.entries) { history.entries.associate { it.uri to it.updatedAt } }
    val sortedLibrary by produceState(
        publicLibrary, // the initial value
        publicLibrary, sortVideosView, sortMusicView, sortFoldersView, sortOpenedAt,
    ) {
        value = withContext(Dispatchers.Default) {
            publicLibrary.sortedFor(sortVideosView, sortMusicView, sortFoldersView, sortOpenedAt)
        }
    }

    // 图像和写真: pushed from Media, or embedded as the Home tab when it was set as the app's Home.
    val imagesPage: @Composable (Boolean, Dp) -> Unit = { embedded, bottomPadding ->
        ImagesScreen(
            library = publicLibrary,
            loading = mediaLibrary.loading,
            onRefreshLibrary = mediaLibrary::refresh,
            onBack = popRoute,
            onOpenImage = openImageViewer,
            privateKeys = privateKeys,
            onSetPrivate = setPrivateImage,
            onSetPrivateMany = setPrivateImageMany,
            onRenameMedia = { entry, newName ->
                requestMediaWrite(MediaWriteRequest.Rename(Uri.parse(entry.uri), newName))
            },
            onDeleteMedia = { entry ->
                requestMediaWrite(MediaWriteRequest.Delete(listOf(Uri.parse(entry.uri))))
            },
            onDeleteMediaMany = { entries ->
                requestMediaWrite(MediaWriteRequest.Delete(entries.map { Uri.parse(it.uri) }))
            },
            embedded = embedded,
            bottomPadding = bottomPadding,
            isHomePage = LibraryKind.Images == homePages.active,
            onToggleHomePage = { toggleHomePage(LibraryKind.Images) },
        )
    }

    // A VOD site's pages (its home, and what it opens): the Route.Vod page, and, when 聚合 was set as the app's Home
    // ([embedded]), the site's home as the Home tab above [bottomPadding] of bottom bar.
    val vodSitePage: @Composable (VodSiteEntry, String, Boolean, Dp) -> Unit = { siteEntry, path, embedded, bottomPadding ->
        val labels = VodLabels(
            latest = stringResource(R.string.vod_latest),
            director = stringResource(R.string.vod_director),
            actor = stringResource(R.string.vod_actor),
            area = stringResource(R.string.vod_area),
        )
        val provider = remember(siteEntry, labels) { VodProvider(context, siteEntry.site, siteEntry.spider, labels) }
        val siteName = siteEntry.name
        // The home page's「选择站点」capsule: switches to another site of the subscriptions in place.
        // The subscriptions are read off the main thread: parsing them on the page's first frame held up its opening
        // animation (the page stalled, then jumped in). The capsule / row appear as soon as they are ready.
        val loadedSites by rememberSubscriptionSites(context, privateKeys, siteName)
        val siteSwitcher = if (path.isBlank()) loadedSites?.let { loaded ->
            val subs = loaded.subs
            SiteSwitcher(loaded.groups, siteName) { choice ->
                AggregateSelection.set(context, AggregateKind.Site, choice.key)
                if (choice.key != siteName) {
                    VodAggregate.sites(subs).firstOrNull { it.name == choice.key }?.let { picked ->
                        vodSites[picked.name] = picked
                        // The Home tab follows the saved choice by itself; a pushed page is replaced by the new site's.
                        if (!embedded) {
                            popRoute()
                            openRoute(Route.Vod(picked.name))
                        }
                    }
                }
            }
        } else {
            null
        }
        // A title's detail page: the「站点」row offers the other sites of the same subscription that have the title.
        val detailSites = if (path.isNotBlank()) loadedSites?.let { loaded ->
            remember(siteName, loaded) {
                DetailSites(
                    current = siteName,
                    find = { title, onFound ->
                        val names = loaded.groups
                            .firstOrNull { it.id == siteEntry.subscriptionId }
                            ?.choices?.map { it.key }.orEmpty().toSet() - siteName
                        val others = withContext(Dispatchers.Default) { VodAggregate.sites(loaded.subs) }.filter { it.name in names }
                        val wanted = normalizeVodTitle(title)
                        val gate = kotlinx.coroutines.sync.Semaphore(3)
                        kotlinx.coroutines.coroutineScope {
                            others.map { other ->
                                async {
                                    gate.withPermit {
                                        val hit = try {
                                            kotlinx.coroutines.withTimeoutOrNull(20_000L) {
                                                VodProvider(context, other.site, other.spider, labels).search(title)
                                            }?.firstOrNull { normalizeVodTitle(it.displayTitle) == wanted }
                                        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            null
                                        }
                                        if (hit != null) {
                                            vodSites[other.name] = other
                                            onFound(DetailSiteMatch(other.name, hit.id))
                                        }
                                    }
                                }
                            }.awaitAll()
                        }
                    },
                    onSelect = { match ->
                        // Replaces this page: the title opens on the chosen site, and back returns to where this one came from.
                        popRoute()
                        openRoute(Route.Vod(match.site, match.itemId))
                    },
                    // The detail page switches site in place: only its lines and episodes change.
                    open = open@{ match ->
                        val other = vodSites[match.site] ?: return@open null
                        val otherProvider = VodProvider(context, other.site, other.spider, labels)
                        val otherDetail = withContext(Dispatchers.IO) { otherProvider.detail(match.itemId) } ?: return@open null
                        otherProvider to otherDetail
                    },
                )
            }
        } else {
            null
        }
        EmbyBrowseScreen(
            siteSwitcher = siteSwitcher,
            title = siteName,
            provider = provider,
            // Negative, so it never matches a configured network source's id.
            sourceId = -1L - (siteName.hashCode().toLong() and 0x7fffffffL),
            onBack = popRoute,
            onOpenFolder = { itemId ->
                // A page that is already open (a play line visited before) is returned to, not stacked again.
                val target = Route.Vod(siteName, itemId)
                val index = backStack.indexOf(target)
                if (index >= 0) {
                    while (backStack.size - 1 > index) popRoute()
                } else {
                    openRoute(target)
                }
            },
            onPlay = { _, url, name, _, playlist -> startMedia(url, name, history.positionFor(url), playlist = playlist) },
            // Songs of a music site open the music player; the songs after the tapped one join its queue.
            onPlayAudioQueue = playRemoteQueue,
            onAppendAudio = appendToQueue,
            initialPath = path,
            // Cards expand into the Route.Vod page they push, not into a network source's page.
            routeOf = { itemId -> Route.Vod(siteName, itemId) },
            favoriteOf = { item ->
                FavoriteItem(
                    kind = FavoriteKind.VodTitle,
                    name = item.displayTitle,
                    target = item.id,
                    siteKey = siteName,
                    isVideo = true,
                    thumbnailUri = provider.imageUrl(item, EmbyImageType.Primary),
                )
            },
            isFavorite = favoritesStore::isFavorite,
            onToggleFavorite = { favoritesStore.setFavorite(it, !favoritesStore.isFavorite(it.key)) },
            embedded = embedded,
            bottomPadding = bottomPadding,
            detailSites = detailSites,
            // The home page's「更多」menu: 刷新 / 设为应用首页.
            appHome = if (path.isBlank()) {
                AppHomeAction(
                    isAppHome = LibraryKind.Aggregate == homePages.active,
                    onToggle = { toggleHomePage(LibraryKind.Aggregate) },
                )
            } else {
                null
            },
        )
    }

    // 聚合 as the app's Home tab: the home page of the site the 聚合 card shows (and of whichever the capsule switches to).
    val aggregatePage: @Composable (Boolean, Dp) -> Unit = aggregatePage@{ embedded, bottomPadding ->
        val loaded = rememberSubscriptionSites(context, privateKeys, Unit).value ?: return@aggregatePage
        val key = loaded.groups.resolve(AggregateSelection.get(context, AggregateKind.Site))?.key
        val picked = remember(loaded, key) { key?.let { k -> VodAggregate.sites(loaded.subs).firstOrNull { it.name == k } } }
        if (picked == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = stringResource(R.string.aggregate_none), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            return@aggregatePage
        }
        // Pages opened from here (Route.Vod(site, item)) look their site up by name.
        SideEffect { vodSites[picked.name] = picked }
        androidx.compose.runtime.key(picked.name) { vodSitePage(picked, "", embedded, bottomPadding) }
    }

    // An Emby source's pages (its home, and what it opens): the Route.Remote page, and, when it was set as the app's Home
    // ([embedded]), its home as the Home tab above [bottomPadding] of bottom bar.
    val embySourcePage: @Composable (NetworkSource, EmbyProvider, String, Boolean, Dp) -> Unit =
        { source, emby, path, embedded, bottomPadding ->
            EmbyBrowseScreen(
                title = source.name,
                provider = emby,
                sourceId = source.id,
                onBack = popRoute,
                onOpenFolder = { itemId -> openRoute(Route.Remote(source.id, itemId)) },
                onPlay = { itemId, url, name, startMs, playlist ->
                    embyPlayback = EmbyPlaybackTarget(
                        sourceId = source.id,
                        itemId = itemId,
                        url = url,
                        playSessionId = UUID.randomUUID().toString(),
                    )
                    startMedia(url, name, startMs, playlist = playlist)
                },
                initialPath = path,
                favoriteOf = { item ->
                    FavoriteItem(
                        kind = FavoriteKind.EmbyTitle,
                        name = item.displayTitle,
                        target = item.id,
                        sourceId = source.id,
                        isVideo = true,
                        thumbnailUri = emby.imageUrl(item, EmbyImageType.Primary),
                    )
                },
                isFavorite = favoritesStore::isFavorite,
                onToggleFavorite = { favoritesStore.setFavorite(it, !favoritesStore.isFavorite(it.key)) },
                certificateTrusted = source.trustedCertSha256.isNotEmpty(),
                onTrustCertificate = { sha256 ->
                    NetworkSourceStore(context).setTrustedCert(source.id, sha256)
                        ?.let {
                            remoteSources[source.id] = it
                            NetworkAuthRegistry.update(NetworkSourceStore(context).load())
                        }
                },
                embedded = embedded,
                bottomPadding = bottomPadding,
                // The home page's「更多」menu: 刷新 / 设为应用首页.
                appHome = if (path.isBlank()) {
                    AppHomeAction(
                        isAppHome = LibraryKind.Emby == homePages.active && homeEmbySource == source.id,
                        onToggle = { toggleEmbyHome(source.id) },
                    )
                } else {
                    null
                },
            )
        }

    // The Emby source set as the app's Home, as the Home tab.
    val embyHomePage: @Composable (Boolean, Dp) -> Unit = embyHomePage@{ embedded, bottomPadding ->
        val id = homeEmbySource
        val source = remoteSources[id] ?: remember(id) { NetworkSourceStore(context).load().firstOrNull { it.id == id } }
        val emby = source?.takeIf { it.type == NetworkSourceType.Emby }?.let { remember(it) { createRemoteProvider(it) } as? EmbyProvider }
        if (source == null || emby == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = stringResource(R.string.aggregate_none), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            return@embyHomePage
        }
        // Pages opened from here (Route.Remote(id, item)) look their source up by id.
        SideEffect { remoteSources[source.id] = source }
        androidx.compose.runtime.key(source.id) { embySourcePage(source, emby, "", embedded, bottomPadding) }
    }

    val libraryPage: @Composable (LibraryKind, String?, Boolean, Dp, Boolean, () -> Unit) -> Unit =
        libraryPage@{ kind, folderPath, embedded, bottomPadding, showTopSearch, onOpenSearch ->
        if (kind == LibraryKind.Images) {
            imagesPage(embedded, bottomPadding)
            return@libraryPage
        }
        if (kind == LibraryKind.Aggregate) {
            aggregatePage(embedded, bottomPadding)
            return@libraryPage
        }
        if (kind == LibraryKind.Emby) {
            embyHomePage(embedded, bottomPadding)
            return@libraryPage
        }
        // Videos, Music and Folders each keep their own sort / list-grid choice.
        val viewPage = when (kind) {
            LibraryKind.Videos -> ViewPage.Videos
            LibraryKind.Music -> ViewPage.Music
            LibraryKind.Folders, LibraryKind.Images, LibraryKind.Aggregate, LibraryKind.Emby -> ViewPage.Folders
        }
        val pageView = layoutSettings.view(viewPage)
        LibraryScreen(
            kind = kind,
            initialFolderPath = folderPath,
            library = sortedLibrary,
            fileLayout = layoutSettings.layoutFor(viewPage),
            view = pageView,
            onViewChange = { view ->
                val updated = layoutSettings.withView(viewPage, view)
                layoutSettings = updated
                LayoutSettings.write(prefs, updated)
            },
            onPlayAll = playAll,
            onPlayAllNext = playAllNext,
            loading = mediaLibrary.loading,
            hasMediaPermission = hasMediaPermission,
            onRequestPermission = requestMediaPermission,
            onRefreshLibrary = mediaLibrary::refresh,
            onBack = popRoute,
            onOpenFolder = { path -> openRoute(Route.Library(LibraryKind.Folders, path)) },
            onPlay = { entry ->
                startMedia(
                    uri = entry.uri,
                    title = entry.title,
                    startPositionMs = history.positionFor(entry.uri),
                    durationMs = entry.durationMs,
                )
            },
            onRenameMedia = { entry, newName ->
                requestMediaWrite(
                    MediaWriteRequest.Rename(Uri.parse(entry.uri), newName),
                )
            },
            onDeleteMedia = { entry ->
                favoritesStore.remove(favoriteKey(FavoriteKind.LocalMedia, 0L, entry.uri))
                requestMediaWrite(MediaWriteRequest.Delete(listOf(Uri.parse(entry.uri))))
            },
            // The select bar's 全部删除: one system consent request for every selected file.
            onDeleteMediaMany = { entries ->
                entries.forEach { favoritesStore.remove(favoriteKey(FavoriteKind.LocalMedia, 0L, it.uri)) }
                requestMediaWrite(MediaWriteRequest.Delete(entries.map { Uri.parse(it.uri) }))
            },
            favorites = favoritesStore.items,
            onSetFavorite = favoritesStore::setFavorite,
            privateKeys = privateKeys,
            onSetPrivate = setPrivateGated,
            onSetPrivateMany = setPrivateGatedMany,
            // The Music page's first row: the favorited songs, opening "My favorites" on its Music tab.
            favoriteMusicCount = publicFavorites.count { !it.isFolder && !it.isVideo },
            onOpenFavoriteMusic = { openRoute(Route.Favorites(0)) },
            listenHistoryCount = publicListenRecords.count { !it.isVideo },
            onOpenListenHistory = { openRoute(Route.ListenHistory(0)) },
            onOpenDiscover = { openRoute(Route.Discover) },
            onOpenPlaylists = { openRoute(Route.Playlists) },
            embedded = embedded,
            bottomPadding = bottomPadding,
            isHomePage = kind == homePages.active,
            showSearchButton = if (embedded) showTopSearch else true,
            onOpenSearch = onOpenSearch,
            // Inside a single folder the item is hidden; only the Videos / Music / Folders list pages offer it.
            onToggleHomePage = if (folderPath == null) ({ toggleHomePage(kind) }) else null,
        )
    }

    MiuixTheme(controller = controller) {
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        SystemBarsAppearance(isDark || playerOpen)
        // Cold start only: look for a newer release once per process (not when another app opened a file in the player).
        val updater = com.rosenii.player.update.rememberUpdateController()
        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (!com.rosenii.player.update.AppUpdate.autoChecked && externalOpen == null) {
                com.rosenii.player.update.AppUpdate.autoChecked = true
                kotlinx.coroutines.delay(STARTUP_HOUSEKEEPING_DELAY_MS)
                updater.check(manual = false)
            }
        }
        // The Discover pages' floating bar: home button goes back to the app's first page, the capsule opens the player.
        val discoverBarHost = remember(player) {
            DiscoverBarHost(
                player = player,
                onHome = { while (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                onOpenPlayer = { openRoute(Route.Player) },
            )
        }
        CompositionLocalProvider(
            LocalPlayNext provides playNext,
            LocalDiscoverBarHost provides discoverBarHost,
            LocalMusicNetworkSearch provides musicNetworkSearch,
            LocalProUnlocked provides proSettings.unlocked,
        ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NavDisplay(
                backStack = backStack,
                modifier = Modifier.fillMaxSize(),
                onBack = popRoute,
                transition = keepPagesBelowTransition,
                effects = NavDisplayEffects(
                    cornerClipRadius = rememberNavSystemCornerRadius(),
                    backdropColor = MiuixTheme.colorScheme.surface,
                ),
            ) {
                entry<Route.Main> {
                    MainShell(
                        themeMode = themeMode,
                        onThemeModeChange = { themeMode = it },
                        language = language,
                        onLanguageChange = {
                            language = it
                            AppLocale.apply(context, it)
                        },
                        renderMode = renderMode,
                        onRenderModeChange = {
                            renderMode = it
                            prefs.edit().putInt("render_mode", it).apply()
                        },
                        layout = layoutSettings,
                        onLayoutChange = {
                            layoutSettings = it
                            LayoutSettings.write(prefs, it)
                        },
                        resumePlayback = resumePlayback,
                        onResumePlaybackChange = {
                            resumePlayback = it
                            prefs.edit().putBoolean("resume_playback", it).apply()
                        },
                        backgroundPlayback = backgroundPlayback,
                        onBackgroundPlaybackChange = {
                            backgroundPlayback = it
                            prefs.edit().putBoolean("background_playback", it).apply()
                        },
                        filterShortAudio = filterShortAudio,
                        onFilterShortAudioChange = {
                            filterShortAudio = it
                            prefs.edit().putBoolean("filter_short_audio", it).apply()
                        },
                        onOpenGestureSettings = { openRoute(Route.PlayerGestures) },
                        onOpenGlassAppearance = { openRoute(Route.GlassAppearance) },
                        media3Enabled = media3Settings.enabled,
                        onOpenMedia3Settings = { openRoute(Route.Media3Config) },
                        onOpenAudioOutput = { openRoute(Route.AudioOutput) },
                        proUnlocked = proSettings.unlocked,
                        onOpenPro = { openRoute(Route.ProConfig) },
                        onOpenDebug = { openRoute(Route.Debug) },
                        onOpenCacheDownloads = { openRoute(Route.CacheDownloads()) },
                        onOpenAbout = { openRoute(Route.About) },
                        homePages = homePages,
                        onPickAppHome = pickAppHome,
                        onOpenPlaylists = { openRoute(Route.Playlists) },
                        onSelectHomePage = { kind ->
                            val updated = homePages.select(kind)
                            homePages = updated
                            updated.write(prefs)
                        },
                        homePageContent = { kind, bottomPadding, showTopSearch, onSearch -> libraryPage(kind, null, true, bottomPadding, showTopSearch, onSearch) },
                        library = publicLibrary,
                        recent = publicRecent,
                        libraryLoading = mediaLibrary.loading,
                        hasMediaPermission = hasMediaPermission,
                        onRequestMediaPermission = requestMediaPermission,
                        onRefreshLibrary = mediaLibrary::refresh,
                        onOpenLibrary = { openRoute(Route.Library(it)) },
                        onOpenImages = { openRoute(Route.Images) },
                        onPlayMedia = { entry ->
                            startMedia(
                                uri = entry.uri,
                                title = entry.title,
                                startPositionMs = history.positionFor(entry.uri),
                                durationMs = entry.durationMs,
                            )
                        },
                        onPlayRecent = { entry ->
                            startMedia(
                                uri = entry.uri,
                                title = entry.title,
                                startPositionMs = entry.positionMs,
                                durationMs = entry.durationMs,
                            )
                        },
                        onRemoveRecent = { entry -> history.remove(entry.uri) },
                        onOpenFile = { filePicker.launch(arrayOf("video/*", "audio/*")) },
                        onPlayStream = { url ->
                            startMedia(url, url, 0L)
                        },
                        onOpenNetworkSource = { source ->
                            remoteSources[source.id] = source
                            openRoute(Route.Remote(source.id))
                        },
                        onOpenVodSite = { entry ->
                            if (!proSettings.unlocked) {
                                context.toastProLocked()
                                return@MainShell
                            }
                            vodSites[entry.name] = entry
                            openRoute(Route.Vod(entry.name))
                        },
                        onOpenVodResult = { entry, itemId ->
                            if (!proSettings.unlocked) {
                                context.toastProLocked()
                                return@MainShell
                            }
                            vodSites[entry.name] = entry
                            openRoute(Route.Vod(entry.name, itemId))
                        },
                        onOpenLive = { entry ->
                            if (!proSettings.unlocked) {
                                context.toastProLocked()
                                return@MainShell
                            }
                            iptvLists[VodLiveChecker.key(entry)] = entry
                            openRoute(Route.Iptv(VodLiveChecker.key(entry)))
                        },
                        favorites = publicFavorites,
                        onOpenFavorite = openFavorite,
                        onOpenAllFavorites = { openRoute(Route.Favorites()) },
                        onOpenPlayHistory = { openRoute(Route.ListenHistory(0)) },
                        onSetFavorite = favoritesStore::setFavorite,
                        privateKeys = privateKeys,
                        onSetPrivate = setPrivateGated,
                        onPullDownHome = if (layoutSettings.homePullPrivate && proSettings.unlocked) requestPrivateSpace else null,
                        nowPlaying = nowPlaying,
                        onOpenPlayer = { openRoute(Route.Player) },
                    )
                }

                entry<Route.Player>(transition = NavTransitions.Expansion) {
                    val p = player
                    DisposableEffect(Unit) {
                        onDispose {
                            // Leaving while the black loading page is up cancels the queued playback instead
                            // of letting it start invisibly and reopen the player later.
                            pendingPlay = null
                            resolveJob?.cancel()
                            resolvingPlay = false
                            pendingMusic = null
                            liveSession = null
                            videoPlaylist = null
                        }
                    }
                    if (p != null) {
                        DisposableEffect(p) {
                            onDispose {
                                // System back pops the route without going through closePlayer. A page opened on top of
                                // the player (its settings) disposes this entry too, and must not unload the video.
                                if (Route.Player !in backStack) stopVideoOnExit(p)
                                else if (p.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) p.pause()
                            }
                        }
                    }
                    // The network song's page is done with its placeholder once playback has been handed over.
                    LaunchedEffect(pendingPlay, resolvingPlay) {
                        if (pendingPlay == null && !resolvingPlay) pendingMusic = null
                    }
                    val pendingSong = pendingMusic
                    if (pendingPlay != null || resolvingPlay) {
                        // The route expands from the clicked card while playback is still being handed to
                        // the service. A network song shows its music page right away (cover, title, spinner);
                        // anything else keeps a plain dark surface so no stale item flashes.
                        if (pendingSong != null) {
                            MusicLoadingScreen(
                                pending = pendingSong,
                                appDark = isDark,
                                effects = layoutSettings.musicEffects,
                                onClose = closePlayer,
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                        }
                    } else if (p != null) {
                        PlayerScreen(
                            player = p,
                            renderMode = renderMode,
                            gestures = gestureSettings,
                            media3 = media3Settings,
                            onClose = closePlayer,
                            appDark = isDark,
                            musicEffects = layoutSettings.musicEffects,
                            playlist = videoPlaylist,
                            onPlaylistSelect = switchPlaylistVideo,
                            onOpenArtist = { song, name ->
                                // The artist's works page of the song's own music source; the player makes way for it.
                                scope.launch {
                                    val source = withContext(Dispatchers.IO) {
                                        MusicPluginEngine.sourceOf(song.siteKey, AudioSources.list(SubscriptionStore(context).load()))
                                    }
                                    if (source == null) {
                                        Toast.makeText(context, R.string.discover_failed, Toast.LENGTH_SHORT).show()
                                    } else {
                                        // Open at once with the bare name; the page looks up the plugin's own artist
                                        // (avatar, id) in the background instead of making the tap wait for that search.
                                        val sheet = MusicPluginEngine.namedArtistSheet(source, name)
                                        DiscoverCache.open(sheet)
                                        closePlayer()
                                        openRoute(Route.DiscoverList(source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum))
                                    }
                                }
                            },
                            onOpenAlbum = { song, album, artist ->
                                scope.launch {
                                    val source = withContext(Dispatchers.IO) {
                                        MusicPluginEngine.sourceOf(song.siteKey, AudioSources.list(SubscriptionStore(context).load()))
                                    }
                                    val sheet = source?.let { MusicPluginEngine.albumSheet(it, album, artist) }
                                    if (source == null || sheet == null) {
                                        Toast.makeText(context, R.string.discover_album_missing, Toast.LENGTH_SHORT).show()
                                    } else {
                                        DiscoverCache.open(sheet)
                                        closePlayer()
                                        openRoute(Route.DiscoverList(source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum))
                                    }
                                }
                            },
                            live = liveSession,
                            onLiveSwitch = { index, sourceIndex ->
                                val session = liveSession
                                val channel = session?.channels?.getOrNull(index)
                                val url = channel?.urls?.getOrNull(sourceIndex)
                                if (session != null && channel != null && url != null) {
                                    liveSession = session.copy(index = index, sourceIndex = sourceIndex)
                                    p.playUri(context, Uri.parse(url), channel.name, 0L)
                                }
                            },
                            netSong = netSongActions,
                            userPlaylists = playlistStore.playlists,
                            onAddToPlaylist = { target, song -> playlistStore.addSongs(target.id, listOf(song)) },
                            // The music screen's star: only for local files, which is what the Home favorites hold.
                            isFavorite = { uri -> favoritesStore.isFavorite(favoriteKey(FavoriteKind.LocalMedia, 0L, uri)) },
                            onSetFavorite = { uri, name, favorite ->
                                favoritesStore.setFavorite(
                                    FavoriteItem(kind = FavoriteKind.LocalMedia, name = name, target = uri, isVideo = false),
                                    favorite,
                                )
                            },
                        )
                    }
                }

                entry<Route.Favorites>(transition = NavTransitions.Expansion) { route ->
                    FavoritesScreen(
                        initialTab = route.tab,
                        favorites = publicFavorites,
                        library = mediaLibrary.library,
                        fileLayout = layoutSettings.layoutFor(ViewPage.Home),
                        privateKeys = privateKeys,
                        onBack = popRoute,
                        onOpenFavorite = openFavorite,
                        onPlayMusicQueue = playFavoriteMusic,
                        onSetFavorite = favoritesStore::setFavorite,
                        onSetPrivate = setPrivateGated,
                    )
                }

                entry<Route.Discover>(transition = NavTransitions.Expansion) {
                    DiscoverScreen(
                        onBack = popRoute,
                        onOpenPlaylists = { openRoute(Route.Playlists) },
                        onOpenArtists = { openRoute(Route.DiscoverArtists) },
                        onOpenList = { sheet ->
                            DiscoverCache.open(sheet)
                            openRoute(Route.DiscoverList(sheet.source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum))
                        },
                        // A title opens on the bound VOD site's own detail page; 查看更多 opens its category page (c:<id>).
                        onOpenVod = { siteEntry, path ->
                            if (!proSettings.unlocked) {
                                context.toastProLocked()
                            } else {
                                vodSites[siteEntry.name] = siteEntry
                                openRoute(Route.Vod(siteEntry.name, path))
                            }
                        },
                        onOpenIptv = { listEntry, path ->
                            if (!proSettings.unlocked) {
                                context.toastProLocked()
                            } else {
                                val key = VodLiveChecker.key(listEntry)
                                iptvLists[key] = listEntry
                                openRoute(Route.Iptv(key, path))
                            }
                        },
                        onPlayChannel = { listEntry, provider, itemId ->
                            if (!proSettings.unlocked) {
                                context.toastProLocked()
                            } else {
                                scope.launch {
                                    val channels = try {
                                        provider.channels()
                                    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        emptyList()
                                    }
                                    val index = itemId.removePrefix("ch:").toIntOrNull() ?: -1
                                    val url = channels.getOrNull(index)?.urls?.firstOrNull()
                                    if (url == null) {
                                        Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                                        return@launch
                                    }
                                    embyPlayback = null
                                    liveSession = LiveSession(listEntry.name, channels, index)
                                    pendingPlay = PlayRequest(Uri.parse(url), channels[index].name, 0L)
                                    openRoute(Route.Player)
                                    requestNotificationPermission()
                                }
                            }
                        },
                        onPlayAudio = { song, siblings -> latestMusicAudioPlay(song, siblings) },
                        isFavorite = favoritesStore::isFavorite,
                        onToggleFavorite = { favoritesStore.setFavorite(it, !favoritesStore.isFavorite(it.key)) },
                    )
                }

                entry<Route.DiscoverArtists> {
                    ArtistDirectoryScreen(
                        onBack = popRoute,
                        onOpenArtist = { sheet ->
                            DiscoverCache.open(sheet)
                            openRoute(Route.DiscoverList(sheet.source.key, sheet.isTopList, sheet.id, sheet.isArtist, sheet.isAlbum))
                        },
                    )
                }

                entry<Route.DiscoverList> { route ->
                    DiscoverListScreen(
                        sheet = DiscoverCache.opened(route.sourceKey, route.topList, route.id, route.artist, route.album),
                        onBack = popRoute,
                        isFavorite = { shown -> favoritesStore.isFavorite(shown.toDiscoverFavorite().key) },
                        onSetFavorite = { shown, favorite -> favoritesStore.setFavorite(shown.toDiscoverFavorite(), favorite) },
                    )
                }

                entry<Route.ListenHistory>(transition = NavTransitions.Expansion) { route ->
                    ListenHistoryScreen(
                        initialTab = route.tab,
                        records = publicListenRecords,
                        library = publicLibrary,
                        fileLayout = layoutSettings.layoutFor(ViewPage.ListenHistory),
                        view = layoutSettings.listenHistoryView,
                        onViewChange = { view ->
                            val updated = layoutSettings.withView(ViewPage.ListenHistory, view)
                            layoutSettings = updated
                            LayoutSettings.write(prefs, updated)
                        },
                        onBack = popRoute,
                        onPlay = { entry ->
                            startMedia(
                                uri = entry.uri,
                                title = entry.title,
                                startPositionMs = history.positionFor(entry.uri),
                                durationMs = entry.durationMs,
                            )
                        },
                        onPlayMusicQueue = playHistoryMusic,
                        onRemove = history::remove,
                        onClear = { video -> history.clear(video) },
                    )
                }

                entry<Route.Playlists>(transition = NavTransitions.Expansion) {
                    PlaylistsScreen(
                        playlists = playlistStore.playlists,
                        fileLayout = layoutSettings.layoutFor(ViewPage.Playlists),
                        view = layoutSettings.playlistsView,
                        onViewChange = { view ->
                            val updated = layoutSettings.withView(ViewPage.Playlists, view)
                            layoutSettings = updated
                            LayoutSettings.write(prefs, updated)
                        },
                        onBack = popRoute,
                        onOpen = { openRoute(Route.PlaylistDetail(it.id)) },
                        onCreate = { name -> playlistStore.create(name) },
                        onImported = { result ->
                            val playlist = playlistStore.add(result.name, result.coverUrl, result.songs, result.sourceUrl)
                            Toast.makeText(
                                context,
                                context.getString(R.string.playlists_import_done, playlist.songs.size),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        onRename = { id, name -> playlistStore.rename(id, name) },
                        onDelete = { id -> playlistStore.delete(id) },
                        favoriteSheets = publicFavorites.filter { it.kind == FavoriteKind.DiscoverSheet },
                        onOpenFavoriteSheet = openFavorite,
                    )
                }

                entry<Route.PlaylistDetail>(transition = NavTransitions.Expansion) { route ->
                    PlaylistDetailScreen(
                        playlist = playlistStore.get(route.id),
                        library = publicLibrary,
                        onBack = popRoute,
                        onPlay = playFavoriteMusic,
                        onNewQueue = queueFavorites,
                        onPlayNext = playNext@{ item ->
                            if (!proSettings.unlocked) {
                                context.toastProLocked()
                                return@playNext
                            }
                            scope.launch {
                                val source = withContext(Dispatchers.IO) {
                                    MusicPluginEngine.sourceOf(item.siteKey, AudioSources.list(SubscriptionStore(context).load()))
                                }
                                if (source == null) {
                                    Toast.makeText(context, sourceMissing, Toast.LENGTH_SHORT).show()
                                } else {
                                    musicAudioPlayNext(
                                        MusicPluginEngine.songFromFavorite(source, item.target, item.name, item.artist, item.thumbnailUri, item.extra),
                                    )
                                }
                            }
                        },
                        onRemoveSong = { key -> playlistStore.removeSong(route.id, key) },
                        favorites = publicFavorites,
                        onAddSongs = { picked -> playlistStore.addSongs(route.id, picked) },
                        onRename = { name -> playlistStore.rename(route.id, name) },
                        onDelete = {
                            playlistStore.delete(route.id)
                            popRoute()
                        },
                    )
                }

                entry<Route.GlassAppearance> {
                    GlassAppearanceScreen(onBack = popRoute)
                }

                entry<Route.PlayerGestures> {
                    GestureSettingsScreen(
                        settings = gestureSettings,
                        onChange = {
                            gestureSettings = it
                            GestureSettings.write(prefs, it)
                        },
                        onBack = popRoute,
                    )
                }

                entry<Route.Media3Config> {
                    Media3SettingsScreen(
                        settings = media3Settings,
                        onChange = {
                            media3Settings = it
                            Media3Settings.write(prefs, it)
                        },
                        onBack = popRoute,
                    )
                }

                // Shared by the audio output page and the USB exclusive page behind it.
                val changeAudioOutput: (AudioOutputSettings) -> Unit = { changed ->
                    val speed = changed.effective(proSettings.unlocked).speed
                    val speedChanged = speed != audioOutput.effective(proSettings.unlocked).speed
                    audioOutput = changed
                    AudioOutputSettings.write(prefs, changed)
                    player?.let { p ->
                        p.applyAudioOutput()
                        val playing = p.currentMediaItem?.let { it.localConfiguration?.uri ?: it.requestMetadata.mediaUri }
                        if (speedChanged && playing != null && isMusicUri(context, playing.toString(), publicLibrary)) {
                            p.setPlaybackSpeed(speed)
                        }
                    }
                }

                entry<Route.AudioOutput> {
                    AudioOutputScreen(
                        settings = audioOutput,
                        onChange = changeAudioOutput,
                        onOpenDecoding = { openRoute(Route.Media3Config) },
                        onOpenUsb = { openRoute(Route.AudioUsb) },
                        onBack = popRoute,
                    )
                }

                entry<Route.AudioUsb> {
                    UsbExclusiveScreen(
                        settings = audioOutput,
                        onChange = changeAudioOutput,
                        onOpenPro = { openRoute(Route.ProConfig) },
                        onBack = popRoute,
                    )
                }

                entry<Route.CacheDownloads> { route ->
                    CacheDownloadsScreen(
                        initialTab = route.tab,
                        onBack = popRoute,
                        onPlayDownload = { uri, title -> playLocalVideo(uri, title) },
                        onPlayCached = { song -> playCachedSong(song) },
                    )
                }

                entry<Route.Debug> {
                    DebugScreen(onBack = popRoute)
                }

                entry<Route.About> {
                    AboutScreen(onBack = popRoute, onOpenThirdParty = { openRoute(Route.ThirdPartyLicenses) })
                }

                entry<Route.ThirdPartyLicenses> {
                    ThirdPartyLicensesScreen(onBack = popRoute)
                }

                entry<Route.ProConfig> {
                    ProScreen(
                        settings = proSettings,
                        onChange = {
                            proSettings = it
                            ProSettings.write(prefs, it)
                        },
                        onBack = popRoute,
                    )
                }

                entry<Route.Library>(transition = NavTransitions.Expansion) { route ->
                    libraryPage(route.kind, route.folderPath, false, 0.dp, true) {}
                }

                entry<Route.Images> {
                    imagesPage(false, 0.dp)
                }

                entry<Route.ImageViewer>(transition = NavTransitions.Expansion) {
                    imageViewerRequest?.let { ImageViewerScreen(it, onBack = popRoute) }
                }

                entry<Route.Private>(transition = NavTransitions.Expansion) { route ->
                    PrivateSpaceScreen(
                        store = privateStore,
                        busy = privateStore.busy,
                        onImport = { picked, parentId -> movePrivate(picked, parentId) },
                        onRestore = restorePrivate,
                        library = mediaLibrary.library,
                        fileLayout = layoutSettings.layoutFor(ViewPage.Private),
                        view = layoutSettings.privateView,
                        onViewChange = { view ->
                            val updated = layoutSettings.withView(ViewPage.Private, view)
                            layoutSettings = updated
                            LayoutSettings.write(prefs, updated)
                        },
                        hasMediaPermission = hasMediaPermission,
                        onRefreshLibrary = mediaLibrary::refresh,
                        onBack = popRoute,
                        onOpenFolder = { location -> openRoute(Route.Private(location)) },
                        initialLocation = route.location,
                        onPlay = { entry ->
                            startMedia(
                                uri = entry.uri,
                                title = entry.title,
                                startPositionMs = history.positionFor(entry.uri),
                                durationMs = entry.durationMs,
                            )
                        },
                        onOpenItem = openFavorite,
                        favorites = favoritesStore.items,
                        onSetFavorite = favoritesStore::setFavorite,
                    )
                }

                entry<Route.Vod>(transition = NavTransitions.Expansion) { route ->
                    val siteEntry = vodSites[route.site]
                    if (siteEntry != null) vodSitePage(siteEntry, route.path, false, 0.dp)
                }

                entry<Route.Iptv>(transition = NavTransitions.Expansion) { route ->
                    val listEntry = iptvLists[route.key]
                    if (listEntry != null) {
                        val ungrouped = stringResource(R.string.iptv_ungrouped)
                        val provider = remember(listEntry, ungrouped) { IptvProvider(listEntry.live, ungrouped) }
                        val siteSwitcher = if (route.path.isBlank()) {
                            val subs = remember(route) { SubscriptionStore(context).load() }
                            val hideInvalid = HideInvalidSources.get(context)
                            val groups = remember(subs, privateKeys, hideInvalid) { liveAggregateGroups(subs, privateKeys, hideInvalid) }
                            SiteSwitcher(groups, route.key) { choice ->
                                AggregateSelection.set(context, AggregateKind.Iptv, choice.key)
                                if (choice.key != route.key) {
                                    VodAggregate.lives(subs).firstOrNull { VodLiveChecker.key(it) == choice.key }?.let { picked ->
                                        iptvLists[choice.key] = picked
                                        popRoute()
                                        openRoute(Route.Iptv(choice.key))
                                    }
                                }
                            }
                        } else {
                            null
                        }
                        EmbyBrowseScreen(
                            siteSwitcher = siteSwitcher,
                            title = listEntry.name,
                            provider = provider,
                            sourceId = -1L - (route.key.hashCode().toLong() and 0x7fffffffL),
                            onBack = popRoute,
                            onOpenFolder = { itemId ->
                                val target = Route.Iptv(route.key, itemId)
                                val index = backStack.indexOf(target)
                                if (index >= 0) {
                                    while (backStack.size - 1 > index) popRoute()
                                } else {
                                    openRoute(target)
                                }
                            },
                            onPlay = { itemId, url, name, _, _ ->
                                scope.launch {
                                    val channels = try {
                                        provider.channels()
                                    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        emptyList()
                                    }
                                    val index = itemId.removePrefix("ch:").toIntOrNull() ?: -1
                                    if (index !in channels.indices) {
                                        Toast.makeText(context, remotePlayFailed, Toast.LENGTH_SHORT).show()
                                        return@launch
                                    }
                                    embyPlayback = null
                                    liveSession = LiveSession(listEntry.name, channels, index)
                                    pendingPlay = PlayRequest(Uri.parse(url), name, 0L)
                                    openRoute(Route.Player)
                                    requestNotificationPermission()
                                }
                            },
                            initialPath = route.path,
                            routeOf = { itemId -> Route.Iptv(route.key, itemId) },
                        )
                    }
                }

                entry<Route.Remote>(transition = NavTransitions.Expansion) { route ->
                    val source = remoteSources[route.sourceId]
                    val provider = source?.let { remember(it) { createRemoteProvider(it) } }
                    if (source != null && provider != null) {
                        val emby = provider as? EmbyProvider
                        if (source.type == NetworkSourceType.Emby && emby != null) {
                            embySourcePage(source, emby, route.path, false, 0.dp)
                        } else {
                            RemoteBrowserScreen(
                                title = source.name,
                                sourceId = source.id,
                                initialPath = route.path,
                                favorites = favoritesStore.items,
                                onSetFavorite = favoritesStore::setFavorite,
                                privateKeys = privateKeys,
                                onSetPrivate = setPrivateGated,
                                provider = provider,
                                fileLayout = layoutSettings.layoutFor(ViewPage.Remote),
                                view = layoutSettings.remoteView,
                                onViewChange = { view ->
                                    val updated = layoutSettings.withView(ViewPage.Remote, view)
                                    layoutSettings = updated
                                    LayoutSettings.write(prefs, updated)
                                },
                                onBack = popRoute,
                                onOpenFolder = { folderPath -> openRoute(Route.Remote(source.id, folderPath)) },
                                onPlay = { url, name, playlist -> startMedia(url, name, history.positionFor(url), playlist = playlist) },
                                onPlayAudioQueue = playRemoteQueue,
                                onViewImages = openImageViewer,
                                certificateTrusted = source.trustedCertSha256.isNotEmpty(),
                                onTrustCertificate = { sha256 ->
                                    // Persist the pin, then reopen the source with it so the listing reloads.
                                    NetworkSourceStore(context).setTrustedCert(source.id, sha256)
                                        ?.let {
                                            remoteSources[source.id] = it
                                            NetworkAuthRegistry.update(NetworkSourceStore(context).load())
                                        }
                                },
                            )
                        }
                    }
                }
            }
            // The update dialogs are glass dialogs, which only show inside a Scaffold (the popup host). Out here, above every
            // page, there is none, so they get a transparent one of their own. It exists only while a dialog is up: a
            // full-screen Scaffold left over the navigation would take every touch.
            if (updater.offer != null || updater.download != null) {
                ShellHost(modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent) {
                    UpdateDialogs(updater, backdrop = null)
                }
            }
        }
        }
    }
}

private fun Player.currentUriString(): String? =
    (currentMediaItem?.localConfiguration?.uri ?: currentMediaItem?.requestMetadata?.mediaUri)?.toString()

private suspend fun reportEmbyQuietly(block: suspend () -> Unit) {
    try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        // Progress reporting is best effort; playback must not fail because the server is unreachable.
    }
}

private fun Player.saveToHistory(history: PlaybackHistory) {
    val item = currentMediaItem ?: return
    // Until the tracks are known the item cannot be told apart as music or video, and there is no position to keep.
    if (currentTracks.isEmpty) return
    val uri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri ?: return
    val title = item.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment
        ?: uri.toString()
    history.record(
        RecentPlay(
            uri = uri.toString(),
            title = title,
            isVideo = currentTracks.containsType(C.TRACK_TYPE_VIDEO),
            durationMs = duration.takeIf { it > 0L } ?: 0L,
            positionMs = currentPosition.coerceAtLeast(0L),
            updatedAt = System.currentTimeMillis(),
        ),
    )
}

private fun applyMediaWrite(context: Context, request: MediaWriteRequest): Boolean = runCatching {
    when (request) {
        is MediaWriteRequest.Rename -> {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, request.newName)
                put(MediaStore.MediaColumns.TITLE, request.newName.substringBeforeLast('.'))
            }
            context.contentResolver.update(request.uri, values, null, null) > 0
        }

        // The system delete request removes the file itself after consent.
        is MediaWriteRequest.Delete -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            true
        } else {
            request.uris.count { context.contentResolver.delete(it, null, null) > 0 } == request.uris.size
        }

        // Handled where it starts (see movePrivate): the originals of a private move are deleted there.
        is MediaWriteRequest.MovePrivate -> true
    }
}.getOrDefault(false)

/** Removes the library folder [relativePath] when it is empty; the system may not allow it, which is fine. */
@Suppress("DEPRECATION")
private fun deleteEmptyLibraryFolder(relativePath: String) {
    if (relativePath.isBlank()) return
    runCatching {
        val folder = java.io.File(android.os.Environment.getExternalStorageDirectory(), relativePath)
        if (folder.isDirectory && folder.list().isNullOrEmpty()) folder.delete()
    }
}

private const val HISTORY_SAVE_INTERVAL_MS = 10_000L
private const val LISTEN_TICK_MS = 1_000L
private const val RESUME_MARGIN_MS = 5_000L

/** Keeps status/navigation bar icon colors in sync with the in-app theme. */
@Composable
private fun SystemBarsAppearance(isDark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view, isDark) {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
        onDispose { }
    }
}

object ThemeMode {
    const val System = 0
    const val Light = 1
    const val Dark = 2
}

/** Video surface used by the player. Values match the order of the settings dropdown. */
object RenderMode {
    const val Surface = 0
    const val Texture = 1
}

/**
 * The default page transition, but keeping two layers below the top composed instead of one. With the stock
 * window the first-level page (the shell holding the 站点 / IPTV / 网络源 cards) was thrown out of the
 * composition as soon as a third-level page was pushed; popping back two levels then found no live card to
 * collapse into and the page just shrank to the screen centre and faded. Kept alive, the card is still there.
 */
private val keepPagesBelowTransition: NavTransition = object : NavTransition by NavTransitions.MiuixDefault {
    override val opaqueDepth: Float = 2f
}

/** The subscriptions with their usable sites grouped by subscription ([siteAggregateGroups]). */
private class SubscriptionSites(
    val subs: List<com.rosenii.player.network.Subscription>,
    val groups: List<com.rosenii.player.ui.pages.AggregateGroup>,
)

/** Reads [SubscriptionSites] on a background thread; null until it is ready. Re-read when [key] or [privateKeys] change. */
@Composable
private fun rememberSubscriptionSites(context: Context, privateKeys: Set<String>, key: Any): State<SubscriptionSites?> {
    val hideInvalid = HideInvalidSources.get(context)
    return produceState<SubscriptionSites?>(null, key, privateKeys, hideInvalid) {
        value = withContext(Dispatchers.Default) {
            val subs = SubscriptionStore(context).load()
            SubscriptionSites(subs, siteAggregateGroups(subs, privateKeys, hideInvalid))
        }
    }
}
