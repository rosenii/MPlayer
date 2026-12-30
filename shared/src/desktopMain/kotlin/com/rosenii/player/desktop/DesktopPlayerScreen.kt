package com.rosenii.player.desktop

import com.rosenii.player.player.DragPreviewSetting
import androidx.compose.runtime.CompositionLocalProvider
import com.rosenii.player.ui.LocalScrubThumbnailSource
import androidx.compose.foundation.layout.size
import top.yukonga.miuix.kmp.basic.Icon
import com.rosenii.player.ui.ButtonIconSize
import com.rosenii.player.ui.ButtonSize
import com.rosenii.player.ui.PlayerIconButton
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.network.VideoDownloadState
import com.rosenii.player.resources.share_download
import com.rosenii.player.resources.share_download_done
import com.rosenii.player.resources.share_download_started
import com.rosenii.player.ui.DownloadIcon
import com.rosenii.player.ui.videoShareUrl
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeDialog
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowPlacement
import com.rosenii.player.AppLog
import androidx.compose.ui.window.WindowState
import com.rosenii.player.DesktopStore
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.pro_locked_toast
import com.rosenii.player.resources.cast_title
import com.rosenii.player.resources.player_listening
import com.rosenii.player.resources.player_pip
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import com.rosenii.player.ui.ControlButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ScreenCasting
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import com.rosenii.player.player.DanmakuSettings
import com.rosenii.player.player.PREF_ASPECT_MODE
import com.rosenii.player.player.PlaybackModes
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.ui.GestureSettings
import com.rosenii.player.ui.PlayerInfo
import com.rosenii.player.ui.PlayerPageController
import com.rosenii.player.ui.PlaylistEntry
import com.rosenii.player.ui.SharedVideoPlayerPage
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.VideoGestureHost
import com.rosenii.player.ui.VideoPlaylist
import com.rosenii.player.ui.VideoSwitchTarget
import com.rosenii.player.ui.rememberThemeController
import com.rosenii.player.ui.rememberVideoGestureState
import java.awt.Dialog
import java.awt.Rectangle
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.WindowConstants
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val SEEK_STEP_MS = 10_000L

/**
 * Shows the shared video page while something is loaded. The picture is a native window, which Compose cannot draw
 * over inside the same window, so the page lives in a see-through dialog kept exactly above it.
 */
// ComposeDialog.setContent with key handlers is experimental.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PlayerOverlay(window: ComposeWindow, windowState: WindowState, desktop: DesktopPlayer, themeMode: Int, proUnlocked: Boolean, onDrop: (List<String>) -> Unit) {
    val playback = desktop.controller
    if (playback.status == PlayStatus.Idle || playback.currentTrack?.isVideo != true) return
    val theme by rememberUpdatedState(themeMode)
    val unlocked by rememberUpdatedState(proUnlocked)
    val drop by rememberUpdatedState(onDrop)
    DisposableEffect(window, desktop) {
        val page = PlayerPageController()
        var restore = WindowPlacement.Floating
        fun toggleFullscreen() {
            MiniWindow.exit()
            if (windowState.placement == WindowPlacement.Fullscreen) {
                windowState.placement = restore
            } else {
                restore = windowState.placement
                windowState.placement = WindowPlacement.Fullscreen
            }
        }
        fun toggleMini() {
            if (MiniWindow.active) {
                MiniWindow.exit()
            } else {
                val fullscreen = windowState.placement == WindowPlacement.Fullscreen
                MiniWindow.enter(window, windowState, if (fullscreen) restore else windowState.placement)
            }
        }
        fun close() {
            MiniWindow.exit()
            if (windowState.placement == WindowPlacement.Fullscreen) windowState.placement = restore
            playback.stop()
        }
        fun onKey(event: KeyEvent): Boolean {
            if (event.type != KeyEventType.KeyDown) return false
            when (event.key) {
                Key.Spacebar -> playback.toggle()
                Key.DirectionLeft -> playback.seekByMs(-SEEK_STEP_MS)
                Key.DirectionRight -> playback.seekByMs(SEEK_STEP_MS)
                Key.DirectionUp -> playback.setVolume(playback.volume + 0.05f)
                Key.DirectionDown -> playback.setVolume(playback.volume - 0.05f)
                Key.PageUp -> playback.playIndex(playback.currentIndex - 1)
                Key.PageDown -> playback.playIndex(playback.currentIndex + 1)
                Key.F -> toggleFullscreen()
                Key.Escape -> when {
                    MiniWindow.active -> toggleMini()
                    windowState.placement == WindowPlacement.Fullscreen -> toggleFullscreen()
                    else -> close()
                }
                else -> return false
            }
            page.touch()
            return true
        }

        val dialog = ComposeDialog(window, Dialog.ModalityType.MODELESS)
        dialog.isUndecorated = true
        dialog.isTransparent = true
        dialog.isResizable = false
        dialog.defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
        dialog.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) = close()
        })
        // Errors in the controls would otherwise leave an empty, see-through dialog with no trace.
        dialog.exceptionHandler = WindowExceptionHandler { AppLog.crash("player overlay", it) }
        dialog.setContent(onKeyEvent = ::onKey) {
            MiuixTheme(controller = rememberThemeController(theme)) {
                Box(Modifier.fillMaxSize().fileDrop { drop(it) }) {
                    // The player's window has to stay above a main window that is itself on top.
                    LaunchedEffect(MiniWindow.active) { dialog.isAlwaysOnTop = MiniWindow.active }
                    DesktopVideoPage(desktop, page, unlocked, ::toggleFullscreen, ::toggleMini, ::close)
                }
            }
        }
        fun follow() {
            desktop.canvas.setBounds(0, 0, window.layeredPane.width, window.layeredPane.height)
            desktop.canvas.validate()
            if (window.contentPane.isShowing) {
                dialog.bounds = Rectangle(window.contentPane.locationOnScreen, window.contentPane.size)
            }
        }
        val listener = object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent) = follow()
            override fun componentMoved(e: ComponentEvent) = follow()
        }
        window.addComponentListener(listener)
        window.layeredPane.addComponentListener(listener)
        desktop.canvas.isVisible = true
        follow()
        dialog.isVisible = true
        dialog.requestFocus()
        AppLog.other("player overlay", "showing=${dialog.isShowing} bounds=${dialog.bounds} render=${dialog.renderApi}")
        onDispose {
            // Playback ended or moved on to a song.
            MiniWindow.exit()
            desktop.setListenOnly(false)
            window.removeComponentListener(listener)
            window.layeredPane.removeComponentListener(listener)
            desktop.canvas.isVisible = false
            dialog.dispose()
        }
    }
}

@Composable
private fun DesktopVideoPage(
    desktop: DesktopPlayer,
    page: PlayerPageController,
    proUnlocked: Boolean,
    onFullscreen: () -> Unit,
    onMini: () -> Unit,
    onBack: () -> Unit,
) {
    val playback = desktop.controller
    val track: PlayerItem = playback.currentTrack ?: return
    val gestureState = rememberVideoGestureState()
    // The main window's messages are hidden behind this dialog and the video.
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3_000)
            notice = null
        }
    }
    val proLockedText = stringResource(Res.string.pro_locked_toast)
    val castLabel = stringResource(Res.string.cast_title)
    val miniLabel = stringResource(Res.string.player_pip)
    val listeningText = stringResource(Res.string.player_listening)
    val listenOnly = playback.videoTrackDisabled
    var showCast by remember { mutableStateOf(false) }
    val downloadLabel = stringResource(Res.string.share_download)
    val downloadStartedLabel = stringResource(Res.string.share_download_started)
    val downloadDoneLabel = stringResource(Res.string.share_download_done)
    // Live channels never end and local files are here already: neither has anything to download.
    val downloadUrl = if (track.live == null) videoShareUrl(playback.loadedAddress ?: track.url) else null
    // A mouse has no screen brightness side, pinch or centre swipe.
    val gestureSettings = remember {
        GestureSettings.read(DesktopStore)
            .copy(leftBrightness = false, centerSwitchMedia = false, pinchZoom = false, twoFingerPan = false)
    }
    val gestureHost = remember(playback, page) { DesktopGestureHost(playback, page) }
    DisposableEffect(Unit) { onDispose { gestureState.reset { playback.setSpeed(it) } } }
    var danmaku by remember { mutableStateOf(DanmakuSettings.read(DesktopStore)) }
    val playlist = remember(playback.queue, playback.currentIndex) {
        VideoPlaylist(
            title = "",
            entries = playback.queue.mapIndexed { index, item -> PlaylistEntry(index.toString(), item.title) },
            currentKey = playback.currentIndex.toString(),
        )
    }

    ShellHost(modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val lift = if (page.controlsVisible) 88.dp / maxHeight else 0f
            LaunchedEffect(lift, track.id) { desktop.core.setSubtitleLift(lift) }
            val frames = remember(playback, track.id) {
                DesktopScrubThumbnails(track.headers) { playback.loadedAddress }
            }
            CompositionLocalProvider(LocalScrubThumbnailSource provides frames) {
                SharedVideoPlayerPage(
                    playback = playback,
                    track = track,
                    // Changed in the settings page, which cannot be open over the player.
                    dragPreview = remember(track.id) { DragPreviewSetting.read(DesktopStore) },
                    gestureState = gestureState,
                    gestureSettings = gestureSettings,
                    gestureHost = gestureHost,
                    page = page,
                    landscape = maxWidth > maxHeight,
                    // The page's rotate button is the desktop's fullscreen button.
                    onRotate = onFullscreen,
                    onBack = onBack,
                    playlist = playlist,
                    onPlaylistSelect = { entry -> entry.key.toIntOrNull()?.let(playback::playIndex) },
                    videoSurface = { aspect ->
                        if (listenOnly) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(listeningText, color = Color.White)
                            }
                        }
                        LaunchedEffect(aspect, track.id) {
                            desktop.core.setAspect(aspect.gravity)
                            desktop.setAspectRatio(aspect.ratio)
                        }
                    },
                    // Fully transparent pixels of a see-through window let clicks fall through on Windows.
                    // Listening only, the page covers the picture the video window last drew.
                    background = if (listenOnly) Color.Black else Color.Black.copy(alpha = 0.01f),
                    audioOnly = listenOnly,
                    onListenOnly = { want ->
                        if (want && !proUnlocked) notice = proLockedText else desktop.setListenOnly(want)
                    },
                    solidButtons = true,
                    layerModifier = Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                if (awaitPointerEvent().type == PointerEventType.Move) page.touch()
                            }
                        }
                    },
                    defaultAspect = DesktopStore.getInt(PREF_ASPECT_MODE, 0),
                    proUnlocked = proUnlocked,
                    onProLocked = { notice = proLockedText },
                    extraTopActions = {
                        ControlButton(
                            solid = true,
                            icon = MiuixIcons.Symbol.SmallWindow,
                            description = miniLabel,
                            backdrop = null,
                            tint = if (MiniWindow.active) MiuixTheme.colorScheme.primary else Color.White,
                            onClick = {
                                page.touch()
                                onMini()
                            },
                        )
                        if (downloadUrl != null) {
                            Spacer(Modifier.width(8.dp))
                            val task = DesktopVideoDownloads.taskFor(downloadUrl)
                            PlayerIconButton(
                                solid = true,
                                backdrop = null,
                                size = ButtonSize,
                                style = AppGlass.style(true),
                                onClick = {
                                    page.touch()
                                    notice = when (task?.state) {
                                        VideoDownloadState.Done -> downloadDoneLabel
                                        VideoDownloadState.Downloading -> downloadStartedLabel
                                        else -> {
                                            DesktopVideoDownloads.start(downloadUrl, track.title, track.headers)
                                            downloadStartedLabel
                                        }
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = DownloadIcon,
                                    contentDescription = downloadLabel,
                                    tint = if (task?.state == VideoDownloadState.Downloading) MiuixTheme.colorScheme.primary else Color.White,
                                    modifier = Modifier.size(ButtonIconSize),
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        ControlButton(
                            solid = true,
                            icon = MiuixIcons.Symbol.ScreenCasting,
                            description = castLabel,
                            backdrop = null,
                            onClick = {
                                page.touch()
                                showCast = true
                            },
                        )
                    },
                    info = PlayerInfo(title = track.title),
                    onSaveChannelMode = { DesktopStore.edit().putInt(KEY_CHANNEL_MODE, it).apply() },
                    onSaveSkipSwitch = { DesktopStore.edit().putBoolean(KEY_SKIP, it).apply() },
                    onSaveSubtitleStyle = { it.save(DesktopStore) },
                    onSaveVideoColor = { it.save(DesktopStore) },
                    onSavePlayMode = { PlaybackModes.writeVideo(DesktopStore, it) },
                    danmakuSettings = danmaku,
                    onSaveDanmakuSettings = {
                        danmaku = it
                        it.save(DesktopStore)
                    },
                    videoRatio = playback.videoInfo?.let {
                        if (it.width > 0 && it.height > 0) it.width.toFloat() / it.height else null
                    } ?: (16f / 9f),
                )
            }
            DesktopCastSheet(playback, track, showCast, { showCast = false }, { notice = it })
            notice?.let { text ->
                Card(Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp)) {
                    Text(text, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }
        }
    }
}

private class DesktopGestureHost(
    private val playback: PlayerController,
    private val page: PlayerPageController,
) : VideoGestureHost {
    override val isPlaying get() = playback.status == PlayStatus.Playing
    override val isLive get() = playback.currentTrack?.live != null
    override val positionMs get() = playback.positionMs
    override val durationMs get() = playback.durationMs
    override var speed: Float
        get() = playback.speed
        set(value) = playback.setSpeed(value)
    override var brightness = 1f
    override var volume: Float
        get() = playback.volume
        set(value) = playback.setVolume(value)

    override fun seekTo(ms: Long) = playback.seekToMs(ms)
    override fun seekStep(forward: Boolean) = playback.seekByMs(if (forward) SEEK_STEP_MS else -SEEK_STEP_MS)
    override fun togglePlayPause() = playback.toggle()
    override fun toggleControls() = page.toggleControls()
    override fun onInteraction() = page.touch()

    // The centre swipe is switched off above.
    override val canSwitchChannel = false
    override fun switchTarget(up: Boolean): VideoSwitchTarget? = null
    override val place get() = (playback.currentIndex + 1) to playback.queue.size
    override suspend fun switchAndAwait(up: Boolean) = Unit
}
