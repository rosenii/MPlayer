package com.rosenii.player.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import androidx.core.content.ContextCompat
import android.content.IntentFilter
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Rational
import android.widget.Toast
import com.rosenii.player.network.VideoDownloader
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import com.rosenii.player.player.DragPreview
import com.rosenii.player.player.DragSeek
import com.rosenii.player.player.HdrStrategy
import com.rosenii.player.player.Media3Settings
import com.rosenii.player.player.setPreferredAudioOutput
import com.rosenii.player.player.setScrubbingMode
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.rosenii.player.R
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.DlnaCast
import com.rosenii.player.player.DanmakuItem
import com.rosenii.player.player.DanmakuLoader
import com.rosenii.player.player.DanmakuRegistry
import com.rosenii.player.player.DanmakuSettings
import com.rosenii.player.network.SearchSongInfo
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.SearchSongs
import com.rosenii.player.network.SongDownloader
import com.rosenii.player.player.PREF_AUTO_PIP
import com.rosenii.player.player.PREF_ASPECT_MODE
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.SkipSettings
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.network.EmbySkipMarkers
import com.rosenii.player.network.LiveSession
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.PlaybackSpeed
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import com.rosenii.player.player.VideoColor
import com.rosenii.player.player.ChannelMode
import com.rosenii.player.player.applyAudioTweaks
import com.rosenii.player.player.applySubtitleSelection
import com.rosenii.player.player.DecoderChoice
import com.rosenii.player.player.applyVideoColor
import com.rosenii.player.player.applyVideoDecoder
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.SubscriptionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Search
import com.rosenii.player.network.FetchedSongMeta
import top.yukonga.miuix.kmp.icon.symbol.Sleep
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.SoundWave
import top.yukonga.miuix.kmp.icon.symbol.Tune
import com.rosenii.player.player.SleepTimer
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Earphones
import top.yukonga.miuix.kmp.icon.symbol.ScreenCasting
import top.yukonga.miuix.kmp.icon.symbol.FitToScreen
import top.yukonga.miuix.kmp.icon.symbol.FullScreen
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SEEK_STEP_MS = 10_000L
private const val AUTO_HIDE_MS = 4_000L
// Minimum gap between two live seeks while the progress bar is dragged.
private const val LIVE_SEEK_INTERVAL_MS = 120L
private val PlaybackSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

// Gesture tuning.
private const val MIN_BRIGHTNESS = 0.01f

/** Vertical band (fraction of the screen height) where the brightness / volume swipe is active. */
private const val LEVEL_ZONE_TOP = 0.25f
private const val LEVEL_ZONE_BOTTOM = 0.75f
private const val MAX_ZOOM = 4f

// Control sizing (all circular glass buttons).
internal val ButtonSize = 40.dp
internal val ButtonIconSize = 22.dp
private val SeekButtonSize = 54.dp
private val PlayButtonSize = 70.dp
private val PlayIconSize = 36.dp
private val PlaylistSkipIconSize = 28.dp
private val SliderRowHeight = 40.dp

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
    player: Player,
    renderMode: Int,
    gestures: GestureSettings,
    media3: Media3Settings,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: (String) -> Boolean = { false },
    onSetFavorite: ((uri: String, title: String, favorite: Boolean) -> Unit)? = null,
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
    MiuixTheme(controller = controller) {
        PlayerContent(
            // A hit target over the whole screen: without one, touches on empty areas fall through this overlay
            // to the page underneath (a Box with only a background is not hit-tested).
            modifier = modifier.pointerInput(Unit) { detectTapGestures { } },
            player = player,
            renderMode = renderMode,
            gestures = gestures,
            media3 = media3,
            onClose = onClose,
            isFavorite = isFavorite,
            onSetFavorite = onSetFavorite,
            netSong = netSong,
            appDark = appDark,
            musicEffects = musicEffects,
            live = live,
            onLiveSwitch = onLiveSwitch,
            playlist = playlist,
            onPlaylistSelect = onPlaylistSelect,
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
    val isFavorite: (SearchSongInfo) -> Boolean,
    val setFavorite: (SearchSongInfo, Boolean) -> Unit,
    val download: (SearchSongInfo, url: String) -> Unit,
    /** Plays the same music-source song again at a quality level ("low" / "standard" / "high" / "super") from the current position; false when it failed. */
    val switchQuality: (suspend (SearchSongInfo, level: String) -> Boolean)? = null,
)

/** What the transient gesture overlay is showing. */
private sealed interface GestureHud {
    data class Brightness(val fraction: Float) : GestureHud
    data class Volume(val fraction: Float) : GestureHud
    data class Seek(val targetMs: Long, val deltaMs: Long, val durationMs: Long) : GestureHud
    data class Speed(val speed: Float) : GestureHud

    /** Centre swipe: [title] of the video it would switch to (null when there is none), [armed] once the swipe is long enough. */
    data class Switch(val up: Boolean, val title: String?, val position: Int, val total: Int, val armed: Boolean) : GestureHud
}

/** How the video is framed inside the screen. [ratio] is the fixed width/height for the forced-ratio modes. */
private enum class AspectMode(val ratio: Float? = null) {
    Original,
    Fill,
    Crop,
    Ratio16x9(16f / 9f),
    Ratio4x3(4f / 3f),
    Ratio21x9(21f / 9f),
    Ratio1x1(1f),
}

/**
 * Sizes the video surface for [mode] inside the parent bounds and centres it. Fit-style modes letterbox,
 * [AspectMode.Fill] stretches to the whole screen and [AspectMode.Crop] covers it, overflowing off-screen.
 */
private fun Modifier.videoFrame(mode: AspectMode, videoRatio: Float): Modifier = layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = constraints.maxHeight
    fun fit(r: Float) = if (w.toFloat() / h > r) (h * r).roundToInt() to h else w to (w / r).roundToInt()
    val (tw, th) = when (mode) {
        AspectMode.Fill -> w to h
        AspectMode.Crop -> if (w.toFloat() / h > videoRatio) w to (w / videoRatio).roundToInt() else (h * videoRatio).roundToInt() to h
        AspectMode.Original -> fit(videoRatio)
        else -> fit(mode.ratio ?: videoRatio)
    }
    val placeable = measurable.measure(Constraints.fixed(tw.coerceAtLeast(1), th.coerceAtLeast(1)))
    layout(w, h) { placeable.place((w - tw) / 2, (h - th) / 2) }
}

/** The video a centre swipe would switch to, and its place (1-based) in the list. */
private data class SwitchTarget(val title: String, val position: Int, val total: Int)

private enum class DragMode { Undecided, Seek, Brightness, Volume, Switch, Ignored }

@OptIn(UnstableApi::class)
@Composable
private fun PlayerContent(
    player: Player,
    renderMode: Int,
    gestures: GestureSettings,
    media3: Media3Settings,
    onClose: () -> Unit,
    isFavorite: (String) -> Boolean,
    onSetFavorite: ((uri: String, title: String, favorite: Boolean) -> Unit)?,
    netSong: NetSongActions?,
    appDark: Boolean,
    musicEffects: MusicEffects,
    live: LiveSession?,
    onLiveSwitch: (index: Int, sourceIndex: Int) -> Unit,
    playlist: VideoPlaylist?,
    onPlaylistSelect: (PlaylistEntry) -> Unit,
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
    remember(context) { VideoDownloader.load(context) }
    val view = LocalView.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val style = GlassDefaults.style(true)
    // A SurfaceView is never captured by the recorded layer, so glass popups over the video sampled
    // "nothing" and came out see-through. In that mode a solid grey is drawn under the layer instead
    // (inside the recording only, never on screen), so the menus read the same as the solid buttons.
    var solidBackdrop by remember { mutableStateOf(false) }
    val backdrop = rememberLayerBackdrop(
        onDrawUnderlay = { if (solidBackdrop) drawRect(SolidButtonColor) },
    )
    val haptic = LocalHapticFeedback.current

    // ---- Player state -------------------------------------------------------------------
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    // Loading / re-buffering: the centre play / pause button gives way to a loading indicator.
    var isBuffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var hasVideoTrack by remember { mutableStateOf(false) }
    var hasAudioTrack by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<AudioTrackOption>>(emptyList()) }
    var textTracks by remember { mutableStateOf<List<TextTrackOption>>(emptyList()) }
    var hasNext by remember { mutableStateOf(false) }
    var queueIndex by remember { mutableIntStateOf(0) }
    var queueSize by remember { mutableIntStateOf(0) }
    var showQueue by remember { mutableStateOf(false) }
    // Bumped whenever the playlist changes, so the queue view re-reads it.
    var queueRev by remember { mutableIntStateOf(0) }
    var audioOnly by remember { mutableStateOf(false) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var pixelRatio by remember { mutableFloatStateOf(1f) }
    var title by remember { mutableStateOf("") }
    var duration by remember { mutableLongStateOf(C.TIME_UNSET) }
    var position by remember { mutableLongStateOf(0L) }
    var bufferedPosition by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var loopOne by remember { mutableStateOf(false) }
    var playMode by remember { mutableStateOf(PlayMode.Sequential) }
    var isStream by remember { mutableStateOf(false) }
    var isHdr by remember { mutableStateOf(false) }
    // Picture size, codec and Dolby marks of the video that is playing; shown right under the title.
    var videoTags by remember { mutableStateOf<VideoTags?>(null) }
    var mediaUri by remember { mutableStateOf<Uri?>(null) }
    // The controller keeps the previous item's tracks until the new item has loaded (and reports empty tracks
    // while switching). Deciding music/video from those makes the wrong layout flash, or stack, on top of the
    // right one. So the mode is only taken from tracks that belong to the current item; until then the last
    // confirmed mode stays (null = nothing confirmed yet: a plain black screen is shown).
    var tracksStale by remember { mutableStateOf(false) }
    var playbackEnded by remember { mutableStateOf(false) }
    // A song streamed from the network (music source / site) is known to be music before its tracks are: the music
    // screen is shown at once and buffers in place, instead of a black screen until the stream has been probed.
    val networkMusicHint = remember {
        player.currentMediaItem?.requestMetadata?.extras
            ?.getBoolean(com.rosenii.player.network.NetworkMusicCache.EXTRA) == true
    }
    var confirmedMusic by remember { mutableStateOf<Boolean?>(if (networkMusicHint) true else null) }
    var settleTimedOut by remember { mutableStateOf(false) }
    // The item failed to load or play; the loading screen then says so instead of spinning forever.
    var playbackFailed by remember { mutableStateOf(false) }

    fun sync(p: Player) {
        isPlaying = p.isPlaying
        isBuffering = p.playbackState == Player.STATE_BUFFERING
        playbackEnded = p.playbackState == Player.STATE_ENDED
        hasVideoTrack = p.currentTracks.containsType(C.TRACK_TYPE_VIDEO)
        hasAudioTrack = p.currentTracks.containsType(C.TRACK_TYPE_AUDIO)
        // sync runs often; only replace the list when a track or the selection really changed (the open menu is built from it).
        val options = audioTrackOptions(p.currentTracks)
        fun signature(list: List<AudioTrackOption>) = list.map { Triple(it.group.mediaTrackGroup, it.index, it.selected) }
        if (signature(options) != signature(audioTracks)) audioTracks = options
        val texts = textTrackOptions(p.currentTracks)
        if (texts.map { it.group.mediaTrackGroup } != textTracks.map { it.group.mediaTrackGroup }) textTracks = texts
        hasNext = p.hasNextMediaItem()
        queueIndex = p.currentMediaItemIndex
        queueSize = p.mediaItemCount
        audioOnly = p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)
        playbackFailed = p.playerError != null
        videoWidth = p.videoSize.width
        videoHeight = p.videoSize.height
        pixelRatio = p.videoSize.pixelWidthHeightRatio
        title = p.mediaMetadata.title?.toString().orEmpty()
        videoTags = playerVideoTags(p.currentTracks, p.videoSize.width, p.videoSize.height, title)
        duration = p.duration
        position = p.currentPosition
        bufferedPosition = p.bufferedPosition
        speed = p.playbackParameters.speed
        loopOne = p.repeatMode == Player.REPEAT_MODE_ONE
        playMode = when {
            p.shuffleModeEnabled -> PlayMode.Shuffle
            p.repeatMode == Player.REPEAT_MODE_ONE -> PlayMode.RepeatOne
            else -> PlayMode.Sequential
        }
        // ExoPlayer pre-loads ahead for local files too, but that is not a "download" the user cares about.
        val item = p.currentMediaItem
        mediaUri = item?.localConfiguration?.uri ?: item?.requestMetadata?.mediaUri
        isHdr = p.currentTracks.groups.any { group ->
            group.type == C.TRACK_TYPE_VIDEO && (0 until group.length).any { i ->
                val transfer = group.getTrackFormat(i).colorInfo?.colorTransfer
                group.isTrackSelected(i) && (transfer == C.COLOR_TRANSFER_ST2084 || transfer == C.COLOR_TRANSFER_HLG)
            }
        }
        val scheme = mediaUri?.scheme?.lowercase()
        isStream = scheme == "http" || scheme == "https" || scheme == "rtsp" || scheme == "rtmp" || scheme == "smb" ||
            scheme == "ftp" || scheme == "ftpes" || scheme == "ftps"
        val tracks = p.currentTracks
        val settled = !tracksStale && (
            p.playbackState == Player.STATE_IDLE ||
                ((p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_ENDED) && !tracks.isEmpty())
            )
        // A hinted song that has no tracks yet (idle / still loading) keeps its music screen; real tracks decide.
        if (settled && !(networkMusicHint && confirmedMusic == true && tracks.isEmpty() && !playbackFailed)) {
            val music = tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.containsType(C.TRACK_TYPE_VIDEO)
            if (confirmedMusic != music) confirmedMusic = music
        }
    }

    DisposableEffect(player) {
        sync(player)
        val listener = object : Player.Listener {
            override fun onEvents(source: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) {
                    tracksStale = true
                }
                if (events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED) &&
                    source.playbackState == Player.STATE_READY && !source.currentTracks.isEmpty()
                ) {
                    tracksStale = false
                }
                sync(source)
                if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_MEDIA_METADATA_CHANGED,
                        Player.EVENT_PLAYLIST_METADATA_CHANGED,
                    )
                ) {
                    queueRev++
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // ---- UI state -----------------------------------------------------------------------
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showColorDialog by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }
    var showAudioDelayDialog by remember { mutableStateOf(false) }
    var showAudioTrackDialog by remember { mutableStateOf(false) }
    var showSubtitleStyleDialog by remember { mutableStateOf(false) }
    var showPrimaryTrackDialog by remember { mutableStateOf(false) }
    var showSecondaryTrackDialog by remember { mutableStateOf(false) }
    var showChannelDialog by remember { mutableStateOf(false) }
    var showChannels by remember { mutableStateOf(false) }
    var showPlaylist by remember { mutableStateOf(false) }
    // The aspect picked in the player menu; null = follow the default from Settings (see aspectMode below).
    var manualAspect by remember { mutableStateOf<AspectMode?>(null) }
    var showVolume by remember { mutableStateOf(false) }
    var keepScreenOn by remember { mutableStateOf(true) }
    val settingsPrefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var skipIntroOutro by remember { mutableStateOf(settingsPrefs.getBoolean(PREF_SKIP_INTRO_OUTRO, false)) }
    var videoColor by remember { mutableStateOf(VideoColor.read(settingsPrefs)) }
    var subtitleStyle by remember { mutableStateOf(SubtitleStyle.read(settingsPrefs)) }
    // Which text track is the primary / secondary one: indexes into textTracks, -1 = none. Chosen per video.
    var primaryTrack by remember { mutableIntStateOf(-1) }
    var secondaryTrack by remember { mutableIntStateOf(-1) }
    fun updateSubtitleStyle(new: SubtitleStyle) {
        subtitleStyle = new
        new.save(settingsPrefs)
    }
    // Bullet comments (弹幕): a subscription site's play answer can name a comment file for the stream.
    var danmakuSettings by remember { mutableStateOf(DanmakuSettings.read(settingsPrefs)) }
    fun updateDanmakuSettings(new: DanmakuSettings) {
        danmakuSettings = new
        new.save(settingsPrefs)
    }
    var showDanmakuDialog by remember { mutableStateOf(false) }
    val danmakuUrl = mediaUri?.toString()?.let(DanmakuRegistry::of)
    var danmaku by remember { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    LaunchedEffect(danmakuUrl) {
        danmaku = emptyList()
        if (danmakuUrl != null) danmaku = DanmakuLoader.load(danmakuUrl)
    }
    val textTrackKey = textTracks.map { it.group.mediaTrackGroup }
    LaunchedEffect(textTrackKey) {
        primaryTrack = if (textTracks.isEmpty()) -1 else textTracks.indexOfFirst { it.selected }.takeIf { it >= 0 } ?: 0
        secondaryTrack = textTracks.indices.firstOrNull { it != primaryTrack } ?: -1
    }
    LaunchedEffect(textTrackKey, subtitleStyle.primaryOn, subtitleStyle.secondaryOn, primaryTrack, secondaryTrack) {
        player.applySubtitleSelection(
            if (subtitleStyle.primaryOn) primaryTrack else -1,
            if (subtitleStyle.secondaryOn) secondaryTrack else -1,
        )
    }
    var channelMode by remember { mutableIntStateOf(settingsPrefs.getInt(PREF_CHANNEL_MODE, ChannelMode.AUTO)) }
    // Positive: the sound comes later than the picture. Per item, so it starts at 0 for every video.
    var audioDelayMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(mediaUri) { audioDelayMs = 0L }
    LaunchedEffect(channelMode, audioDelayMs) { player.applyAudioTweaks(channelMode, audioDelayMs) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var inPip by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    var hud by remember { mutableStateOf<GestureHud?>(null) }
    var hudActive by remember { mutableStateOf(false) }
    // Non-null while a long press is boosting the speed: the speed to go back to on release.
    var boostRestoreSpeed by remember { mutableStateOf<Float?>(null) }
    // Speed to return to when a "speed up" double-tap is toggled off again.
    var speedToggleRestore by remember { mutableStateOf<Float?>(null) }
    var lastSliderSecond by remember { mutableLongStateOf(-1L) }
    var lastLiveSeek by remember { mutableLongStateOf(0L) }
    // Pinch-zoom / two-finger-move transform of the video surface.
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    val gs by rememberUpdatedState(gestures)
    val speedAnchor = rememberGlassPopupAnchor()
    val shareAnchor = rememberGlassPopupAnchor()
    var showShareMenu by remember { mutableStateOf(false) }
    val moreAnchor = rememberGlassPopupAnchor()
    val playlistAnchor = rememberGlassPopupAnchor()
    fun touch() {
        interaction++
    }

    val knownDuration = duration > 0 && duration != C.TIME_UNSET
    val isLive = live != null
    // The gesture handlers below live for the whole screen, so they read the session through these.
    val liveNow by rememberUpdatedState(live)
    val switchNow by rememberUpdatedState(onLiveSwitch)
    // Previous / next channel, wrapping around the list; a new channel starts on its first source.
    fun switchChannel(step: Int) {
        val session = liveNow ?: return
        val count = session.channels.size
        if (count < 2) return
        switchNow(((session.index + step) % count + count) % count, 0)
        showChannels = false
    }
    BackHandler(enabled = showChannels) { showChannels = false }
    BackHandler(enabled = showPlaylist) { showPlaylist = false }
    LaunchedEffect(playlist == null) { if (playlist == null) showPlaylist = false }
    val showSurface = hasVideoTrack && !audioOnly
    // Audio files get the dedicated music screen; anything with a video track keeps the video controls.
    val musicMode = confirmedMusic ?: (hasAudioTrack && !hasVideoTrack)
    // Nothing confirmed for the current item yet (e.g. music opened right after a video): show nothing rather
    // than the stale video layout. The timeout is a safety net so a failed load never leaves a dead screen.
    val modeUnknown = confirmedMusic == null && !settleTimedOut
    val ratio = if (videoWidth > 0 && videoHeight > 0) videoWidth * pixelRatio / videoHeight else 16f / 9f
    // The Settings default only applies where it suits the video: a wide video in landscape (fullscreen), a portrait video
    // in portrait. Elsewhere it is shown in its original ratio.
    val defaultAspect = remember(settingsPrefs) {
        when (settingsPrefs.getInt(PREF_ASPECT_MODE, 0)) {
            1 -> AspectMode.Fill
            2 -> AspectMode.Crop
            else -> AspectMode.Original
        }
    }
    val defaultAspectApplies = if (ratio < 1f) !isLandscape else isLandscape
    val aspectMode = manualAspect ?: if (defaultAspectApplies) defaultAspect else AspectMode.Original
    val barsVisible = controlsVisible || !isPlaying || !showSurface
    // Subtitles move up while the control bar is on screen so it never covers them.
    val subtitleLift by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (barsVisible && !inPip) 88.dp else 0.dp,
        label = "subtitleLift",
    )
    // The music screen shares nothing with the video gestures: drop any state they left behind.
    LaunchedEffect(musicMode) {
        if (musicMode) {
            boostRestoreSpeed?.let { player.setPlaybackSpeed(it) }
            boostRestoreSpeed = null
            speedToggleRestore = null
            hud = null
            hudActive = false
            zoom = 1f
            panX = 0f
            panY = 0f
            controlsVisible = true
        }
    }
    LaunchedEffect(modeUnknown) {
        if (modeUnknown) {
            delay(3_000L)
            settleTimedOut = true
        }
    }
    val previewTimeMs = dragFraction?.takeIf { knownDuration }?.let { (it * duration).toLong() }
    val thumbnail by rememberScrubThumbnail(
        uri = mediaUri,
        enabled = m3.dragPreview == DragPreview.Thumbnail && showSurface && knownDuration,
        positionMs = previewTimeMs,
        aspect = ratio,
    )

    fun seekBy(deltaMs: Long) {
        if (isLive) return
        val target = (player.currentPosition + deltaMs).coerceAtLeast(0L)
        val end = player.duration
        player.seekTo(if (end > 0 && end != C.TIME_UNSET) target.coerceAtMost(end) else target)
        position = player.currentPosition
    }

    fun togglePlayPause() {
        touch()
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
            player.play()
        }
    }

    fun tick(enabled: Boolean) {
        if (enabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun runAction(action: GestureAction, left: Boolean) {
        when (action) {
            GestureAction.None -> Unit
            GestureAction.ToggleControls -> controlsVisible = !controlsVisible
            GestureAction.PlayPause -> togglePlayPause()
            GestureAction.SeekStep -> {
                seekBy(if (left) -SEEK_STEP_MS else SEEK_STEP_MS)
                touch()
            }
            GestureAction.Speed -> {
                val target = if (left) gs.leftSpeed else gs.rightSpeed
                val restore = speedToggleRestore
                if (restore != null && player.playbackParameters.speed == target) {
                    player.setPlaybackSpeed(restore)
                    speedToggleRestore = null
                } else {
                    if (restore == null) speedToggleRestore = player.playbackParameters.speed
                    player.setPlaybackSpeed(target)
                }
            }
        }
    }

    fun clampPan(width: Float, height: Float) {
        val limitX = width * maxOf(zoom - 1f, 0.5f) / 2f
        val limitY = height * maxOf(zoom - 1f, 0.5f) / 2f
        panX = panX.coerceIn(-limitX, limitX)
        panY = panY.coerceIn(-limitY, limitY)
    }

    // Poll the position while playing.
    LaunchedEffect(player, isPlaying) {
        while (isPlaying) {
            position = player.currentPosition
            bufferedPosition = player.bufferedPosition
            delay(250)
        }
    }

    // Auto-hide the controls during video playback.
    LaunchedEffect(controlsVisible, isPlaying, interaction, showSpeedMenu, showMoreMenu, showShareMenu, showColorDialog, showCastSheet, showSubtitleStyleDialog, showDanmakuDialog, showPrimaryTrackDialog, showSecondaryTrackDialog, showVolume, dragFraction, showSurface, showPlaylist) {
        val busy = showPlaylist || showSpeedMenu || showShareMenu || showMoreMenu || showColorDialog || showCastSheet || showSubtitleStyleDialog || showDanmakuDialog || showPrimaryTrackDialog || showSecondaryTrackDialog || showVolume || dragFraction != null
        if (controlsVisible && isPlaying && showSurface && !busy) {
            delay(AUTO_HIDE_MS)
            controlsVisible = false
        }
    }

    // ---- Volume -------------------------------------------------------------------------
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember(audioManager) { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume) }
    LaunchedEffect(showVolume, volume) {
        if (showVolume) {
            delay(3_000)
            showVolume = false
        }
    }

    // Follow the system volume (hardware keys, control centre, other apps) while the player is open, so the volume
    // button's icon and the music screen's bar never go stale. This is the same broadcast ExoPlayer's own device-volume
    // support listens to; it fires only when the volume or mute state really changes. A drag keeps a finer fraction than
    // the stream's integer steps, so the system value is adopted only when it differs from what the bar shows.
    var volumeDragging by remember { mutableStateOf(false) }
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

    // The gesture overlay lingers briefly after the finger lifts.
    LaunchedEffect(hud, hudActive) {
        if (hud != null && !hudActive) {
            delay(600)
            hud = null
        }
    }

    // ---- Brightness ---------------------------------------------------------------------
    fun currentBrightness(): Float {
        val set = activity?.window?.attributes?.screenBrightness ?: -1f
        if (set >= 0f) return set
        val system = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (e: Exception) {
            0.5f
        }
        return system.coerceIn(MIN_BRIGHTNESS, 1f)
    }

    fun applyBrightness(value: Float) {
        val window = activity?.window ?: return
        val lp = window.attributes
        lp.screenBrightness = value
        window.attributes = lp
    }

    // Brightness is only overridden while the player is open.
    DisposableEffect(activity) {
        val original = activity?.window?.attributes?.screenBrightness ?: -1f
        onDispose { activity?.window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = original } } }
    }

    // Never leave the player stuck at the long-press speed.
    DisposableEffect(player) {
        onDispose { boostRestoreSpeed?.let { player.setPlaybackSpeed(it) } }
    }

    // ---- Window integration -------------------------------------------------------------
    DisposableEffect(activity, view, musicMode) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // Keep the system bars in place while the player expands out of a card. Hiding them resizes the
        // whole window mid-transition, which shifts the page behind and breaks the shared-element geometry.
        controller?.show(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    // The status bar and bottom navigation bar (gesture pill) of a playing video come and go with the controls. Only once the controls have auto-hidden
    // (never while the player is still expanding out of a card, where a resize would break the transition), and
    // never for music, picture-in-picture or a paused / not yet rendering video, where barsVisible is true.
    val hideStatusBar = !barsVisible && showSurface && !musicMode && !modeUnknown && !inPip
    DisposableEffect(activity, view, hideStatusBar) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        // The bottom gesture pill / navigation bar follows the status bar: hidden and shown with the controls.
        val bars = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
        if (hideStatusBar) controller?.hide(bars) else controller?.show(bars)
        onDispose { controller?.show(bars) }
    }
    DisposableEffect(view, keepScreenOn, isPlaying, showSurface) {
        view.keepScreenOn = keepScreenOn && isPlaying && showSurface
        onDispose { view.keepScreenOn = false }
    }

    // Skip intro / outro, once per item (seeking back by hand is never overridden). Durations come from
    // Settings > Playback; with "prefer source markers" an Emby server's intro / credits markers win and the
    // fixed durations only cover videos without markers.
    LaunchedEffect(skipIntroOutro, mediaUri, musicMode) {
        if (!skipIntroOutro || musicMode) return@LaunchedEffect
        val skip = SkipSettings.read(settingsPrefs)
        val markers = if (skip.preferSource) mediaUri?.let { EmbySkipMarkers.fetch(it.toString()) } else null
        val introEnd = markers?.introEndMs
        val introStart = markers?.introStartMs ?: 0L
        val creditsStart = markers?.creditsStartMs
        val fixedIntroMs = skip.introSeconds * 1000L
        val fixedOutroMs = skip.outroSeconds * 1000L
        var introHandled = false
        var outroHandled = false
        while (true) {
            delay(500)
            val total = player.duration
            if (total == C.TIME_UNSET) continue
            if (player.playbackState != Player.STATE_READY) continue
            val now = player.currentPosition
            if (!introHandled) {
                if (introEnd != null) {
                    // A marked intro: skip it whenever playback is inside it, and stop looking once past it.
                    if (now >= introEnd) introHandled = true
                    else if (now >= introStart) {
                        introHandled = true
                        player.seekTo(introEnd)
                        continue
                    }
                } else {
                    introHandled = true
                    if (total >= SKIP_MIN_DURATION_MS && fixedIntroMs > 0 && now < fixedIntroMs) {
                        player.seekTo(fixedIntroMs)
                        continue
                    }
                }
            }
            val outroAt = when {
                creditsStart != null -> creditsStart
                total >= SKIP_MIN_DURATION_MS && fixedOutroMs > 0 -> total - fixedOutroMs
                else -> null
            }
            if (!outroHandled && outroAt != null && now >= outroAt) {
                outroHandled = true
                if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.seekTo(total)
            }
        }
    }
    // HDR strategy: Auto leaves the window alone; Hdr asks for the HDR colour mode while an HDR video plays;
    // Sdr pins the default colour mode so the system tone-maps HDR content.
    DisposableEffect(activity, m3.hdrStrategy, isHdr) {
        val window = activity?.window
        val managed = window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && m3.hdrStrategy != HdrStrategy.Auto
        if (managed && window != null) {
            window.colorMode = if (m3.hdrStrategy == HdrStrategy.Hdr && isHdr) {
                ActivityInfo.COLOR_MODE_HDR
            } else {
                ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
        onDispose {
            if (managed && window != null) window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
        }
    }
    // Light app theme: the music screen is bright all the way down, so the gesture bar / nav icons go dark.
    DisposableEffect(activity, view, musicMode, appDark) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (musicMode && !appDark) controller?.isAppearanceLightNavigationBars = true
        onDispose { controller?.isAppearanceLightNavigationBars = false }
    }
    val pipSupported = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    DisposableEffect(activity) {
        val componentActivity = activity as? ComponentActivity
        val listener = Consumer<PictureInPictureModeChangedInfo> { inPip = it.isInPictureInPictureMode }
        componentActivity?.addOnPictureInPictureModeChangedListener(listener)
        onDispose {
            componentActivity?.removeOnPictureInPictureModeChangedListener(listener)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                activity?.setPictureInPictureParams(PictureInPictureParams.Builder().setAutoEnterEnabled(false).build())
            }
        }
    }
    // Settings → Video playback → Auto picture-in-picture (followed live, the setting may change while the player is open).
    var autoPip by remember { mutableStateOf(settingsPrefs.getBoolean(PREF_AUTO_PIP, true)) }
    DisposableEffect(settingsPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == PREF_AUTO_PIP) autoPip = p.getBoolean(PREF_AUTO_PIP, true)
        }
        settingsPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settingsPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(activity, pipSupported, showSurface, isPlaying, ratio, autoPip) {
        if (pipSupported && activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.setPictureInPictureParams(pipParams(ratio, autoEnter = autoPip && showSurface && isPlaying))
        }
    }

    // A song streamed from a music source / bound site has no tags or .lrc beside it: its cover and lyrics come from its search result / plugin.
    val remoteSong = if (musicMode) mediaUri?.takeIf { it.scheme == "http" || it.scheme == "https" }?.toString()?.let(SearchSongs::find) else null
    val trackInfo = rememberTrackInfo(mediaUri.takeIf { musicMode }, remoteSong)
    val lyricsState = rememberLyrics(mediaUri.takeIf { musicMode }, remoteSong)
    // Sound quality tier of the current song (HQ / SQ / Hi-Res); null = standard quality, no button.
    val musicQualityContext = LocalContext.current
    val musicQuality by produceState<AudioQuality?>(null, mediaUri, duration, hasAudioTrack, tracksStale, musicMode) {
        val uri = mediaUri
        value = if (!musicMode || uri == null || tracksStale) {
            null
        } else {
            val group = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            val index = group?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) } }
            val facts = if (group != null && index != null) {
                val f = group.getTrackFormat(index)
                AudioFacts(
                    mime = f.sampleMimeType.orEmpty(),
                    sampleRate = f.sampleRate.coerceAtLeast(0),
                    channels = f.channelCount.coerceAtLeast(0),
                    bitrate = maxOf(f.averageBitrate, f.bitrate, 0),
                    bitDepth = when (f.pcmEncoding) {
                        C.ENCODING_PCM_8BIT -> 8
                        C.ENCODING_PCM_16BIT -> 16
                        C.ENCODING_PCM_24BIT -> 24
                        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
                        else -> 0
                    },
                )
            } else {
                null
            }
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
    var showQualityMenu by remember { mutableStateOf(false) }
    var qualityBusy by remember { mutableStateOf(false) }
    var chosenLevel by remember(searchSong?.siteKey, searchSong?.itemId) { mutableStateOf(com.rosenii.player.network.NetMusicQuality.level(musicQualityContext)) }
    val qualityScope = rememberCoroutineScope()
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
    val qualityLevelLabels = listOf(
        "low" to stringResource(R.string.music_quality_low),
        "standard" to qualityStandardLabel,
        "high" to stringResource(R.string.music_quality_high),
        "super" to stringResource(R.string.music_quality_super),
        "lossless" to stringResource(R.string.music_quality_lossless),
    )
    val qualityEntries = remember(pluginSong, searchSong, qualitySwitch, chosenLevel, qualityBusy, musicQuality, qualityLevelLabels, localQualityLabels, isLocalSong) {
        if (pluginSong && searchSong != null && qualitySwitch != null) {
            listOf(
                DropdownEntry(
                    qualityLevelLabels.map { (level, label) ->
                        DropdownItem(
                            text = label,
                            selected = level == chosenLevel,
                            onClick = {
                                if (level == chosenLevel) {
                                    showQualityMenu = false
                                } else if (!qualityBusy) {
                                    qualityBusy = true
                                    qualityScope.launch {
                                        val ok = qualitySwitch(searchSong, level)
                                        qualityBusy = false
                                        if (ok) {
                                            chosenLevel = level
                                            showQualityMenu = false
                                        } else {
                                            Toast.makeText(musicQualityContext, qualityFailedText, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                        )
                    },
                ),
            )
        } else {
            val tier = musicQuality
            listOf(
                DropdownEntry(
                    listOf(
                        DropdownItem(
                            text = localQualityLabels[tier]?.takeIf { isLocalSong }
                                ?: qualityText(tier, qualityStandardLabel),
                            selected = true,
                            onClick = { showQualityMenu = false },
                        ),
                    ),
                ),
            )
        }
    }
    val isFavoriteNow = if (searchSong != null && netSong != null) {
        netSong.isFavorite(searchSong)
    } else {
        favoriteUri?.let(isFavorite) ?: false
    }

    fun onSeekDrag(fraction: Float) {
        val starting = dragFraction == null
        dragFraction = fraction
        touch()
        if (knownDuration) {
            if (starting && m3.dragSeek == DragSeek.LiveScrubbing) player.setScrubbingMode(true)
            if (m3.dragSeek != DragSeek.OnRelease) {
                val now = SystemClock.uptimeMillis()
                if (now - lastLiveSeek >= LIVE_SEEK_INTERVAL_MS) {
                    lastLiveSeek = now
                    player.seekTo((fraction * duration).toLong())
                }
            }
            val second = (fraction * duration / 1000).toLong()
            if (second != lastSliderSecond) {
                lastSliderSecond = second
                tick(gs.hapticSliderDrag)
            }
        }
    }

    fun onSeekFinished() {
        // Leave scrubbing mode first so the final seek honours the seek-precision setting.
        if (m3.dragSeek == DragSeek.LiveScrubbing) player.setScrubbingMode(false)
        dragFraction?.let { f -> player.seekTo((f * duration).toLong()) }
        position = player.currentPosition
        dragFraction = null
    }

    // ---- Menus --------------------------------------------------------------------------
    val popupVisuals = GlassPopupDefaults.visuals(style = style)
    val playModeLabel = stringResource(R.string.player_play_mode)
    val modeLabels = VideoPlayMode.entries.map { mode ->
        stringResource(
            when (mode) {
                VideoPlayMode.RepeatOne -> R.string.player_mode_repeat_one
                VideoPlayMode.RepeatAll -> R.string.player_mode_repeat_all
                VideoPlayMode.Shuffle -> R.string.player_mode_shuffle
                VideoPlayMode.Stop -> R.string.player_mode_stop
            },
        )
    }
    val keepOnLabel = stringResource(R.string.player_keep_screen_on)
    val speedEntries = remember(speed) {
        listOf(
            DropdownEntry(
                PlaybackSpeeds.map { s ->
                    DropdownItem(
                        text = speedLabel(s),
                        selected = s == speed,
                        onClick = {
                            player.setPlaybackSpeed(s)
                            speedToggleRestore = null
                            showSpeedMenu = false
                        },
                    )
                },
            ),
        )
    }
    // The playlist is a glass dropdown anchored on the icon after the title; the playing video is the selected row.
    val selectPlaylistEntry by rememberUpdatedState(onPlaylistSelect)
    val playlistEntries = remember(playlist) {
        listOf(
            DropdownEntry(
                playlist?.entries.orEmpty().map { entry ->
                    DropdownItem(
                        text = entry.title,
                        selected = entry.key == playlist?.currentKey,
                        onClick = {
                            showPlaylist = false
                            selectPlaylistEntry(entry)
                        },
                    )
                },
            ),
        )
    }
    // With several videos in the playlist the centre skip buttons switch video instead of seeking 10 s.
    val playlistIndex = playlist?.let { pl -> pl.entries.indexOfFirst { it.key == pl.currentKey } } ?: -1
    val playlistNav = playlist != null && playlist.entries.size > 1 && !isLive
    val playlistHasPrev = playlistNav && playlistIndex > 0
    val playlistHasNext = playlistNav && playlistIndex in 0 until (playlist?.entries?.lastIndex ?: 0)
    fun switchPlaylist(step: Int) {
        val target = playlist?.entries?.getOrNull(playlistIndex + step) ?: return
        touch()
        selectPlaylistEntry(target)
    }
    // The centre swipe switches video through the app's own playlist when there is one (the player then holds only
    // the video on screen), otherwise through the player's queue. Swipe up = next, down = previous; no wrap-around.
    val switchTarget: (Boolean) -> SwitchTarget? = { up ->
        val step = if (up) 1 else -1
        val list = playlist
        if (playlistNav && list != null) {
            if (playlistIndex < 0) {
                null
            } else {
                list.entries.getOrNull(playlistIndex + step)
                    ?.let { SwitchTarget(it.title, playlistIndex + step + 1, list.entries.size) }
            }
        } else if ((up && player.hasNextMediaItem()) || (!up && player.hasPreviousMediaItem())) {
            val index = if (up) player.nextMediaItemIndex else player.previousMediaItemIndex
            SwitchTarget(player.getMediaItemAt(index).mediaMetadata.title?.toString().orEmpty(), index + 1, player.mediaItemCount)
        } else {
            null
        }
    }
    val switchByGesture: (Boolean) -> Unit = { up ->
        if (switchTarget(up) != null) {
            if (playlistNav) {
                switchPlaylist(if (up) 1 else -1)
            } else if (up) {
                player.seekToNextMediaItem()
            } else {
                player.seekToPreviousMediaItem()
            }
        }
    }
    // The gesture handlers live for the whole screen, so they read these through updated state.
    val switchTargetNow by rememberUpdatedState(switchTarget)
    val switchByGestureNow by rememberUpdatedState(switchByGesture)
    // Where the playing video sits in the list, for the swipe hint when there is nothing to switch to.
    val currentPlace = if (playlistNav) playlistIndex + 1 to (playlist?.entries?.size ?: 0) else queueIndex + 1 to queueSize
    val currentPlaceNow by rememberUpdatedState(currentPlace)
    // Vertical offset of the video page during the centre swipe: it follows the finger, then (like a short-video feed)
    // the old page slides out, the media switches, and the new page slides in from the opposite side.
    var switchY by remember { mutableFloatStateOf(0f) }
    val switchScope = rememberCoroutineScope()
    var switchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val playSwitchAnimation: (Float, Float, () -> Unit) -> Unit = { dir, height, change ->
        switchJob?.cancel()
        switchJob = switchScope.launch {
            androidx.compose.animation.core.animate(
                initialValue = switchY,
                targetValue = dir * height,
                animationSpec = androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutLinearInEasing),
            ) { value, _ -> switchY = value }
            val before = mediaUri
            change()
            // Keep the page off screen until the new item is there, so the old frame never slides back in.
            kotlinx.coroutines.withTimeoutOrNull(600) { snapshotFlow { mediaUri }.first { it != before } }
            kotlinx.coroutines.withTimeoutOrNull(500) { snapshotFlow { tracksStale }.first { !it } }
            switchY = -dir * height
            androidx.compose.animation.core.animate(
                initialValue = -dir * height,
                targetValue = 0f,
                animationSpec = androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.LinearOutSlowInEasing),
            ) { value, _ -> switchY = value }
        }
    }
    val springBackSwitch: () -> Unit = {
        switchJob?.cancel()
        switchJob = switchScope.launch {
            androidx.compose.animation.core.animate(
                initialValue = switchY,
                targetValue = 0f,
                animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f),
            ) { value, _ -> switchY = value }
        }
    }
    // ---- Play mode (single loop / list loop / shuffle / stop at the end) -----------------------
    var videoMode by remember {
        mutableStateOf(
            VideoPlayMode.entries.firstOrNull { it.name == settingsPrefs.getString(PREF_VIDEO_PLAY_MODE, null) }
                ?: VideoPlayMode.Stop,
        )
    }
    // Single loop is the player's own repeat-one. The list modes loop the video itself only when there is no list
    // (below); with a list they stop at the end and the effect after this one moves on to the next video.
    // Only touched once the item is known to be a video: music shares this player and keeps its own mode.
    LaunchedEffect(videoMode, playlistNav, mediaUri, tracksStale, confirmedMusic, isLive) {
        if (confirmedMusic == false && !tracksStale && !isLive) {
            player.shuffleModeEnabled = false
            player.repeatMode = when (videoMode) {
                VideoPlayMode.RepeatOne -> Player.REPEAT_MODE_ONE
                VideoPlayMode.RepeatAll, VideoPlayMode.Shuffle ->
                    if (playlistNav) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL
                VideoPlayMode.Stop -> Player.REPEAT_MODE_OFF
            }
        }
    }
    // List loop / shuffle: when the video ends, play the next one (wrapping round) or a random other one.
    // The ended state belongs to the item that just finished, so each item is handled once.
    var endHandledUri by remember { mutableStateOf<Uri?>(null) }
    LaunchedEffect(playbackEnded, videoMode, playlist, mediaUri, confirmedMusic) {
        val list = playlist
        if (!playbackEnded || !playlistNav || list == null || confirmedMusic != false || mediaUri == endHandledUri) {
            return@LaunchedEffect
        }
        val entries = list.entries
        val next = when (videoMode) {
            VideoPlayMode.RepeatAll -> entries.getOrNull((playlistIndex + 1) % entries.size)
            VideoPlayMode.Shuffle -> entries.filterIndexed { index, _ -> index != playlistIndex }.randomOrNull()
            else -> null
        } ?: return@LaunchedEffect
        endHandledUri = mediaUri
        selectPlaylistEntry(next)
    }
    val aspectLabels = AspectMode.entries.map { mode ->
        when (mode) {
            AspectMode.Original -> stringResource(R.string.player_aspect_original)
            AspectMode.Fill -> stringResource(R.string.player_aspect_fill)
            AspectMode.Crop -> stringResource(R.string.player_aspect_crop)
            AspectMode.Ratio16x9 -> "16:9"
            AspectMode.Ratio4x3 -> "4:3"
            AspectMode.Ratio21x9 -> "21:9"
            AspectMode.Ratio1x1 -> "1:1"
        }
    }
    val aspectTitle = stringResource(R.string.player_aspect_ratio)
    val skipLabel = stringResource(R.string.player_skip_intro_outro)
    val colorLabel = stringResource(R.string.player_color_equalizer)
    val decoderLabel = stringResource(R.string.player_decoder)
    val decoderNames = listOf(
        stringResource(R.string.player_decoder_hardware),
        stringResource(R.string.player_decoder_software),
    )
    val castLabel = stringResource(R.string.player_cast)
    // Hardware first unless the user picked software; saved, and the playback service re-creates the video codec.
    var videoDecoder by remember { mutableIntStateOf(settingsPrefs.getInt(DecoderChoice.PREF, DecoderChoice.HARDWARE).coerceIn(0, 1)) }
    val audioLabel = stringResource(R.string.player_audio)
    val trackLabel = stringResource(R.string.audio_track)
    val channelsLabel = stringResource(R.string.audio_channels)
    val delayLabel = stringResource(R.string.audio_delay)
    val channelNames = listOf(
        stringResource(R.string.audio_channels_auto),
        stringResource(R.string.audio_channels_stereo),
        stringResource(R.string.audio_channels_mono),
    )
    val trackFallback = stringResource(R.string.audio_track_n)
    val subtitlesLabel = stringResource(R.string.player_subtitles)
    val primarySubLabel = stringResource(R.string.subtitle_primary)
    val secondarySubLabel = stringResource(R.string.subtitle_secondary)
    val subStyleLabel = stringResource(R.string.subtitle_style)
    // Share button (network videos): copy link / download / share the link text.
    val shareUrl = mediaUri?.toString()?.takeIf { url ->
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase().orEmpty()
        (uri.scheme == "http" || uri.scheme == "https") && host.isNotEmpty() &&
            host != "localhost" && !host.startsWith("127.") && host != "::1"
    }
    val shareTask = shareUrl?.let { VideoDownloader.taskFor(it) }
    val shareCopyLabel = stringResource(R.string.share_copy_link)
    val shareDownloadLabel = stringResource(R.string.share_download)
    val shareShareLabel = stringResource(R.string.share_share)
    val shareCopiedLabel = stringResource(R.string.share_link_copied)
    val shareRetryLabel = stringResource(R.string.share_download_retry)
    val shareDoneLabel = stringResource(R.string.share_download_done)
    val shareStartedLabel = stringResource(R.string.share_download_started)
    val shareDownloadingLabel = shareTask?.takeIf { it.state == VideoDownloader.State.Downloading }
        ?.let { stringResource(R.string.share_downloading, (it.progress.coerceAtLeast(0f) * 100).toInt()) }
    val shareEntries = remember(shareUrl, title, isLive, shareTask?.state, shareDownloadingLabel, shareCopyLabel, shareDownloadLabel, shareShareLabel) {
        val url = shareUrl
        val items = ArrayList<DropdownItem>()
        items += DropdownItem(
            text = shareCopyLabel,
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("link", url))
                Toast.makeText(context, shareCopiedLabel, Toast.LENGTH_SHORT).show()
                showShareMenu = false
            },
        )
        if (!isLive && url != null) {
            items += DropdownItem(
                text = when (shareTask?.state) {
                    VideoDownloader.State.Downloading -> shareDownloadingLabel ?: shareDownloadLabel
                    VideoDownloader.State.Failed -> shareRetryLabel
                    VideoDownloader.State.Done -> shareDoneLabel
                    null -> shareDownloadLabel
                },
                onClick = {
                    if (shareTask?.state != VideoDownloader.State.Downloading && shareTask?.state != VideoDownloader.State.Done) {
                        VideoDownloader.start(context, url, title)
                        Toast.makeText(context, shareStartedLabel, Toast.LENGTH_SHORT).show()
                    }
                    showShareMenu = false
                },
            )
        }
        items += DropdownItem(
            text = shareShareLabel,
            onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                    if (title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
                }
                val chooser = Intent.createChooser(send, null)
                if (activity == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(chooser) }
                showShareMenu = false
            },
        )
        listOf(DropdownEntry(items))
    }
    val proUnlocked = LocalProUnlocked.current
    val primaryTrackLabel = stringResource(R.string.subtitle_primary_track)
    val secondaryTrackLabel = stringResource(R.string.subtitle_secondary_track)
    val subNoneLabel = stringResource(R.string.subtitle_none)
    val subFallback = stringResource(R.string.subtitle_track_n)
    val danmakuLabel = stringResource(R.string.danmaku)
    val danmakuShowLabel = stringResource(R.string.danmaku_show)
    val danmakuSettingsLabel = stringResource(R.string.danmaku_settings)
    val moreEntries = remember(
        videoMode, modeLabels, keepScreenOn, skipIntroOutro, aspectMode, aspectLabels, playModeLabel, keepOnLabel, aspectTitle, skipLabel, colorLabel, decoderLabel, decoderNames, castLabel, videoDecoder, isLandscape,
        audioTracks, channelMode, audioDelayMs, audioLabel, trackLabel, channelsLabel, delayLabel, channelNames, trackFallback,
        subtitleStyle.primaryOn, subtitleStyle.secondaryOn, textTrackKey, primaryTrack, secondaryTrack,
        subtitlesLabel, primarySubLabel, secondarySubLabel, subStyleLabel, primaryTrackLabel, secondaryTrackLabel, subNoneLabel, subFallback,
        danmakuUrl != null, danmakuSettings, danmakuLabel, danmakuShowLabel, danmakuSettingsLabel,
    ) {
        val aspectItem = DropdownItem(
            text = aspectTitle,
            summary = aspectLabels[aspectMode.ordinal],
            children = AspectMode.entries.mapIndexed { index, mode ->
                DropdownItem(
                    text = aspectLabels[index],
                    selected = mode == aspectMode,
                    onClick = { manualAspect = mode },
                )
            },
        )
        val audioItem = DropdownItem(
            text = audioLabel,
            children = listOf(
                DropdownItem(
                    text = trackLabel,
                    summary = audioTracks.firstOrNull { it.selected }?.label(trackFallback),
                    onClick = { showAudioTrackDialog = true },
                ),
                DropdownItem(
                    text = channelsLabel,
                    summary = channelNames[channelMode.coerceIn(0, 2)],
                    onClick = { showChannelDialog = true },
                ),
                DropdownItem(
                    text = delayLabel,
                    summary = "%+d ms".format(audioDelayMs),
                    onClick = { showAudioDelayDialog = true },
                ),
            ),
        )
        val subtitleItem = DropdownItem(
            text = subtitlesLabel,
            children = listOf(
                DropdownItem(
                    text = primarySubLabel,
                    selected = subtitleStyle.primaryOn,
                    onClick = { updateSubtitleStyle(subtitleStyle.copy(primaryOn = !subtitleStyle.primaryOn)) },
                ),
                DropdownItem(
                    text = secondarySubLabel,
                    selected = subtitleStyle.secondaryOn,
                    onClick = { updateSubtitleStyle(subtitleStyle.copy(secondaryOn = !subtitleStyle.secondaryOn)) },
                ),
                DropdownItem(
                    text = subStyleLabel,
                    onClick = { if (proUnlocked) showSubtitleStyleDialog = true else context.toastProLocked() },
                ),
                DropdownItem(
                    text = primaryTrackLabel,
                    summary = textTracks.getOrNull(primaryTrack)?.label(subFallback, primaryTrack + 1) ?: subNoneLabel,
                    onClick = { showPrimaryTrackDialog = true },
                ),
                DropdownItem(
                    text = secondaryTrackLabel,
                    summary = textTracks.getOrNull(secondaryTrack)?.label(subFallback, secondaryTrack + 1) ?: subNoneLabel,
                    onClick = { showSecondaryTrackDialog = true },
                ),
            ),
        )
        // Only for a stream whose site announced comments.
        val danmakuItem = if (danmakuUrl == null) null else DropdownItem(
            text = danmakuLabel,
            children = listOf(
                DropdownItem(
                    text = danmakuShowLabel,
                    selected = danmakuSettings.on,
                    onClick = { updateDanmakuSettings(danmakuSettings.copy(on = !danmakuSettings.on)) },
                ),
                DropdownItem(text = danmakuSettingsLabel, onClick = { showDanmakuDialog = true }),
            ),
        )
        val decoderItem = DropdownItem(
            text = decoderLabel,
            summary = decoderNames[videoDecoder],
            children = decoderNames.mapIndexed { index, name ->
                DropdownItem(
                    text = name,
                    selected = index == videoDecoder,
                    onClick = {
                        if (index != videoDecoder) {
                            videoDecoder = index
                            settingsPrefs.edit().putInt(DecoderChoice.PREF, index).apply()
                            player.applyVideoDecoder(index)
                        }
                    },
                )
            },
        )
        val playModeItem = DropdownItem(
            text = playModeLabel,
            children = VideoPlayMode.entries.mapIndexed { index, mode ->
                DropdownItem(
                    text = modeLabels[index],
                    selected = mode == videoMode,
                    onClick = {
                        videoMode = mode
                        settingsPrefs.edit().putString(PREF_VIDEO_PLAY_MODE, mode.name).apply()
                    },
                )
            },
        )
        // Order: aspect ratio, audio, subtitles, decoder, play mode | colour equalizer, skip intro/outro, keep screen on.
        // Cast lives in the control row (left of listen-only) in both orientations, not in this menu.
        listOf(
            DropdownEntry(listOfNotNull(aspectItem, audioItem, subtitleItem, danmakuItem, decoderItem, playModeItem)),
            DropdownEntry(
                listOf(
                    DropdownItem(text = colorLabel, onClick = { showColorDialog = true }),
                    DropdownItem(
                        text = skipLabel,
                        selected = skipIntroOutro,
                        onClick = {
                            skipIntroOutro = !skipIntroOutro
                            settingsPrefs.edit().putBoolean(PREF_SKIP_INTRO_OUTRO, skipIntroOutro).apply()
                        },
                    ),
                    DropdownItem(
                        text = keepOnLabel,
                        selected = keepScreenOn,
                        onClick = { keepScreenOn = !keepScreenOn },
                    ),
                ),
            ),
        )
    }

    // ---- Music "more" menu ----------------------------------------------------------------
    var showInfoDialog by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var showPlaylistPick by remember { mutableStateOf(false) }
    var showAutomixDialog by remember { mutableStateOf(false) }
    var showOffsetDialog by remember { mutableStateOf(false) }
    // Positive: lyrics show later lines earlier. Per track, so it starts at 0 for every song.
    var lyricsOffsetMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(mediaUri) { lyricsOffsetMs = 0L }
    val sleepEndAt = SleepTimer.endAt
    val sleepMinutes = SleepTimer.minutes
    val sleepTitle = stringResource(R.string.music_sleep_timer)
    val sleepOffLabel = stringResource(R.string.music_sleep_off)
    val sleepMinuteLabels = SleepMinutes.map { stringResource(R.string.music_sleep_minutes, it) }
    val sleepRunningLabel = if (sleepEndAt > 0L) {
        val left = ((sleepEndAt - SystemClock.elapsedRealtime()) / 60_000L + 1).toInt().coerceAtLeast(1)
        stringResource(R.string.music_sleep_running, left)
    } else {
        null
    }
    // Shuffle and in-order both loop the whole queue.
    fun applyPlayMode(mode: PlayMode) {
        touch()
        playMode = mode
        player.shuffleModeEnabled = mode == PlayMode.Shuffle
        player.repeatMode = if (mode == PlayMode.RepeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
    }
    var showModeMenu by remember { mutableStateOf(false) }
    val modeAnchor = rememberGlassPopupAnchor()
    val playModeLabels = PlayMode.entries.map { stringResource(it.labelRes) }

    // The timer button beside the quality capsule, with the same choices as the "More" submenu.
    var showSleepMenu by remember { mutableStateOf(false) }
    var showSleepCustom by remember { mutableStateOf(false) }
    val sleepCustomLabel = stringResource(R.string.music_sleep_custom)
    val sleepAnchor = rememberGlassPopupAnchor()
    var sleepButtonVisible by remember { mutableStateOf(sleepEndAt > 0L) }
    LaunchedEffect(sleepEndAt > 0L) {
        if (sleepEndAt > 0L) {
            sleepButtonVisible = true
        } else {
            // Turned off or run out: let the menu fold back into the button before the button goes.
            if (showSleepMenu) {
                showSleepMenu = false
                delay(400)
            }
            sleepButtonVisible = false
        }
    }
    val infoLabel = stringResource(R.string.music_info)

    // ---- 音乐流转: hand the song to a DLNA renderer on the LAN --------------------------------
    val castDevice = MusicCast.device
    val castScope = rememberCoroutineScope()
    val castUri by rememberUpdatedState(mediaUri)
    val castTitle by rememberUpdatedState(musicTitle)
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
    val bluetoothOutputs = rememberBluetoothOutputs(showMoreMenu && musicMode, bluetoothLabel)
    val pickedOutput = AudioRoute.pickedId
    val bluetoothActiveId: Int? = when {
        castDevice != null || bluetoothOutputs.isEmpty() -> null
        pickedOutput != null -> pickedOutput.takeIf { id -> bluetoothOutputs.any { it.id == id } }
        else -> systemMusicOutputId(context, bluetoothOutputs)?.takeIf { id -> bluetoothOutputs.any { it.id == id } }
    }

    // The device search runs while the "more" menu is open, so the second-level list is ready when it is tapped.
    LaunchedEffect(showMoreMenu, musicMode, castRefresh, castLocalNet, proUnlocked) {
        if (!showMoreMenu || !musicMode || !castLocalNet || !proUnlocked) return@LaunchedEffect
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
            if (MusicCast.push(context, target, uri, castTitle)) {
                player.pause()
                Toast.makeText(context, context.getString(R.string.cast_started, target.name), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, R.string.cast_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Sends the music to the output device with [id] (null = the system's choice). */
    fun routeOutput(id: Int?) {
        AudioRoute.pickedId = id
        player.setPreferredAudioOutput(id ?: -1)
    }

    fun stopMusicCast() {
        castScope.launch {
            val resumeAt = position
            MusicCast.stop()
            player.seekTo(resumeAt)
            player.play()
        }
    }

    // While casting: follow the renderer (state, position) and move on to the next song when it finishes.
    LaunchedEffect(castDevice) {
        val target = castDevice ?: return@LaunchedEffect
        var wasPlaying = false
        while (true) {
            delay(1000)
            val status = DlnaCast.status(target) ?: continue
            when (status.state) {
                "PLAYING" -> {
                    wasPlaying = true
                    MusicCast.playing = true
                }
                "PAUSED_PLAYBACK" -> MusicCast.playing = false
                "STOPPED", "NO_MEDIA_PRESENT" -> if (wasPlaying && !MusicCast.justPushed) {
                    wasPlaying = false
                    MusicCast.playing = false
                    val uri = castUri
                    when {
                        player.repeatMode == Player.REPEAT_MODE_ONE && uri != null ->
                            MusicCast.push(context, target, uri, castTitle)
                        // A one-song queue "loops" to itself: the address does not change, so send it again.
                        player.mediaItemCount == 1 && player.repeatMode == Player.REPEAT_MODE_ALL && uri != null ->
                            MusicCast.push(context, target, uri, castTitle)
                        player.hasNextMediaItem() -> player.seekToNext()
                        else -> position = 0L
                    }
                }
            }
            if ((status.state == "PLAYING" || status.state == "PAUSED_PLAYBACK") && dragFraction == null) {
                position = status.positionMs
            }
        }
    }

    // A different song while casting (next / previous / queue tap): send it to the renderer, keep this phone silent.
    LaunchedEffect(mediaUri, castDevice) {
        val target = castDevice ?: return@LaunchedEffect
        val uri = mediaUri ?: return@LaunchedEffect
        if (MusicCast.lastUri == uri.toString()) return@LaunchedEffect
        player.pause()
        if (!DlnaCast.canCast(uri.toString())) {
            // E.g. a network-share song the renderer cannot reach: bring playback back to the phone.
            Toast.makeText(context, R.string.music_cast_unsupported, Toast.LENGTH_LONG).show()
            MusicCast.stop()
            player.play()
        } else if (!MusicCast.push(context, target, uri, castTitle)) {
            Toast.makeText(context, R.string.cast_failed, Toast.LENGTH_LONG).show()
        }
    }

    val automixLabel = stringResource(R.string.music_automix)
    val offsetLabel = stringResource(R.string.music_lyrics_offset)

    // "Get cover & lyrics": searches the music sources for what this song lacks and keeps it in the app (the file is not
    // touched). Started from the menu, and by itself (Settings → Music playback) for a song that has neither tags nor
    // a cover: [auto] tells the two apart, an automatic one is tried once per song and never shows a toast.
    val fetchMetaLabel = stringResource(R.string.music_fetch_meta)
    val addToPlaylistLabel = stringResource(R.string.playlists_pick_title)
    // The song that is playing as a playlist song: a streamed one by its site and id, a local file by its address.
    val playlistSong: com.rosenii.player.library.FavoriteItem? = if (!musicMode) {
        null
    } else if (remoteSong != null) {
        com.rosenii.player.library.FavoriteItem(
            kind = com.rosenii.player.library.FavoriteKind.NetworkSong,
            name = remoteSong.title,
            target = remoteSong.itemId,
            thumbnailUri = remoteSong.coverUrl,
            siteKey = remoteSong.siteKey,
            artist = remoteSong.artist,
            extra = remoteSong.extra,
        )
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
    val fetchMetaScope = rememberCoroutineScope()
    // Songs being searched right now, and those of them the user asked for from the menu (they get the toasts).
    val fetchingMeta = remember { mutableSetOf<String>() }
    val askedMeta = remember { mutableSetOf<String>() }
    val metaKey: String? = mediaUri?.let { remoteSong?.let(FetchedSongMeta::keyOf) ?: FetchedSongMeta.keyOfLocal(it) }
    val startFetch: (Boolean) -> Unit = startFetch@{ auto ->
        val key = metaKey ?: return@startFetch
        if (key in fetchingMeta) {
            // Already searching by itself: from now on report to the user, who asked for it.
            if (!auto) {
                askedMeta += key
                Toast.makeText(context, R.string.music_fetch_meta_running, Toast.LENGTH_SHORT).show()
            }
            return@startFetch
        }
        val needLyrics = lyricsState !is LyricsState.Ready
        val needCover = trackInfo?.artwork == null
        if (!needLyrics && !needCover) {
            if (!auto) Toast.makeText(context, R.string.music_fetch_meta_have, Toast.LENGTH_SHORT).show()
            return@startFetch
        }
        val songTitle = remoteSong?.title?.takeIf { it.isNotBlank() } ?: musicTitle
        val songArtist = remoteSong?.artist ?: trackInfo?.artist
        val songLength = remoteSong?.durationMs?.takeIf { it > 0L } ?: duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        fetchingMeta += key
        if (!auto) {
            askedMeta += key
            Toast.makeText(context, R.string.music_fetch_meta_running, Toast.LENGTH_SHORT).show()
        }
        fetchMetaScope.launch {
            val outcome = try {
                FetchedSongMeta.fetch(context, key, songTitle, songArtist, songLength, needLyrics, needCover)
            } finally {
                fetchingMeta -= key
            }
            val asked = askedMeta.remove(key)
            if (outcome.reason != FetchedSongMeta.Reason.NoSource) FetchedSongMeta.markTried(context, key)
            val message = when {
                outcome.reason == FetchedSongMeta.Reason.NoSource -> context.getString(R.string.music_fetch_meta_no_source)
                outcome.reason == FetchedSongMeta.Reason.NotFound -> context.getString(R.string.music_fetch_meta_none)
                else -> {
                    val what = when {
                        outcome.lyrics && outcome.cover -> R.string.music_fetch_meta_done_both
                        outcome.lyrics -> R.string.music_fetch_meta_done_lyrics
                        else -> R.string.music_fetch_meta_done_cover
                    }
                    context.getString(what, outcome.matched.orEmpty())
                }
            }
            if (asked) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    val startFetchNow by rememberUpdatedState(startFetch)
    LaunchedEffect(mediaUri, musicMode, lyricsState, trackInfo) {
        val key = metaKey
        if (!musicMode || key == null || trackInfo == null || lyricsState is LyricsState.Loading) return@LaunchedEffect
        if (lyricsState is LyricsState.Ready && trackInfo.artwork != null) return@LaunchedEffect
        if (!settingsPrefs.getBoolean(FetchedSongMeta.PREF_AUTO, true)) return@LaunchedEffect
        if (!FetchedSongMeta.shouldAutoTry(context, key)) return@LaunchedEffect
        // Skipping through songs cancels this before anything is searched.
        delay(1500)
        startFetchNow(true)
    }
    val musicMoreEntries = remember(
        keepScreenOn, sleepEndAt, sleepMinutes, sleepRunningLabel, infoLabel, sleepTitle, sleepOffLabel, sleepMinuteLabels, sleepCustomLabel,
        automixLabel, offsetLabel, keepOnLabel, fetchMetaLabel, addToPlaylistLabel, canAddToPlaylist,
        castDevice, castDevices, castSearching, castLocalNet, castTitleLabel, castThisDeviceLabel, castSearchingLabel,
        castNoneLabel, castRefreshLabel, castPermissionLabel, proUnlocked, bluetoothOutputs, bluetoothActiveId, bluetoothLabel,
    ) {
        fun menuIcon(symbol: top.yukonga.miuix.kmp.symbol.VariableSymbol): @Composable (Modifier) -> Unit = { modifier ->
            Icon(
                imageVector = symbol.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = modifier.size(22.dp),
            )
        }
        val sleepChildren = buildList {
            SleepMinutes.forEachIndexed { i, minutes ->
                add(
                    DropdownItem(
                        text = sleepMinuteLabels[i],
                        selected = sleepEndAt > 0L && sleepMinutes == minutes,
                        onClick = { SleepTimer.start(player, minutes) },
                    ),
                )
            }
            add(
                DropdownItem(
                    text = sleepCustomLabel,
                    selected = sleepEndAt > 0L && sleepMinutes !in SleepMinutes,
                    onClick = { showSleepCustom = true },
                ),
            )
            if (sleepEndAt > 0L) add(DropdownItem(text = sleepOffLabel, onClick = { SleepTimer.cancel() }))
        }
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
        listOf(
            DropdownEntry(
                buildList {
                    add(DropdownItem(text = infoLabel, icon = menuIcon(MiuixIcons.Symbol.Info), onClick = { showInfoDialog = true }))
                    add(DropdownItem(text = fetchMetaLabel, icon = menuIcon(MiuixIcons.Symbol.Search), onClick = { startFetchNow(false) }))
                    // Right under 获取封面和歌词.
                    if (canAddToPlaylist) {
                        add(DropdownItem(text = addToPlaylistLabel, icon = menuIcon(MiuixIcons.Symbol.Add), onClick = { showPlaylistPick = true }))
                    }
                },
            ),
            DropdownEntry(
                listOf(
                    // 音乐流转 is M Pro: locked, the item is a plain row that answers with the Pro toast.
                    if (proUnlocked) {
                        DropdownItem(
                            text = castTitleLabel,
                            summary = castDevice?.name ?: bluetoothOutputs.firstOrNull { it.id == bluetoothActiveId }?.name,
                            icon = menuIcon(MiuixIcons.Symbol.ScreenCasting),
                            children = castChildren,
                        )
                    } else {
                        DropdownItem(
                            text = castTitleLabel,
                            icon = menuIcon(MiuixIcons.Symbol.ScreenCasting),
                            onClick = { context.toastProLocked() },
                        )
                    },
                    DropdownItem(
                        text = sleepTitle,
                        summary = sleepRunningLabel,
                        icon = menuIcon(MiuixIcons.Symbol.Sleep),
                        children = sleepChildren,
                    ),
                    DropdownItem(text = automixLabel, icon = menuIcon(MiuixIcons.Symbol.SoundWave), onClick = { showAutomixDialog = true }),
                    DropdownItem(text = offsetLabel, icon = menuIcon(MiuixIcons.Symbol.Tune), onClick = { showOffsetDialog = true }),
                    DropdownItem(
                        text = keepOnLabel,
                        selected = keepScreenOn,
                        icon = menuIcon(MiuixIcons.Symbol.DisplayBrightness),
                        onClick = { keepScreenOn = !keepScreenOn },
                    ),
                ),
            ),
        )
    }

    // ---- Layout -------------------------------------------------------------------------
    if (modeUnknown) {
        Box(modifier = modifier.fillMaxSize().background(Color.Black))
    } else if (musicMode) {
        // The grey underlay is only for a SurfaceView video; clear it so the music glass never inherits it.
        SideEffect { solidBackdrop = false }
        // Own theme: the music screen follows the app's light / dark mode instead of the forced dark of video.
        val musicController = remember(appDark) {
            ThemeController(if (appDark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
        }
        MiuixTheme(controller = musicController) {
            val musicOn = musicOnColor(appDark)
            val musicPopupVisuals = GlassPopupDefaults.visuals(style = GlassDefaults.style(appDark))
            val queueEntries = remember(showQueue, queueRev) { if (showQueue) readQueue(player) else emptyList() }
            // Back closes the queue view first, then the player.
            BackHandler(enabled = showQueue) { showQueue = false }
            // ShellHost supplies the popup host the glass dialogs (song info, offset, Automix) render into;
            // without a Scaffold above them they were composed but never drawn.
            ShellHost(modifier = modifier.fillMaxSize()) {
              Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                // A music-source song's artist opens that artist's works page; other songs have none.
                val artistName = MusicPluginEngine.firstArtistName(searchSong?.artist ?: trackInfo?.artist)
                val artistClick: (() -> Unit)? =
                    if (pluginSong && searchSong != null && artistName != null && onOpenArtist != null) {
                        val open = onOpenArtist
                        val song = searchSong
                        val action: () -> Unit = { open(song, artistName) }
                        action
                    } else {
                        null
                    }
                MusicPlayerScreen(
                    title = musicTitle,
                    info = trackInfo,
                    lyrics = lyricsState,
                    lyricsOffsetMs = lyricsOffsetMs,
                    effects = musicEffects,
                    isPlaying = if (castDevice != null) MusicCast.playing else isPlaying,
                    loading = castDevice == null && isBuffering && !playbackFailed,
                    castDeviceName = castDevice?.name,
                    positionMs = position,
                    durationMs = duration,
                    knownDuration = knownDuration,
                    dragFraction = dragFraction,
                    onSeekDrag = { onSeekDrag(it) },
                    onSeekFinished = {
                        val fraction = dragFraction
                        onSeekFinished()
                        val target = castDevice
                        if (target != null && fraction != null && knownDuration) {
                            val ms = (fraction * duration).toLong()
                            position = ms
                            castScope.launch { DlnaCast.seek(target, ms) }
                        }
                    },
                    onSeekTo = { targetMs ->
                        touch()
                        if (knownDuration) player.seekTo(targetMs.coerceIn(0L, duration))
                        val target = castDevice
                        if (target != null && knownDuration) {
                            val ms = targetMs.coerceIn(0L, duration)
                            position = ms
                            castScope.launch { DlnaCast.seek(target, ms) }
                        } else {
                            position = player.currentPosition
                        }
                    },
                    onTogglePlay = {
                        if (castDevice != null) {
                            touch()
                            castScope.launch { MusicCast.toggle(context, castUri, castTitle) }
                        } else {
                            togglePlayPause()
                        }
                    },
                    hasNext = hasNext,
                    onPrevious = {
                        touch()
                        player.seekToPrevious()
                        position = player.currentPosition
                    },
                    onNext = {
                        touch()
                        player.seekToNext()
                    },
                    volume = volume,
                    onVolumeChange = {
                        volumeDragging = true
                        volume = it
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (it * maxVolume).roundToInt(), 0)
                    },
                    onVolumeFinished = { volumeDragging = false },
                    queueSize = queueSize,
                    queueMode = showQueue,
                    onQueueClick = { showQueue = !showQueue },
                    queue = queueEntries,
                    queueIndex = queueIndex,
                    onQueueItemClick = { index ->
                        touch()
                        // The song that is already playing just carries on: no jump back to its start.
                        if (index != player.currentMediaItemIndex) player.seekTo(index, 0L)
                        if (!player.isPlaying) player.play()
                    },
                    onQueueMove = { from, to -> player.moveMediaItem(from, to) },
                    onQueueRemove = { indices ->
                        indices.sortedDescending().forEach { if (it in 0 until player.mediaItemCount) player.removeMediaItem(it) }
                    },
                    isFavorite = isFavoriteNow,
                    downloadStatus = if (searchSong != null && mediaUri != null) {
                        SongDownloader.statusOf(mediaUri.toString())
                    } else {
                        null
                    },
                    onDownload = if (searchSong != null && netSong != null && mediaUri != null) {
                        { netSong.download(searchSong, mediaUri.toString()) }
                    } else {
                        null
                    },
                    onToggleFavorite = if (searchSong != null && netSong != null) {
                        {
                            netSong.setFavorite(searchSong, !isFavoriteNow)
                            if (!isFavoriteNow) {
                                Toast.makeText(context, R.string.favorite_added, Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else if (favoriteUri != null && onSetFavorite != null) {
                        {
                            onSetFavorite(favoriteUri, musicTitle, !isFavoriteNow)
                            if (!isFavoriteNow) {
                                Toast.makeText(context, R.string.favorite_added, Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else {
                        null
                    },
                    playMode = playMode,
                    onPlayModeChange = ::applyPlayMode,
                    speedText = speedLabel(speed),
                    onSpeedClick = { showSpeedMenu = !showSpeedMenu },
                    speedButtonModifier = Modifier.glassPopupAnchor(speedAnchor, cornerRadius = ButtonSize / 2, floating = true),
                    speedContentModifier = Modifier.glassPopupAnchorContent(speedAnchor),
                    onMoreClick = { showMoreMenu = !showMoreMenu },
                    quality = musicQuality,
                    // A music-source song always gets the button (it opens the level switcher); others only when HQ / SQ / Hi-Res.
                    qualityAlways = pluginSong,
                    onQualityClick = { showQualityMenu = !showQualityMenu },
                    qualityButtonModifier = Modifier.glassPopupAnchor(qualityAnchor, cornerRadius = QualityCapsuleHeight / 2, floating = true),
                    qualityContentModifier = Modifier.glassPopupAnchorContent(qualityAnchor),
                    sleepTimerVisible = sleepButtonVisible,
                    onSleepTimerClick = { showSleepMenu = !showSleepMenu },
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
                    onClose = onClose,
                )
                if (onAddToPlaylist != null && playlistSong != null) {
                    PlaylistPickSheet(
                        show = showPlaylistPick,
                        onDismiss = { showPlaylistPick = false },
                        backdrop = backdrop,
                        playlists = userPlaylists,
                        holdsSong = { list -> list.songs.any { it.key == playlistSong.key } },
                        onPick = { list ->
                            showPlaylistPick = false
                            onAddToPlaylist(list, playlistSong)
                            Toast.makeText(context, context.getString(R.string.playlists_pick_done, list.name), Toast.LENGTH_SHORT).show()
                        },
                    )
                }
                if (pluginSong && searchSong != null) {
                    MusicCommentsSheet(
                        show = showComments,
                        onDismiss = { showComments = false },
                        backdrop = backdrop,
                        source = commentSource,
                        raw = searchSong.extra,
                    )
                }
                GlassIconDropdownMenu(
                    show = showSpeedMenu,
                    onDismissRequest = { showSpeedMenu = false },
                    anchor = speedAnchor,
                    anchorContent = {
                        Text(
                            text = speedLabel(speed),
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
                    show = showQualityMenu,
                    onDismissRequest = { if (!qualityBusy) showQualityMenu = false },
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
                    show = showSleepMenu,
                    onDismissRequest = { showSleepMenu = false },
                    anchor = sleepAnchor,
                    anchorContent = {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Timer.toImageVector(),
                            contentDescription = null,
                            tint = musicOn,
                            modifier = Modifier.size(SleepTimerIconSize),
                        )
                    },
                    entries = listOf(
                        DropdownEntry(
                            SleepMinutes.mapIndexed { i, minutes ->
                                DropdownItem(
                                    text = sleepMinuteLabels[i],
                                    selected = sleepEndAt > 0L && sleepMinutes == minutes,
                                    onClick = { SleepTimer.start(player, minutes) },
                                )
                            } + DropdownItem(
                                text = sleepCustomLabel,
                                selected = sleepEndAt > 0L && sleepMinutes !in SleepMinutes,
                                onClick = { showSleepCustom = true },
                            ),
                        ),
                        DropdownEntry(listOf(DropdownItem(text = sleepOffLabel, onClick = { SleepTimer.cancel() }))),
                    ),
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
                            imageVector = playMode.icon,
                            contentDescription = null,
                            tint = musicOn,
                            modifier = Modifier.size(SleepTimerIconSize),
                        )
                    },
                    entries = listOf(
                        DropdownEntry(
                            PlayMode.entries.mapIndexed { i, mode ->
                                DropdownItem(
                                    text = playModeLabels[i],
                                    selected = playMode == mode,
                                    onClick = { applyPlayMode(mode) },
                                )
                            },
                        ),
                    ),
                    backdrop = backdrop,
                    visuals = musicPopupVisuals,
                    // Centred on the button, like the quality and timer menus.
                    horizontalAlignment = Alignment.CenterHorizontally,
                    collapseOnSelection = true,
                )
                SleepCustomDialog(
                    show = showSleepCustom,
                    onDismiss = { showSleepCustom = false },
                    backdrop = backdrop,
                    onConfirm = { minutes ->
                        SleepTimer.start(player, minutes)
                        showSleepCustom = false
                    },
                )
                MusicMoreDialogs(
                    player = player,
                    backdrop = backdrop,
                    title = musicTitle,
                    info = trackInfo,
                    mediaUri = mediaUri,
                    duration = duration,
                    playMode = playMode,
                    queueIndex = queueIndex,
                    queueSize = queueSize,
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
                    showAutomix = showAutomixDialog,
                    onDismissAutomix = { showAutomixDialog = false },
                    showOffset = showOffsetDialog,
                    onDismissOffset = { showOffsetDialog = false },
                    offsetMs = lyricsOffsetMs,
                    onOffsetChange = { lyricsOffsetMs = it },
                )
              }
            }
        }
    } else {
        // A SurfaceView is not part of the recorded layer, so glass over it shows nothing behind it: use a solid
        // grey fill for the video controls then.
        val solidButtons = renderMode != RenderMode.Texture && showSurface
        SideEffect { solidBackdrop = solidButtons }
        // A SurfaceView cannot be sampled, so blur/glass has nothing to work with. Passing no backdrop makes the
        // Miuix components (popup menus, dialogs, sliders, panels) fall back to their plain, blur-free style, the
        // same one used on Android versions without blur support; the buttons are already flat grey (solid).
        val uiBackdrop = if (solidButtons) null else backdrop
        // The video scene is laid out exactly as before the Scaffold was introduced: a plain full-window Box.
        // A Scaffold around it changed the video frame and what the glass samples; only the dialogs below sit
        // in a (transparent) ShellHost, because that is all that needs the Scaffold's popup host.
        Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
            // The scene the glass controls sample.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .pointerInput(player) {
                        detectTapGestures(
                            onPress = {
                                // Returns on release or cancel; if a long press boosted the speed, undo it.
                                tryAwaitRelease()
                                boostRestoreSpeed?.let {
                                    player.setPlaybackSpeed(it)
                                    boostRestoreSpeed = null
                                    hudActive = false
                                    hud = null
                                }
                            },
                            onLongPress = { offset ->
                                if (liveNow == null && boostRestoreSpeed == null && player.isPlaying) {
                                    val target = if (offset.x < size.width / 2f) gs.leftSpeed else gs.rightSpeed
                                    boostRestoreSpeed = player.playbackParameters.speed
                                    player.setPlaybackSpeed(target)
                                    if (gs.hapticLongPress) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    hud = GestureHud.Speed(target)
                                    hudActive = true
                                }
                            },
                            onTap = { offset ->
                                val fraction = offset.x / size.width
                                val center = fraction in (1f / 3f)..(2f / 3f)
                                runAction(if (center) gs.tapCenter else gs.tapSides, left = fraction < 0.5f)
                            },
                            onDoubleTap = { offset ->
                                val fraction = offset.x / size.width
                                val center = fraction in (1f / 3f)..(2f / 3f)
                                runAction(if (center) gs.doubleTapCenter else gs.doubleTapSides, left = fraction < 0.5f)
                            },
                        )
                    }
                    // Declared after the tap detector, so it sees the events first and can claim a drag.
                    .pointerInput(player) {
                        var mode = DragMode.Ignored
                        var startX = 0f
                        var startY = 0f
                        var totalX = 0f
                        var totalY = 0f
                        var startPosition = 0L
                        var startLevel = 0f
                        var seekTarget = 0L
                        var lastTickSecond = -1L
                        var switchArmed = false

                        fun reset() {
                            mode = DragMode.Ignored
                            switchArmed = false
                            if (hud is GestureHud.Seek || hud is GestureHud.Switch) hud = null
                            hudActive = false
                        }

                        fun finish() {
                            when (mode) {
                                DragMode.Seek -> {
                                    player.seekTo(seekTarget)
                                    position = seekTarget
                                }
                                DragMode.Switch -> {
                                    val threshold = 72.dp.toPx()
                                    val up = totalY < 0f
                                    val live = liveNow
                                    val hasTarget = if (live != null) live.channels.size > 1 else switchTargetNow(up) != null
                                    if (abs(totalY) >= threshold && hasTarget) {
                                        val dir = if (up) -1f else 1f
                                        playSwitchAnimation(dir, size.height.toFloat()) {
                                            // Swipe up = next (channel), down = previous.
                                            if (live != null) switchChannel(if (up) 1 else -1) else switchByGestureNow(up)
                                        }
                                    } else {
                                        springBackSwitch()
                                    }
                                }
                                else -> Unit
                            }
                            reset()
                        }

                        detectDragGestures(
                            onDragStart = { offset ->
                                totalX = 0f
                                totalY = 0f
                                startX = offset.x
                                startY = offset.y
                                lastTickSecond = -1L
                                switchJob?.cancel()
                                switchY = 0f
                                mode = if (boostRestoreSpeed != null) DragMode.Ignored else DragMode.Undecided
                            },
                            onDragEnd = { finish() },
                            onDragCancel = {
                                if (mode == DragMode.Switch) springBackSwitch()
                                reset()
                            },
                            onDrag = { change, amount ->
                                if (mode == DragMode.Ignored) return@detectDragGestures
                                change.consume()
                                totalX += amount.x
                                totalY += amount.y
                                if (mode == DragMode.Undecided) {
                                    val fraction = startX / size.width
                                    if (abs(totalX) > abs(totalY)) {
                                        val end = player.duration
                                        if (gs.horizontalSeek && liveNow == null && end > 0 && end != C.TIME_UNSET) {
                                            mode = DragMode.Seek
                                            startPosition = player.currentPosition
                                        } else {
                                            mode = DragMode.Ignored
                                        }
                                    } else {
                                        val region = if (gs.centerSwitchMedia || liveNow != null) {
                                            when {
                                                fraction < 1f / 3f -> 0
                                                fraction > 2f / 3f -> 2
                                                else -> 1
                                            }
                                        } else {
                                            if (fraction < 0.5f) 0 else 2
                                        }
                                        // Brightness / volume only respond in the vertical middle of the screen,
                                        // so swipes that start near the top or bottom bar are ignored.
                                        val yFraction = startY / size.height
                                        val inLevelZone = yFraction in LEVEL_ZONE_TOP..LEVEL_ZONE_BOTTOM
                                        when {
                                            region != 1 && !inLevelZone -> mode = DragMode.Ignored
                                            region == 0 && gs.leftBrightness -> {
                                                mode = DragMode.Brightness
                                                startLevel = currentBrightness()
                                            }
                                            region == 2 && gs.rightVolume -> {
                                                mode = DragMode.Volume
                                                startLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                                            }
                                            region == 1 -> mode = DragMode.Switch
                                            else -> mode = DragMode.Ignored
                                        }
                                    }
                                    if (mode == DragMode.Ignored) return@detectDragGestures
                                    hudActive = true
                                }
                                val levelHeight = size.height * when (gs.verticalSensitivity) {
                                    Sensitivity.Low -> 0.9f
                                    Sensitivity.Medium -> 0.6f
                                    Sensitivity.High -> 0.4f
                                }
                                when (mode) {
                                    DragMode.Seek -> {
                                        val end = player.duration
                                        val full = when (gs.horizontalSensitivity) {
                                            Sensitivity.Low -> 60_000L
                                            Sensitivity.Medium -> 120_000L
                                            Sensitivity.High -> 240_000L
                                        }
                                        val delta = (totalX / size.width * minOf(full, end)).toLong()
                                        seekTarget = (startPosition + delta).coerceIn(0L, end)
                                        hud = GestureHud.Seek(seekTarget, seekTarget - startPosition, end)
                                        if (seekTarget / 1000 != lastTickSecond) {
                                            lastTickSecond = seekTarget / 1000
                                            tick(gs.hapticSwipeSeek)
                                        }
                                        touch()
                                    }
                                    DragMode.Switch -> {
                                        val dragUp = totalY < 0f
                                        val live = liveNow
                                        val dragHasTarget = if (live != null) live.channels.size > 1 else switchTargetNow(dragUp) != null
                                        // The page follows the finger; with nothing to switch to it only stretches a little.
                                        val limit = size.height * 0.12f
                                        switchY = if (dragHasTarget) totalY * 0.9f else (totalY * 0.25f).coerceIn(-limit, limit)
                                        if (live == null) {
                                        val up = totalY < 0f
                                        val target = switchTargetNow(up)
                                        val armed = target != null && abs(totalY) >= 72.dp.toPx()
                                        if (armed && !switchArmed) tick(gs.hapticSwipeSeek)
                                        switchArmed = armed
                                        val (place, total) = currentPlaceNow
                                        hud = GestureHud.Switch(
                                            up = up,
                                            title = target?.title,
                                            position = target?.position ?: place,
                                            total = target?.total ?: total,
                                            armed = armed,
                                        )
                                        touch()
                                        }
                                    }
                                    DragMode.Brightness -> {
                                        val level = (startLevel - totalY / levelHeight).coerceIn(MIN_BRIGHTNESS, 1f)
                                        applyBrightness(level)
                                        hud = GestureHud.Brightness(level)
                                    }
                                    DragMode.Volume -> {
                                        val level = (startLevel - totalY / levelHeight).coerceIn(0f, 1f)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (level * maxVolume).roundToInt(), 0)
                                        volume = level
                                        hud = GestureHud.Volume(level)
                                    }
                                    else -> Unit
                                }
                            },
                        )
                    }
                    // Innermost: two-finger gestures (zoom, move, tap-to-reset). Single-finger input is left alone.
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var multiTouch = false
                            var maxPointers = 1
                            var panDistance = 0f
                            var zoomDrift = 0f
                            var lastUptime = down.uptimeMillis
                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.count { it.pressed }
                                lastUptime = event.changes.first().uptimeMillis
                                if (pressed >= 2) {
                                    multiTouch = true
                                    maxPointers = maxOf(maxPointers, pressed)
                                    val zoomChange = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    panDistance += pan.getDistance()
                                    zoomDrift += abs(zoomChange - 1f)
                                    if (gs.pinchZoom) zoom = (zoom * zoomChange).coerceIn(1f, MAX_ZOOM)
                                    if (gs.twoFingerPan) {
                                        panX += pan.x
                                        panY += pan.y
                                    }
                                    if (gs.pinchZoom || gs.twoFingerPan) clampPan(size.width.toFloat(), size.height.toFloat())
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                            val quick = lastUptime - down.uptimeMillis < 400L
                            if (multiTouch && maxPointers == 2 && quick && gs.twoFingerTapReset &&
                                panDistance < viewConfiguration.touchSlop * 2 && zoomDrift < 0.1f
                            ) {
                                zoom = 1f
                                panX = 0f
                                panY = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                // The black must live inside the recorded layer. Outside it the letterbox is transparent
                // to the glass shader, which blends the video edge with "nothing" and produces
                // coloured fringes and smudges next to the video.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = switchY }
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    if (showSurface) {
                        PlayerSurface(
                            player = player,
                            modifier = Modifier
                                .videoFrame(aspectMode, ratio)
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = panX
                                    translationY = panY
                                },
                            surfaceType = if (renderMode == RenderMode.Texture) SURFACE_TYPE_TEXTURE_VIEW else SURFACE_TYPE_SURFACE_VIEW,
                        )
                    } else if (audioOnly) {
                        // Only when the user switched the picture off ("listen only").
                        AudioScene()
                    } else {
                        // No video track yet: the item is still opening (network media), not audio playback.
                        LoadingScene(title = title, failed = playbackFailed, spinner = !isBuffering)
                    }
                }
            }

            if (showSurface) {
                SubtitleOverlay(style = subtitleStyle, lift = subtitleLift)
                if (danmakuSettings.on && danmaku.isNotEmpty()) {
                    DanmakuOverlay(items = danmaku, player = player, settings = danmakuSettings)
                }
            }

            if (!inPip) {
                AnimatedVisibility(
                    visible = barsVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.5f),
                                    0.3f to Color.Transparent,
                                    0.7f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.55f),
                                ),
                            )
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        // Top row
                        Row(
                            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ControlButton(
                                solid = solidButtons,
                                icon = MiuixIcons.Symbol.Back,
                                description = stringResource(R.string.player_back),
                                backdrop = uiBackdrop,
                                onClick = onClose,
                            )
                            Column(
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                val hasPlaylist = playlist != null && playlist.entries.size > 1
                                // Title and icon are one tap target: a tap anywhere on the title opens the playlist too.
                                // The popup still grows out of the icon (it holds the anchor).
                                Row(
                                    modifier = Modifier
                                        .then(
                                            if (hasPlaylist) {
                                                Modifier
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        touch()
                                                        showPlaylist = !showPlaylist
                                                    }
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = title,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (hasPlaylist) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .glassPopupAnchor(playlistAnchor, cornerRadius = 14.dp, floating = true),
                                        ) {
                                            Icon(
                                                imageVector = MiuixIcons.Symbol.ExpandList.toImageVector(),
                                                contentDescription = stringResource(R.string.player_playlist),
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp).glassPopupAnchorContent(playlistAnchor),
                                            )
                                        }
                                    }
                                }
                                val shownTags = videoTags
                                if (hasVideoTrack && !audioOnly && shownTags != null && shownTags.hasBadges) {
                                    VideoBadges(
                                        tags = shownTags,
                                        modifier = Modifier.padding(top = 2.dp),
                                        color = Color.White,
                                    )
                                }
                            }
                            ControlButton(
                                solid = solidButtons,
                                icon = MiuixIcons.Symbol.ScreenCasting,
                                description = castLabel,
                                backdrop = uiBackdrop,
                                onClick = {
                                    touch()
                                    showCastSheet = true
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            // "Listen only" only makes sense while a video track exists; audio files
                            // have nothing to disable.
                            if (hasVideoTrack) {
                                ControlButton(
                                solid = solidButtons,
                                    icon = MiuixIcons.Symbol.Earphones,
                                    description = stringResource(R.string.player_audio_only),
                                    backdrop = uiBackdrop,
                                    tint = if (audioOnly) MiuixTheme.colorScheme.primary else Color.White,
                                    onClick = {
                                        touch()
                                        // Turning listen-only on is Pro; turning it back off is always allowed.
                                        if (!audioOnly && !proUnlocked) {
                                            context.toastProLocked()
                                            return@ControlButton
                                        }
                                        player.trackSelectionParameters = player.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !audioOnly)
                                            .build()
                                    },
                                )
                            }
                            if (isLive) {
                                Spacer(Modifier.width(8.dp))
                                ControlButton(
                                    solid = solidButtons,
                                    icon = MiuixIcons.Symbol.Playlist,
                                    description = stringResource(R.string.live_channels),
                                    backdrop = uiBackdrop,
                                    onClick = {
                                        touch()
                                        showChannels = true
                                    },
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            ControlButton(
                                solid = solidButtons,
                                icon = MiuixIcons.Symbol.More,
                                description = stringResource(R.string.player_more),
                                backdrop = uiBackdrop,
                                modifier = Modifier.glassPopupAnchor(moreAnchor, cornerRadius = ButtonSize / 2, floating = true),
                                iconModifier = Modifier.glassPopupAnchorContent(moreAnchor),
                                onClick = {
                                    touch()
                                    showMoreMenu = !showMoreMenu
                                },
                            )
                        }

                        // Centre transport row
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                        ) {
                            if (isLive) Spacer(Modifier.size(SeekButtonSize)) else if (playlistNav) PlayerIconButton(
                                solid = solidButtons,
                                onClick = { switchPlaylist(-1) },
                                backdrop = uiBackdrop,
                                size = SeekButtonSize,
                                style = style,
                                shadow = GlassShadows.Float,
                            ) {
                                Icon(
                                    // Same glyph as the music player: the "next" symbol, mirrored.
                                    imageVector = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(weight = SymbolWeights.Demibold),
                                    contentDescription = stringResource(R.string.music_previous),
                                    tint = Color.White.copy(alpha = if (playlistHasPrev) 1f else 0.35f),
                                    modifier = Modifier.size(PlaylistSkipIconSize).graphicsLayer(scaleX = -1f),
                                )
                            } else PlayerIconButton(
                                solid = solidButtons,
                                onClick = {
                                    touch()
                                    seekBy(-SEEK_STEP_MS)
                                },
                                backdrop = uiBackdrop,
                                size = SeekButtonSize,
                                style = style,
                                shadow = GlassShadows.Float,
                            ) { SeekIcon(forward = false, description = stringResource(R.string.player_seek_back)) }
                            if (isBuffering && !playbackFailed) {
                                // Same slot and size as the play button, so nothing jumps when buffering ends.
                                Box(modifier = Modifier.size(PlayButtonSize), contentAlignment = Alignment.Center) {
                                    InfiniteProgressIndicator(
                                        color = Color.White,
                                        size = 40.dp,
                                        strokeWidth = 3.dp,
                                        orbitingDotSize = 4.dp,
                                    )
                                }
                            } else {
                                PlayerIconButton(
                                    solid = solidButtons,
                                    onClick = { togglePlayPause() },
                                    backdrop = uiBackdrop,
                                    size = PlayButtonSize,
                                    style = style,
                                    shadow = GlassShadows.Float,
                                ) {
                                    Icon(
                                        imageVector = (if (isPlaying) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play).toImageVector(),
                                        contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                                        tint = Color.White,
                                        modifier = Modifier.size(PlayIconSize),
                                    )
                                }
                            }
                            if (isLive) Spacer(Modifier.size(SeekButtonSize)) else if (playlistNav) PlayerIconButton(
                                solid = solidButtons,
                                onClick = { switchPlaylist(1) },
                                backdrop = uiBackdrop,
                                size = SeekButtonSize,
                                style = style,
                                shadow = GlassShadows.Float,
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(weight = SymbolWeights.Demibold),
                                    contentDescription = stringResource(R.string.music_next),
                                    tint = Color.White.copy(alpha = if (playlistHasNext) 1f else 0.35f),
                                    modifier = Modifier.size(PlaylistSkipIconSize),
                                )
                            } else PlayerIconButton(
                                solid = solidButtons,
                                onClick = {
                                    touch()
                                    seekBy(SEEK_STEP_MS)
                                },
                                backdrop = uiBackdrop,
                                size = SeekButtonSize,
                                style = style,
                                shadow = GlassShadows.Float,
                            ) { SeekIcon(forward = true, description = stringResource(R.string.player_seek_forward)) }
                        }

                        // Bottom: progress + buttons
                        Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                            if (previewTimeMs != null && m3.dragPreview != DragPreview.Off) {
                                ScrubPreviewBubble(
                                    timeMs = previewTimeMs,
                                    thumbnail = if (m3.dragPreview == DragPreview.Thumbnail) thumbnail else null,
                                    aspect = ratio,
                                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
                                )
                            }
                            if (isLive) {
                                LiveBadgeRow(
                                    group = live?.channel?.group.orEmpty(),
                                    sourceIndex = live?.sourceIndex ?: 0,
                                    sourceCount = live?.channel?.urls?.size ?: 0,
                                )
                            }
                            if (!isLive) Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val shownPosition = dragFraction?.let { (it * duration).toLong() } ?: position
                                Text(text = formatTime(shownPosition), color = Color.White, fontSize = 12.sp)
                                GlassSlider(
                                    fraction = dragFraction ?: if (knownDuration) position.toFloat() / duration else 0f,
                                    bufferedFraction = if (knownDuration && isStream) bufferedPosition.toFloat() / duration else 0f,
                                    enabled = knownDuration,
                                    backdrop = uiBackdrop,
                                    style = style,
                                    onFractionChange = { onSeekDrag(it) },
                                    onFractionChangeFinished = { onSeekFinished() },
                                    thickness = 8.dp,
                                    draggingThickness = 14.dp,
                                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                                )
                                Text(
                                    text = if (knownDuration) formatTime(duration) else "--:--",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ControlButton(
                                solid = solidButtons,
                                    icon = if (volume <= 0f) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp,
                                    description = stringResource(R.string.player_volume),
                                    backdrop = uiBackdrop,
                                    onClick = {
                                        touch()
                                        volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                                        showVolume = !showVolume
                                    },
                                )
                                if (shareUrl != null && !musicMode) {
                                    Spacer(Modifier.width(8.dp))
                                    PlayerIconButton(
                                        solid = solidButtons,
                                        onClick = {
                                            touch()
                                            showShareMenu = !showShareMenu
                                        },
                                        backdrop = uiBackdrop,
                                        size = ButtonSize,
                                        style = style,
                                        shadow = GlassShadows.Float,
                                        modifier = Modifier.glassPopupAnchor(shareAnchor, cornerRadius = ButtonSize / 2, floating = true),
                                    ) {
                                        ShareButtonFace(shareTask, Modifier.glassPopupAnchorContent(shareAnchor))
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                if (!isLive) PlayerIconButton(
                                solid = solidButtons,
                                    onClick = {
                                        touch()
                                        showSpeedMenu = !showSpeedMenu
                                    },
                                    backdrop = uiBackdrop,
                                    size = ButtonSize,
                                    style = style,
                                    shadow = GlassShadows.Float,
                                    modifier = Modifier.glassPopupAnchor(speedAnchor, cornerRadius = ButtonSize / 2, floating = true),
                                ) {
                                    Text(
                                        text = speedLabel(speed),
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.glassPopupAnchorContent(speedAnchor),
                                    )
                                }
                                if (pipSupported && showSurface) {
                                    Spacer(Modifier.width(8.dp))
                                    ControlButton(
                                solid = solidButtons,
                                        icon = MiuixIcons.Symbol.SmallWindow,
                                        description = stringResource(R.string.player_pip),
                                        backdrop = uiBackdrop,
                                        onClick = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                activity?.enterPictureInPictureMode(pipParams(ratio, autoEnter = false))
                                            }
                                        },
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                PlayerIconButton(
                                solid = solidButtons,
                                    onClick = {
                                        touch()
                                        activity?.requestedOrientation = if (isLandscape) {
                                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                        } else {
                                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                        }
                                    },
                                    backdrop = uiBackdrop,
                                    size = ButtonSize,
                                    style = style,
                                    shadow = GlassShadows.Float,
                                ) {
                                    if (isLandscape) {
                                        ExitFullScreenIcon(description = stringResource(R.string.player_exit_fullscreen))
                                    } else {
                                        Icon(
                                            imageVector = MiuixIcons.Symbol.FullScreen.toImageVector(),
                                            contentDescription = stringResource(R.string.player_rotate),
                                            tint = Color.White,
                                            modifier = Modifier.size(ButtonIconSize),
                                        )
                                    }
                                }
                            }
                        }

                        // Volume panel above the volume button
                        AnimatedVisibility(
                            visible = showVolume,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.BottomStart).padding(bottom = SliderRowHeight + ButtonSize + 4.dp),
                        ) {
                            val panelShape = remember { GlassShape(ButtonSize / 2) }
                            Row(
                                modifier = Modifier
                                    .width(200.dp)
                                    .height(ButtonSize)
                                    .glassPanel(
                                        backdrop = uiBackdrop,
                                        shape = panelShape,
                                        style = style,
                                        shadow = GlassShadows.Float,
                                        fallback = Modifier.background(Color.White.copy(alpha = 0.16f), panelShape),
                                    )
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = (if (volume <= 0f) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp).toImageVector(),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(ButtonIconSize),
                                )
                                GlassSlider(
                                    fraction = volume,
                                    backdrop = uiBackdrop,
                                    style = style,
                                    onFractionChange = {
                                        volume = it
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (it * maxVolume).roundToInt(), 0)
                                    },
                                    onFractionChangeFinished = {},
                                    thickness = 6.dp,
                                    draggingThickness = 12.dp,
                                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                                )
                            }
                        }
                    }
                }

                hud?.let { current ->
                    GestureHudPill(
                        hud = current,
                        backdrop = uiBackdrop,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(top = 72.dp),
                    )
                }

                if (showChannels && live != null) {
                    LiveChannelPanel(
                        session = live,
                        onSelect = { index ->
                            touch()
                            switchNow(index, 0)
                            showChannels = false
                        },
                        onNextSource = {
                            val count = live.channel?.urls?.size ?: 0
                            if (count > 1) switchNow(live.index, (live.sourceIndex + 1) % count)
                        },
                        onDismiss = { showChannels = false },
                    )
                }

                GlassIconDropdownMenu(
                    show = showShareMenu,
                    onDismissRequest = { showShareMenu = false },
                    anchor = shareAnchor,
                    anchorContent = { ShareButtonFace(shareTask, Modifier) },
                    entries = shareEntries,
                    backdrop = uiBackdrop,
                    visuals = popupVisuals,
                    collapseOnSelection = true,
                )
                GlassIconDropdownMenu(
                    show = showSpeedMenu,
                    onDismissRequest = { showSpeedMenu = false },
                    anchor = speedAnchor,
                    anchorContent = {
                        Text(
                            text = speedLabel(speed),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    },
                    entries = speedEntries,
                    backdrop = uiBackdrop,
                    visuals = popupVisuals,
                    collapseOnSelection = true,
                )
                GlassIconDropdownMenu(
                    show = showPlaylist && playlist != null,
                    onDismissRequest = { showPlaylist = false },
                    anchor = playlistAnchor,
                    anchorContent = {
                        Icon(
                            imageVector = MiuixIcons.Symbol.ExpandList.toImageVector(),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    entries = playlistEntries,
                    backdrop = uiBackdrop,
                    visuals = popupVisuals,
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
                            tint = Color.White,
                            modifier = Modifier.size(ButtonIconSize),
                        )
                    },
                    entries = moreEntries,
                    backdrop = uiBackdrop,
                    visuals = popupVisuals,
                    collapseOnSelection = false,
                )
                // Transparent: it only provides the popup host the glass dialogs render into.
                // Only composed while a dialog is up (plus a short grace period for its exit animation): the
                // Scaffold covers the whole screen and would otherwise swallow every touch meant for the player.
                val anyDialog = showAudioTrackDialog || showChannelDialog || showAudioDelayDialog ||
                    showSubtitleStyleDialog || showDanmakuDialog || showPrimaryTrackDialog || showSecondaryTrackDialog || showColorDialog || showCastSheet
                var dialogHostAlive by remember { mutableStateOf(false) }
                LaunchedEffect(anyDialog) {
                    if (anyDialog) {
                        dialogHostAlive = true
                    } else {
                        kotlinx.coroutines.delay(500)
                        dialogHostAlive = false
                    }
                }
                if (anyDialog || dialogHostAlive) ShellHost(modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent) {
                    ChoiceDialog(
                        show = showAudioTrackDialog,
                        onDismiss = { showAudioTrackDialog = false },
                        backdrop = uiBackdrop,
                        title = stringResource(R.string.audio_track),
                        options = audioTracks.mapIndexed { n, option -> option.label(trackFallback, n + 1) },
                        selectedIndex = audioTracks.indexOfFirst { it.selected },
                        onSelect = { i ->
                            audioTracks.getOrNull(i)?.let { option ->
                                player.trackSelectionParameters = player.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.index))
                                    .build()
                            }
                            showAudioTrackDialog = false
                        },
                    )
                    ChoiceDialog(
                        show = showChannelDialog,
                        onDismiss = { showChannelDialog = false },
                        backdrop = uiBackdrop,
                        title = stringResource(R.string.audio_channels),
                        options = channelNames,
                        selectedIndex = channelMode,
                        onSelect = { mode ->
                            channelMode = mode
                            settingsPrefs.edit().putInt(PREF_CHANNEL_MODE, mode).apply()
                            showChannelDialog = false
                        },
                    )
                    OffsetAdjustDialog(
                        show = showAudioDelayDialog,
                        onDismiss = { showAudioDelayDialog = false },
                        backdrop = uiBackdrop,
                        title = stringResource(R.string.audio_delay),
                        offsetMs = audioDelayMs,
                        onOffsetChange = { audioDelayMs = it },
                        steps = listOf(-100L, -50L, 50L, 100L),
                        valueText = { "%+d ms".format(it) },
                        stepText = { "%+d".format(it) },
                    )
                    SubtitleStyleDialog(
                        show = showSubtitleStyleDialog,
                        onDismiss = { showSubtitleStyleDialog = false },
                        backdrop = uiBackdrop,
                        style = subtitleStyle,
                        onStyleChange = { updateSubtitleStyle(it) },
                    )
                    DanmakuSettingsDialog(
                        show = showDanmakuDialog,
                        onDismiss = { showDanmakuDialog = false },
                        backdrop = uiBackdrop,
                        settings = danmakuSettings,
                        onChange = { updateDanmakuSettings(it) },
                    )
                    ChoiceDialog(
                        show = showPrimaryTrackDialog,
                        onDismiss = { showPrimaryTrackDialog = false },
                        backdrop = uiBackdrop,
                        title = stringResource(R.string.subtitle_primary_track),
                        options = textTracks.mapIndexed { n, option -> option.label(subFallback, n + 1) },
                        selectedIndex = primaryTrack,
                        onSelect = { i ->
                            // One track cannot be both: the old primary becomes the secondary.
                            if (i == secondaryTrack) secondaryTrack = primaryTrack
                            primaryTrack = i
                            showPrimaryTrackDialog = false
                        },
                    )
                    ChoiceDialog(
                        show = showSecondaryTrackDialog,
                        onDismiss = { showSecondaryTrackDialog = false },
                        backdrop = uiBackdrop,
                        title = stringResource(R.string.subtitle_secondary_track),
                        options = textTracks.mapIndexed { n, option -> option.label(subFallback, n + 1) },
                        selectedIndex = secondaryTrack,
                        onSelect = { i ->
                            if (i == primaryTrack) primaryTrack = secondaryTrack
                            secondaryTrack = i
                            showSecondaryTrackDialog = false
                        },
                    )
                    CastSheet(
                        show = showCastSheet,
                        onDismiss = { showCastSheet = false },
                        backdrop = uiBackdrop,
                        player = player,
                        uri = mediaUri,
                        title = title,
                    )
                    ColorEqualizerDialog(
                        show = showColorDialog,
                        onDismiss = { showColorDialog = false },
                        backdrop = uiBackdrop,
                        color = videoColor,
                        onColorChange = { videoColor = it },
                        onCommit = {
                            videoColor.save(settingsPrefs)
                            player.applyVideoColor()
                        },
                    )
                }
            }
        }
    }
}

/** Glass pill shown at the top while a gesture is in progress (same material as the volume panel). */
/** Replaces the progress bar of a live channel: a red dot and "直播", the channel's group and the source in use. */
@Composable
private fun LiveBadgeRow(group: String, sourceIndex: Int, sourceCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
        Text(
            text = stringResource(R.string.live_badge),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 6.dp),
        )
        val detail = buildList {
            if (group.isNotBlank()) add(group)
            if (sourceCount > 1) add(stringResource(R.string.live_source, sourceIndex + 1, sourceCount))
        }.joinToString(" · ")
        if (detail.isNotEmpty()) {
            Text(
                text = detail,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

@Composable
private fun GestureHudPill(
    hud: GestureHud,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    modifier: Modifier = Modifier,
) {
    val style = GlassDefaults.style(true)
    val shape = remember { GlassShape(ButtonSize / 2) }
    Row(
        modifier = modifier
            .height(ButtonSize)
            .glassPanel(
                backdrop = backdrop,
                shape = shape,
                style = style,
                shadow = GlassShadows.Float,
                fallback = Modifier.background(Color.White.copy(alpha = 0.16f), shape),
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (hud) {
            is GestureHud.Brightness -> {
                BrightnessIcon()
                Spacer(Modifier.width(10.dp))
                LevelBar(hud.fraction)
                Spacer(Modifier.width(10.dp))
                Text(text = "${(hud.fraction * 100).roundToInt()}%", color = Color.White, fontSize = 14.sp)
            }
            is GestureHud.Volume -> {
                Icon(
                    imageVector = (if (hud.fraction <= 0f) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp).toImageVector(),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(ButtonIconSize),
                )
                Spacer(Modifier.width(10.dp))
                LevelBar(hud.fraction)
                Spacer(Modifier.width(10.dp))
                Text(text = "${(hud.fraction * 100).roundToInt()}%", color = Color.White, fontSize = 14.sp)
            }
            is GestureHud.Seek -> {
                val sign = if (hud.deltaMs >= 0) "+" else "-"
                val deltaSeconds = abs(hud.deltaMs) / 1000
                Text(
                    text = "${formatTime(hud.targetMs)} / ${formatTime(hud.durationMs)}  ($sign${deltaSeconds}s)",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            is GestureHud.Switch -> Text(
                text = (if (hud.up) "\u25B2 " else "\u25BC ") + (hud.title?.takeIf { it.isNotBlank() }?.let { "$it  " }.orEmpty()) +
                    "${hud.position} / ${hud.total}",
                color = Color.White.copy(alpha = if (hud.armed) 1f else 0.6f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
            is GestureHud.Speed -> Text(
                text = "${speedLabel(hud.speed)}  \u25B6\u25B6",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun LevelBar(fraction: Float) {
    Box(
        modifier = Modifier
            .width(96.dp)
            .height(4.dp)
            .background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(2.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(Color.White, RoundedCornerShape(2.dp)),
        )
    }
}

/** A sun: filled disc with eight rays (Miuix has no brightness symbol). */
@Composable
private fun BrightnessIcon() {
    Canvas(modifier = Modifier.size(ButtonIconSize)) {
        val u = size.width / 24f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(Color.White, radius = 4.5f * u, center = c)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val dx = Math.cos(a).toFloat()
            val dy = Math.sin(a).toFloat()
            drawLine(
                color = Color.White,
                start = Offset(c.x + dx * 7.5f * u, c.y + dy * 7.5f * u),
                end = Offset(c.x + dx * 10f * u, c.y + dy * 10f * u),
                strokeWidth = 2f * u,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** The flat grey the video controls use instead of glass while a SurfaceView is the video renderer. */
private val SolidButtonColor = Color(0xFF3A3A3C)

/** A glass icon button, or (with [solid]) the same button in Miuix's blur-free fallback style. */
@Composable
internal fun PlayerIconButton(
    solid: Boolean,
    onClick: () -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    size: androidx.compose.ui.unit.Dp,
    style: top.yukonga.miuix.kmp.material.GlassStyle,
    modifier: Modifier = Modifier,
    material: top.yukonga.miuix.kmp.material.GlassMaterial? = null,
    shadow: top.yukonga.miuix.kmp.material.GlassShadow? = GlassShadows.Float,
    content: @Composable () -> Unit,
) {
    // With [solid] (SurfaceView renderer) there is nothing to sample, so the button uses Miuix's own blur-free
    // fallback (no backdrop): the same look as the popup menus, dialogs and sliders in that mode.
    GlassIconButton(
        onClick = onClick,
        backdrop = if (solid) null else backdrop,
        size = size,
        style = style,
        material = material,
        shadow = shadow,
        modifier = modifier,
        content = content,
    )
}

/** A round glass button holding one Miuix symbol. */
@Composable
internal fun ControlButton(
    icon: top.yukonga.miuix.kmp.symbol.VariableSymbol,
    description: String,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    tint: Color = Color.White,
    style: top.yukonga.miuix.kmp.material.GlassStyle = GlassDefaults.style(true),
    material: top.yukonga.miuix.kmp.material.GlassMaterial? = null,
    solid: Boolean = false,
) {
    PlayerIconButton(
        solid = solid,
        onClick = onClick,
        backdrop = backdrop,
        size = ButtonSize,
        style = style,
        material = material,
        shadow = GlassShadows.Float,
        modifier = modifier,
    ) {
        // Size first, anchor-content marker last (the order Miuix documents).
        Icon(
            imageVector = icon.toImageVector(),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(ButtonIconSize).then(iconModifier),
        )
    }
}

/** "Exit full screen": four corner brackets pointing inwards (Miuix has no such symbol). */
@Composable
private fun ExitFullScreenIcon(description: String) {
    Canvas(
        modifier = Modifier
            .size(ButtonIconSize)
            .semantics { contentDescription = description },
    ) {
        val u = size.width / 24f
        val stroke = Stroke(width = 2.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun corner(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val path = Path().apply {
                moveTo(x1 * u, y1 * u)
                lineTo(x2 * u, y2 * u)
                lineTo(x3 * u, y3 * u)
            }
            drawPath(path, Color.White, style = stroke)
        }
        corner(3f, 9f, 9f, 9f, 9f, 3f)
        corner(15f, 3f, 15f, 9f, 21f, 9f)
        corner(3f, 15f, 9f, 15f, 9f, 21f)
        corner(15f, 21f, 15f, 15f, 21f, 15f)
    }
}

/** Replay-style "10" icon: an open circular arrow with an arrowhead, mirrored for backwards. */
@Composable
internal fun SeekIcon(forward: Boolean, description: String) {
    Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = if (forward) 1f else -1f }) {
            val strokeWidth = 2.dp.toPx()
            val inset = strokeWidth + 1.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                color = Color.White,
                startAngle = -60f,
                sweepAngle = 300f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            // Arrowhead at the arc end (angle -120°), pointing along the clockwise tangent.
            val radius = arcSize.width / 2
            val center = Offset(size.width / 2, size.height / 2)
            val tip = Offset(center.x - radius * 0.5f, center.y - radius * 0.866f)
            val dir = Offset(0.866f, -0.5f)
            val normal = Offset(0.5f, 0.866f)
            val head = 4.dp.toPx()
            val path = Path().apply {
                moveTo(tip.x + dir.x * head, tip.y + dir.y * head)
                lineTo(tip.x + normal.x * head * 0.9f, tip.y + normal.y * head * 0.9f)
                lineTo(tip.x - normal.x * head * 0.9f, tip.y - normal.y * head * 0.9f)
                close()
            }
            drawPath(path, Color.White, style = Fill)
        }
        Text(text = "10", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Shown while an item is opening and no picture is available yet (slow network sources, a VOD line being
 * resolved). Replaces the "listening" backdrop, which is only right when the user turned the video off.
 * Like [AudioScene] it keeps clear of the top bar and the centre transport row.
 */
@Composable
private fun LoadingScene(title: String, failed: Boolean, spinner: Boolean = true) {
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
private fun AudioScene() {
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

private fun speedLabel(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"

internal fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@RequiresApi(Build.VERSION_CODES.O)
private fun pipParams(ratio: Float, autoEnter: Boolean): PictureInPictureParams {
    // PiP only accepts aspect ratios between roughly 1:2.39 and 2.39:1.
    val clamped = ratio.coerceIn(0.5f, 2.39f)
    val builder = PictureInPictureParams.Builder().setAspectRatio(Rational((clamped * 1000).roundToInt(), 1000))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setAutoEnterEnabled(autoEnter)
    return builder.build()
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private val SleepMinutes = listOf(15, 30, 45, 60, 90)

private const val PREF_SKIP_INTRO_OUTRO = "skip_intro_outro"
private const val PREF_VIDEO_PLAY_MODE = "video_play_mode"

/** What happens when a video ends. The list modes use the playlist (the folder's / season's videos). */
private enum class VideoPlayMode { RepeatOne, RepeatAll, Shuffle, Stop }
/** Shorter videos (clips, music videos) are never trimmed. */
private const val SKIP_MIN_DURATION_MS = 10 * 60_000L

/** Glass dialog with one slider per colour channel; the picture updates when a slider is released. */
@Composable
private fun ColorEqualizerDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    color: VideoColor,
    onColorChange: (VideoColor) -> Unit,
    onCommit: () -> Unit,
) {
    val style = GlassDefaults.style(true)
    GlassDialog(show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = stringResource(R.string.player_color_equalizer)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            @Composable
            fun Channel(label: String, value: Float, set: (Float) -> Unit) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = label, color = MiuixTheme.colorScheme.onSurface, fontSize = 15.sp, modifier = Modifier.width(56.dp))
                    GlassSlider(
                        fraction = (value + 1f) / 2f,
                        onFractionChange = { f -> set(((f * 2f - 1f) * 100f).roundToInt() / 100f) },
                        onFractionChangeFinished = onCommit,
                        backdrop = null,
                        style = style,
                        modifier = Modifier.weight(1f),
                        playedColor = MiuixTheme.colorScheme.primary,
                        fallbackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                    )
                    Text(
                        text = "%+d".format((value * 100).roundToInt()),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(44.dp),
                    )
                    SliderResetButton(
                        onClick = {
                            set(0f)
                            onCommit()
                        },
                        enabled = value != 0f,
                    )
                }
            }
            Channel(stringResource(R.string.color_brightness), color.brightness) { onColorChange(color.copy(brightness = it)) }
            Channel(stringResource(R.string.color_contrast), color.contrast) { onColorChange(color.copy(contrast = it)) }
            Channel(stringResource(R.string.color_saturation), color.saturation) { onColorChange(color.copy(saturation = it)) }
            Channel(stringResource(R.string.color_red), color.red) { onColorChange(color.copy(red = it)) }
            Channel(stringResource(R.string.color_green), color.green) { onColorChange(color.copy(green = it)) }
            Channel(stringResource(R.string.color_blue), color.blue) { onColorChange(color.copy(blue = it)) }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(
                    onClick = {
                        onColorChange(VideoColor())
                        onCommit()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(text = stringResource(R.string.music_reset)) }
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.action_done))
                }
            }
        }
    }
}

/** The three dialogs behind the music "more" menu: song info, Automix overview and the lyrics offset. */
@Composable
private fun MusicMoreDialogs(
    player: Player,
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
    showAutomix: Boolean,
    onDismissAutomix: () -> Unit,
    showOffset: Boolean,
    onDismissOffset: () -> Unit,
    offsetMs: Long,
    onOffsetChange: (Long) -> Unit,
) {
    @Composable
    fun Row2(label: String, value: String) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Text(text = label, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 13.sp)
            Text(text = value, color = MiuixTheme.colorScheme.onSurface, fontSize = 15.sp)
        }
    }

    // A row whose value opens a page: each artist name of the text is its own link ("A、B" has two).
    @Composable
    fun LinkRow2(label: String, names: List<String>, onOpen: (String) -> Unit) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Text(text = label, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 13.sp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                names.forEachIndexed { i, name ->
                    if (i > 0) Text(text = "、", color = MiuixTheme.colorScheme.onSurface, fontSize = 15.sp)
                    Text(
                        text = name,
                        color = MiuixTheme.colorScheme.primary,
                        fontSize = 15.sp,
                        modifier = Modifier.clickable { onOpen(name) },
                    )
                }
            }
        }
    }

    // Everything beyond title / duration / source is shown only when the file's tags (or the player's own
    // parsed metadata, which also covers streams) actually carry it.
    if (showInfo) {
        val meta = player.mediaMetadata
        fun clean(v: CharSequence?) = v?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        fun ymd(y: Int?, m: Int?, d: Int?): String? = y?.takeIf { it > 0 }?.let { year ->
            buildString {
                append(year)
                if (m != null && m in 1..12) {
                    append('-').append("%02d".format(m))
                    if (d != null && d in 1..31) append('-').append("%02d".format(d))
                }
            }
        }
        val artist = info?.artist ?: clean(meta.artist)
        val album = info?.album ?: clean(meta.albumTitle) ?: songAlbum
        val albumArtist = (info?.albumArtist ?: clean(meta.albumArtist))?.takeIf { it != artist }
        val released = formatReleaseDate(info?.date)
            ?: ymd(meta.releaseYear, meta.releaseMonth, meta.releaseDay)
            ?: ymd(meta.recordingYear, meta.recordingMonth, meta.recordingDay)
        val lyricist = info?.lyricist ?: clean(meta.writer)
        val composer = info?.composer ?: clean(meta.composer)
        val genre = info?.genre ?: clean(meta.genre)
        // Size, bit depth, quality and bitrate: the player's own audio track format first (it also covers streams),
        // the local file's header and size for whatever it does not say.
        val infoContext = LocalContext.current
        val playerFacts = remember(mediaUri) {
            val group = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            val index = group?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) } }
            if (group != null && index != null) {
                val f = group.getTrackFormat(index)
                AudioFacts(
                    mime = f.sampleMimeType.orEmpty(),
                    sampleRate = f.sampleRate.coerceAtLeast(0),
                    channels = f.channelCount.coerceAtLeast(0),
                    bitrate = maxOf(f.averageBitrate, f.bitrate, 0),
                    bitDepth = when (f.pcmEncoding) {
                        C.ENCODING_PCM_8BIT -> 8
                        C.ENCODING_PCM_16BIT -> 16
                        C.ENCODING_PCM_24BIT -> 24
                        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
                        else -> 0
                    },
                )
            } else {
                null
            }
        }
        val audioDetails by produceState<AudioDetails?>(null, mediaUri, duration) {
            value = mediaUri?.let { AudioQualityStore.details(infoContext, it, duration, playerFacts) }
        }
        GlassBottomSheet(
            show = showInfo,
            onDismissRequest = onDismissInfo,
            backdrop = backdrop,
            title = stringResource(R.string.music_info),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row2(stringResource(R.string.music_info_title), title)
                artist?.let { text ->
                    val names = MusicPluginEngine.artistNamesOf(songArtist ?: text)
                    if (onArtistOpen != null && names.isNotEmpty()) {
                        LinkRow2(stringResource(R.string.music_info_artist), names, onArtistOpen)
                    } else {
                        Row2(stringResource(R.string.music_info_artist), text)
                    }
                }
                album?.let { text ->
                    if (onAlbumOpen != null) {
                        LinkRow2(stringResource(R.string.music_info_album), listOf(text), onAlbumOpen)
                    } else {
                        Row2(stringResource(R.string.music_info_album), text)
                    }
                }
                albumArtist?.let { Row2(stringResource(R.string.music_info_album_artist), it) }
                released?.let { Row2(stringResource(R.string.music_info_release_date), it) }
                lyricist?.let { Row2(stringResource(R.string.music_info_lyricist), it) }
                composer?.let { Row2(stringResource(R.string.music_info_composer), it) }
                genre?.let { Row2(stringResource(R.string.music_info_genre), it) }
                if (duration > 0L) Row2(stringResource(R.string.music_info_duration), formatTime(duration))
                audioDetails?.let { d ->
                    if (d.sizeBytes > 0L) {
                        Row2(
                            stringResource(R.string.music_info_size),
                            android.text.format.Formatter.formatFileSize(infoContext, d.sizeBytes),
                        )
                    }
                    if (d.bitDepth > 0) Row2(stringResource(R.string.music_info_bit_depth), "${d.bitDepth} bit")
                    d.quality?.let { q ->
                        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                            Text(
                                text = stringResource(R.string.music_info_quality),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 13.sp,
                            )
                            Text(text = q.label, color = q.color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (d.bitrateKbps > 0) Row2(stringResource(R.string.music_info_bitrate), "${d.bitrateKbps} kbps")
                }
                mediaUri?.let { Row2(stringResource(R.string.music_info_source), Uri.decode(it.toString())) }
            }
        }
    }

    GlassDialog(show = showAutomix, onDismissRequest = onDismissAutomix, backdrop = backdrop, title = stringResource(R.string.music_automix)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val nextTitle = if (player.hasNextMediaItem()) {
                val next = player.getMediaItemAt(player.nextMediaItemIndex).mediaMetadata
                next.title?.toString().orEmpty()
            } else {
                stringResource(R.string.music_automix_none)
            }
            Row2(stringResource(R.string.music_automix_current), title)
            Row2(stringResource(R.string.music_automix_next), nextTitle)
            Row2(stringResource(R.string.music_automix_queue), "${queueIndex + 1} / $queueSize")
            Row2(
                stringResource(R.string.music_automix_mode),
                stringResource(playMode.labelRes),
            )
            GlassDialogButton(onClick = onDismissAutomix, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(text = stringResource(R.string.action_done))
            }
        }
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

/** What the track menu needs about one selectable audio track. */
private class AudioTrackOption(val group: Tracks.Group, val index: Int, val selected: Boolean) {
    fun label(fallback: String, number: Int = 1): String {
        val f = group.getTrackFormat(index)
        val name = f.label?.takeIf { it.isNotBlank() }
            ?: f.language?.takeIf { it.isNotBlank() && it != "und" }?.let { code ->
                java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.getDefault()).takeIf { it.isNotBlank() }
            }
            ?: fallback.format(number)
        val codec = f.sampleMimeType?.substringAfter('/')?.uppercase()?.takeIf { it.isNotBlank() }
        val channels = when (f.channelCount) {
            Format.NO_VALUE -> null
            1 -> "1.0"
            2 -> "2.0"
            6 -> "5.1"
            8 -> "7.1"
            else -> "${f.channelCount}ch"
        }
        return listOfNotNull(name, codec, channels).joinToString(" · ")
    }
}

private fun audioTrackOptions(tracks: Tracks): List<AudioTrackOption> = buildList {
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (i in 0 until group.length) {
            if (group.isTrackSupported(i)) add(AudioTrackOption(group, i, group.isTrackSelected(i)))
        }
    }
}


/** What the subtitle menu needs about one text track (one option per group, like the playback service). */
private class TextTrackOption(val group: Tracks.Group) {
    val selected: Boolean get() = group.isTrackSelected(0)

    fun label(fallback: String, number: Int = 1): String {
        val f = group.getTrackFormat(0)
        val name = f.label?.takeIf { it.isNotBlank() }
            ?: f.language?.takeIf { it.isNotBlank() && it != "und" }?.let { code ->
                java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.getDefault()).takeIf { it.isNotBlank() }
            }
            ?: fallback.format(number)
        val kind = f.sampleMimeType?.substringAfter('/')?.substringAfter("x-")?.uppercase()?.takeIf { it.isNotBlank() }
        return listOfNotNull(name, kind).joinToString(" · ")
    }
}

/** Must list the same groups, in the same order, as PlaybackService.textGroups: the indexes are sent to it. */
private fun textTrackOptions(tracks: Tracks): List<TextTrackOption> =
    tracks.groups
        .filter { it.type == C.TRACK_TYPE_TEXT && it.length > 0 && it.isTrackSupported(0) }
        .map { TextTrackOption(it) }

/** Glass dialog that nudges a time offset with +/- buttons: the lyrics calibration, and the audio delay. */
@Composable
private fun OffsetAdjustDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    title: String,
    offsetMs: Long,
    onOffsetChange: (Long) -> Unit,
    steps: List<Long> = listOf(-500L, -100L, 100L, 500L),
    valueText: (Long) -> String = { "%+.1f s".format(it / 1000f) },
    stepText: (Long) -> String = { "%+.1f".format(it / 1000f) },
) {
    GlassDialog(show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = title) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = valueText(offsetMs),
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                steps.forEach { step ->
                    GlassDialogButton(
                        onClick = { onOffsetChange((offsetMs + step).coerceIn(-10_000L, 10_000L)) },
                        modifier = Modifier.weight(1f),
                    ) {
                        // Unbounded width: the button's inner padding is tight and the text got clipped.
                        Text(
                            text = stepText(step),
                            maxLines = 1,
                            softWrap = false,
                            fontSize = 15.sp,
                            modifier = Modifier.wrapContentWidth(unbounded = true),
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { onOffsetChange(0L) }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.music_reset))
                }
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.action_done))
                }
            }
        }
    }
}

/** Glass dialog with a short list of choices; tapping one selects it. */
@Composable
private fun ChoiceDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    GlassDialog(show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = title) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                options.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(horizontal = 4.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                            fontSize = 16.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Text(text = "\u2713", color = MiuixTheme.colorScheme.primary, fontSize = 16.sp)
                        }
                    }
                }
            }
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(text = stringResource(R.string.action_done))
            }
        }
    }
}

/** The share button's content: the Send icon, the download percentage while downloading, a retry icon after a failure. */
@Composable
private fun ShareButtonFace(task: VideoDownloader.Task?, modifier: Modifier) {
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
