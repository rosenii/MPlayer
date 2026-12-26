package com.rosenii.player.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.player.PlaybackModes
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.DanmakuItem
import com.rosenii.player.player.DanmakuLoader
import com.rosenii.player.player.DanmakuRegistry
import com.rosenii.player.player.DanmakuSettings
import com.rosenii.player.player.DragPreview
import com.rosenii.player.player.SkipRules
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.VideoColor
import com.rosenii.player.player.VideoPlayMode
import com.rosenii.player.player.mpvCodecLabel
import com.rosenii.player.player.namesAtmos
import com.rosenii.player.player.namesDolbyVision
import com.rosenii.player.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.ScreenCasting
import top.yukonga.miuix.kmp.symbol.toImageVector
import kotlin.math.roundToInt

/** How a video is fitted into the screen; shared by the player menu and both video surfaces. */
enum class VideoAspect(val ratio: Float? = null) {
    Original,
    Fill,
    Crop,
    Ratio16x9(16f / 9f),
    Ratio4x3(4f / 3f),
    Ratio21x9(21f / 9f),
    Ratio1x1(1f),
    ;

    val gravity: Int
        get() = when (this) {
            Fill -> 1
            Crop -> 2
            else -> 0
        }

    companion object {
        fun fromDefault(value: Int): VideoAspect = when (value) {
            1 -> Fill
            2 -> Crop
            else -> Original
        }
    }
}

private fun signedMs(ms: Long): String = if (ms < 0) "$ms ms" else "+$ms ms"

/** Fits a video of [videoRatio] into the parent according to [aspect] (original / fill / crop / fixed ratio). */
fun Modifier.videoFrame(aspect: VideoAspect, videoRatio: Float): Modifier = layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = constraints.maxHeight
    fun fit(r: Float) = if (w.toFloat() / h > r) (h * r).roundToInt() to h else w to (w / r).roundToInt()
    val ratio = aspect.ratio ?: videoRatio
    val (tw, th) = when (aspect) {
        VideoAspect.Fill -> w to h
        VideoAspect.Crop -> if (w.toFloat() / h > ratio) w to (w / ratio).roundToInt() else (h * ratio).roundToInt() to h
        else -> fit(ratio)
    }
    val placeable = measurable.measure(Constraints.fixed(tw.coerceAtLeast(1), th.coerceAtLeast(1)))
    layout(w, h) { placeable.place((w - tw) / 2, (h - th) / 2) }
}

/** Controls visibility and interaction counter shared by the page and the platform gesture host. */
@Stable
class PlayerPageController {
    var controlsVisible by mutableStateOf(true)
    var interaction by mutableIntStateOf(0)
        private set

    fun touch() {
        interaction++
        controlsVisible = true
    }

    fun toggleControls() {
        controlsVisible = !controlsVisible
        interaction++
    }
}

/**
 * The shared video player page of both builds. It owns the common state (controls visibility, scrubbing, menus,
 * tracks, subtitle style, colour, skip, sleep timer, aspect) and draws the common chrome; platforms provide the
 * video surface, gestures and their own buttons/dialogs through slots.
 */
@Composable
fun SharedVideoPlayerPage(
    playback: PlayerController,
    track: PlayerItem,
    gestureState: VideoGestureState,
    gestureSettings: GestureSettings,
    gestureHost: VideoGestureHost,
    gestureKey: Any? = Unit,
    page: PlayerPageController,
    landscape: Boolean,
    onRotate: () -> Unit,
    onBack: () -> Unit,
    playlist: VideoPlaylist?,
    onPlaylistSelect: (PlaylistEntry) -> Unit,
    videoSurface: @Composable (VideoAspect) -> Unit,
    subtitleOverlay: @Composable () -> Unit = {},
    extraTopActions: @Composable RowScope.() -> Unit = {},
    bottomLeading: @Composable RowScope.() -> Unit = {},
    bottomTrailing: @Composable RowScope.() -> Unit = {},
    extraMenuEntries: (PlayerMenuLabels) -> List<DropdownEntry> = { emptyList() },
    livePanel: @Composable (dismiss: () -> Unit) -> Unit = {},
    layerModifier: Modifier = Modifier,
    controlsBackdrop: Backdrop? = null,
    solidButtons: Boolean = false,
    defaultAspect: Int = 0,
    audioOnly: Boolean = false,
    onListenOnly: ((Boolean) -> Unit)? = null,
    proUnlocked: Boolean = true,
    onProLocked: () -> Unit = {},
    keepScreenOn: Boolean = true,
    onKeepScreenOnChange: ((Boolean) -> Unit)? = null,
    loopVideo: Boolean? = null,
    onLoopVideoChange: ((Boolean) -> Unit)? = null,
    onQueueClick: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    info: PlayerInfo,
    onSaveChannelMode: (Int) -> Unit = {},
    onSaveSkipSwitch: (Boolean) -> Unit = {},
    onSaveSubtitleStyle: (SubtitleStyle) -> Unit = {},
    onSaveVideoColor: (VideoColor) -> Unit = {},
    onSavePlayMode: (VideoPlayMode) -> Unit = {},
    danmakuSettings: DanmakuSettings = DanmakuSettings(),
    onSaveDanmakuSettings: (DanmakuSettings) -> Unit = {},
    dragPreview: DragPreview = DragPreview.Off,
    videoRatio: Float = 16f / 9f,
    /** Behind the picture. A platform that draws the video underneath this page passes a see-through colour. */
    background: Color = Color.Black,
) {
    val labels = playerMenuLabels()
    val caps = playback.capabilities
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(track.id) { page.controlsVisible = true; page.touch() }
    fun touch() = page.touch()
    var scrubbing by remember(track.id) { mutableStateOf<Float?>(null) }
    var lastSliderSecond by remember(track.id) { mutableLongStateOf(-1L) }
    var showMore by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showPlaylist by remember { mutableStateOf(false) }
    var showVolume by remember { mutableStateOf(false) }
    var showAudioTrack by remember(track.id) { mutableStateOf(false) }
    var showChannel by remember { mutableStateOf(false) }
    var showAudioDelay by remember { mutableStateOf(false) }
    var showSubtitleStyle by remember { mutableStateOf(false) }
    var showColor by remember { mutableStateOf(false) }
    var showPrimaryTrack by remember(track.id) { mutableStateOf(false) }
    var showSecondaryTrack by remember(track.id) { mutableStateOf(false) }
    var showSubtitleDelay by remember { mutableStateOf(false) }
    var showDanmakuDialog by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showSleepCustom by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showChannels by remember { mutableStateOf(false) }
    var manualAspect by remember(track.id) { mutableStateOf<VideoAspect?>(null) }
    var primarySubtitleId by remember(track.id) { mutableIntStateOf(0) }
    var secondarySubtitleId by remember(track.id) { mutableIntStateOf(0) }
    // As on the original Android page: the Settings default only applies where it suits the video (a wide video in
    // landscape, a portrait video in portrait); elsewhere the picture keeps its original ratio.
    val defaultAspectApplies = if (videoRatio < 1f) !landscape else landscape
    val aspect = manualAspect ?: if (defaultAspectApplies) VideoAspect.fromDefault(defaultAspect) else VideoAspect.Original
    val previewTimeMs = scrubbing?.takeIf { playback.durationMs > 0L }?.let { (it * playback.durationMs).toLong() }
    val thumbnail by rememberScrubThumbnail(
        url = track.url,
        enabled = dragPreview == DragPreview.Thumbnail && !audioOnly && track.live == null && playback.durationMs > 0L,
        positionMs = previewTimeMs,
        aspect = videoRatio,
    )

    val moreAnchor = rememberGlassPopupAnchor()
    val speedAnchor = rememberGlassPopupAnchor()
    val playlistAnchor = rememberGlassPopupAnchor()
    val isPlaying = playback.status == PlayStatus.Playing
    val isLive = track.live != null
    val danmakuUrl = track.url.takeIf { it.isNotBlank() }?.let(DanmakuRegistry::of)
    var danmaku by remember(track.id) { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    LaunchedEffect(danmakuUrl) {
        danmaku = emptyList()
        if (danmakuUrl != null) danmaku = DanmakuLoader.load(danmakuUrl)
    }
    val menuOpen = showMore || showSpeed || showPlaylist || showVolume || showAudioTrack || showChannel ||
        showAudioDelay || showSubtitleStyle || showColor || showPrimaryTrack || showSecondaryTrack ||
        showSubtitleDelay || showSleep || showSleepCustom || showInfo || showChannels || showDanmakuDialog
    LaunchedEffect(page.controlsVisible, isPlaying, page.interaction, menuOpen, scrubbing) {
        if (page.controlsVisible && isPlaying && !menuOpen && scrubbing == null) {
            delay(4_000L)
            page.controlsVisible = false
        }
    }

    val audio = playback.tracks.filter { !it.isSubtitle }
    val subtitles = playback.tracks.filter { it.isSubtitle }
    LaunchedEffect(
        track.id,
        subtitles.map { it.trackId },
        playback.subtitleStyle.primaryOn,
        playback.subtitleStyle.secondaryOn,
        primarySubtitleId,
        secondarySubtitleId,
    ) {
        if (subtitles.isEmpty()) {
            primarySubtitleId = 0
            secondarySubtitleId = 0
        } else {
            if (subtitles.none { it.trackId == primarySubtitleId }) {
                primarySubtitleId = subtitles.firstOrNull { it.selected }?.trackId ?: subtitles.first().trackId
            }
            if (secondarySubtitleId == primarySubtitleId || subtitles.none { it.trackId == secondarySubtitleId }) {
                secondarySubtitleId = subtitles.firstOrNull { it.trackId != primarySubtitleId }?.trackId ?: 0
            }
        }
        playback.selectSubtitles(
            if (playback.subtitleStyle.primaryOn) primarySubtitleId else 0,
            if (playback.subtitleStyle.secondaryOn) secondarySubtitleId else 0,
        )
    }

    val videoInfo = playback.videoInfo
    val videoTags = remember(videoInfo, track.title) {
        videoInfo?.let {
            VideoTags(
                it.width,
                it.height,
                it.dolbyVision || namesDolbyVision(track.title),
                it.atmos || namesAtmos(track.title),
                mpvCodecLabel(it.codec),
            )
        }
    }
    val hasPlaylist = playlist != null && playlist.entries.size > 1
    val playlistIndex = playlist?.currentIndex ?: -1
    val skipWindows = playback.skipWindows()
    val introEndMs = skipWindows?.introEndMs ?: 0L
    val canSkipIntro = skipWindows != null &&
        SkipRules.canSkipIntro(playback.positionMs, playback.durationMs, skipWindows)
    val canSkipOutro = skipWindows != null &&
        SkipRules.canSkipOutro(playback.positionMs, playback.durationMs, skipWindows)
    val skipIntroLabel = if (track.skipIntroEndMs != null) {
        stringResource(Res.string.skip_intro)
    } else {
        stringResource(Res.string.skip_intro) + " +${playback.skipSettings.introSeconds}s"
    }
    val skipOutroLabel = if (track.creditsStartMs != null) {
        stringResource(Res.string.skip_outro)
    } else {
        stringResource(Res.string.skip_outro) + " -${playback.skipSettings.outroSeconds}s"
    }

    val aspects = VideoAspect.entries.map { mode ->
        when (mode) {
            VideoAspect.Original -> stringResource(Res.string.player_aspect_original)
            VideoAspect.Fill -> stringResource(Res.string.player_aspect_fill)
            VideoAspect.Crop -> stringResource(Res.string.player_aspect_crop)
            VideoAspect.Ratio16x9 -> "16:9"
            VideoAspect.Ratio4x3 -> "4:3"
            VideoAspect.Ratio21x9 -> "21:9"
            VideoAspect.Ratio1x1 -> "1:1"
        }
    }
    val videoMode = PlaybackModes.videoPlayMode(playback.playMode)
    val modeLabels = VideoPlayMode.entries.map { mode ->
        stringResource(
            when (mode) {
                VideoPlayMode.RepeatOne -> Res.string.player_mode_repeat_one
                VideoPlayMode.RepeatAll -> Res.string.player_mode_repeat_all
                VideoPlayMode.Shuffle -> Res.string.player_mode_shuffle
                VideoPlayMode.Stop -> Res.string.player_mode_stop
            },
        )
    }
    val channelNames = listOf(
        stringResource(Res.string.audio_channels_auto),
        stringResource(Res.string.audio_channels_stereo),
        stringResource(Res.string.audio_channels_mono),
    )
    val noSubtitle = stringResource(Res.string.subtitle_none)
    val speedLabel = playerSpeedLabel(playback.speed)
    val timerMinutes = playback.sleepTimerMinutes.takeIf { it > 0 }
    val sleepMenu = SleepMenu(
        minuteLabels = SleepTimerMinutes.map { stringResource(Res.string.music_sleep_minutes, it) },
        selectedMinutes = timerMinutes,
        onStart = { playback.startSleepTimer(it) },
        onCustom = { showMore = false; showSleepCustom = true },
        onCancel = { playback.cancelSleepTimer() },
    )
    val sleepSummary = if (timerMinutes != null && playback.sleepRemainingMinutes > 0) {
        stringResource(Res.string.music_sleep_running, playback.sleepRemainingMinutes)
    } else {
        null
    }
    val style = playback.subtitleStyle
    val moreMenu = VideoMoreMenu(
        aspect = MenuPicker(aspects, aspect.ordinal) { manualAspect = VideoAspect.entries[it] },
        audioTrack = if (audio.size > 1) {
            MenuLink(audio.firstOrNull { it.selected }?.label ?: audio.first().label) {
                showMore = false
                showAudioTrack = true
            }
        } else {
            null
        },
        audioChannels = if (caps.audioChannels) {
            MenuLink(channelNames[playback.channelMode.coerceIn(0, 2)]) {
                showMore = false
                showChannel = true
            }
        } else {
            null
        },
        audioDelay = if (caps.audioDelay) {
            MenuLink(signedMs(playback.audioDelayMs)) {
                showMore = false
                showAudioDelay = true
            }
        } else {
            null
        },
        primarySubtitle = if (!caps.subtitleStyle) {
            null
        } else {
            MenuToggle(style.primaryOn) {
                val next = style.copy(primaryOn = !style.primaryOn)
                playback.setSubtitleStyle(next)
                onSaveSubtitleStyle(next)
            }
        },
        secondarySubtitle = if (!caps.subtitleStyle) {
            null
        } else {
            MenuToggle(style.secondaryOn) {
                val next = style.copy(secondaryOn = !style.secondaryOn)
                playback.setSubtitleStyle(next)
                onSaveSubtitleStyle(next)
            }
        },
        subtitleStyle = if (caps.subtitleStyle) {
            MenuLink {
                showMore = false
                if (proUnlocked) showSubtitleStyle = true else onProLocked()
            }
        } else {
            null
        },
        colorEqualizer = if (caps.videoColor) {
            MenuLink {
                showMore = false
                showColor = true
            }
        } else {
            null
        },
        primaryTrack = MenuLink(subtitles.firstOrNull { it.trackId == primarySubtitleId }?.label ?: noSubtitle) {
            showMore = false
            showPrimaryTrack = true
        },
        secondaryTrack = if (!caps.secondarySubtitles) {
            null
        } else {
            MenuLink(subtitles.firstOrNull { it.trackId == secondarySubtitleId }?.label ?: noSubtitle) {
                showMore = false
                showSecondaryTrack = true
            }
        },
        subtitleDelay = if (!caps.subtitleDelay) {
            null
        } else {
            MenuLink {
                showMore = false
                showSubtitleDelay = true
            }
        },
        danmakuShow = if (danmakuUrl != null) {
            MenuToggle(danmakuSettings.on) {
                onSaveDanmakuSettings(danmakuSettings.copy(on = !danmakuSettings.on))
            }
        } else {
            null
        },
        danmakuSettings = if (danmakuUrl != null) {
            MenuLink {
                showMore = false
                showDanmakuDialog = true
            }
        } else {
            null
        },
        playMode = MenuPicker(modeLabels, videoMode.ordinal) { index ->
            val mode = VideoPlayMode.entries[index]
            playback.playMode = PlaybackModes.queueMode(mode)
            onSavePlayMode(mode)
        },
        keepScreenOn = if (onKeepScreenOnChange != null) {
            MenuToggle(keepScreenOn) { onKeepScreenOnChange(!keepScreenOn) }
        } else {
            null
        },
        skipIntroOutro = if (isLive) {
            null
        } else {
            MenuToggle(playback.skipIntroOutro) {
                playback.setSkipIntroOutro(!playback.skipIntroOutro)
                onSaveSkipSwitch(playback.skipIntroOutro)
            }
        },
    )
    val moreEntries = videoMoreEntries(labels, moreMenu) + extraMenuEntries(labels)
    val popupVisuals = GlassPopupDefaults.visuals(style = AppGlass.style(true))
    val anyDialog = showAudioTrack || showChannel || showAudioDelay || showSubtitleStyle || showColor ||
        showPrimaryTrack || showSecondaryTrack || showSubtitleDelay || showSleep || showSleepCustom ||
        showInfo || showDanmakuDialog

    SharedVideoPlayerScene(
        background = background,
        sceneModifier = Modifier.fillMaxSize().then(layerModifier).videoGestures(gestureState, gestureSettings, gestureHost, gestureKey),
        surface = {
            videoSurface(aspect)
        },
        overlays = {
            subtitleOverlay()
            if (danmakuSettings.on && danmaku.isNotEmpty()) {
                DanmakuOverlay(
                    items = danmaku,
                    positionMs = { playback.positionMs },
                    settings = danmakuSettings,
                )
            }
        },
        content = {
            SharedVideoControls(
                title = track.title,
                isPlaying = isPlaying,
                isLoading = playback.status == PlayStatus.Loading || playback.buffering,
                error = if (playback.status == PlayStatus.Failed) playback.error ?: "" else null,
                positionMs = playback.positionMs,
                durationMs = playback.durationMs,
                knownDuration = playback.durationMs > 0L,
                dragFraction = scrubbing,
                controlsVisible = page.controlsVisible,
                onScrub = { fraction ->
                    touch()
                    val second = (fraction * playback.durationMs).toLong() / 1000
                    if (gestureSettings.hapticSliderDrag && second != lastSliderSecond) {
                        lastSliderSecond = second
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    scrubbing = fraction
                },
                onScrubFinished = {
                    val fraction = scrubbing
                    if (fraction != null && playback.durationMs > 0L) {
                        playback.seekToMs((fraction * playback.durationMs).toLong())
                    }
                    scrubbing = null
                },
                onSeekBy = {
                    touch()
                    playback.seekByMs(it)
                },
                onTogglePlay = {
                    touch()
                    playback.toggle()
                },
                onBack = onBack,
                onMore = {
                    touch()
                    showMore = !showMore
                },
                backdrop = controlsBackdrop,
                solidButtons = solidButtons,
                moreModifier = Modifier.glassPopupAnchor(moreAnchor, cornerRadius = ButtonSize / 2, floating = true),
                moreContentModifier = Modifier.glassPopupAnchorContent(moreAnchor),
                showProgress = !isLive,
                bufferedFraction = if (track.localPath == null && playback.durationMs > 0L) {
                    (playback.bufferedMs.toFloat() / playback.durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                },
                titleContent = {
                    VideoTitleRow(track.title, hasPlaylist, playlistAnchor) {
                        touch()
                        showPlaylist = !showPlaylist
                    }
                    if (videoTags != null && videoTags.hasBadges) {
                        VideoBadges(tags = videoTags, modifier = Modifier.padding(top = 2.dp), color = Color.White)
                    }
                },
                actions = {
                    extraTopActions()
                    Spacer(Modifier.width(8.dp))
                    VideoTopActions(
                        backdrop = controlsBackdrop,
                        solid = solidButtons,
                        listenOnly = audioOnly,
                        onListenOnly = onListenOnly?.let { listener -> { listener(!audioOnly) } },
                        onChannels = if (isLive) {
                            {
                                touch()
                                showChannels = true
                            }
                        } else {
                            null
                        },
                    )
                },
                sideButton = if (isLive || hasPlaylist) {
                    { forward ->
                        if (isLive) {
                            Spacer(Modifier.size(PlayerSeekButtonSize))
                        } else {
                            val target = if (forward) playlistIndex + 1 else playlistIndex - 1
                            val entry = playlist?.entries?.getOrNull(target)
                            PlaylistSideButton(
                                forward = forward,
                                enabled = entry != null,
                                backdrop = controlsBackdrop,
                                solid = solidButtons,
                                onClick = {
                                    touch()
                                    if (entry != null) onPlaylistSelect(entry)
                                },
                            )
                        }
                    }
                } else {
                    null
                },
                aboveProgress = {
                    if (previewTimeMs != null && !isLive && dragPreview != DragPreview.Off) {
                        ScrubPreviewBubble(
                            timeMs = previewTimeMs,
                            thumbnail = if (dragPreview == DragPreview.Thumbnail) thumbnail else null,
                            aspect = videoRatio,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
                        )
                    }
                    if (isLive) {
                        LiveBadgeRow(
                            group = track.live?.channel?.group.orEmpty(),
                            sourceIndex = track.live?.sourceIndex ?: 0,
                            sourceCount = track.live?.channel?.urls?.size ?: 0,
                        )
                    }
                },
                bottomActions = {
                    VideoBottomActions(
                        backdrop = controlsBackdrop,
                        solid = solidButtons,
                        volume = playback.volume,
                        onVolumeClick = {
                            touch()
                            showVolume = !showVolume
                        },
                        speed = if (isLive) null else playback.speed,
                        speedAnchor = speedAnchor,
                        onSpeedClick = {
                            touch()
                            showSpeed = !showSpeed
                        },
                        landscape = landscape,
                        onRotate = {
                            touch()
                            onRotate()
                        },
                        leading = bottomLeading,
                        trailing = bottomTrailing,
                    )
                },
                overlay = {
                    VideoVolumePanel(showVolume, playback.volume, controlsBackdrop) { playback.setVolume(it) }
                },
                skipIntroLabel = if (canSkipIntro) skipIntroLabel else null,
                onSkipIntro = if (canSkipIntro) ({ playback.seekToMs(introEndMs) }) else null,
                skipOutroLabel = if (canSkipOutro) skipOutroLabel else null,
                onSkipOutro = if (canSkipOutro) ({ playback.seekToMs(playback.durationMs) }) else null,
            )
            gestureState.hud?.let { current ->
                GestureHudPill(
                    hud = current,
                    backdrop = controlsBackdrop,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 72.dp),
                )
            }
            if (showChannels) livePanel { showChannels = false }
            GlassIconDropdownMenu(
                show = showSpeed,
                onDismissRequest = { showSpeed = false },
                anchor = speedAnchor,
                anchorContent = {
                    Text(text = speedLabel, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                },
                entries = choiceEntries(PlayerSpeedChoices.map(::playerSpeedLabel), PlayerSpeedChoices.indexOfFirst { kotlin.math.abs(it - playback.speed) < 0.01f }) { index ->
                    gestureState.forgetSpeedToggle()
                    playback.setSpeed(PlayerSpeedChoices[index])
                    showSpeed = false
                },
                backdrop = controlsBackdrop,
                visuals = popupVisuals,
                horizontalAlignment = Alignment.CenterHorizontally,
                collapseOnSelection = true,
            )
            VideoPlaylistMenu(
                show = showPlaylist,
                playlist = playlist,
                onDismissRequest = { showPlaylist = false },
                onSelect = { entry ->
                    showPlaylist = false
                    onPlaylistSelect(entry)
                },
                anchor = playlistAnchor,
                backdrop = controlsBackdrop,
                visuals = popupVisuals,
            )
            GlassIconDropdownMenu(
                show = showMore,
                onDismissRequest = { showMore = false },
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
                backdrop = controlsBackdrop,
                visuals = popupVisuals,
                collapseOnSelection = false,
            )
            if (anyDialog) {
                ShellHost(modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent) {
                    ChoiceDialog(
                        show = showAudioTrack,
                        onDismiss = { showAudioTrack = false },
                        backdrop = controlsBackdrop,
                        title = labels.audioTrack,
                        options = audio.map { it.label },
                        selectedIndex = audio.indexOfFirst { it.selected },
                        onSelect = { index ->
                            audio.getOrNull(index)?.let { playback.selectTrack(it.trackId, false) }
                            showAudioTrack = false
                        },
                    )
                    ChoiceDialog(
                        show = showChannel,
                        onDismiss = { showChannel = false },
                        backdrop = controlsBackdrop,
                        title = labels.audioChannels,
                        options = channelNames,
                        selectedIndex = playback.channelMode,
                        onSelect = { mode ->
                            playback.setChannelMode(mode)
                            onSaveChannelMode(mode)
                            showChannel = false
                        },
                    )
                    OffsetAdjustDialog(
                        show = showAudioDelay,
                        onDismiss = { showAudioDelay = false },
                        backdrop = controlsBackdrop,
                        title = labels.audioDelay,
                        offsetMs = playback.audioDelayMs,
                        onOffsetChange = playback::setAudioDelay,
                        steps = listOf(-100L, -50L, 50L, 100L),
                        valueText = { signedMs(it) },
                        stepText = { if (it > 0) "+$it" else "$it" },
                    )
                    SubtitleStyleDialog(
                        show = showSubtitleStyle,
                        onDismiss = { showSubtitleStyle = false },
                        backdrop = controlsBackdrop,
                        style = style,
                        onStyleChange = {
                            playback.setSubtitleStyle(it)
                            onSaveSubtitleStyle(it)
                        },
                    )
                    ColorEqualizerDialog(
                        show = showColor,
                        onDismiss = { showColor = false },
                        backdrop = controlsBackdrop,
                        color = playback.videoColor,
                        onColorChange = { playback.setVideoColor(it) },
                        onCommit = {
                            val color = playback.videoColor
                            onSaveVideoColor(color)
                            showColor = false
                        },
                    )
                    ChoiceDialog(
                        show = showPrimaryTrack,
                        onDismiss = { showPrimaryTrack = false },
                        backdrop = controlsBackdrop,
                        title = labels.primaryTrack,
                        options = subtitles.map { it.label },
                        selectedIndex = subtitles.indexOfFirst { it.trackId == primarySubtitleId },
                        onSelect = { index ->
                            val id = subtitles.getOrNull(index)?.trackId ?: 0
                            if (id == secondarySubtitleId) secondarySubtitleId = primarySubtitleId
                            primarySubtitleId = id
                            showPrimaryTrack = false
                        },
                    )
                    ChoiceDialog(
                        show = showSecondaryTrack,
                        onDismiss = { showSecondaryTrack = false },
                        backdrop = controlsBackdrop,
                        title = labels.secondaryTrack,
                        options = subtitles.map { it.label },
                        selectedIndex = subtitles.indexOfFirst { it.trackId == secondarySubtitleId },
                        onSelect = { index ->
                            val id = subtitles.getOrNull(index)?.trackId ?: 0
                            if (id == primarySubtitleId) primarySubtitleId = secondarySubtitleId
                            secondarySubtitleId = id
                            showSecondaryTrack = false
                        },
                    )
                    OffsetAdjustDialog(
                        show = showSubtitleDelay,
                        onDismiss = { showSubtitleDelay = false },
                        backdrop = controlsBackdrop,
                        title = labels.subtitleDelay,
                        offsetMs = playback.subtitleDelayMs,
                        onOffsetChange = playback::setSubtitleDelay,
                    )
                    SleepCustomDialog(
                        show = showSleepCustom,
                        onDismiss = { showSleepCustom = false },
                        backdrop = controlsBackdrop,
                        onConfirm = { minutes ->
                            playback.startSleepTimer(minutes)
                            showSleepCustom = false
                        },
                    )
                    PlayerInfoSheet(
                        show = showInfo,
                        onDismiss = { showInfo = false },
                        backdrop = controlsBackdrop,
                        info = info,
                    )
                    DanmakuSettingsDialog(
                        show = showDanmakuDialog,
                        onDismiss = { showDanmakuDialog = false },
                        backdrop = controlsBackdrop,
                        settings = danmakuSettings,
                        onChange = onSaveDanmakuSettings,
                    )
                }
            }
        },
    )
}
