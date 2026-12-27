package com.rosenii.player.ui

import com.rosenii.player.network.toFavoriteItem
import com.rosenii.player.network.downloadableAddress
import com.rosenii.player.library.AudioDetails
import com.rosenii.player.library.toAudioFacts
import com.rosenii.player.player.SongTags
import com.rosenii.player.player.songTags
import com.rosenii.player.player.AndroidPlayback
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.TrackKind
import com.rosenii.player.SharedPreferencesStore
import android.app.Activity
import android.content.Context
import androidx.core.content.ContextCompat
import android.content.IntentFilter
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.text.format.DateFormat
import java.util.Date
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import com.rosenii.player.network.VideoDownloader
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.rosenii.player.player.DragSeek
import com.rosenii.player.player.Media3Settings
import com.rosenii.player.player.setPreferredAudioOutput
import com.rosenii.player.player.setScrubbingMode
import com.rosenii.player.R
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.DlnaCast
import com.rosenii.player.player.CastSong
import com.rosenii.player.network.SearchSongInfo
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.LazySong
import com.rosenii.player.network.SearchSongs
import com.rosenii.player.network.SongDownloader
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.network.LiveSession
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import com.rosenii.player.player.ChannelMode
import com.rosenii.player.player.applyAudioTweaks
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.SubscriptionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import com.rosenii.player.network.FetchedSongMeta
import top.yukonga.miuix.kmp.icon.symbol.Timer
import com.rosenii.player.ui.pages.PlaylistCover
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Earphones
import top.yukonga.miuix.kmp.icon.symbol.ScreenCasting
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import kotlin.math.roundToInt

// Minimum gap between two live seeks while the progress bar is dragged.
private const val LIVE_SEEK_INTERVAL_MS = 120L

private val PlayButtonSize = 70.dp

/**
 * Full-screen player. Every control is a Miuix glass button; the progress and volume bars are
 * hand-drawn [GlassSlider]s. Tap toggles the controls, double-tap seeks 10 s on either half.
 * Gestures on the video: vertical swipe on the left half = brightness, on the right half = volume (both only in the middle band, away from the top/bottom bars),
 * horizontal swipe = seek, long press = temporary speed-up; everything is configurable through [GestureSettings].
 *
 * The player always runs in the dark Miuix theme: glass button/popup materials, text colours and
 * tints are all picked from the theme, and a light theme over a black letterbox renders the menus
 * as dark-on-black (invisible).
 */
@Composable
fun PlayerScreen(
    renderMode: Int,
    gestures: GestureSettings,
    media3: Media3Settings,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: (com.rosenii.player.library.FavoriteItem) -> Boolean = { false },
    onSetFavorite: ((com.rosenii.player.library.FavoriteItem, Boolean) -> Unit)? = null,
    // Favorite / download of a song that came from a bound music site's search results (null = not offered).
    netSong: NetSongActions? = null,
    // The app's light / dark mode. Video controls are always dark; the music screen follows the app.
    appDark: Boolean = true,
    musicEffects: MusicEffects = MusicEffects(),
    // Non-null while an IPTV channel plays: the player then drops the progress bar and seeking, and offers the
    // channel list and up / down swipes to change channel. [onLiveSwitch] gets the channel and source index.
    live: LiveSession? = null,
    onLiveSwitch: (index: Int, sourceIndex: Int) -> Unit = { _, _ -> },
    // The other videos of the folder / season that is playing: a small icon after the title opens them as a list.
    playlist: VideoPlaylist? = null,
    onPlaylistSelect: (PlaylistEntry) -> Unit = {},
    // Tapping the artist on a music-source song's screen: the song and the artist's name; the app opens their works page.
    onOpenArtist: ((SearchSongInfo, String) -> Unit)? = null,
    // Tapping the album in the song info: the song, the album's name and the artist's text.
    onOpenAlbum: ((SearchSongInfo, String, String?) -> Unit)? = null,
    // 加入到歌单 of the music screen's More menu: the user's playlists, and adding the playing song to one (null = not offered).
    userPlaylists: List<com.rosenii.player.library.Playlist> = emptyList(),
    onAddToPlaylist: ((com.rosenii.player.library.Playlist, com.rosenii.player.library.FavoriteItem) -> Unit)? = null,
) {
    val controller = remember { ThemeController(ColorSchemeMode.Dark) }
    val sharedController = AndroidPlayback.controller
    if (sharedController == null) {
        MiuixTheme(controller = controller) {
            Box(modifier = modifier.fillMaxSize().background(Color.Black))
        }
        return
    }
    // Some streams hand over a URL that cannot be classified before the decoder opens it; the engine's video
    // info then confirms a video and switches away from the music screen.
    if (sharedController.currentTrack?.isVideo == true || sharedController.videoInfo != null) {
        MiuixTheme(controller = controller) {
            AndroidVideoPlayerScreen(
                controller = sharedController,
                renderMode = renderMode,
                gestures = gestures,
                onClose = onClose,
                playlist = playlist,
                onPlaylistSelect = onPlaylistSelect,
                live = live,
                onLiveSwitch = onLiveSwitch,
            )
        }
        return
    }
    MiuixTheme(controller = controller) {
        PlayerContent(
            // A hit target over the whole screen: without one, touches on empty areas fall through this overlay
            // to the page underneath (a Box with only a background is not hit-tested).
            modifier = modifier.pointerInput(Unit) { detectTapGestures { } },
            controller = sharedController,
            gestures = gestures,
            media3 = media3,
            onClose = onClose,
            isFavorite = isFavorite,
            onSetFavorite = onSetFavorite,
            netSong = netSong,
            appDark = appDark,
            musicEffects = musicEffects,
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            userPlaylists = userPlaylists,
            onAddToPlaylist = onAddToPlaylist,
        )
    }
}

/**
 * What the music screen can do with a song from a bound music site's search results (see [SearchSongs]):
 * favorite it (kept as a site + title id, so it can be played again later) and download it into the local music.
 */
class NetSongActions(
    val download: (SearchSongInfo, url: String) -> Unit,
    /** Plays the same music-source song again at a quality level ("low" / "standard" / "high" / "super") from the current position; false when it failed. */
    val switchQuality: (suspend (SearchSongInfo, level: String) -> Boolean)? = null,
)

@Composable
private fun PlayerContent(
    controller: PlayerController,
    gestures: GestureSettings,
    media3: Media3Settings,
    onClose: () -> Unit,
    isFavorite: (com.rosenii.player.library.FavoriteItem) -> Boolean,
    onSetFavorite: ((com.rosenii.player.library.FavoriteItem, Boolean) -> Unit)?,
    netSong: NetSongActions?,
    appDark: Boolean,
    musicEffects: MusicEffects,
    onOpenArtist: ((SearchSongInfo, String) -> Unit)?,
    onOpenAlbum: ((SearchSongInfo, String, String?) -> Unit)?,
    userPlaylists: List<com.rosenii.player.library.Playlist>,
    onAddToPlaylist: ((com.rosenii.player.library.Playlist, com.rosenii.player.library.FavoriteItem) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    // While the master switch is off the Media3 options do nothing.
    val m3 = media3.effective()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val view = LocalView.current
    val backdrop = rememberLayerBackdrop()
    val haptic = LocalHapticFeedback.current
    val settingsPrefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }

    // ---- Player state -------------------------------------------------------------------
    // The controller's properties are Compose state: read them directly, no polling copy.
    val track = controller.currentTrack
    val mediaUri = track?.url?.let { runCatching { Uri.parse(it) }.getOrNull() }
    val title = track?.title.orEmpty()
    val audioStream = controller.tracks.firstOrNull { it.kind == TrackKind.Audio && it.selected }
    val hasAudioTrack = controller.tracks.any { it.kind == TrackKind.Audio }
    val speed = controller.speed
    // ---- 音乐流转: hand the song to a DLNA renderer on the LAN --------------------------------
    val musicCast = remember(context) { MusicCast.session(context) }
    val castDevice = musicCast.device
    val castUri by rememberUpdatedState(mediaUri)
    val castTitle by rememberUpdatedState(title.ifBlank { mediaUri?.lastPathSegment.orEmpty() })
    fun castSong() = castUri?.let { CastSong(it.toString(), castTitle) }
    val page = rememberMusicPageState(controller, musicCast, { SharedPreferencesStore(context) }, ::castSong)
    val duration = page.durationMs
    val knownDuration = duration > 0L

    // ---- UI state -----------------------------------------------------------------------
    var showQueue by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var keepScreenOn by remember { mutableStateOf(true) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var lastSliderSecond by remember { mutableLongStateOf(-1L) }
    var lastLiveSeek by remember { mutableLongStateOf(0L) }
    val speedAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    val channelMode = remember { settingsPrefs.getInt(PREF_CHANNEL_MODE, ChannelMode.AUTO) }
    LaunchedEffect(channelMode) { applyAudioTweaks(channelMode, 0L) }

    // ---- Volume -------------------------------------------------------------------------
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember(audioManager) { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume) }
    // Follow the system volume (hardware keys, control centre, other apps) while the player is open, so the volume
    // music screen's bar never goes stale. This is the same broadcast ExoPlayer's own device-volume
    // support listens to; it fires only when the volume or mute state really changes. A drag keeps a finer fraction than
    // the stream's integer steps, so the system value is adopted only when it differs from what the bar shows.
    DisposableEffect(audioManager) {
        fun syncFromSystem() {
            val system = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if ((volume * maxVolume).roundToInt() != system) volume = system.toFloat() / maxVolume
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) = syncFromSystem()
        }
        val filter = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction("android.media.STREAM_MUTE_CHANGED_ACTION")
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        syncFromSystem()
        onDispose { context.unregisterReceiver(receiver) }
    }
    // ---- Window integration -------------------------------------------------------------
    DisposableEffect(activity, view) {
        val insets = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        insets?.show(WindowInsetsCompat.Type.systemBars())
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
        // Light app theme: the music screen is bright all the way down, so the gesture bar / nav icons go dark.
    DisposableEffect(activity, view, appDark) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (!appDark) controller?.isAppearanceLightNavigationBars = true
        onDispose { controller?.isAppearanceLightNavigationBars = false }
    }
        // A song streamed from a music source / bound site has no tags or .lrc beside it: its cover and lyrics come from its search result / plugin.
    val remoteSong = mediaUri?.takeIf { it.scheme == "http" || it.scheme == "https" || LazySong.isLazy(it) }?.toString()?.let(SearchSongs::find)
    val trackInfo = rememberTrackInfo(mediaUri, remoteSong)
    val lyricsState = rememberLyrics(mediaUri, remoteSong)
    // Sound quality tier of the current song (HQ / SQ / Hi-Res); null = standard quality, no button.
    val musicQualityContext = LocalContext.current
    val musicQuality by produceState<AudioQuality?>(null, mediaUri, duration, hasAudioTrack, audioStream) {
        val uri = mediaUri
        value = if (uri == null) {
            null
        } else {
            val facts = audioStream?.toAudioFacts()
            AudioQualityStore.details(musicQualityContext, uri, duration.coerceAtLeast(0L), facts).quality
        }
    }
    val musicTitle = title.ifBlank { mediaUri?.lastPathSegment.orEmpty() }
    val favoriteUri = mediaUri?.takeIf { it.scheme == "content" || it.scheme == "file" }?.toString()
    // A song streamed from a bound music site: it gets download + favorite buttons of its own.
    val searchSong = if (netSong != null) mediaUri?.toString()?.let(SearchSongs::find) else null
    // Quality switching: only for a song of a music source (plugin), which can resolve other levels of the same song.
    val qualitySwitch = netSong?.switchQuality
    val pluginSong = searchSong != null && qualitySwitch != null && MusicPluginEngine.isAudioSiteKey(searchSong.siteKey)
    // The song's own music source, whose plugin supplies the comments.
    val commentSource by produceState<com.rosenii.player.network.AudioSource?>(null, searchSong?.siteKey, pluginSong) {
        value = if (pluginSong && searchSong != null) {
            withContext(Dispatchers.IO) {
                MusicPluginEngine.sourceOf(searchSong.siteKey, AudioSources.list(SubscriptionStore(context).load()))
            }
        } else {
            null
        }
    }
    val quality = rememberQualitySwitcher(searchSong?.siteKey to searchSong?.itemId) {
        com.rosenii.player.network.NetMusicQuality.level(musicQualityContext)
    }
    val qualityAnchor = rememberGlassPopupAnchor()
    // The quality menu: a music-source (MusicFree plugin) song lists every level its plugin can resolve; any other
    // song (local file or site) has just the one quality it plays at, shown as a single, selected row.
    val qualityFailedText = stringResource(R.string.music_quality_failed)
    val qualityStandardLabel = stringResource(R.string.music_quality_standard)
    // What the menu calls the tier of a local file (the button itself keeps the short HQ / SQ / Hi-Res mark).
    val localQualityLabels = mapOf(
        AudioQuality.HQ to stringResource(R.string.local_quality_hq),
        AudioQuality.SQ to stringResource(R.string.local_quality_sq),
        AudioQuality.HR to stringResource(R.string.local_quality_hires),
    )
    val isLocalSong = mediaUri?.scheme == "content" || mediaUri?.scheme == "file"
    val levelLabels = qualityLevelLabels()
    val qualityEntries = if (pluginSong && searchSong != null && qualitySwitch != null) {
        quality.entries(
            labels = levelLabels,
            switch = { level -> qualitySwitch(searchSong, level) },
            onFailed = { Toast.makeText(musicQualityContext, qualityFailedText, Toast.LENGTH_SHORT).show() },
        )
    } else {
        val tier = musicQuality
        listOf(
            DropdownEntry(
                listOf(
                    DropdownItem(
                        text = localQualityLabels[tier]?.takeIf { isLocalSong } ?: qualityText(tier, qualityStandardLabel),
                        selected = true,
                        onClick = { quality.dismiss() },
                    ),
                ),
            ),
        )
    }
    fun onSeekDrag(fraction: Float) {
        val starting = dragFraction == null
        dragFraction = fraction
        if (knownDuration) {
            if (starting && m3.dragSeek == DragSeek.LiveScrubbing) setScrubbingMode(true)
            if (castDevice == null && m3.dragSeek != DragSeek.OnRelease) {
                val now = SystemClock.uptimeMillis()
                if (now - lastLiveSeek >= LIVE_SEEK_INTERVAL_MS) {
                    lastLiveSeek = now
                    controller.seekToMs((fraction * duration).toLong())
                }
            }
            val second = (fraction * duration / 1000).toLong()
            if (second != lastSliderSecond) {
                lastSliderSecond = second
                if (gestures.hapticSliderDrag) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }
    fun onSeekFinished() {
        // Leave scrubbing mode first so the final seek honours the seek-precision setting.
        if (m3.dragSeek == DragSeek.LiveScrubbing) setScrubbingMode(false)
        page.seekToFraction(dragFraction)
        dragFraction = null
    }
    // ---- Menus --------------------------------------------------------------------------
    val speedEntries = remember(speed) {
        choiceEntries(PlayerSpeedChoices.map(::playerSpeedLabel), PlayerSpeedChoices.indexOf(speed)) { index ->
            controller.setSpeed(PlayerSpeedChoices[index])
            showSpeedMenu = false
        }
    }
    val proUnlocked = LocalProUnlocked.current
    val menuLabels = playerMenuLabels()
        // ---- Music "more" menu ----------------------------------------------------------------
    var showInfoDialog by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var showPlaylistPick by remember { mutableStateOf(false) }
    var showOffsetDialog by remember { mutableStateOf(false) }
    // Positive: lyrics show later lines earlier. Per track, so it starts at 0 for every song.
    var lyricsOffsetMs by rememberLyricsOffset(mediaUri)
    val sleep = rememberSleepTimer(controller)
    var showModeMenu by remember { mutableStateOf(false) }
    val modeAnchor = rememberGlassPopupAnchor()
    val playModeLabels = PlayMode.entries.map { it.label() }

    // The timer button beside the quality capsule, with the same choices as the "More" submenu.
    val sleepAnchor = rememberGlassPopupAnchor()

    // ---- 音乐流转: the device list and switching ------------------------------------------------
    val castScope = rememberCoroutineScope()
    var castDevices by remember { mutableStateOf(emptyList<CastDevice>()) }
    var castSearching by remember { mutableStateOf(false) }
    var castRefresh by remember { mutableIntStateOf(0) }
    // Android 17+: reaching devices on the local network needs the (nearby-devices group) runtime permission.
    fun castNetGranted() = Build.VERSION.SDK_INT < 37 ||
        ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED
    var castLocalNet by remember { mutableStateOf(castNetGranted()) }
    val castPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        castLocalNet = granted
        if (granted) castRefresh++
        else Toast.makeText(context, R.string.cast_permission_denied, Toast.LENGTH_LONG).show()
    }
    val castTitleLabel = stringResource(R.string.music_cast)
    val castThisDeviceLabel = stringResource(R.string.music_cast_this_device)
    val castSearchingLabel = stringResource(R.string.cast_searching_lan)
    val castNoneLabel = stringResource(R.string.music_cast_none)
    val castRefreshLabel = stringResource(R.string.cast_refresh)
    val castPermissionLabel = stringResource(R.string.cast_permission_denied)
    // Bluetooth headphones / speakers that are connected: listed with the DLNA devices, and picking one sends the sound there.
    val bluetoothLabel = stringResource(R.string.music_cast_bluetooth)
    val bluetoothOutputs = rememberBluetoothOutputs(showMoreMenu, bluetoothLabel)
    val pickedOutput = AudioRoute.pickedId
    val bluetoothActiveId: Int? = when {
        castDevice != null || bluetoothOutputs.isEmpty() -> null
        pickedOutput != null -> pickedOutput.takeIf { id -> bluetoothOutputs.any { it.id == id } }
        else -> systemMusicOutputId(context, bluetoothOutputs)?.takeIf { id -> bluetoothOutputs.any { it.id == id } }
    }

    // The device search runs while the "more" menu is open, so the second-level list is ready when it is tapped.
    LaunchedEffect(showMoreMenu, castRefresh, castLocalNet, proUnlocked) {
        if (!showMoreMenu || !castLocalNet || !proUnlocked) return@LaunchedEffect
        castSearching = true
        try {
            DlnaCast.discover(context) { found ->
                withContext(Dispatchers.Main) {
                    if (castDevices.none { it.id == found.id }) castDevices = castDevices + found
                }
            }
        } finally {
            castSearching = false
        }
    }

    fun startMusicCast(target: CastDevice) {
        val uri = castUri
        if (uri == null || !DlnaCast.canCast(uri.toString())) {
            Toast.makeText(context, R.string.music_cast_unsupported, Toast.LENGTH_LONG).show()
            return
        }
        castScope.launch {
            if (musicCast.push(target, CastSong(uri.toString(), castTitle))) {
                controller.pause()
                Toast.makeText(context, context.getString(R.string.cast_started, target.name), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, R.string.cast_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Sends the music to the output device with [id] (null = the system's choice). */
    fun routeOutput(id: Int?) {
        AudioRoute.pickedId = id
        setPreferredAudioOutput(id ?: -1)
    }

    fun stopMusicCast() {
        castScope.launch { musicCast.handBack(controller) }
    }

    // While casting: follow the renderer (state, position) and move on to the next song when it finishes.
    LaunchedEffect(castDevice) { musicCast.follow(controller, ::castSong) }

    // A different song while casting (next / previous / queue tap): send it to the renderer, keep this phone silent.
    LaunchedEffect(mediaUri, castDevice) {
        val uri = mediaUri ?: return@LaunchedEffect
        if (castDevice == null) return@LaunchedEffect
        // A song the renderer cannot reach (e.g. on a network share) fails here and plays on the phone instead.
        if (!musicCast.songChanged(controller, CastSong(uri.toString(), musicTitle))) {
            Toast.makeText(context, R.string.music_cast_unsupported, Toast.LENGTH_LONG).show()
        }
    }

    // "Get cover & lyrics": searches the music sources for what this song lacks and keeps it in the app (the file is not
    // touched). Started from the menu, and by itself (Settings → Music playback) for a song that has neither tags nor
    // a cover: [auto] tells the two apart, an automatic one is tried once per song and never shows a toast.
    // The song that is playing as a playlist song: a streamed one by its site and id, a local file by its address.
    val playlistSong: com.rosenii.player.library.FavoriteItem? = if (remoteSong != null) {
        remoteSong.toFavoriteItem()
    } else {
        favoriteUri?.let {
            com.rosenii.player.library.FavoriteItem(
                kind = com.rosenii.player.library.FavoriteKind.LocalMedia,
                name = musicTitle,
                target = it,
                isVideo = false,
            )
        }
    }
    val canAddToPlaylist = onAddToPlaylist != null && playlistSong != null
    val downloadUrl = if (searchSong != null && netSong != null && mediaUri != null) {
        downloadableAddress(LazySong.streamOf(mediaUri).toString(), localFile = false, viaLan = false)
    } else {
        null
    }
    // The star: a site song by its search result, else a local file.
    val addedText = stringResource(R.string.favorite_added)
    val songButtons = songButtons(
        favorite = searchSong?.toFavoriteItem() ?: favoriteUri?.let {
            com.rosenii.player.library.FavoriteItem(
                kind = com.rosenii.player.library.FavoriteKind.LocalMedia,
                name = musicTitle,
                target = it,
                isVideo = false,
            )
        },
        isFavorite = isFavorite,
        setFavorite = onSetFavorite,
        downloadKey = downloadUrl?.let(SongDownloader::keyOf),
        onDownload = { if (searchSong != null && downloadUrl != null) netSong?.download?.invoke(searchSong, downloadUrl) },
        onFavoriteAdded = { Toast.makeText(context, addedText, Toast.LENGTH_SHORT).show() },
    )
    val metaKey: String? = mediaUri
        ?.let { remoteSong?.let(FetchedSongMeta::keyOf) ?: FetchedSongMeta.keyOfLocal(it) }
    val fetchMeta = rememberSongMetaFetch(
        key = metaKey,
        title = remoteSong?.title?.takeIf { it.isNotBlank() } ?: musicTitle,
        artist = remoteSong?.artist ?: trackInfo?.artist,
        durationMs = remoteSong?.durationMs?.takeIf { it > 0L } ?: duration,
        lyrics = lyricsState,
        coverLoading = trackInfo == null,
        hasCover = trackInfo?.artwork != null,
        autoEnabled = { settingsPrefs.getBoolean(FetchedSongMeta.PREF_AUTO, true) },
        shouldAutoTry = { FetchedSongMeta.shouldAutoTry(context, it) },
        markTried = { FetchedSongMeta.markTried(context, it) },
        fetch = { FetchedSongMeta.fetch(context, it.key, it.title, it.artist, it.durationMs, it.needLyrics, it.needCover, it.replace) },
        toast = { message, long -> Toast.makeText(context, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show() },
    )
    val musicMoreEntries = remember(
        menuLabels, keepScreenOn, sleep.menu.selectedMinutes, sleep.summary, canAddToPlaylist,
        castDevice, castDevices, castSearching, castLocalNet, castTitleLabel, castThisDeviceLabel, castSearchingLabel,
        castNoneLabel, castRefreshLabel, castPermissionLabel, proUnlocked, bluetoothOutputs, bluetoothActiveId, bluetoothLabel,
        fetchMeta.refetch,
    ) {
        val castChildren = buildList {
            add(
                DropdownItem(
                    text = castThisDeviceLabel,
                    selected = castDevice == null && bluetoothActiveId == null,
                    onClick = {
                        if (castDevice != null) stopMusicCast()
                        // Back on the phone's own speaker, even while Bluetooth headphones are connected.
                        routeOutput(builtInSpeakerId(context))
                    },
                ),
            )
            bluetoothOutputs.forEach { output ->
                add(
                    DropdownItem(
                        text = output.name,
                        summary = bluetoothLabel,
                        selected = bluetoothActiveId == output.id,
                        onClick = {
                            if (castDevice != null) stopMusicCast()
                            routeOutput(output.id)
                        },
                    ),
                )
            }
            if (!castLocalNet) {
                add(DropdownItem(text = castPermissionLabel, onClick = { castPermissionLauncher.launch(LOCAL_NETWORK_PERMISSION) }))
            } else {
                // The device that is playing stays listed even when the latest search has not found it (yet).
                val shown = if (castDevice != null && castDevices.none { it.id == castDevice.id }) listOf(castDevice) + castDevices else castDevices
                shown.forEach { found ->
                    add(
                        DropdownItem(
                            text = found.name,
                            summary = found.model.takeIf { it.isNotBlank() },
                            selected = castDevice?.id == found.id,
                            onClick = { if (castDevice?.id != found.id) startMusicCast(found) },
                        ),
                    )
                }
                if (shown.isEmpty()) {
                    add(DropdownItem(text = if (castSearching) castSearchingLabel else castNoneLabel, onClick = {}))
                }
                if (!castSearching) add(DropdownItem(text = castRefreshLabel, onClick = { castRefresh++ }))
            }
        }
        // 音乐流转 is M Pro: locked, the item is a plain row that answers with the Pro toast.
        val castItem = if (proUnlocked) {
            DropdownItem(
                text = castTitleLabel,
                summary = castDevice?.name ?: bluetoothOutputs.firstOrNull { it.id == bluetoothActiveId }?.name,
                icon = playerMenuIcon(MiuixIcons.Symbol.ScreenCasting),
                children = castChildren,
            )
        } else {
            DropdownItem(
                text = castTitleLabel,
                icon = playerMenuIcon(MiuixIcons.Symbol.ScreenCasting),
                onClick = { context.toastProLocked() },
            )
        }
        musicMoreEntries(
            menuLabels,
            MusicMoreMenu(
                info = MenuLink { showInfoDialog = true },
                fetchMeta = MenuLink { fetchMeta.run() },
                refetchMeta = fetchMeta.refetch,
                addToPlaylist = if (canAddToPlaylist) MenuLink { showPlaylistPick = true } else null,
                cast = castItem,
                sleep = sleepTimerItem(menuLabels, sleep.menu, sleep.summary),
                lyricsOffset = MenuLink { showOffsetDialog = true },
                keepScreenOn = MenuToggle(keepScreenOn) { keepScreenOn = !keepScreenOn },
            ),
        )
    }
    // ---- Layout -------------------------------------------------------------------------
    // Readable queue rows; a cover can arrive later, so they are re-read while the queue view is open.
    var queueRev by remember { mutableIntStateOf(0) }
    LaunchedEffect(showQueue) {
        while (showQueue) {
            delay(1_000)
            queueRev++
        }
    }
    // Own theme: the music screen follows the app's light / dark mode instead of the forced dark of video.
    val musicController = remember(appDark) {
        ThemeController(if (appDark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
    }
    MiuixTheme(controller = musicController) {
        val musicOn = musicOnColor(appDark)
        val musicPopupVisuals = GlassPopupDefaults.visuals(style = AppGlass.style(appDark))
        val queueEntries = remember(showQueue, queueRev, controller.queue) {
            if (!showQueue) {
                emptyList()
            } else {
                readQueue(context, controller)
            }
        }
        // Back closes the queue view first, then the player.
        BackHandler(enabled = showQueue) { showQueue = false }
        // ShellHost supplies the popup host the glass dialogs (song info, offset) render into;
        // without a Scaffold above them they were composed but never drawn.
        // No opaque underlay: the page below shows through while the player is dragged down.
        ShellHost(modifier = modifier.fillMaxSize(), containerColor = Color.Transparent) {
          Box(modifier = Modifier.fillMaxSize()) {
            // A music-source song's artist opens that artist's works page; other songs have none.
            val pages = searchSong?.takeIf { pluginSong }?.let { songPages(it.siteKey, it.artist ?: trackInfo?.artist) }
            val artistName = pages?.firstArtist
            val artistClick: (() -> Unit)? =
                if (searchSong != null && artistName != null && onOpenArtist != null) {
                    val open = onOpenArtist
                    val song = searchSong
                    val action: () -> Unit = { open(song, artistName) }
                    action
                } else {
                    null
                }
            val artistRoute = pages?.firstArtist?.let { pages.artistRoute(it) }
            MusicPlayerScreen(
                title = musicTitle,
                info = trackInfo,
                lyrics = lyricsState,
                lyricsOffsetMs = lyricsOffsetMs,
                effects = musicEffects,
                isPlaying = page.isPlaying,
                loading = page.loading,
                castDeviceName = castDevice?.name,
                positionMs = page.positionMs,
                durationMs = duration,
                knownDuration = knownDuration,
                dragFraction = dragFraction,
                onSeekDrag = { onSeekDrag(it) },
                onSeekFinished = { onSeekFinished() },
                onSeekTo = page::seekTo,
                onTogglePlay = page::togglePlay,
                hasNext = controller.hasNext,
                onPrevious = page::previous,
                onNext = page::next,
                volume = volume,
                onVolumeChange = {
                    volume = it
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (it * maxVolume).roundToInt(), 0)
                },
                onVolumeFinished = {},
                queueSize = controller.queue.size,
                queueMode = showQueue,
                onQueueClick = { showQueue = !showQueue },
                queue = queueEntries,
                queueIndex = page.queueIndex,
                onQueueItemClick = page::playAt,
                onQueueMove = page::move,
                onQueueRemove = page::remove,
                isFavorite = songButtons.isFavorite,
                downloadStatus = songButtons.downloadStatus,
                onDownload = songButtons.onDownload,
                onToggleFavorite = songButtons.onToggleFavorite,
                playMode = page.playMode,
                onPlayModeChange = page::selectPlayMode,
                speedText = playerSpeedLabel(speed),
                onSpeedClick = { showSpeedMenu = !showSpeedMenu },
                speedButtonModifier = Modifier.glassPopupAnchor(speedAnchor, cornerRadius = ButtonSize / 2, floating = true),
                speedContentModifier = Modifier.glassPopupAnchorContent(speedAnchor),
                onMoreClick = { showMoreMenu = !showMoreMenu },
                quality = musicQuality,
                // A music-source song always gets the button (it opens the level switcher); others only when HQ / SQ / Hi-Res.
                qualityAlways = pluginSong,
                onQualityClick = { quality.toggle() },
                qualityButtonModifier = Modifier.glassPopupAnchor(qualityAnchor, cornerRadius = QualityCapsuleHeight / 2, floating = true),
                qualityContentModifier = Modifier.glassPopupAnchorContent(qualityAnchor),
                sleepTimerVisible = sleep.ui.buttonVisible,
                onSleepTimerClick = { sleep.ui.showMenu = !sleep.ui.showMenu },
                sleepButtonModifier = Modifier.glassPopupAnchor(sleepAnchor, cornerRadius = QualityCapsuleHeight / 2, floating = true),
                sleepContentModifier = Modifier.glassPopupAnchorContent(sleepAnchor),
                commentVisible = pluginSong,
                onCommentClick = { showComments = true },
                onModeClick = { showModeMenu = !showModeMenu },
                modeButtonModifier = Modifier.glassPopupAnchor(modeAnchor, cornerRadius = QualityCapsuleHeight / 2, floating = true),
                modeContentModifier = Modifier.glassPopupAnchorContent(modeAnchor),
                moreButtonModifier = Modifier.glassPopupAnchor(moreAnchor, cornerRadius = ButtonSize / 2, floating = true),
                moreContentModifier = Modifier.glassPopupAnchorContent(moreAnchor),
                backdrop = backdrop,
                backdropModifier = Modifier.layerBackdrop(backdrop),
                darkTheme = appDark,
                onArtistClick = artistClick,
                artistSourceRoute = artistRoute,
                onClose = onClose,
            )
            if (onAddToPlaylist != null && playlistSong != null) {
                PlaylistPickSheet(
                    show = showPlaylistPick,
                    onDismiss = { showPlaylistPick = false },
                    backdrop = backdrop,
                    playlists = userPlaylists,
                    key = { it.id },
                    name = { it.name },
                    songCount = { it.songs.size },
                    cover = { PlaylistCover(it, Modifier.padding(end = 12.dp).size(48.dp), cornerRadius = 8.dp) },
                    holdsSong = { list -> list.songs.any { it.key == playlistSong.key } },
                    onPick = { list ->
                        showPlaylistPick = false
                        onAddToPlaylist(list, playlistSong)
                        Toast.makeText(context, context.getString(R.string.playlists_pick_done, list.name), Toast.LENGTH_SHORT).show()
                    },
                )
            }
            if (pluginSong && searchSong != null) {
                val commentRaw = searchSong.extra
                MusicCommentsSheet(
                    show = showComments,
                    onDismiss = { showComments = false },
                    backdrop = backdrop,
                    sourceKey = commentSource?.key,
                    loadComments = commentSource?.let { source ->
                        { page -> MusicPluginEngine.comments(source, commentRaw, page) }
                    },
                    formatDate = { ms -> DateFormat.getMediumDateFormat(context).format(Date(ms)) },
                )
            }
            GlassIconDropdownMenu(
                show = showSpeedMenu,
                onDismissRequest = { showSpeedMenu = false },
                anchor = speedAnchor,
                anchorContent = {
                    Text(
                        text = playerSpeedLabel(speed),
                        color = musicOn,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                },
                entries = speedEntries,
                backdrop = backdrop,
                visuals = musicPopupVisuals,
                // Centred on the button, so the menu grows out of the middle, like the quality / timer menus.
                horizontalAlignment = Alignment.CenterHorizontally,
                collapseOnSelection = true,
            )
            GlassIconDropdownMenu(
                show = showMoreMenu,
                onDismissRequest = { showMoreMenu = false },
                anchor = moreAnchor,
                anchorContent = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.More.toImageVector(),
                        contentDescription = null,
                        tint = musicOn,
                        modifier = Modifier.size(ButtonIconSize),
                    )
                },
                entries = musicMoreEntries,
                backdrop = backdrop,
                visuals = musicPopupVisuals,
                collapseOnSelection = false,
            )
            GlassIconDropdownMenu(
                show = quality.open,
                onDismissRequest = { quality.dismiss() },
                anchor = qualityAnchor,
                anchorContent = { QualityButtonLabel(quality = musicQuality, onColor = musicOn) },
                entries = qualityEntries,
                backdrop = backdrop,
                visuals = musicPopupVisuals,
                // Centred on the button, so the menu grows out of the middle of the capsule.
                horizontalAlignment = Alignment.CenterHorizontally,
                // Closing is handled by the rows: a level switch keeps the menu open until it has succeeded.
                collapseOnSelection = false,
            )
            GlassIconDropdownMenu(
                show = sleep.ui.showMenu,
                onDismissRequest = { sleep.ui.showMenu = false },
                anchor = sleepAnchor,
                anchorContent = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Timer.toImageVector(),
                        contentDescription = null,
                        tint = musicOn,
                        modifier = Modifier.size(SleepTimerIconSize),
                    )
                },
                entries = sleepTimerEntries(menuLabels, sleep.menu),
                backdrop = backdrop,
                visuals = musicPopupVisuals,
                // Centred on the button, like the quality menu.
                horizontalAlignment = Alignment.CenterHorizontally,
                collapseOnSelection = true,
            )
            GlassIconDropdownMenu(
                show = showModeMenu,
                onDismissRequest = { showModeMenu = false },
                anchor = modeAnchor,
                anchorContent = {
                    Icon(
                        imageVector = page.playMode.icon,
                        contentDescription = null,
                        tint = musicOn,
                        modifier = Modifier.size(SleepTimerIconSize),
                    )
                },
                entries = choiceEntries(playModeLabels, page.playMode.ordinal) { page.selectPlayMode(PlayMode.entries[it]) },
                backdrop = backdrop,
                visuals = musicPopupVisuals,
                // Centred on the button, like the quality and timer menus.
                horizontalAlignment = Alignment.CenterHorizontally,
                collapseOnSelection = true,
            )
            SleepCustomDialog(
                show = sleep.ui.showCustom,
                onDismiss = { sleep.ui.showCustom = false },
                backdrop = backdrop,
                onConfirm = { minutes ->
                    controller.startSleepTimer(minutes)
                    sleep.ui.showCustom = false
                },
            )
            MusicMoreDialogs(
                track = track,
                audioStream = audioStream,
                backdrop = backdrop,
                title = musicTitle,
                info = trackInfo,
                mediaUri = mediaUri,
                duration = duration,
                playMode = page.playMode,
                queueIndex = page.queueIndex,
                queueSize = controller.queue.size,
                showInfo = showInfoDialog,
                onDismissInfo = { showInfoDialog = false },
                // Only a music-source song has artist / album pages to open from its info.
                onArtistOpen = if (pluginSong && searchSong != null && onOpenArtist != null) {
                    { name -> showInfoDialog = false; onOpenArtist(searchSong, name) }
                } else {
                    null
                },
                onAlbumOpen = if (pluginSong && searchSong != null && onOpenAlbum != null) {
                    { name -> showInfoDialog = false; onOpenAlbum(searchSong, name, searchSong.artist) }
                } else {
                    null
                },
                songAlbum = if (pluginSong) searchSong?.let { song ->
                    runCatching { org.json.JSONObject(song.extra).optString("album") }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                } else {
                    null
                },
                songArtist = if (pluginSong) searchSong?.artist else null,
                showOffset = showOffsetDialog,
                onDismissOffset = { showOffsetDialog = false },
                offsetMs = lyricsOffsetMs,
                onOffsetChange = { lyricsOffsetMs = it },
            )
          }
        }
    }
}

/**
 * Shown while an item is opening and no picture is available yet (slow network sources, a VOD line being
 * resolved). Replaces the "listening" backdrop, which is only right when the user turned the video off.
 * Like [AudioScene] it keeps clear of the top bar and the centre transport row.
 */
@Composable
internal fun LoadingScene(title: String, failed: Boolean, spinner: Boolean = true) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val top = insets.calculateTopPadding() + 8.dp + ButtonSize + 8.dp
        val bottom = maxHeight / 2 + PlayButtonSize / 2 + 12.dp
        val band = (maxHeight - top - bottom).coerceAtLeast(0.dp)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = top)
                .fillMaxWidth()
                .height(band)
                .padding(horizontal = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (!failed && spinner) {
                    InfiniteProgressIndicator(
                        color = Color.White,
                        size = if (band >= 96.dp) 40.dp else 28.dp,
                        strokeWidth = 3.dp,
                        orbitingDotSize = 4.dp,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    text = stringResource(if (failed) R.string.remote_play_failed else R.string.player_loading),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                )
                if (!failed && band >= 96.dp && title.isNotBlank()) {
                    Text(
                        text = title,
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

/**
 * Backdrop for audio-only playback: a gradient with an earphones icon and "listening" caption.
 * The content is confined to the band between the top bar and the centre transport row so it can
 * never sit under the play / pause and seek buttons, in portrait or landscape.
 */
@Composable
internal fun AudioScene() {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF22345F), Color(0xFF0A0E1A)))),
        contentAlignment = Alignment.Center,
    ) {
        // Top bar: 8dp padding + ButtonSize + 8dp. Transport row: centred, PlayButtonSize tall.
        val top = insets.calculateTopPadding() + 8.dp + ButtonSize + 8.dp
        val bottom = maxHeight / 2 + PlayButtonSize / 2 + 12.dp
        val band = (maxHeight - top - bottom).coerceAtLeast(0.dp)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = top)
                .fillMaxWidth()
                .height(band)
                .padding(horizontal = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            val captionHeight = 12.dp + 22.dp
            if (band >= 96.dp) {
                val iconSize = (band - captionHeight).coerceIn(40.dp, 96.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Earphones.toImageVector(),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(iconSize),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.player_listening),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                // Short screens (landscape): lay the icon and caption out side by side.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Earphones.toImageVector(),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(band.coerceIn(24.dp, 40.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.player_listening),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/** The two dialogs behind the music "more" menu: song info and the lyrics offset. */
@Composable
private fun MusicMoreDialogs(
    track: com.rosenii.player.player.PlayerItem?,
    audioStream: com.rosenii.player.player.PlayerTrack?,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    title: String,
    info: TrackInfo?,
    mediaUri: Uri?,
    duration: Long,
    playMode: PlayMode,
    queueIndex: Int,
    queueSize: Int,
    showInfo: Boolean,
    onDismissInfo: () -> Unit,
    onArtistOpen: ((String) -> Unit)?,
    onAlbumOpen: ((String) -> Unit)?,
    songAlbum: String?,
    songArtist: String?,
    showOffset: Boolean,
    onDismissOffset: () -> Unit,
    offsetMs: Long,
    onOffsetChange: (Long) -> Unit,
) {
    // Everything beyond title / duration / source is shown only when the file's tags (or the engine's parsed
    // metadata, which also covers streams and is kept on the queue item) actually carry it.
    if (showInfo) {
        val fileTags = SongTags(
            artist = info?.artist,
            album = info?.album,
            albumArtist = info?.albumArtist,
            releaseDate = info?.date,
            lyricist = info?.lyricist,
            composer = info?.composer,
            genre = info?.genre,
        )
        val tags = fileTags.orElse(track?.songTags ?: SongTags())
        val artist = tags.artist
        val album = tags.album ?: songAlbum
        val albumArtist = tags.albumArtist?.takeIf { it != artist }
        val released = formatReleaseDate(tags.releaseDate)
        val lyricist = tags.lyricist
        val composer = tags.composer
        val genre = tags.genre
        // Size, bit depth, quality and bitrate: the player's own audio track format first (it also covers streams),
        // the local file's header and size for whatever it does not say.
        val infoContext = LocalContext.current
        val playerFacts = remember(mediaUri, audioStream) { audioStream?.toAudioFacts() }
        val audioDetails by produceState<AudioDetails?>(null, mediaUri, duration, playerFacts) {
            value = mediaUri?.let { AudioQualityStore.details(infoContext, it, duration, playerFacts) }
        }
        PlayerInfoSheet(
            show = showInfo,
            onDismiss = onDismissInfo,
            backdrop = backdrop,
            info = PlayerInfo(
                title = title,
                artist = artist,
                artistLinks = artist?.let { MusicPluginEngine.artistNamesOf(songArtist ?: it) }.orEmpty(),
                onArtistOpen = onArtistOpen,
                album = album,
                onAlbumOpen = onAlbumOpen,
                albumArtist = albumArtist,
                released = released,
                lyricist = lyricist,
                composer = composer,
                genre = genre,
                duration = if (duration > 0L) formatTime(duration) else null,
                size = audioDetails?.sizeBytes?.takeIf { it > 0L }
                    ?.let { android.text.format.Formatter.formatFileSize(infoContext, it) },
                bitDepth = audioDetails?.bitDepth ?: 0,
                quality = audioDetails?.quality?.label,
                qualityColor = audioDetails?.quality?.color ?: Color.Unspecified,
                bitrateKbps = audioDetails?.bitrateKbps ?: 0,
                source = mediaUri?.let { Uri.decode(it.toString()) },
            ),
        )
    }

    OffsetAdjustDialog(
        show = showOffset,
        onDismiss = onDismissOffset,
        backdrop = backdrop,
        title = stringResource(R.string.music_lyrics_offset),
        offsetMs = offsetMs,
        onOffsetChange = onOffsetChange,
    )
}

/** The share button's content: the Send icon, the download percentage while downloading, a retry icon after a failure. */
@Composable
internal fun ShareButtonFace(task: VideoDownloader.Task?, modifier: Modifier) {
    when (task?.state) {
        VideoDownloader.State.Downloading -> Text(
            text = (task?.progress ?: -1f).let { if (it < 0f) "…" else "${(it * 100).toInt()}%" },
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = modifier,
        )
        VideoDownloader.State.Failed -> Icon(
            imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
            contentDescription = stringResource(R.string.share_download_retry),
            tint = Color.White,
            modifier = Modifier.size(ButtonIconSize).then(modifier),
        )
        else -> Icon(
            imageVector = MiuixIcons.Symbol.Send.toImageVector(),
            contentDescription = stringResource(R.string.share_button),
            tint = Color.White,
            modifier = Modifier.size(ButtonIconSize).then(modifier),
        )
    }
}
