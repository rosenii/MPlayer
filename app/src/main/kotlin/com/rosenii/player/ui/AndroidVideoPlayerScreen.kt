package com.rosenii.player.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.app.Activity
import android.app.PictureInPictureParams
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Rational
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.player.AndroidPlayback
import com.rosenii.player.player.DanmakuItem
import com.rosenii.player.player.DanmakuLoader
import com.rosenii.player.player.DanmakuRegistry
import com.rosenii.player.player.DanmakuSettings
import com.rosenii.player.player.DecoderChoice
import com.rosenii.player.player.DragPreview
import com.rosenii.player.player.DragPreviewSetting
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.player.PREF_ASPECT_MODE
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.PREF_SKIP_INTRO_OUTRO
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlaybackModes
import com.rosenii.player.player.VideoBackend
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.VideoPlayMode
import com.rosenii.player.network.VideoDownloader
import com.rosenii.player.network.LiveSession
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ScreenCasting
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The Android video page: the shared [SharedVideoPlayerPage] driven by the service's PlayerController, with the
 * Android-only pieces (video surface, PiP, cast sheet, share, danmaku, decoder menu, system volume/brightness)
 * supplied through slots and callbacks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AndroidVideoPlayerScreen(
    controller: PlayerController,
    renderMode: Int,
    gestures: GestureSettings,
    onClose: () -> Unit,
    playlist: VideoPlaylist?,
    onPlaylistSelect: (PlaylistEntry) -> Unit,
    live: LiveSession? = null,
    onLiveSwitch: (Int, Int) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val settingsPrefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val dragPreview = remember(settingsPrefs) { DragPreviewSetting.read(SharedPreferencesStore(settingsPrefs)) }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    val proUnlocked = LocalProUnlocked.current
    val track = controller.currentTrack ?: return
    val pageTrack = if (live != null) track.copy(live = live) else track
    val page = remember { PlayerPageController() }
    val gestureState = rememberVideoGestureState()
    var solidBackdrop by remember { mutableStateOf(false) }
    val backdrop = rememberLayerBackdrop(
        onDrawUnderlay = { if (solidBackdrop) drawRect(VideoSolidButtonColor) },
    )

    val hasVideo = controller.currentTrack?.isVideo == true || controller.videoInfo != null
    val videoRatio = controller.videoInfo?.let { info ->
        if (info.width > 0 && info.height > 0) info.width.toFloat() / info.height else 16f / 9f
    } ?: (16f / 9f)
    val audioOnly = controller.videoTrackDisabled
    var keepScreenOn by remember { mutableStateOf(true) }
    var showCastSheet by remember { mutableStateOf(false) }
    var showShareMenu by remember { mutableStateOf(false) }
    var danmakuSettings by remember {
        mutableStateOf(DanmakuSettings.read(SharedPreferencesStore(settingsPrefs)))
    }
    var videoDecoder by remember {
        mutableIntStateOf(settingsPrefs.getInt(DecoderChoice.PREF, DecoderChoice.HARDWARE).coerceIn(0, 1))
    }
    var showShareTask by remember { mutableStateOf<VideoDownloader.Task?>(null) }
    val shareUrl = videoShareUrl(track.url)
    LaunchedEffect(showShareMenu, shareUrl) {
        showShareTask = if (showShareMenu) shareUrl?.let(VideoDownloader::taskFor) else showShareTask
    }
    val shareAnchor = rememberGlassPopupAnchor()
    val popupVisuals = GlassPopupDefaults.visuals(style = AppGlass.style(true))
    val castLabel = androidx.compose.ui.res.stringResource(R.string.cast_title)
    val pipLabel = androidx.compose.ui.res.stringResource(R.string.player_pip)
    val shareCopyLabel = androidx.compose.ui.res.stringResource(R.string.share_copy_link)
    val shareDownloadLabel = androidx.compose.ui.res.stringResource(R.string.share_download)
    val shareShareLabel = androidx.compose.ui.res.stringResource(R.string.share_share)
    val shareCopiedLabel = androidx.compose.ui.res.stringResource(R.string.share_link_copied)
    val shareRetryLabel = androidx.compose.ui.res.stringResource(R.string.share_download_retry)
    val shareDoneLabel = androidx.compose.ui.res.stringResource(R.string.share_download_done)
    val shareStartedLabel = androidx.compose.ui.res.stringResource(R.string.share_download_started)
    val shareDownloadingLabel = showShareTask?.takeIf { it.state == VideoDownloader.State.Downloading }
        ?.let { androidx.compose.ui.res.stringResource(R.string.share_downloading, (it.progress.coerceAtLeast(0f) * 100).toInt()) }
    val decoderNames = listOf(
        androidx.compose.ui.res.stringResource(R.string.player_decoder_hardware),
        androidx.compose.ui.res.stringResource(R.string.player_decoder_software),
    )
    val showSurface = hasVideo && !audioOnly
    val solidButtons = (renderMode != RenderMode.Texture || VideoBackend.mpvActive) && showSurface
    // As on the original Android video page: a SurfaceView is not part of the recorded layer, so draw a solid grey
    // underlay for the glass (menus, dialogs, buttons) instead of letting it sample the page behind the video.
    SideEffect { solidBackdrop = solidButtons }
    val uiBackdrop: Backdrop? = if (solidButtons) null else backdrop
    val subtitleLift by animateDpAsState(if (page.controlsVisible) 88.dp else 0.dp, label = "subtitleLift")

    // In landscape the picture reaches the bottom edge, so mpv's subtitles move above the control bar.
    LaunchedEffect(page.controlsVisible, isLandscape, VideoBackend.mpvActive) {
        VideoBackend.liftSubtitles(
            if (page.controlsVisible && isLandscape) 88f / configuration.screenHeightDp.coerceAtLeast(1) else 0f,
        )
    }

    // Full screen (landscape): the status and navigation bars come and go with the controls.
    val barsVisible = !isLandscape || page.controlsVisible
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val insetsController = remember(activity, view) {
        activity?.window?.let { WindowCompat.getInsetsController(it, view) }
    }
    // Focus is a key: older Android shows the bars again after a system panel or another window.
    LaunchedEffect(insetsController, barsVisible, windowFocused) {
        insetsController ?: return@LaunchedEffect
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (barsVisible) {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(insetsController) {
        val behavior = insetsController?.systemBarsBehavior
        onDispose {
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            if (behavior != null) insetsController.systemBarsBehavior = behavior
        }
    }

    DisposableEffect(keepScreenOn, controller.status) {
        view.keepScreenOn = keepScreenOn && controller.status == PlayStatus.Playing
        onDispose { view.keepScreenOn = false }
    }
    // Restore the brightness override when the page leaves.
    DisposableEffect(activity) {
        val original = activity?.window?.attributes?.screenBrightness ?: -1f
        onDispose {
            activity?.window?.let { window ->
                window.attributes = window.attributes.also { it.screenBrightness = original }
            }
        }
    }

    fun currentBrightness(): Float {
        val set = activity?.window?.attributes?.screenBrightness ?: -1f
        if (set >= 0f) return set
        val system = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (_: Exception) {
            0.5f
        }
        return system.coerceIn(MinGestureBrightness, 1f)
    }

    fun applyBrightness(value: Float) {
        val window = activity?.window ?: return
        window.attributes = window.attributes.also { it.screenBrightness = value }
    }

    val latestPlaylist = rememberUpdatedState(playlist)
    val latestOnPlaylistSelect = rememberUpdatedState(onPlaylistSelect)
    val latestLive = rememberUpdatedState(live)
    val latestOnLiveSwitch = rememberUpdatedState(onLiveSwitch)
    val gestureHost = remember(controller, page, activity, audioManager) {
        object : VideoGestureHost {
            override val isPlaying: Boolean get() = controller.status == PlayStatus.Playing
            override val isLive: Boolean get() = latestLive.value != null
            override val positionMs: Long get() = controller.positionMs
            override val durationMs: Long get() = controller.durationMs
            override var speed: Float
                get() = controller.speed
                set(value) = controller.setSpeed(value)
            override var brightness: Float
                get() = currentBrightness()
                set(value) = applyBrightness(value)
            override var volume: Float
                get() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                set(value) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (value * maxVolume).roundToInt(), 0)
                }
            override fun seekTo(ms: Long) = controller.seekToMs(ms)
            override fun seekStep(forward: Boolean) = controller.seekByMs(if (forward) 10_000L else -10_000L)
            override fun togglePlayPause() = controller.toggle()
            override fun toggleControls() = page.toggleControls()
            override fun onInteraction() = page.touch()
            override val canSwitchChannel: Boolean get() = (latestLive.value?.channels?.size ?: 0) > 1
            override fun switchTarget(up: Boolean): VideoSwitchTarget? {
                if (latestLive.value != null) return null
                val step = if (up) 1 else -1
                val list = latestPlaylist.value
                if (list != null && list.entries.size > 1) {
                    val target = list.neighbor(step) ?: return null
                    return VideoSwitchTarget(target.title, list.currentIndex + step + 1, list.entries.size)
                }
                val index = controller.currentIndex + step
                val target = controller.queue.getOrNull(index) ?: return null
                return VideoSwitchTarget(target.title, index + 1, controller.queue.size)
            }
            override val place: Pair<Int, Int>
                get() {
                    val liveNow = latestLive.value
                    if (liveNow != null) return (liveNow.index + 1) to liveNow.channels.size
                    val list = latestPlaylist.value
                    if (list != null && list.entries.size > 1) return (list.currentIndex + 1) to list.entries.size
                    return (controller.currentIndex.coerceAtLeast(0) + 1) to controller.queue.size.coerceAtLeast(1)
                }
            override suspend fun switchAndAwait(up: Boolean) {
                val liveNow = latestLive.value
                if (liveNow != null) {
                    val count = liveNow.channels.size
                    if (count > 1) {
                        val next = ((liveNow.index + (if (up) 1 else -1)) % count + count) % count
                        latestOnLiveSwitch.value(next, 0)
                    }
                    return
                }
                val before = controller.currentTrack?.id
                val list = latestPlaylist.value
                if (list != null && list.entries.size > 1) {
                    val target = list.neighbor(if (up) 1 else -1) ?: return
                    latestOnPlaylistSelect.value(target)
                } else if (up) {
                    controller.next()
                } else {
                    controller.previous()
                }
                withTimeoutOrNull(1_000L) {
                    snapshotFlow { controller.currentTrack?.id }.first { it != before }
                }
            }
        }
    }

    val shareEntries = remember(
        shareUrl, track.title, showShareTask?.state, shareDownloadingLabel,
        shareCopyLabel, shareDownloadLabel, shareShareLabel,
    ) {
        val url = shareUrl
        val items = ArrayList<DropdownItem>()
        if (url != null) {
            items += DropdownItem(
                text = shareCopyLabel,
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("link", url))
                    Toast.makeText(context, shareCopiedLabel, Toast.LENGTH_SHORT).show()
                    showShareMenu = false
                },
            )
            items += DropdownItem(
                text = when (showShareTask?.state) {
                    VideoDownloader.State.Downloading -> shareDownloadingLabel ?: shareDownloadLabel
                    VideoDownloader.State.Failed -> shareRetryLabel
                    VideoDownloader.State.Done -> shareDoneLabel
                    null -> shareDownloadLabel
                },
                onClick = {
                    if (showShareTask?.state != VideoDownloader.State.Downloading && showShareTask?.state != VideoDownloader.State.Done) {
                        VideoDownloader.start(context, url, track.title)
                        Toast.makeText(context, shareStartedLabel, Toast.LENGTH_SHORT).show()
                    }
                    showShareMenu = false
                },
            )
            items += DropdownItem(
                text = shareShareLabel,
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                        if (track.title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, track.title)
                    }
                    val chooser = Intent.createChooser(send, null)
                    if (activity == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(chooser) }
                    showShareMenu = false
                },
            )
        }
        listOf(DropdownEntry(items))
    }

    val info = PlayerInfo(
        title = track.title,
        artist = track.artist,
        album = track.album,
        duration = formatDuration(controller.durationMs.takeIf { it > 0L } ?: track.durationMs),
        size = track.localPath?.let { path ->
            File(path).length().takeIf { it > 0L }?.let(::formatFileSize)
        } ?: track.sizeBytes.takeIf { it > 0L }?.let(::formatFileSize),
        fileName = track.localFileName,
    )

    Box(modifier = Modifier.fillMaxSize()) {
        val chromeInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
        CompositionLocalProvider(LocalPlayerChromeInsets provides chromeInsets) {
            SharedVideoPlayerPage(
                playback = controller,
                track = pageTrack,
                gestureState = gestureState,
                gestureSettings = gestures,
                gestureHost = gestureHost,
                page = page,
                landscape = isLandscape,
                onRotate = {
                    activity?.requestedOrientation = if (isLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    }
                },
                onBack = onClose,
                playlist = playlist,
                onPlaylistSelect = onPlaylistSelect,
                livePanel = { dismiss ->
                    if (live != null) {
                        LiveChannelPanel(
                            session = live,
                            onSelect = { index ->
                                page.touch()
                                onLiveSwitch(index, 0)
                                dismiss()
                            },
                            onNextSource = {
                                val count = live.channel?.urls?.size ?: 0
                                if (count > 1) onLiveSwitch(live.index, (live.sourceIndex + 1) % count)
                            },
                            onDismiss = dismiss,
                        )
                    }
                },
                videoSurface = { aspect ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationY = gestureState.switchY }
                            .background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (showSurface) {
                            val frame = Modifier
                                .videoFrame(aspect, videoRatio)
                                .graphicsLayer {
                                    scaleX = gestureState.zoom
                                    scaleY = gestureState.zoom
                                    translationX = gestureState.panX
                                    translationY = gestureState.panY
                                }
                            VideoBackend.Surface(frame, texture = renderMode == RenderMode.Texture)
                        } else if (audioOnly) {
                            AudioScene()
                        } else {
                            LoadingScene(
                                title = track.title,
                                failed = controller.status == PlayStatus.Failed,
                                spinner = controller.status != PlayStatus.Failed,
                            )
                        }
                    }
                },
                subtitleOverlay = {
                    // mpv draws its subtitles into the video itself.
                    if (showSurface && !VideoBackend.mpvActive) {
                        SubtitleOverlay(style = controller.subtitleStyle, lift = subtitleLift)
                    }
                },
                extraTopActions = {
                    ControlButton(
                        solid = solidButtons,
                        icon = MiuixIcons.Symbol.ScreenCasting,
                        description = castLabel,
                        backdrop = uiBackdrop,
                        onClick = {
                            page.touch()
                            showCastSheet = true
                        },
                    )
                },
                bottomLeading = {
                    if (shareUrl != null) {
                        Spacer(Modifier.width(8.dp))
                        PlayerIconButton(
                            solid = solidButtons,
                            onClick = {
                                page.touch()
                                showShareMenu = !showShareMenu
                            },
                            backdrop = uiBackdrop,
                            size = ButtonSize,
                            style = AppGlass.style(true),
                            modifier = Modifier.glassPopupAnchor(shareAnchor, cornerRadius = ButtonSize / 2, floating = true),
                        ) {
                            ShareButtonFace(showShareTask, Modifier.glassPopupAnchorContent(shareAnchor))
                        }
                    }
                },
                bottomTrailing = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && showSurface) {
                        Spacer(Modifier.width(8.dp))
                        ControlButton(
                            solid = solidButtons,
                            icon = MiuixIcons.Symbol.SmallWindow,
                            description = pipLabel,
                            backdrop = uiBackdrop,
                            onClick = {
                                page.touch()
                                val ratio = (aspectRatioForPip(videoRatio)).coerceIn(0.5f, 2.39f)
                                activity?.enterPictureInPictureMode(
                                    PictureInPictureParams.Builder()
                                        .setAspectRatio(Rational((ratio * 1000).roundToInt(), 1000))
                                        .build(),
                                )
                            },
                        )
                    }
                },
                extraMenuEntries = { labels ->
                    val entries = ArrayList<DropdownEntry>()
                    entries += videoMoreEntries(
                        labels,
                        VideoMoreMenu(
                            decoder = MenuPicker(decoderNames, videoDecoder) { index ->
                                videoDecoder = index
                                settingsPrefs.edit().putInt(DecoderChoice.PREF, index).apply()
                                controller.setDecoderMode(index)
                            },
                        ),
                    )
                    entries
                },
                layerModifier = Modifier.layerBackdrop(backdrop),
                controlsBackdrop = uiBackdrop,
                solidButtons = solidButtons,
                defaultAspect = settingsPrefs.getInt(PREF_ASPECT_MODE, 0),
                audioOnly = audioOnly,
                onListenOnly = { want ->
                    if (want && !proUnlocked) {
                        context.toastProLocked()
                    } else {
                        controller.updateVideoTrackDisabled(want)
                        VideoBackend.setVideoDisabled(want)
                    }
                },
                proUnlocked = proUnlocked,
                onProLocked = { context.toastProLocked() },
                keepScreenOn = keepScreenOn,
                onKeepScreenOnChange = { keepScreenOn = it },
                info = info,
                onSaveChannelMode = { settingsPrefs.edit().putInt(PREF_CHANNEL_MODE, it).apply() },
                onSaveSkipSwitch = { settingsPrefs.edit().putBoolean(PREF_SKIP_INTRO_OUTRO, it).apply() },
                onSaveSubtitleStyle = { it.save(settingsPrefs) },
                onSaveVideoColor = { it.save(settingsPrefs) },
                onSavePlayMode = { PlaybackModes.writeVideo(SharedPreferencesStore(settingsPrefs), it) },
                danmakuSettings = danmakuSettings,
                onSaveDanmakuSettings = {
                    danmakuSettings = it
                    it.save(SharedPreferencesStore(settingsPrefs))
                },
                dragPreview = dragPreview,
                videoRatio = videoRatio,
            )
        }
        GlassIconDropdownMenu(
            show = showShareMenu,
            onDismissRequest = { showShareMenu = false },
            anchor = shareAnchor,
            anchorContent = { ShareButtonFace(showShareTask, Modifier) },
            entries = shareEntries,
            backdrop = uiBackdrop,
            visuals = popupVisuals,
            collapseOnSelection = true,
        )
        if (showCastSheet) {
            CastSheet(
                show = true,
                onDismiss = { showCastSheet = false },
                backdrop = uiBackdrop,
                controller = controller,
                uri = track.url.takeIf { it.isNotBlank() }?.let(Uri::parse),
                title = track.title,
            )
        }
    }
}

private fun aspectRatioForPip(videoRatio: Float): Float = videoRatio.takeIf { it > 0f } ?: (16f / 9f)

private val VideoSolidButtonColor = Color(0xFF3A3A3C)

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
