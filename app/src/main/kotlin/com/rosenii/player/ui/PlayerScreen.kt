package com.rosenii.player.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.rosenii.player.R
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Earphones
import top.yukonga.miuix.kmp.icon.symbol.FullScreen
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import kotlin.math.roundToInt

private const val SEEK_STEP_MS = 10_000L
private const val AUTO_HIDE_MS = 4_000L
private val PlaybackSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

// Control sizing (all circular glass buttons).
private val ButtonSize = 40.dp
private val ButtonIconSize = 22.dp
private val SeekButtonSize = 54.dp
private val PlayButtonSize = 70.dp
private val PlayIconSize = 36.dp
private val SliderRowHeight = 40.dp

/**
 * Full-screen player. Every control is a Miuix glass button; the progress and volume bars are
 * hand-drawn [GlassSlider]s. Tap toggles the controls, double-tap seeks 10 s on either half.
 *
 * The player always runs in the dark Miuix theme: glass button/popup materials, text colours and
 * tints are all picked from the theme, and a light theme over a black letterbox renders the menus
 * as dark-on-black (invisible).
 */
@Composable
fun PlayerScreen(
    player: Player,
    renderMode: Int,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val controller = remember { ThemeController(ColorSchemeMode.Dark) }
    MiuixTheme(controller = controller) {
        PlayerContent(player = player, renderMode = renderMode, onClose = onClose, modifier = modifier)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerContent(
    player: Player,
    renderMode: Int,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val view = LocalView.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val style = GlassDefaults.style(true)
    val backdrop = rememberLayerBackdrop()

    // ---- Player state -------------------------------------------------------------------
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var hasVideoTrack by remember { mutableStateOf(false) }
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
    var isStream by remember { mutableStateOf(false) }

    fun sync(p: Player) {
        isPlaying = p.isPlaying
        hasVideoTrack = p.currentTracks.containsType(C.TRACK_TYPE_VIDEO)
        audioOnly = p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)
        videoWidth = p.videoSize.width
        videoHeight = p.videoSize.height
        pixelRatio = p.videoSize.pixelWidthHeightRatio
        title = p.mediaMetadata.title?.toString().orEmpty()
        duration = p.duration
        position = p.currentPosition
        bufferedPosition = p.bufferedPosition
        speed = p.playbackParameters.speed
        loopOne = p.repeatMode == Player.REPEAT_MODE_ONE
        // ExoPlayer pre-loads ahead for local files too, but that is not a "download" the user cares about.
        val item = p.currentMediaItem
        val scheme = (item?.localConfiguration?.uri ?: item?.requestMetadata?.mediaUri)?.scheme?.lowercase()
        isStream = scheme == "http" || scheme == "https" || scheme == "rtsp" || scheme == "rtmp" || scheme == "smb" ||
            scheme == "ftp" || scheme == "ftpes" || scheme == "ftps"
    }

    DisposableEffect(player) {
        sync(player)
        val listener = object : Player.Listener {
            override fun onEvents(source: Player, events: Player.Events) = sync(source)
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // ---- UI state -----------------------------------------------------------------------
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showVolume by remember { mutableStateOf(false) }
    var keepScreenOn by remember { mutableStateOf(true) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var inPip by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    val speedAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    fun touch() {
        interaction++
    }

    val knownDuration = duration > 0 && duration != C.TIME_UNSET
    val showSurface = hasVideoTrack && !audioOnly
    val ratio = if (videoWidth > 0 && videoHeight > 0) videoWidth * pixelRatio / videoHeight else 16f / 9f
    val barsVisible = controlsVisible || !isPlaying || !showSurface

    fun seekBy(deltaMs: Long) {
        val target = (player.currentPosition + deltaMs).coerceAtLeast(0L)
        val end = player.duration
        player.seekTo(if (end > 0 && end != C.TIME_UNSET) target.coerceAtMost(end) else target)
        position = player.currentPosition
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
    LaunchedEffect(controlsVisible, isPlaying, interaction, showSpeedMenu, showMoreMenu, showVolume, dragFraction, showSurface) {
        val busy = showSpeedMenu || showMoreMenu || showVolume || dragFraction != null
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

    // ---- Window integration -------------------------------------------------------------
    DisposableEffect(activity, view) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    DisposableEffect(view, keepScreenOn, isPlaying, showSurface) {
        view.keepScreenOn = keepScreenOn && isPlaying && showSurface
        onDispose { view.keepScreenOn = false }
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
    LaunchedEffect(activity, pipSupported, showSurface, isPlaying, ratio) {
        if (pipSupported && activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.setPictureInPictureParams(pipParams(ratio, autoEnter = showSurface && isPlaying))
        }
    }

    // ---- Menus --------------------------------------------------------------------------
    val popupVisuals = GlassPopupDefaults.visuals(style = style)
    val loopLabel = stringResource(R.string.player_loop)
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
                            showSpeedMenu = false
                        },
                    )
                },
            ),
        )
    }
    val moreEntries = remember(loopOne, keepScreenOn, loopLabel, keepOnLabel) {
        listOf(
            DropdownEntry(
                listOf(
                    DropdownItem(
                        text = loopLabel,
                        selected = loopOne,
                        onClick = { player.repeatMode = if (loopOne) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE },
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

    // ---- Layout -------------------------------------------------------------------------
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        // The scene the glass controls sample.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            seekBy(if (offset.x < size.width / 2f) -SEEK_STEP_MS else SEEK_STEP_MS)
                            touch()
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            // The black must live inside the recorded layer. Outside it the letterbox is transparent
            // to the glass shader, which blends the video edge with "nothing" and produces
            // coloured fringes and smudges next to the video.
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (showSurface) {
                    PlayerSurface(
                        player = player,
                        modifier = Modifier.aspectRatio(ratio),
                        surfaceType = if (renderMode == RenderMode.Texture) SURFACE_TYPE_TEXTURE_VIEW else SURFACE_TYPE_SURFACE_VIEW,
                    )
                } else {
                    AudioScene(title)
                }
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
                            icon = MiuixIcons.Symbol.Back,
                            description = stringResource(R.string.player_back),
                            backdrop = backdrop,
                            onClick = onClose,
                        )
                        Text(
                            text = title,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        // "Listen only" only makes sense while a video track exists; audio files
                        // have nothing to disable.
                        if (hasVideoTrack) {
                            ControlButton(
                                icon = MiuixIcons.Symbol.Earphones,
                                description = stringResource(R.string.player_audio_only),
                                backdrop = backdrop,
                                tint = if (audioOnly) MiuixTheme.colorScheme.primary else Color.White,
                                onClick = {
                                    touch()
                                    player.trackSelectionParameters = player.trackSelectionParameters
                                        .buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !audioOnly)
                                        .build()
                                },
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        ControlButton(
                            icon = MiuixIcons.Symbol.More,
                            description = stringResource(R.string.player_more),
                            backdrop = backdrop,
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
                        GlassIconButton(
                            onClick = {
                                touch()
                                seekBy(-SEEK_STEP_MS)
                            },
                            backdrop = backdrop,
                            size = SeekButtonSize,
                            style = style,
                            shadow = GlassShadows.Float,
                        ) { SeekIcon(forward = false, description = stringResource(R.string.player_seek_back)) }
                        GlassIconButton(
                            onClick = {
                                touch()
                                if (player.isPlaying) {
                                    player.pause()
                                } else {
                                    if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
                                    player.play()
                                }
                            },
                            backdrop = backdrop,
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
                        GlassIconButton(
                            onClick = {
                                touch()
                                seekBy(SEEK_STEP_MS)
                            },
                            backdrop = backdrop,
                            size = SeekButtonSize,
                            style = style,
                            shadow = GlassShadows.Float,
                        ) { SeekIcon(forward = true, description = stringResource(R.string.player_seek_forward)) }
                    }

                    // Bottom: progress + buttons
                    Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val shownPosition = dragFraction?.let { (it * duration).toLong() } ?: position
                            Text(text = formatTime(shownPosition), color = Color.White, fontSize = 12.sp)
                            GlassSlider(
                                fraction = dragFraction ?: if (knownDuration) position.toFloat() / duration else 0f,
                                bufferedFraction = if (knownDuration && isStream) bufferedPosition.toFloat() / duration else 0f,
                                enabled = knownDuration,
                                backdrop = backdrop,
                                style = style,
                                onFractionChange = {
                                    dragFraction = it
                                    touch()
                                },
                                onFractionChangeFinished = {
                                    dragFraction?.let { f -> player.seekTo((f * duration).toLong()) }
                                    position = player.currentPosition
                                    dragFraction = null
                                },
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
                                icon = if (volume <= 0f) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp,
                                description = stringResource(R.string.player_volume),
                                backdrop = backdrop,
                                onClick = {
                                    touch()
                                    volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                                    showVolume = !showVolume
                                },
                            )
                            Spacer(Modifier.weight(1f))
                            GlassIconButton(
                                onClick = {
                                    touch()
                                    showSpeedMenu = !showSpeedMenu
                                },
                                backdrop = backdrop,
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
                                    icon = MiuixIcons.Symbol.SmallWindow,
                                    description = stringResource(R.string.player_pip),
                                    backdrop = backdrop,
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            activity?.enterPictureInPictureMode(pipParams(ratio, autoEnter = false))
                                        }
                                    },
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            GlassIconButton(
                                onClick = {
                                    touch()
                                    activity?.requestedOrientation = if (isLandscape) {
                                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                    }
                                },
                                backdrop = backdrop,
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
                                    backdrop = backdrop,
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
                                backdrop = backdrop,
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
                backdrop = backdrop,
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
                backdrop = backdrop,
                visuals = popupVisuals,
                collapseOnSelection = false,
            )
        }
    }
}

/** A round glass button holding one Miuix symbol. */
@Composable
private fun ControlButton(
    icon: top.yukonga.miuix.kmp.symbol.VariableSymbol,
    description: String,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    tint: Color = Color.White,
) {
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop,
        size = ButtonSize,
        style = GlassDefaults.style(true),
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
private fun SeekIcon(forward: Boolean, description: String) {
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

/** Backdrop for audio-only playback: a gradient with the title, so the glass has something to sample. */
@Composable
private fun AudioScene(title: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF22345F), Color(0xFF0A0E1A)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 48.dp),
        )
    }
}

private fun speedLabel(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"

private fun formatTime(ms: Long): String {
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
