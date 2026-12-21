package com.rosenii.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.resources.*
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.TimedText
import com.rosenii.player.ui.TimedTextLine
import com.rosenii.player.ui.effect.BgEffectBackground
import com.rosenii.player.ui.formatDuration
import org.jetbrains.compose.resources.stringResource
import platform.UIKit.UIApplication
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PlayerSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private val PlayerSpeedLabels = listOf("0.5×", "0.75×", "1.0×", "1.25×", "1.5×", "2.0×")
private val SleepChoices = listOf(0, 15, 30, 45, 60, 90, 120)

@Composable
private fun playModeLabel(mode: IosPlayMode): String = stringResource(
    when (mode) {
        IosPlayMode.Sequential -> Res.string.music_mode_sequential
        IosPlayMode.RepeatAll -> Res.string.music_mode_repeat_all
        IosPlayMode.RepeatOne -> Res.string.music_mode_repeat_one
        IosPlayMode.Shuffle -> Res.string.music_mode_shuffle
    },
)

/** The full-screen player route: a video surface for videos, the cover/lyrics layout for songs and "Listen only". */
@Composable
fun IosPlayerScreen(
    state: IosAppState,
    onBack: () -> Unit,
) {
    val playback = state.playback
    val track = playback.currentTrack
    var showMore by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var scrubbing by remember(track?.id) { mutableStateOf<Float?>(null) }
    val backdrop = rememberLayerBackdrop()

    if (track == null) {
        IosSubPage(title = stringResource(Res.string.music_now_playing), onBack = onBack) { padding, _, listState, scrollBehavior ->
            com.rosenii.player.ui.PageList(listState, scrollBehavior, padding) {
                item(key = "player-empty") {
                    Card(modifier = Modifier.padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(top = 12.dp)) {
                        BasicComponent(title = stringResource(Res.string.ios_queue_empty))
                    }
                }
            }
        }
        return
    }

    val local = remember(track.localFileName, state.library) {
        track.localFileName?.let { name -> state.library.firstOrNull { it.fileName == name } }
    }
    val artwork = remember(local?.path, local?.sizeBytes) {
        local?.path?.let { MediaStorage.artwork(it) }
    }
    val timedLines = remember(local?.lyricsPath, local?.sizeBytes) {
        local?.lyricsPath?.let { path ->
            MediaStorage.readText(path)?.let { raw -> TimedText.parse(raw) }
        } ?: emptyList()
    }

    DisposableEffect(track.id, state.playbackSettings.keepScreenOn, state.audioOnly) {
        val keepOn = track.isVideo && !state.audioOnly && state.playbackSettings.keepScreenOn
        UIApplication.sharedApplication.idleTimerDisabled = keepOn
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }

    val musicLayout = !track.isVideo || state.audioOnly
    Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
    if (musicLayout) {
        IosMusicPlayerContent(
            state = state,
            track = track,
            artwork = artwork,
            timedLines = timedLines,
            scrubbing = scrubbing,
            onScrubbing = { scrubbing = it },
            onBack = onBack,
            onMore = { showMore = true },
            onQueue = { showQueue = true },
            onSleep = { showSleep = true },
            onInfo = { showInfo = true },
            remainingSleep = state.remainingMinutes,
        )
    } else {
        IosVideoPlayerContent(
            state = state,
            track = track,
            timedLines = timedLines,
            scrubbing = scrubbing,
            onScrubbing = { scrubbing = it },
            onBack = onBack,
            onMore = { showMore = true },
        )
    }
    }

    val currentFile = track.localFileName
    IosPlayerMoreSheet(
        show = showMore,
        backdrop = backdrop,
        state = state,
        track = track,
        isVideo = track.isVideo,
        hasPlaylistAction = currentFile != null,
        onDismiss = { showMore = false },
        onQueue = {
            showMore = false
            showQueue = true
        },
        onSleep = {
            showMore = false
            showSleep = true
        },
        onInfo = {
            showMore = false
            showInfo = true
        },
        onAddToPlaylist = {
            showMore = false
            showPlaylistPicker = true
        },
    )
    val live = track.live
    if (showQueue && live != null) {
        androidx.compose.ui.window.Popup(onDismissRequest = { showQueue = false }) {
            com.rosenii.player.ui.LiveChannelPanel(
                session = live,
                onSelect = { index -> playback.selectLive(index); showQueue = false },
                onNextSource = {
                    val count = live.channel?.urls?.size ?: 0
                    if (count > 1) playback.selectLive(live.index, (live.sourceIndex + 1) % count)
                },
                onDismiss = { showQueue = false },
            )
        }
    }
    IosQueueSheet(
        show = showQueue && live == null,
        backdrop = backdrop,
        playback = playback,
        onDismiss = { showQueue = false },
    )
    IosSleepSheet(
        show = showSleep,
        selected = state.sleepTimer?.minutes ?: 0,
        backdrop = backdrop,
        onDismiss = { showSleep = false },
        onSelect = { minutes ->
            state.sleepTimer = if (minutes <= 0) null else IosAppState.SleepTimer(minutes)
            showSleep = false
        },
    )
    IosInfoSheet(
        show = showInfo,
        backdrop = backdrop,
        track = track,
        local = local,
        durationMs = if (playback.durationMs > 0L) playback.durationMs else track.durationMs,
        onDismiss = { showInfo = false },
    )
    IosPlaylistPickerSheet(
        show = showPlaylistPicker,
        playlists = state.collections.playlists,
        backdrop = backdrop,
        onDismiss = { showPlaylistPicker = false },
        onPick = { playlist ->
            currentFile?.let { state.collections.addToPlaylist(playlist.id, listOf(it), nowMs()) }
            showPlaylistPicker = false
        },
        onCreate = {
            showPlaylistPicker = false
            showCreatePlaylist = true
        },
    )
    IosPlaylistNameDialog(
        show = showCreatePlaylist,
        title = stringResource(Res.string.playlists_create),
        initial = "",
        confirmText = stringResource(Res.string.playlists_create_confirm),
        backdrop = backdrop,
        onDismiss = { showCreatePlaylist = false },
        onConfirm = { name ->
            val playlist = state.collections.createPlaylist(name, nowMs())
            currentFile?.let { state.collections.addToPlaylist(playlist.id, listOf(it), nowMs()) }
            showCreatePlaylist = false
        },
    )
}

@Composable
private fun PlayerChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun PlayerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Int = 44,
    dark: Boolean = false,
) {
    if (dark) {
        Box(
            modifier = Modifier
                .size(size.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size((size * 0.65f).dp),
            )
        }
    } else {
        GlassIconButton(onClick = onClick) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size((size * 0.65f).dp),
            )
        }
    }
}

@Composable
private fun IosPlayerProgress(
    playback: IosPlaybackManager,
    scrubbing: Float?,
    onScrubbing: (Float?) -> Unit,
    light: Boolean,
) {
    val duration = playback.durationMs
    // A tap may end before Compose has recomposed with the new drag fraction.
    val lastDrag = remember(playback.currentTrack?.id) { mutableStateOf<Float?>(null) }
    val timeColor = if (light) Color.White else MiuixTheme.colorScheme.onSurfaceVariantSummary
    Column(modifier = Modifier.fillMaxWidth()) {
        com.rosenii.player.ui.PlaybackSeekBar(
            positionMs = playback.positionMs, durationMs = duration, dragFraction = scrubbing,
            enabled = duration > 0 && playback.currentTrack?.live == null,
            onSeekDrag = { lastDrag.value = it; onScrubbing(it) },
            onSeekFinished = {
                lastDrag.value?.let { playback.seekToMs((it * duration).toLong()) }
                lastDrag.value = null
                onScrubbing(null)
            },
            backdrop = null, style = com.rosenii.player.ui.AppGlass.style(light),
            accentLight = if (light) Color.White else MiuixTheme.colorScheme.primary,
            trackColor = timeColor.copy(alpha = 0.2f),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = formatDuration(if (scrubbing != null) (scrubbing * duration).toLong() else playback.positionMs),
                color = timeColor,
                fontSize = 12.sp,
            )
            Text(text = formatDuration(duration), color = timeColor, fontSize = 12.sp)
        }
    }
}

@Composable
private fun IosVideoPlayerContent(
    state: IosAppState,
    track: IosTrack,
    timedLines: List<TimedTextLine>,
    scrubbing: Float?,
    onScrubbing: (Float?) -> Unit,
    onBack: () -> Unit,
    onMore: () -> Unit,
) {
    val playback = state.playback
    var controlsVisible by remember(track.id) { mutableStateOf(true) }
    val subtitle = TimedText.active(timedLines, playback.positionMs)
    val introMs = state.playbackSettings.skipIntroSec * 1000L
    val outroMs = state.playbackSettings.skipOutroSec * 1000L
    val canSkipIntro = introMs > 0L && playback.positionMs < introMs && playback.durationMs > introMs + 1_000L
    val canSkipOutro = outroMs > 0L && playback.durationMs > outroMs + 1_000L && playback.positionMs < playback.durationMs - outroMs
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        IosVideoSurface(
            player = playback.player,
            aspect = state.playbackSettings.defaultAspect,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(track.id) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            controlsVisible = true
                            when {
                                offset.x < size.width / 3f -> playback.seekByMs(-10_000L)
                                offset.x > size.width * 2f / 3f -> playback.seekByMs(10_000L)
                                else -> playback.toggle()
                            }
                        },
                    )
                },
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                color = Color.White,
                fontSize = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 28.dp)
                    .padding(bottom = if (controlsVisible) 150.dp else 36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        if (controlsVisible) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerIconButton(MiuixIcons.Symbol.Back.toImageVector(), stringResource(Res.string.player_back), onBack, dark = true)
                    Text(
                        text = track.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    PlayerIconButton(MiuixIcons.Symbol.More.toImageVector(), stringResource(Res.string.player_more), onMore, dark = true)
                }
                if (playback.status == PlayStatus.Failed) {
                    Text(
                        text = playback.error ?: "",
                        color = Color(0xFFFF7676),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PlayerIconButton(
                        icon = if (playback.status == PlayStatus.Playing || playback.status == PlayStatus.Loading) {
                            MiuixIcons.Symbol.Pause.toImageVector()
                        } else {
                            MiuixIcons.Symbol.Play.toImageVector()
                        },
                        contentDescription = stringResource(
                            if (playback.status == PlayStatus.Playing || playback.status == PlayStatus.Loading) Res.string.player_pause else Res.string.player_play,
                        ),
                        onClick = playback::toggle,
                        size = 76,
                        dark = true,
                    )
                }
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    if (canSkipIntro || canSkipOutro) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (canSkipIntro) {
                                PlayerChip(stringResource(Res.string.skip_intro) + " +${state.playbackSettings.skipIntroSec}s", onClick = { playback.seekToMs(introMs) })
                            }
                            if (canSkipOutro) {
                                PlayerChip(stringResource(Res.string.skip_outro) + " -${state.playbackSettings.skipOutroSec}s", onClick = { playback.seekToMs(playback.durationMs - outroMs) })
                            }
                        }
                    }
                    IosPlayerProgress(playback, scrubbing, onScrubbing, light = true)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerChip(stringResource(Res.string.music_previous), onClick = playback::previous)
                        PlayerChip(playModeLabel(playback.playMode), onClick = playback::cyclePlayMode)
                        PlayerChip(stringResource(Res.string.music_next), onClick = playback::next)
                    }
                }
            }
        }
    }
}

@Composable
private fun IosMusicPlayerContent(
    state: IosAppState,
    track: IosTrack,
    artwork: platform.Foundation.NSData?,
    timedLines: List<TimedTextLine>,
    scrubbing: Float?,
    onScrubbing: (Float?) -> Unit,
    onBack: () -> Unit,
    onMore: () -> Unit,
    onQueue: () -> Unit,
    onSleep: () -> Unit,
    onInfo: () -> Unit,
    remainingSleep: Int,
) {
    val playback = state.playback
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val topColor = if (isDark) Color(0xFF1B1B2F) else Color(0xFFE8E5FF)
    val background = Brush.verticalGradient(listOf(topColor, MiuixTheme.colorScheme.background))
    val lyricIndex = TimedText.indexAt(timedLines, playback.positionMs)
    val lyricsState = rememberLazyListState()
    LaunchedEffect(lyricIndex, timedLines) {
        if (lyricIndex >= 0) lyricsState.animateScrollToItem((lyricIndex - 2).coerceAtLeast(0))
    }
    val duration = if (playback.durationMs > 0L) playback.durationMs else track.durationMs


    Box(modifier = Modifier.fillMaxSize().background(background)) {
        BgEffectBackground(
            dynamicBackground = state.layout.musicFlowBackground,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerIconButton(MiuixIcons.Symbol.Back.toImageVector(), stringResource(Res.string.player_back), onBack)
                    Text(
                        text = stringResource(Res.string.music_now_playing),
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    PlayerIconButton(MiuixIcons.Symbol.More.toImageVector(), stringResource(Res.string.player_more), onMore)
                }

                com.rosenii.player.ui.AdaptiveMusicBody(
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp),
                    artwork = { size ->
                        val coverModifier = size.clip(RoundedCornerShape(24.dp))
                        if (artwork != null) {
                            IosArtworkView(data = artwork, modifier = coverModifier)
                        } else {
                            Box(
                                modifier = coverModifier.background(MiuixTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Music1.toImageVector(),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.size(84.dp),
                                )
                            }
                        }
                    },
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = track.title,
                            color = MiuixTheme.colorScheme.onSurface,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.artist ?: track.album ?: (if (track.remote) stringResource(Res.string.ios_stream_title) else ""),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    if (timedLines.isNotEmpty()) {
                        LazyColumn(
                            state = lyricsState,
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            itemsIndexed(timedLines) { index, line ->
                                Text(
                                    text = line.text,
                                    color = if (index == lyricIndex) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    fontSize = if (index == lyricIndex) 17.sp else 14.sp,
                                    fontWeight = if (index == lyricIndex) FontWeight.SemiBold else FontWeight.Normal,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { playback.seekToMs(line.startMs) }
                                        .padding(vertical = 6.dp),
                                )
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (playback.status == PlayStatus.Loading) stringResource(Res.string.player_loading) else stringResource(Res.string.music_lyrics_empty),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 14.sp,
                            )
                        }
                    }

                    if (state.layout.musicMiniLyrics) {
                        val mini = timedLines.getOrNull(lyricIndex)?.text
                        if (!mini.isNullOrBlank()) {
                            Text(
                                text = mini,
                                color = MiuixTheme.colorScheme.primary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            )
                        }
                    }

                    if (playback.status == PlayStatus.Failed) {
                        Text(
                            text = playback.error ?: "",
                            color = MiuixTheme.colorScheme.error,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    IosPlayerProgress(playback, scrubbing, onScrubbing, light = false)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerIconButton(MiuixIcons.Symbol.ChevronBackward.toImageVector(), stringResource(Res.string.music_previous), playback::previous, size = 44)
                        PlayerIconButton(
                            icon = if (playback.status == PlayStatus.Playing || playback.status == PlayStatus.Loading) {
                                MiuixIcons.Symbol.Pause.toImageVector()
                            } else {
                                MiuixIcons.Symbol.Play.toImageVector()
                            },
                            contentDescription = stringResource(
                                if (playback.status == PlayStatus.Playing || playback.status == PlayStatus.Loading) Res.string.player_pause else Res.string.player_play,
                            ),
                            onClick = playback::toggle,
                            size = 64,
                        )
                        PlayerIconButton(MiuixIcons.Symbol.ChevronForward.toImageVector(), stringResource(Res.string.music_next), playback::next, size = 44)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(text = stringResource(Res.string.music_queue), onClick = onQueue)
                        TextButton(
                            text = if (remainingSleep > 0) stringResource(Res.string.music_sleep_running, remainingSleep.toInt()) else stringResource(Res.string.music_sleep_timer),
                            onClick = onSleep,
                        )
                        TextButton(text = stringResource(Res.string.music_info), onClick = onInfo)
                    }
                }
            }
        }
    }
}

@Composable
private fun IosPlayerMoreSheet(
    show: Boolean,
    backdrop: Backdrop,
    state: IosAppState,
    track: IosTrack,
    isVideo: Boolean,
    hasPlaylistAction: Boolean,
    onDismiss: () -> Unit,
    onQueue: () -> Unit,
    onSleep: () -> Unit,
    onInfo: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    val playback = state.playback
    val speedIndex = PlayerSpeeds.indexOfFirst { kotlin.math.abs(it - playback.speed) < 0.01f }.coerceAtLeast(0)
    val aspectItems = listOf(
        stringResource(Res.string.player_aspect_original),
        stringResource(Res.string.player_aspect_fill),
        stringResource(Res.string.player_aspect_crop),
    )
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = track.title,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Card {
                GlassDropdownPreference(
                    title = stringResource(Res.string.player_speed),
                    items = PlayerSpeedLabels,
                    selectedIndex = speedIndex,
                    onSelectedIndexChange = { playback.setSpeed(PlayerSpeeds.getOrElse(it) { 1f }) },
                    backdrop = backdrop,
                )
                if (isVideo) {
                    GlassDropdownPreference(
                        title = stringResource(Res.string.player_aspect_ratio),
                        items = aspectItems,
                        selectedIndex = state.playbackSettings.defaultAspect,
                        onSelectedIndexChange = {
                            state.updatePlaybackSettings(state.playbackSettings.copy(defaultAspect = it.coerceIn(0, 2)))
                        },
                        backdrop = backdrop,
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.player_audio_only),
                        summary = stringResource(Res.string.player_listening),
                        checked = state.audioOnly,
                        onCheckedChange = { state.audioOnly = it },
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.ios_loop_video),
                        checked = state.playbackSettings.loopVideo,
                        onCheckedChange = { state.updatePlaybackSettings(state.playbackSettings.copy(loopVideo = it)) },
                    )
                }
                BasicComponent(
                    title = stringResource(Res.string.player_play_mode),
                    summary = playModeLabel(playback.playMode),
                    onClick = playback::cyclePlayMode,
                )
                BasicComponent(title = stringResource(if (track.live != null) Res.string.live_channels else Res.string.music_queue), onClick = onQueue)
                BasicComponent(title = stringResource(Res.string.music_sleep_timer), onClick = onSleep)
                BasicComponent(title = stringResource(Res.string.music_info), onClick = onInfo)
                if (hasPlaylistAction) {
                    BasicComponent(title = stringResource(Res.string.ios_add_to_playlist), onClick = onAddToPlaylist)
                }
            }
        }
    }
}

@Composable
private fun IosQueueSheet(
    show: Boolean,
    backdrop: Backdrop,
    playback: IosPlaybackManager,
    onDismiss: () -> Unit,
) {
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.music_queue),
    ) {
        val queue = playback.queue
        if (queue.isEmpty()) {
            Text(
                text = stringResource(Res.string.ios_queue_empty),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            )
        } else {
            val rows = remember(queue) {
                val seen = mutableMapOf<String, Int>()
                queue.map { track ->
                    val nth = (seen[track.id] ?: 0) + 1
                    seen[track.id] = nth
                    com.rosenii.player.ui.QueueEntry("${track.id}#$nth", track.localPath, track.title, track.artist)
                }
            }
            var selecting by remember(show) { mutableStateOf(false) }
            var selected by remember(show, rows) { mutableStateOf(emptySet<String>()) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                TextButton(text = stringResource(if (selecting) Res.string.action_cancel else Res.string.network_select),
                    onClick = { selecting = !selecting; selected = emptySet() })
                com.rosenii.player.ui.MusicQueueList(
                    entries = rows, currentIndex = playback.currentIndex, selecting = selecting, selected = selected,
                    onItemClick = { index -> playback.playQueue(queue, index); onDismiss() },
                    onToggleSelect = { key -> selected = if (key in selected) selected - key else selected + key },
                    onMove = playback::moveTrack,
                    titleColor = MiuixTheme.colorScheme.onSurface,
                    subColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    accentColor = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                )
                if (selecting) com.rosenii.player.ui.SelectionActionBar(
                    visible = true, backdrop = backdrop, selectedCount = selected.size,
                    onSelectAll = { selected = rows.mapTo(mutableSetOf()) { it.key } },
                    onInvert = { selected = rows.mapTo(mutableSetOf()) { it.key } - selected },
                    onDelete = {
                        playback.removeTracks(rows.indices.filter { rows[it].key in selected }.toSet())
                        selecting = false
                        if (playback.queue.isEmpty()) onDismiss()
                    },
                    onCancel = { selecting = false; selected = emptySet() },
                )
            }
        }
    }
}

@Composable
private fun IosSleepSheet(
    selected: Int,
    show: Boolean,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.music_sleep_timer),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Card {
                SleepChoices.forEach { minutes ->
                    BasicComponent(
                        title = (if (selected == minutes) "✓  " else "") +
                            (if (minutes == 0) stringResource(Res.string.music_sleep_off) else stringResource(Res.string.music_sleep_minutes, minutes)), 
                        onClick = { onSelect(minutes) },
                    )
                }
            }
        }
    }
}

@Composable
private fun IosInfoSheet(
    show: Boolean,
    backdrop: Backdrop,
    track: IosTrack,
    local: LocalMedia?,
    durationMs: Long,
    onDismiss: () -> Unit,
) {
    val noTags = stringResource(Res.string.ios_no_metadata)
    val remoteTitle = stringResource(Res.string.ios_stream_title)
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.music_info),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Card {
                BasicComponent(title = stringResource(Res.string.music_info_title), summary = track.title)
                BasicComponent(title = stringResource(Res.string.music_info_artist), summary = track.artist ?: noTags)
                BasicComponent(title = stringResource(Res.string.music_info_album), summary = track.album ?: noTags)
                BasicComponent(title = stringResource(Res.string.music_info_duration), summary = formatDuration(durationMs))
                BasicComponent(
                    title = stringResource(Res.string.music_info_source),
                    summary = if (local != null) local.folder.ifEmpty { local.folderName } else remoteTitle,
                )
                if (local != null) {
                    BasicComponent(title = stringResource(Res.string.music_info_size), summary = formatFileSize(local.sizeBytes))
                    BasicComponent(title = stringResource(Res.string.media_rename_label), summary = local.fileName)
                }
            }
        }
    }
}
