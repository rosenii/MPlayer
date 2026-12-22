package com.rosenii.player

import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.QueueMode
import com.rosenii.player.player.PlayStatus
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import com.rosenii.player.ui.LyricLine
import com.rosenii.player.ui.LyricsState
import com.rosenii.player.ui.MusicPlayerScreen
import com.rosenii.player.ui.PlayMode
import com.rosenii.player.ui.QueueEntry
import com.rosenii.player.ui.decodeArtwork
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.SharedVideoControls
import com.rosenii.player.ui.TimedText
import com.rosenii.player.ui.parseLyrics
import com.rosenii.player.ui.TimedTextLine
import com.rosenii.player.ui.effect.BgEffectBackground
import com.rosenii.player.ui.GlassSlider
import com.rosenii.player.ui.formatDuration
import org.jetbrains.compose.resources.stringResource
import platform.UIKit.UIApplication
import kotlinx.coroutines.delay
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
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private enum class IosVideoAspect(val ratio: Float? = null, val label: String? = null) {
    Original,
    Fill,
    Crop,
    Ratio16x9(16f / 9f, "16:9"),
    Ratio4x3(4f / 3f, "4:3"),
    Ratio21x9(21f / 9f, "21:9"),
    Ratio1x1(1f, "1:1"),
    ;

    val gravity: Int
        get() = when (this) {
            Fill -> 1
            Crop -> 2
            else -> 0
        }

    companion object {
        fun fromDefault(value: Int): IosVideoAspect = when (value) {
            1 -> Fill
            2 -> Crop
            else -> Original
        }
    }
}

private val PlayerSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private val PlayerSpeedLabels = listOf("0.5×", "0.75×", "1.0×", "1.25×", "1.5×", "2.0×")
private val LyricsOffsets = listOf(-3000L, -2000L, -1000L, -500L, 0L, 500L, 1000L, 2000L, 3000L)
private val SleepChoices = listOf(0, 15, 30, 45, 60, 90, 120)

@Composable
private fun playModeLabel(mode: QueueMode): String = stringResource(
    when (mode) {
        QueueMode.Sequential -> Res.string.music_mode_sequential
        QueueMode.RepeatAll -> Res.string.music_mode_repeat_all
        QueueMode.RepeatOne -> Res.string.music_mode_repeat_one
        QueueMode.Shuffle -> Res.string.music_mode_shuffle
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
    var videoAspect by remember(track?.id) { mutableStateOf(IosVideoAspect.fromDefault(state.playbackSettings.defaultAspect)) }
    var showSleep by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var scrubbing by remember(track?.id) { mutableStateOf<Float?>(null) }
    var showSpeed by remember { mutableStateOf(false) }
    var lyricsOffsetMs by remember(track?.id) { mutableStateOf(0L) }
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
    // The same parser as Android (word timing, translation, background vocals). Only for .lrc files:
    // .srt / .vtt sidecars are subtitles and stay with TimedText.
    val songLyrics = remember(local?.lyricsPath, local?.sizeBytes) {
        local?.lyricsPath?.takeIf { it.endsWith(".lrc", ignoreCase = true) }
            ?.let { path -> MediaStorage.readText(path)?.let(::parseLyrics) }
    }

    var onlineLyrics by remember(track.id) { mutableStateOf<LyricsState?>(null) }
    LaunchedEffect(track.id) {
        val load = track.pluginLyric ?: return@LaunchedEffect
        onlineLyrics = LyricsState.Loading
        val text = load()
        onlineLyrics = text?.let { parseLyrics(it) } ?: LyricsState.None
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
            songLyrics = songLyrics,
            scrubbing = scrubbing,
            onScrubbing = { scrubbing = it },
            onBack = onBack,
            onMore = { showMore = true },
            queueMode = showQueue,
            onQueueClick = { showQueue = !showQueue },
            onSleep = { showSleep = true },
            onInfo = { showInfo = true },
            remainingSleep = state.remainingMinutes,
            onlineLyrics = onlineLyrics,
            lyricsOffsetMs = lyricsOffsetMs,
            onSpeed = { showSpeed = true },
        )
    } else {
        // Controls over video are always dark, like Android's player, whatever the app theme is.
        MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.Dark) }) {
            IosVideoPlayerContent(
                state = state,
                track = track,
                aspect = videoAspect,
                scrubbing = scrubbing,
                onScrubbing = { scrubbing = it },
                onBack = onBack,
                onMore = { showMore = true },
            )
        }
    }
    }

    val currentFile = track.localFileName
    IosPlayerMoreSheet(
        show = showMore,
        backdrop = backdrop,
        state = state,
        track = track,
        isVideo = track.isVideo,
        aspect = videoAspect,
        onAspectChange = { videoAspect = it },
        hasPlaylistAction = currentFile != null,
        lyricsOffsetMs = if (musicLayout) lyricsOffsetMs else null,
        onLyricsOffsetChange = { lyricsOffsetMs = it },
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
        show = showQueue && live == null && !musicLayout,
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
    IosSpeedSheet(
        show = showSpeed,
        selected = playback.speed,
        backdrop = backdrop,
        onDismiss = { showSpeed = false },
        onSelect = {
            playback.setSpeed(it)
            showSpeed = false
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
    playback: PlayerController,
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
    track: PlayerItem,
    aspect: IosVideoAspect,
    scrubbing: Float?,
    onScrubbing: (Float?) -> Unit,
    onBack: () -> Unit,
    onMore: () -> Unit,
) {
    val playback = state.playback
    var controlsVisible by remember(track.id) { mutableStateOf(true) }
    val fixedIntroMs = state.playbackSettings.skipIntroSec * 1000L
    val fixedOutroMs = state.playbackSettings.skipOutroSec * 1000L
    val introStartMs = track.skipIntroStartMs ?: 0L
    val introEndMs = track.skipIntroEndMs ?: fixedIntroMs
    val outroStartMs = track.creditsStartMs ?: if (fixedOutroMs > 0L) playback.durationMs - fixedOutroMs else 0L
    val canSkipIntro = introEndMs > 0L && playback.positionMs >= introStartMs &&
        playback.positionMs < introEndMs && playback.durationMs > introEndMs + 1_000L
    val canSkipOutro = outroStartMs > 0L && playback.durationMs > outroStartMs + 1_000L &&
        playback.positionMs < outroStartMs
    val skipIntroLabel = if (track.skipIntroEndMs != null) {
        stringResource(Res.string.skip_intro)
    } else {
        stringResource(Res.string.skip_intro) + " +${state.playbackSettings.skipIntroSec}s"
    }
    val skipOutroLabel = if (track.creditsStartMs != null) {
        stringResource(Res.string.skip_outro)
    } else {
        stringResource(Res.string.skip_outro) + " -${state.playbackSettings.skipOutroSec}s"
    }
    // Emby chapter markers are applied automatically when the setting prefers the source markers, like Android.
    // The fixed-seconds setting stays voluntary on iOS (its skip buttons appear at the bottom).
    LaunchedEffect(track.id) {
        if (!state.playbackSettings.skipPreferSource) return@LaunchedEffect
        val introEnd = track.skipIntroEndMs
        val introStart = track.skipIntroStartMs ?: 0L
        val credits = track.creditsStartMs
        if (introEnd == null && credits == null) return@LaunchedEffect
        var introHandled = false
        var creditsHandled = false
        while (true) {
            delay(500L)
            if (playback.currentTrack?.id != track.id) break
            val total = playback.durationMs
            if (total <= 0L) continue
            val now = playback.positionMs
            if (introEnd != null && !introHandled) {
                if (now >= introEnd) {
                    introHandled = true
                } else if (now >= introStart) {
                    introHandled = true
                    playback.seekToMs(introEnd)
                    continue
                }
            }
            if (credits != null && !creditsHandled && now >= credits) {
                creditsHandled = true
                playback.seekToMs(total)
                break
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val ratio = aspect.ratio
            if (ratio == null) {
                IosVideoSurface(
                    aspect = aspect.gravity,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(modifier = Modifier.aspectRatio(ratio), contentAlignment = Alignment.Center) {
                    IosVideoSurface(
                        aspect = 0,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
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
        SharedVideoControls(
            title = track.title,
            isPlaying = playback.status == PlayStatus.Playing,
            isLoading = playback.status == PlayStatus.Loading,
            error = if (playback.status == PlayStatus.Failed) playback.error ?: "" else null,
            positionMs = playback.positionMs,
            durationMs = playback.durationMs,
            knownDuration = playback.durationMs > 0L,
            dragFraction = scrubbing,
            controlsVisible = controlsVisible,
            onScrub = onScrubbing,
            onScrubFinished = {
                val fraction = scrubbing
                if (fraction != null && playback.durationMs > 0L) {
                    playback.seekToMs((fraction * playback.durationMs).toLong())
                }
                onScrubbing(null)
            },
            onSeekBy = { playback.seekByMs(it) },
            onTogglePlay = playback::toggle,
            onBack = onBack,
            onMore = onMore,
            backdrop = null,
            skipIntroLabel = if (canSkipIntro) skipIntroLabel else null,
            onSkipIntro = if (canSkipIntro) ({ playback.seekToMs(introEndMs) }) else null,
            skipOutroLabel = if (canSkipOutro) skipOutroLabel else null,
            onSkipOutro = if (canSkipOutro) ({ playback.seekToMs(playback.durationMs) }) else null,
        )
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun platform.Foundation.NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val result = ByteArray(size)
    if (size > 0) {
        val source = bytes ?: return result
        source.reinterpret<ByteVar>().readBytes(size).copyInto(result)
    }
    return result
}

private fun QueueMode.toSharedPlayMode(): PlayMode = when (this) {
    QueueMode.Shuffle -> PlayMode.Shuffle
    QueueMode.RepeatOne -> PlayMode.RepeatOne
    else -> PlayMode.Sequential
}

private fun PlayMode.toIosPlayMode(): QueueMode = when (this) {
    PlayMode.Shuffle -> QueueMode.Shuffle
    PlayMode.RepeatOne -> QueueMode.RepeatOne
    PlayMode.Sequential -> QueueMode.RepeatAll
}

@Composable
private fun IosMusicPlayerContent(
    state: IosAppState,
    track: PlayerItem,
    artwork: platform.Foundation.NSData?,
    timedLines: List<TimedTextLine>,
    songLyrics: LyricsState.Ready?,
    scrubbing: Float?,
    onScrubbing: (Float?) -> Unit,
    onBack: () -> Unit,
    onMore: () -> Unit,
    queueMode: Boolean,
    onQueueClick: () -> Unit,
    onSleep: () -> Unit,
    onInfo: () -> Unit,
    remainingSleep: Int,
    onlineLyrics: LyricsState?,
    lyricsOffsetMs: Long,
    onSpeed: () -> Unit,
) {
    // Its own layer: the glass controls must not sample a backdrop that also records them.
    val backdrop = rememberLayerBackdrop()
    val playback = state.playback
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val duration = if (playback.durationMs > 0L) playback.durationMs else track.durationMs
    val localCover: ImageBitmap? = remember(track.id, artwork) {
        artwork?.let { runCatching { decodeArtwork(it.toByteArray()) }.getOrNull() }
    }
    var remoteCover by remember(track.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(track.id) {
        val url = track.artworkUrl ?: return@LaunchedEffect
        remoteCover = runCatching {
            state.network.fetchData(url)?.let { decodeArtwork(it.toByteArray()) }
        }.getOrNull()
    }
    val bitmap = localCover ?: remoteCover
    val info = remember(track.id, bitmap, track.artist, track.album) {
        iosTrackInfo(track.artist, track.album, bitmap)
    }
    val lyrics = remember(songLyrics, onlineLyrics, timedLines, playback.status) {
        when {
            songLyrics != null -> songLyrics
            onlineLyrics != null -> onlineLyrics
            timedLines.isNotEmpty() -> LyricsState.Ready(
                lines = timedLines.map { LyricLine(it.startMs, it.text, it.endMs) },
                synced = timedLines.any { it.startMs > 0L },
            )
            playback.status == PlayStatus.Loading -> LyricsState.Loading
            else -> LyricsState.None
        }
    }
    val queueEntries = remember(playback.queue) {
        playback.queue.map { QueueEntry(key = it.id, uri = it.url, title = it.title, artist = it.artist) }
    }
    val localFile = track.localFileName
    val isFavorite = localFile?.let { state.collections.isFavorite(it) } == true
    val toggleFavorite: (() -> Unit)? = localFile?.let { name ->
        { state.collections.toggleFavorite(name, nowMs()) }
    }
    val speedLabel = remember(playback.speed) {
        if (playback.speed % 1f == 0f) "${playback.speed.toInt()}x" else "${playback.speed}x"
    }
    val playMode = playback.playMode.toSharedPlayMode()
    MusicPlayerScreen(
        title = track.title,
        info = info,
        lyrics = lyrics,
        lyricsOffsetMs = lyricsOffsetMs,
        effects = state.layout.musicEffects,
        isPlaying = playback.status == PlayStatus.Playing,
        loading = playback.status == PlayStatus.Loading,
        positionMs = playback.positionMs,
        durationMs = duration,
        knownDuration = duration > 0L,
        dragFraction = scrubbing,
        onSeekDrag = onScrubbing,
        onSeekFinished = {
            val fraction = scrubbing
            if (fraction != null && duration > 0L) playback.seekToMs((fraction * duration).toLong())
            onScrubbing(null)
        },
        onSeekTo = { playback.seekToMs(it) },
        onTogglePlay = playback::toggle,
        hasNext = playback.currentIndex < playback.queue.lastIndex,
        onPrevious = playback::previous,
        onNext = playback::next,
        volume = playback.volume,
        onVolumeChange = playback::setVolume,
        onVolumeFinished = {},
        queueSize = queueEntries.size,
        queueMode = queueMode,
        onQueueClick = onQueueClick,
        queue = queueEntries,
        queueIndex = playback.currentIndex.coerceAtLeast(0),
        onQueueItemClick = playback::playIndex,
        onQueueMove = playback::moveTrack,
        onQueueRemove = { indices -> playback.removeTracks(indices.toSet()) },
        isFavorite = isFavorite,
        onToggleFavorite = toggleFavorite,
        playMode = playMode,
        onPlayModeChange = { playback.playMode = it.toIosPlayMode() },
        speedText = speedLabel,
        onSpeedClick = onSpeed,
        speedButtonModifier = Modifier,
        speedContentModifier = Modifier,
        sleepTimerVisible = remainingSleep > 0,
        onSleepTimerClick = onSleep,
        onModeClick = { playback.cyclePlayMode() },
        onMoreClick = onMore,
        moreButtonModifier = Modifier,
        moreContentModifier = Modifier,
        backdrop = backdrop,
        backdropModifier = Modifier.layerBackdrop(backdrop),
        darkTheme = isDark,
        onClose = onBack,
    )
}

@Composable
private fun IosPlayerMoreSheet(
    show: Boolean,
    backdrop: Backdrop,
    state: IosAppState,
    track: PlayerItem,
    isVideo: Boolean,
    aspect: IosVideoAspect,
    onAspectChange: (IosVideoAspect) -> Unit,
    hasPlaylistAction: Boolean,
    /** Null on the video screen, which has no lyrics. */
    lyricsOffsetMs: Long?,
    onLyricsOffsetChange: (Long) -> Unit,
    onDismiss: () -> Unit,
    onQueue: () -> Unit,
    onSleep: () -> Unit,
    onInfo: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    val playback = state.playback
    val speedIndex = PlayerSpeeds.indexOfFirst { kotlin.math.abs(it - playback.speed) < 0.01f }.coerceAtLeast(0)
    val aspectItems = IosVideoAspect.entries.map { mode ->
        when (mode) {
            IosVideoAspect.Original -> stringResource(Res.string.player_aspect_original)
            IosVideoAspect.Fill -> stringResource(Res.string.player_aspect_fill)
            IosVideoAspect.Crop -> stringResource(Res.string.player_aspect_crop)
            else -> mode.label ?: ""
        }
    }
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
                if (lyricsOffsetMs != null) {
                    GlassDropdownPreference(
                        title = stringResource(Res.string.music_lyrics_offset),
                        items = LyricsOffsets.map { (if (it > 0L) "+" else "") + "${it / 1000f} s" },
                        selectedIndex = LyricsOffsets.indexOf(lyricsOffsetMs).coerceAtLeast(0),
                        onSelectedIndexChange = { onLyricsOffsetChange(LyricsOffsets.getOrElse(it) { 0L }) },
                        backdrop = backdrop,
                    )
                }
                if (isVideo) {
                    GlassDropdownPreference(
                        title = stringResource(Res.string.player_aspect_ratio),
                        items = aspectItems,
                        selectedIndex = aspect.ordinal,
                        onSelectedIndexChange = { onAspectChange(IosVideoAspect.entries.getOrElse(it) { IosVideoAspect.Original }) },
                        backdrop = backdrop,
                    )
                    IosTrackPreferences(playback, backdrop)
                    BasicComponent(
                        title = stringResource(Res.string.player_volume),
                        summary = "${(playback.volume * 100).toInt()}%",
                    )
                    GlassSlider(
                        fraction = playback.volume,
                        onFractionChange = playback::setVolume,
                        onFractionChangeFinished = {},
                        backdrop = backdrop,
                        style = com.rosenii.player.ui.AppGlass.style(MiuixTheme.colorScheme.background.luminance() < 0.5f),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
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
                    SwitchPreference(
                        title = stringResource(Res.string.player_keep_screen_on),
                        checked = state.playbackSettings.keepScreenOn,
                        onCheckedChange = { state.updatePlaybackSettings(state.playbackSettings.copy(keepScreenOn = it)) },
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

private val SubtitleDelays = listOf(-5000L, -2000L, -1000L, -500L, 0L, 500L, 1000L, 2000L, 5000L)

/** Audio track, subtitle track and subtitle delay of the open video. */
@Composable
private fun IosTrackPreferences(playback: PlayerController, backdrop: Backdrop) {
    val audio = playback.tracks.filter { !it.isSubtitle }
    val subtitles = playback.tracks.filter { it.isSubtitle }
    if (audio.size > 1) {
        GlassDropdownPreference(
            title = stringResource(Res.string.player_audio),
            items = audio.map { it.label },
            selectedIndex = audio.indexOfFirst { it.selected }.coerceAtLeast(0),
            onSelectedIndexChange = { index -> audio.getOrNull(index)?.let { playback.selectTrack(it.trackId, false) } },
            backdrop = backdrop,
        )
    }
    if (subtitles.isNotEmpty()) {
        GlassDropdownPreference(
            title = stringResource(Res.string.player_subtitles),
            items = listOf(stringResource(Res.string.music_sleep_off)) + subtitles.map { it.label },
            selectedIndex = subtitles.indexOfFirst { it.selected } + 1,
            onSelectedIndexChange = { index -> playback.selectTrack(subtitles.getOrNull(index - 1)?.trackId ?: 0, true) },
            backdrop = backdrop,
        )
        GlassDropdownPreference(
            title = stringResource(Res.string.player_subtitles) + " ± s",
            items = SubtitleDelays.map { (if (it > 0L) "+" else "") + "${it / 1000f} s" },
            selectedIndex = SubtitleDelays.indexOf(playback.subtitleDelayMs).coerceAtLeast(0),
            onSelectedIndexChange = { playback.setSubtitleDelay(SubtitleDelays.getOrElse(it) { 0L }) },
            backdrop = backdrop,
        )
    }
}

@Composable
private fun IosQueueSheet(
    show: Boolean,
    backdrop: Backdrop,
    playback: PlayerController,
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
private fun IosSpeedSheet(
    show: Boolean,
    selected: Float,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onSelect: (Float) -> Unit,
) {
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.player_speed),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Card {
                PlayerSpeeds.forEachIndexed { index, value ->
                    BasicComponent(
                        title = (if (kotlin.math.abs(selected - value) < 0.01f) "✓  " else "") + PlayerSpeedLabels[index],
                        onClick = { onSelect(value) },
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
    track: PlayerItem,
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
