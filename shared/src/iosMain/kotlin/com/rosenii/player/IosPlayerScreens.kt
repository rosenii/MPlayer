package com.rosenii.player

import com.rosenii.player.player.PREF_SKIP_INTRO_OUTRO
import com.rosenii.player.player.SkipRules
import com.rosenii.player.player.PlaybackModes
import com.rosenii.player.player.VideoPlayMode
import com.rosenii.player.player.DanmakuSettings
import com.rosenii.player.player.DragPreview
import com.rosenii.player.player.PREF_CHANNEL_MODE
import androidx.compose.foundation.layout.width
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.icon.symbol.ScreenCasting
import com.rosenii.player.ui.MAX_LYRICS_FILE_BYTES
import com.rosenii.player.ui.LocalVideoDownloads
import com.rosenii.player.network.VideoDownloadState
import com.rosenii.player.ui.ControlButton
import com.rosenii.player.ui.VideoTitleRow
import com.rosenii.player.ui.VideoTopActions
import com.rosenii.player.ui.PlaylistSideButton
import com.rosenii.player.ui.PlaylistEntry
import com.rosenii.player.ui.VideoPlaylist
import com.rosenii.player.ui.VideoPlaylistMenu
import com.rosenii.player.ui.neighbor
import com.rosenii.player.ui.VideoBottomActions
import com.rosenii.player.ui.VideoVolumePanel
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.rosenii.player.player.ChannelMode
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.VideoColor
import com.rosenii.player.player.mpvCodecLabel
import com.rosenii.player.player.mpvOptions
import com.rosenii.player.player.namesAtmos
import com.rosenii.player.player.namesDolbyVision
import com.rosenii.player.ui.ColorEqualizerDialog
import com.rosenii.player.ui.GestureHudPill
import com.rosenii.player.ui.GestureSettings
import com.rosenii.player.ui.SubtitleStyleDialog
import com.rosenii.player.ui.VideoBadges
import com.rosenii.player.ui.VideoGestureState
import com.rosenii.player.ui.VideoTags
import com.rosenii.player.ui.Route
import com.rosenii.player.network.AUDIO_SITE_PREFIX
import com.rosenii.player.ui.rememberVideoGestureState
import com.rosenii.player.ui.videoGestures
import com.rosenii.player.ui.LiveBadgeRow
import com.rosenii.player.ui.PlayerSeekButtonSize
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.QueueMode
import com.rosenii.player.player.PlayStatus
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.AudioProbeInfo
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.network.SongMetaKeys
import com.rosenii.player.network.SongMetaReason
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.ButtonIconSize
import com.rosenii.player.ui.ButtonSize
import com.rosenii.player.ui.ChoiceDialog
import com.rosenii.player.ui.MenuLink
import com.rosenii.player.ui.MenuPicker
import com.rosenii.player.ui.MenuToggle
import com.rosenii.player.ui.MusicMoreMenu
import com.rosenii.player.ui.OffsetAdjustDialog
import com.rosenii.player.ui.PlayerChromeButtonSize
import com.rosenii.player.ui.PlayerChromeIconSize
import com.rosenii.player.ui.PlayerInfo
import com.rosenii.player.ui.PlayerInfoSheet
import com.rosenii.player.ui.PlayerSpeedChoices
import com.rosenii.player.ui.QualityCapsuleHeight
import com.rosenii.player.ui.QualityButtonLabel
import com.rosenii.player.ui.SleepCustomDialog
import com.rosenii.player.ui.SleepMenu
import com.rosenii.player.ui.SleepTimerIconSize
import com.rosenii.player.ui.SleepTimerMinutes
import com.rosenii.player.ui.VideoMoreMenu
import com.rosenii.player.ui.choiceEntries
import com.rosenii.player.ui.icon
import com.rosenii.player.ui.label
import com.rosenii.player.ui.musicMoreEntries
import com.rosenii.player.ui.playerMenuLabels
import com.rosenii.player.ui.playerMenuIcon
import com.rosenii.player.ui.playerSpeedLabel
import com.rosenii.player.ui.sleepTimerEntries
import com.rosenii.player.ui.sleepTimerItem
import com.rosenii.player.ui.videoMoreEntries
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.icon.symbol.Timer
import com.rosenii.player.ui.LyricLine
import com.rosenii.player.ui.LyricsState
import com.rosenii.player.ui.MusicPlayerScreen
import com.rosenii.player.ui.MusicCommentsSheet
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
import com.rosenii.player.ui.SharedVideoPlayerScene
import com.rosenii.player.ui.PlayerPageController
import com.rosenii.player.ui.SharedVideoPlayerPage
import com.rosenii.player.ui.videoShareUrl
import com.rosenii.player.ui.TimedText
import com.rosenii.player.ui.parseLyrics
import com.rosenii.player.ui.firstLyrics
import com.rosenii.player.ui.TimedTextLine
import com.rosenii.player.ui.effect.BgEffectBackground
import com.rosenii.player.ui.formatDuration
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.dateWithTimeIntervalSince1970
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Send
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

private val IosSpeeds = PlayerSpeedChoices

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
    onOpenArtist: ((Route.DiscoverList) -> Unit)? = null,
    onOpenAlbum: ((album: String, artist: String?) -> Unit)? = null,
) {
    val playback = state.playback
    val track = playback.currentTrack
    var showMore by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var videoAspect by remember(track?.id) { mutableStateOf(IosVideoAspect.fromDefault(state.playbackSettings.defaultAspect)) }
    var showSleep by remember { mutableStateOf(false) }
    var showSleepCustom by remember { mutableStateOf(false) }
    var showMode by remember { mutableStateOf(false) }
    var showLyricsOffset by remember { mutableStateOf(false) }
    var showAudioTrack by remember(track?.id) { mutableStateOf(false) }
    var showMusicCast by remember { mutableStateOf(false) }
    var showSubtitleTrack by remember(track?.id) { mutableStateOf(false) }
    var showSecondaryTrack by remember(track?.id) { mutableStateOf(false) }
    var showSubtitleDelay by remember(track?.id) { mutableStateOf(false) }
    var primarySubtitleId by remember(track?.id) { mutableIntStateOf(0) }
    var secondarySubtitleId by remember(track?.id) { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var scrubbing by remember(track?.id) { mutableStateOf<Float?>(null) }
    var showSpeed by remember { mutableStateOf(false) }
    var lyricsOffsetMs by remember(track?.id) { mutableStateOf(0L) }
    val backdrop = rememberLayerBackdrop()
    val speedAnchor = rememberGlassPopupAnchor()
    val modeAnchor = rememberGlassPopupAnchor()
    val sleepAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    var showPlaylist by remember { mutableStateOf(false) }
    val playlistAnchor = rememberGlassPopupAnchor()
    val gestureState = rememberVideoGestureState()
    var videoColor by remember { mutableStateOf(VideoColor.read(state.store)) }
    var subtitleStyle by remember { mutableStateOf(SubtitleStyle.read(state.store)) }
    var channelMode by remember { mutableStateOf(state.store.getInt(PREF_CHANNEL_MODE, ChannelMode.AUTO).coerceIn(0, 2)) }
    var skipIntroOutro by remember { mutableStateOf(state.store.getBoolean(PREF_SKIP_INTRO_OUTRO, false)) }
    var audioDelayMs by remember(track?.id) { mutableStateOf(0L) }
    var showColor by remember { mutableStateOf(false) }
    var showSubtitleStyle by remember { mutableStateOf(false) }
    var showChannelMode by remember { mutableStateOf(false) }
    var showAudioDelay by remember { mutableStateOf(false) }
    LaunchedEffect(track?.id, channelMode, audioDelayMs) {
        playback.setChannelMode(channelMode)
        playback.setAudioDelay(audioDelayMs)
    }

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

    val local = remember(track.localFileName, state.library, state.privateMedia) {
        track.localFileName?.let { name -> (state.library + state.privateMedia).firstOrNull { it.fileName == name } }
    }
    val artwork = remember(local?.uri, local?.sizeBytes) {
        local?.uri?.let { MediaStorage.artwork(it) }
    }
    var audioProbe by remember(local?.uri, local?.sizeBytes, local?.durationMs) {
        mutableStateOf<AudioProbeInfo?>(null)
    }
    LaunchedEffect(local?.uri, local?.sizeBytes, local?.durationMs) {
        val file = local
        audioProbe = if (file != null) probeIosAudio(file) else null
    }
    val timedLines = remember(local?.lyricsPath, local?.sizeBytes) {
        local?.lyricsPath?.let { path ->
            MediaStorage.readText(path)?.let { raw -> TimedText.parse(raw) }
        } ?: emptyList()
    }
    // Same order and parser as Android: the .lrc next to the file, then the lyrics in its tags.
    // .srt / .vtt sidecars are subtitles and stay with TimedText.
    val songLyrics by produceState<LyricsState.Ready?>(null, local?.uri, local?.lyricsPath, local?.sizeBytes) {
        value = null
        val file = local ?: return@produceState
        value = withContext(Dispatchers.Default) {
            firstLyrics(
                { file.lyricsPath?.takeIf { it.endsWith(".lrc", ignoreCase = true) }?.let { MediaStorage.readText(it, MAX_LYRICS_FILE_BYTES) } },
                { readIosEmbeddedLyrics(file.uri) },
            )
        }
    }

    val musicLayout = !track.isVideo || state.audioOnly
    // Lyrics / cover fetched for a local song or a VOD site's song (shared with Android); plugin songs keep their
    // own metaKey and pluginLyric.
    val metaKey = track.metaKey ?: track.localPath?.let { SongMetaKeys.local(track.url) }
    val metaVersion = state.songMetaVersion

    var onlineLyrics by remember(track.id) { mutableStateOf<LyricsState?>(null) }
    LaunchedEffect(track.id, metaKey, metaVersion) {
        val key = metaKey
        val load = track.pluginLyric
        if (key == null && load == null) return@LaunchedEffect
        onlineLyrics = LyricsState.Loading
        val cached = key?.let { withContext(Dispatchers.Default) { iosSongMeta.readLyrics(it) } }
        val text = cached ?: load?.invoke()
        val parsed = text?.let { parseLyrics(it) }
        onlineLyrics = parsed ?: LyricsState.None
        // Only text that could be shown is kept, so a bad answer is asked for again.
        if (cached == null && key != null && text != null && parsed != null) {
            withContext(Dispatchers.Default) { iosSongMeta.writeLyrics(key, text) }
        }
    }

    val metaRunningText = stringResource(Res.string.music_fetch_meta_running)
    val metaHaveText = stringResource(Res.string.music_fetch_meta_have)
    val metaScope = rememberCoroutineScope()
    val castScope = rememberCoroutineScope()
    var metaFetching by remember(track.id) { mutableStateOf(false) }
    var metaAsked by remember(track.id) { mutableStateOf(false) }
    val startMetaFetch: (Boolean) -> Unit = startFetch@{ auto ->
        val key = metaKey ?: return@startFetch
        if (metaFetching) {
            if (!auto) state.toast = IosToast(metaRunningText)
            return@startFetch
        }
        val needLyricsNow = track.pluginLyric == null && songLyrics == null && timedLines.isEmpty() && iosSongMeta.readLyrics(key) == null
        val needCoverNow = artwork == null && track.artworkUrl == null && iosSongMeta.readCover(key) == null
        if (!needLyricsNow && !needCoverNow) {
            if (!auto) state.toast = IosToast(metaHaveText)
            return@startFetch
        }
        metaFetching = true
        metaAsked = !auto
        metaScope.launch {
            val outcome = try {
                state.songMetaFetcher.fetch(
                    key = key,
                    title = local?.title ?: track.title,
                    artist = local?.artist ?: track.artist,
                    durationMs = local?.durationMs ?: track.durationMs,
                    needLyrics = needLyricsNow,
                    needCover = needCoverNow,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } finally {
                metaFetching = false
            }
            if (outcome != null && outcome.reason != SongMetaReason.NoSource) {
                state.songMetaFetcher.markTried(key)
            }
            if (metaAsked) {
                metaAsked = false
                val message = if (outcome == null) {
                    getString(Res.string.music_fetch_meta_none)
                } else {
                    val matched = outcome.matched.orEmpty()
                    when (outcome.reason) {
                        SongMetaReason.NotFound -> getString(Res.string.music_fetch_meta_none)
                        SongMetaReason.NoSource -> getString(Res.string.music_fetch_meta_no_source)
                        SongMetaReason.Ok -> when {
                            outcome.lyrics && outcome.cover -> getString(Res.string.music_fetch_meta_done_both, matched)
                            outcome.lyrics -> getString(Res.string.music_fetch_meta_done_lyrics, matched)
                            else -> getString(Res.string.music_fetch_meta_done_cover, matched)
                        }
                    }
                }
                state.toast = IosToast(message)
            }
        }
    }

    LaunchedEffect(track.id, metaKey, metaVersion, musicLayout, state.misc.autoFetchSongMeta, songLyrics, artwork) {
        val key = metaKey
        if (!musicLayout || key == null || !state.misc.autoFetchSongMeta || metaFetching) return@LaunchedEffect
        // Skipping through songs cancels this before anything is searched.
        delay(1500)
        if (metaFetching) return@LaunchedEffect
        if (state.songMetaFetcher.shouldAutoTry(key)) startMetaFetch(true)
    }

    DisposableEffect(track.id, state.playbackSettings.keepScreenOn, state.audioOnly, IosCastSession.relaying) {
        // A renderer fetching from this phone needs it awake: a locked phone suspends the app.
        val keepOn = IosCastSession.relaying || (track.isVideo && !state.audioOnly && state.playbackSettings.keepScreenOn)
        UIApplication.sharedApplication.idleTimerDisabled = keepOn
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = IosCastSession.relaying }
    }
    if (!musicLayout) {
        // The video controls and menus are always dark, whatever the app theme is (same as Android's video page).
        MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.Dark) }) {
            IosSharedVideoPage(state, track, local, onBack)
        }
        return
    }
    Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
    if (musicLayout) {
        val artistName = track.artist?.takeIf { it.isNotBlank() }
        val artistRoute = if (track.pluginArtist != null && artistName != null) {
            track.pluginSiteKey?.let { siteKey ->
                Route.DiscoverList(
                    sourceKey = siteKey.removePrefix(AUDIO_SITE_PREFIX),
                    topList = false,
                    id = artistName,
                    artist = true,
                )
            }
        } else {
            null
        }
        val artistClick: (() -> Unit)? = if (onOpenArtist != null && artistRoute != null) {
            { onOpenArtist(artistRoute) }
        } else {
            null
        }
        IosMusicPlayerContent(
            state = state,
            track = track,
            metaKey = metaKey,
            onArtistClick = artistClick,
            artistSourceRoute = artistRoute,
            artwork = artwork,
            timedLines = timedLines,
            songLyrics = songLyrics,
            scrubbing = scrubbing,
            onScrubbing = { scrubbing = it },
            onBack = onBack,
            onMore = { showMore = true },
            queueMode = showQueue,
            onQueueClick = { showQueue = !showQueue },
            onSleep = { showSleep = !showSleep },
            onMode = { showMode = !showMode },
            remainingSleep = playback.sleepRemainingMinutes,
            onlineLyrics = onlineLyrics,
            lyricsOffsetMs = lyricsOffsetMs,
            onSpeed = { showSpeed = !showSpeed },
            speedAnchor = speedAnchor,
            modeAnchor = modeAnchor,
            sleepAnchor = sleepAnchor,
            moreAnchor = moreAnchor,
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
                moreAnchor = moreAnchor,
                speedAnchor = speedAnchor,
                onSpeed = { showSpeed = !showSpeed },
                playlistAnchor = playlistAnchor,
                onPlaylist = { showPlaylist = !showPlaylist },
                onChannels = { showQueue = true },
                menuOpen = showMore || showSpeed || showPlaylist || showQueue || showColor || showSubtitleStyle,
                gestureState = gestureState,
                subtitleStyle = subtitleStyle,
                videoColor = videoColor,
            )
        }
    }
    }

    val currentFile = track.localFileName
    val playlistSong = (track.favoriteItem ?: currentFile?.let {
        state.collections.localFavoriteItem(it, track.title, track.isVideo)
    })?.takeIf { it.kind == FavoriteKind.NetworkSong || it.kind == FavoriteKind.LocalMedia }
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
    val labels = playerMenuLabels()
    val audio = playback.tracks.filter { !it.isSubtitle }
    val subtitles = playback.tracks.filter { it.isSubtitle }
    LaunchedEffect(
        track.id,
        subtitles.map { it.trackId },
        subtitleStyle.primaryOn,
        subtitleStyle.secondaryOn,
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
            if (subtitleStyle.primaryOn) primarySubtitleId else 0,
            if (subtitleStyle.secondaryOn) secondarySubtitleId else 0,
        )
    }
    val audioTrackLink = if (audio.size > 1) {
        MenuLink(audio.firstOrNull { it.selected }?.label) { showMore = false; showAudioTrack = true }
    } else {
        null
    }
    val noSubtitle = stringResource(Res.string.subtitle_none)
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
    val listenOnly = MenuToggle(state.audioOnly) {
        showMore = false
        state.audioOnly = !state.audioOnly
    }
    val addToPlaylist = playlistSong?.let { MenuLink { showMore = false; showPlaylistPicker = true } }
    val speeds = IosSpeeds.indexOfFirst { kotlin.math.abs(it - playback.speed) < 0.01f }
    val channelNames = listOf(
        stringResource(Res.string.audio_channels_auto),
        stringResource(Res.string.audio_channels_stereo),
        stringResource(Res.string.audio_channels_mono),
    )
    val proLocked = stringResource(Res.string.pro_locked_toast)
    val caps = playback.capabilities

    // Controls, menus and dialogs over video are always dark, like Android's player.
    PlayerTheme(dark = !musicLayout) {
        val visuals = GlassPopupDefaults.visuals(
            style = AppGlass.style(MiuixTheme.colorScheme.background.luminance() < 0.5f),
        )
        val tint = if (musicLayout) MiuixTheme.colorScheme.onSurface else Color.White
        val moreEntries = if (musicLayout) {
            musicMoreEntries(
                labels,
                MusicMoreMenu(
                    info = MenuLink { showMore = false; showInfo = true },
                    fetchMeta = if (metaKey != null) MenuLink { showMore = false; startMetaFetch(false) } else null,
                    addToPlaylist = addToPlaylist,
                    cast = DropdownItem(
                        text = stringResource(Res.string.music_cast),
                        summary = IosMusicCast.device?.name,
                        icon = playerMenuIcon(MiuixIcons.Symbol.ScreenCasting),
                        onClick = {
                            showMore = false
                            if (!state.proUnlocked) {
                                state.toast = IosToast(proLocked)
                            } else if (IosMusicCast.device != null) {
                                castScope.launch {
                                    val resumeAt = IosMusicCast.positionMs
                                    IosMusicCast.stop()
                                    if (resumeAt > 0L) playback.seekToMs(resumeAt)
                                    playback.play()
                                }
                            } else {
                                showMusicCast = true
                            }
                        },
                    ),
                    sleep = sleepTimerItem(labels, sleepMenu, sleepSummary),
                    lyricsOffset = MenuLink { showMore = false; showLyricsOffset = true },
                    listenOnly = if (track.isVideo) listenOnly else null,
                    audioTrack = if (track.isVideo) audioTrackLink else null,
                ),
            )
        } else {
            val aspects = IosVideoAspect.entries.map { mode ->
                when (mode) {
                    IosVideoAspect.Original -> stringResource(Res.string.player_aspect_original)
                    IosVideoAspect.Fill -> stringResource(Res.string.player_aspect_fill)
                    IosVideoAspect.Crop -> stringResource(Res.string.player_aspect_crop)
                    else -> mode.label.orEmpty()
                }
            }
            val videoMode = PlaybackModes.videoPlayMode(playback.playMode)
            val modes = VideoPlayMode.entries.map { mode ->
                stringResource(
                    when (mode) {
                        VideoPlayMode.RepeatOne -> Res.string.player_mode_repeat_one
                        VideoPlayMode.RepeatAll -> Res.string.player_mode_repeat_all
                        VideoPlayMode.Shuffle -> Res.string.player_mode_shuffle
                        VideoPlayMode.Stop -> Res.string.player_mode_stop
                    },
                )
            }
            videoMoreEntries(
                labels,
                VideoMoreMenu(
                    aspect = MenuPicker(aspects, videoAspect.ordinal) { videoAspect = IosVideoAspect.entries[it] },
                    audioTrack = audioTrackLink,
                    audioChannels = if (caps.audioChannels) {
                        MenuLink(channelNames[channelMode]) { showMore = false; showChannelMode = true }
                    } else {
                        null
                    },
                    audioDelay = if (caps.audioDelay) {
                        MenuLink(signedMs(audioDelayMs)) { showMore = false; showAudioDelay = true }
                    } else {
                        null
                    },
                    primarySubtitle = if (subtitles.isEmpty()) {
                        null
                    } else {
                        MenuToggle(subtitleStyle.primaryOn) {
                            subtitleStyle = subtitleStyle.copy(primaryOn = !subtitleStyle.primaryOn)
                            subtitleStyle.save(state.store)
                            playback.setSubtitleStyle(subtitleStyle)
                        }
                    },
                    secondarySubtitle = if (!caps.secondarySubtitles || subtitles.isEmpty()) {
                        null
                    } else {
                        MenuToggle(subtitleStyle.secondaryOn) {
                            subtitleStyle = subtitleStyle.copy(secondaryOn = !subtitleStyle.secondaryOn)
                            subtitleStyle.save(state.store)
                            playback.setSubtitleStyle(subtitleStyle)
                        }
                    },
                    subtitleStyle = if (caps.subtitleStyle) {
                        MenuLink {
                            showMore = false
                            if (state.misc.proUnlocked) showSubtitleStyle = true else state.toast = IosToast(proLocked)
                        }
                    } else {
                        null
                    },
                    colorEqualizer = if (caps.videoColor) {
                        MenuLink { showMore = false; showColor = true }
                    } else {
                        null
                    },
                    primaryTrack = if (subtitles.isEmpty()) {
                        null
                    } else {
                        MenuLink(subtitles.firstOrNull { it.trackId == primarySubtitleId }?.label ?: noSubtitle) {
                            showMore = false
                            showSubtitleTrack = true
                        }
                    },
                    secondaryTrack = if (!caps.secondarySubtitles || subtitles.isEmpty()) {
                        null
                    } else {
                        MenuLink(subtitles.firstOrNull { it.trackId == secondarySubtitleId }?.label ?: noSubtitle) {
                            showMore = false
                            showSecondaryTrack = true
                        }
                    },
                    subtitleDelay = if (subtitles.isEmpty()) {
                        null
                    } else {
                        MenuLink { showMore = false; showSubtitleDelay = true }
                    },
                    speed = MenuPicker(IosSpeeds.map(::playerSpeedLabel), speeds) {
                        gestureState.forgetSpeedToggle()
                        playback.setSpeed(IosSpeeds[it])
                    },
                    playMode = MenuPicker(modes, videoMode.ordinal) { index ->
                        val mode = VideoPlayMode.entries[index]
                        playback.playMode = PlaybackModes.queueMode(mode)
                        PlaybackModes.writeVideo(state.store, mode)
                    },
                    keepScreenOn = MenuToggle(state.playbackSettings.keepScreenOn) {
                        state.updatePlaybackSettings(state.playbackSettings.copy(keepScreenOn = !state.playbackSettings.keepScreenOn))
                    },
                    listenOnly = listenOnly,
                    skipIntroOutro = if (track.live != null) {
                        null
                    } else {
                        MenuToggle(skipIntroOutro) {
                            skipIntroOutro = !skipIntroOutro
                            state.store.edit().putBoolean(PREF_SKIP_INTRO_OUTRO, skipIntroOutro).apply()
                            playback.setSkipIntroOutro(skipIntroOutro)
                        }
                    },
                    loopVideo = MenuToggle(state.playbackSettings.loopVideo) {
                        state.updatePlaybackSettings(state.playbackSettings.copy(loopVideo = !state.playbackSettings.loopVideo))
                    },
                    queue = MenuLink { showMore = false; showQueue = true },
                    queueIsLive = track.live != null,
                    sleep = sleepTimerItem(labels, sleepMenu, sleepSummary, withIcon = false),
                    info = MenuLink { showMore = false; showInfo = true },
                    addToPlaylist = addToPlaylist,
                ),
            )
        }
        // GlassIconDropdownMenu is a BoxScope extension; PlayerTheme's content is not a BoxScope.
        Box(modifier = Modifier.fillMaxSize()) {
            GlassIconDropdownMenu(
                show = showMore,
                onDismissRequest = { showMore = false },
                anchor = moreAnchor,
                anchorContent = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.More.toImageVector(),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(if (musicLayout) ButtonIconSize else PlayerChromeIconSize),
                    )
                },
                entries = moreEntries,
                backdrop = backdrop,
                visuals = visuals,
                collapseOnSelection = false,
            )
            GlassIconDropdownMenu(
                    show = showSpeed,
                    onDismissRequest = { showSpeed = false },
                    anchor = speedAnchor,
                    anchorContent = {
                        Text(text = playerSpeedLabel(playback.speed), color = tint, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    },
                    entries = choiceEntries(IosSpeeds.map(::playerSpeedLabel), speeds) {
                        gestureState.forgetSpeedToggle()
                        playback.setSpeed(IosSpeeds[it])
                        showSpeed = false
                    },
                    backdrop = backdrop,
                    visuals = visuals,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    collapseOnSelection = true,
                )
            if (!musicLayout) {
                VideoPlaylistMenu(
                    show = showPlaylist,
                    playlist = rememberVideoQueue(playback),
                    onDismissRequest = { showPlaylist = false },
                    onSelect = { entry ->
                        showPlaylist = false
                        entry.key.toIntOrNull()?.let(playback::playIndex)
                    },
                    anchor = playlistAnchor,
                    backdrop = backdrop,
                    visuals = visuals,
                )
            }
            if (musicLayout) {
                val playMode = playback.playMode.toSharedPlayMode()
                GlassIconDropdownMenu(
                    show = showMode,
                    onDismissRequest = { showMode = false },
                    anchor = modeAnchor,
                    anchorContent = {
                        Icon(
                            imageVector = playMode.icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(SleepTimerIconSize),
                        )
                    },
                    entries = choiceEntries(PlayMode.entries.map { it.label() }, playMode.ordinal) {
                        playback.playMode = PlayMode.entries[it].toIosPlayMode()
                        playback.savePlayMode(state.store, music = true)
                        showMode = false
                    },
                    backdrop = backdrop,
                    visuals = visuals,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    collapseOnSelection = true,
                )
                GlassIconDropdownMenu(
                    show = showSleep,
                    onDismissRequest = { showSleep = false },
                    anchor = sleepAnchor,
                    anchorContent = {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Timer.toImageVector(),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(SleepTimerIconSize),
                        )
                    },
                    entries = sleepTimerEntries(labels, sleepMenu),
                    backdrop = backdrop,
                    visuals = visuals,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    collapseOnSelection = true,
                )
            }
        }

        SleepCustomDialog(
            show = showSleepCustom,
            onDismiss = { showSleepCustom = false },
            backdrop = backdrop,
            onConfirm = { minutes ->
                playback.startSleepTimer(minutes)
                showSleepCustom = false
            },
        )
        OffsetAdjustDialog(
            show = showLyricsOffset,
            onDismiss = { showLyricsOffset = false },
            backdrop = backdrop,
            title = stringResource(Res.string.music_lyrics_offset),
            offsetMs = lyricsOffsetMs,
            onOffsetChange = { lyricsOffsetMs = it },
        )
        OffsetAdjustDialog(
            show = showSubtitleDelay,
            onDismiss = { showSubtitleDelay = false },
            backdrop = backdrop,
            title = labels.subtitleDelay,
            offsetMs = playback.subtitleDelayMs,
            onOffsetChange = playback::setSubtitleDelay,
        )
        ChoiceDialog(
            show = showChannelMode,
            onDismiss = { showChannelMode = false },
            backdrop = backdrop,
            title = labels.audioChannels,
            options = channelNames,
            selectedIndex = channelMode,
            onSelect = { mode ->
                channelMode = mode
                state.store.edit().putInt(PREF_CHANNEL_MODE, mode).apply()
                showChannelMode = false
            },
        )
        OffsetAdjustDialog(
            show = showAudioDelay,
            onDismiss = { showAudioDelay = false },
            backdrop = backdrop,
            title = labels.audioDelay,
            offsetMs = audioDelayMs,
            onOffsetChange = { audioDelayMs = it },
            steps = listOf(-100L, -50L, 50L, 100L),
            valueText = { signedMs(it) },
            stepText = { if (it > 0) "+$it" else "$it" },
        )
        SubtitleStyleDialog(
            show = showSubtitleStyle,
            onDismiss = { showSubtitleStyle = false },
            backdrop = backdrop,
            style = subtitleStyle,
            onStyleChange = {
                subtitleStyle = it
                it.save(state.store)
                playback.setSubtitleStyle(it)
            },
        )
        ColorEqualizerDialog(
            show = showColor,
            onDismiss = { showColor = false },
            backdrop = backdrop,
            color = videoColor,
            onColorChange = { videoColor = it },
            onCommit = {
                videoColor.save(state.store)
                playback.setVideoColor(videoColor)
            },
        )
        ChoiceDialog(
            show = showAudioTrack,
            onDismiss = { showAudioTrack = false },
            backdrop = backdrop,
            title = labels.audioTrack,
            options = audio.map { it.label },
            selectedIndex = audio.indexOfFirst { it.selected },
            onSelect = { index ->
                audio.getOrNull(index)?.let { playback.selectTrack(it.trackId, false) }
                showAudioTrack = false
            },
        )
        ChoiceDialog(
            show = showSubtitleTrack,
            onDismiss = { showSubtitleTrack = false },
            backdrop = backdrop,
            title = labels.primaryTrack,
            options = subtitles.map { it.label },
            selectedIndex = subtitles.indexOfFirst { it.trackId == primarySubtitleId },
            onSelect = { index ->
                val id = subtitles.getOrNull(index)?.trackId ?: 0
                if (id == secondarySubtitleId) secondarySubtitleId = primarySubtitleId
                primarySubtitleId = id
                showSubtitleTrack = false
            },
        )
        ChoiceDialog(
            show = showSecondaryTrack,
            onDismiss = { showSecondaryTrack = false },
            backdrop = backdrop,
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
        // Only music-source songs have artist / album pages; local files keep plain text.
        val infoSiteKey = track.pluginSiteKey
        val infoArtistNames = if (track.pluginArtist != null && infoSiteKey != null) {
            track.artist.orEmpty().split('、', '/', ',', ';', '|').map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }
        val infoArtistOpen: ((String) -> Unit)? = if (onOpenArtist != null && infoSiteKey != null && infoArtistNames.isNotEmpty()) {
            { name ->
                onOpenArtist(
                    Route.DiscoverList(
                        sourceKey = infoSiteKey.removePrefix(AUDIO_SITE_PREFIX),
                        topList = false,
                        id = name,
                        artist = true,
                    ),
                )
            }
        } else {
            null
        }
        val infoAlbumOpen: ((String) -> Unit)? = if (onOpenAlbum != null && infoSiteKey != null && !track.album.isNullOrBlank()) {
            { album -> onOpenAlbum(album, track.artist) }
        } else {
            null
        }
        PlayerInfoSheet(
            show = showInfo,
            onDismiss = { showInfo = false },
            backdrop = backdrop,
            info = PlayerInfo(
                title = track.title,
                artist = track.artist ?: stringResource(Res.string.ios_no_metadata),
                artistLinks = infoArtistNames,
                onArtistOpen = infoArtistOpen,
                album = track.album ?: stringResource(Res.string.ios_no_metadata),
                onAlbumOpen = infoAlbumOpen,
                albumArtist = audioProbe?.albumArtist,
                released = audioProbe?.released,
                lyricist = audioProbe?.lyricist,
                composer = audioProbe?.composer,
                genre = audioProbe?.genre,
                duration = formatDuration(if (playback.durationMs > 0L) playback.durationMs else track.durationMs),
                source = if (local != null) {
                    local.folderPath.ifEmpty { local.folderName }
                } else {
                    stringResource(Res.string.ios_stream_title)
                },
                size = local?.let { formatFileSize(it.sizeBytes) },
                bitDepth = audioProbe?.bitDepth ?: 0,
                quality = audioProbe?.quality?.label,
                qualityColor = audioProbe?.quality?.color ?: Color.Unspecified,
                bitrateKbps = audioProbe?.bitrateKbps ?: 0,
                fileName = local?.fileName,
            ),
        )
    }
    IosAddToPlaylist(
        state = state,
        song = playlistSong.takeIf { showPlaylistPicker },
        backdrop = backdrop,
        onDismiss = { showPlaylistPicker = false },
    )
    if (musicLayout) {
        IosMusicCastSheet(state, track, showMusicCast) { showMusicCast = false }
    }
}


private fun signedMs(ms: Long): String = if (ms < 0) "$ms ms" else "+$ms ms"

@Composable
private fun PlayerTheme(dark: Boolean, content: @Composable () -> Unit) {
    if (dark) {
        MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.Dark) }, content = content)
    } else {
        content()
    }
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

/** The video playlist panel's view of the player queue; rows are keyed by their position. */
@Composable
private fun rememberVideoQueue(playback: PlayerController): VideoPlaylist =
    remember(playback.queue, playback.currentIndex) {
        VideoPlaylist(
            title = "",
            entries = playback.queue.mapIndexed { index, item -> PlaylistEntry(index.toString(), item.title) },
            currentKey = playback.currentIndex.toString(),
        )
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
    moreAnchor: GlassPopupAnchor,
    speedAnchor: GlassPopupAnchor,
    onSpeed: () -> Unit,
    playlistAnchor: GlassPopupAnchor,
    onPlaylist: () -> Unit,
    onChannels: () -> Unit,
    menuOpen: Boolean,
    gestureState: VideoGestureState,
    subtitleStyle: SubtitleStyle,
    videoColor: VideoColor,
) {
    val playback = state.playback
    val gestureSettings = remember { GestureSettings.read(state.store) }
    var controlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(track.id) { controlsVisible = true }
    var showVolume by remember(track.id) { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    val castLabel = stringResource(Res.string.cast_title)
    val pipLabel = stringResource(Res.string.player_pip)
    val pipFailed = stringResource(Res.string.ios_pip_failed)
    // Bumped by every touch on a control, to restart the auto-hide timer.
    var interaction by remember { mutableStateOf(0) }
    val isPlaying = playback.status == PlayStatus.Playing
    LaunchedEffect(controlsVisible, isPlaying, interaction, menuOpen, showVolume, scrubbing, showCast) {
        if (controlsVisible && isPlaying && !menuOpen && !showCast && !showVolume && scrubbing == null) {
            delay(4_000L)
            controlsVisible = false
        }
    }
    var rotated by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { if (rotated) PlayerEngineBridge.video?.setLandscape(false) }
    }
    val brightness = rememberIosBrightness()
    val gestureHost = remember(playback, brightness) {
        IosGestureHost(playback, brightness, onToggleControls = { controlsVisible = !controlsVisible }, interaction = { interaction++ })
    }
    DisposableEffect(Unit) { onDispose { gestureState.reset { playback.setSpeed(it) } } }
    IosPictureTransform(gestureState)
    LaunchedEffect(Unit) { playback.setVideoColor(videoColor) }
    val haptic = LocalHapticFeedback.current
    var lastSliderSecond by remember { mutableStateOf(-1L) }
    val info = playback.videoInfo
    val videoTags = remember(info, track.title) {
        info?.let {
            VideoTags(
                it.width, it.height,
                it.dolbyVision || namesDolbyVision(track.title),
                it.atmos || namesAtmos(track.title),
                mpvCodecLabel(it.codec),
            )
        }
    }
    val live = track.live
    val hasPlaylist = live == null && playback.queue.size > 1
    val videoQueue = rememberVideoQueue(playback)
    val skipWindows = playback.skipWindows()
    val introEndMs = skipWindows?.introEndMs ?: 0L
    val canSkipIntro = skipWindows != null &&
        SkipRules.canSkipIntro(playback.positionMs, playback.durationMs, skipWindows)
    val canSkipOutro = skipWindows != null &&
        SkipRules.canSkipOutro(playback.positionMs, playback.durationMs, skipWindows)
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
    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val landscape = maxWidth > maxHeight
        // Subtitles move up while the control bar is on screen so it never covers them.
        val lift by animateDpAsState(if (controlsVisible) 88.dp else 0.dp)
        val liftFraction = lift / maxHeight
        LaunchedEffect(subtitleStyle, liftFraction, track.id) {
            PlayerEngineBridge.video?.setProperties(subtitleStyle.mpvOptions(liftFraction))
        }
        SharedVideoPlayerScene(
            sceneModifier = Modifier.fillMaxSize().videoGestures(gestureState, gestureSettings, gestureHost),
            surface = {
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
            },
            content = {
            SharedVideoControls(
            title = track.title,
            isPlaying = isPlaying,
            isLoading = playback.status == PlayStatus.Loading,
            error = if (playback.status == PlayStatus.Failed) playback.error ?: "" else null,
            positionMs = playback.positionMs,
            durationMs = playback.durationMs,
            knownDuration = playback.durationMs > 0L,
            dragFraction = scrubbing,
            controlsVisible = controlsVisible,
            onScrub = { fraction ->
                val second = (fraction * playback.durationMs).toLong() / 1000
                if (gestureSettings.hapticSliderDrag && second != lastSliderSecond) {
                    lastSliderSecond = second
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onScrubbing(fraction)
            },
            bufferedFraction = if (track.localPath == null && playback.durationMs > 0L) {
                (playback.bufferedMs.toFloat() / playback.durationMs).coerceIn(0f, 1f)
            } else {
                0f
            },
            onScrubFinished = {
                val fraction = scrubbing
                if (fraction != null && playback.durationMs > 0L) {
                    playback.seekToMs((fraction * playback.durationMs).toLong())
                }
                onScrubbing(null)
            },
            onSeekBy = {
                interaction++
                playback.seekByMs(it)
            },
            onTogglePlay = {
                interaction++
                playback.toggle()
            },
            onBack = onBack,
            onMore = onMore,
            solidButtons = false,
            titleContent = {
                VideoTitleRow(track.title, hasPlaylist, playlistAnchor, onPlaylist)
                if (videoTags != null && videoTags.hasBadges) {
                    VideoBadges(tags = videoTags, modifier = Modifier.padding(top = 2.dp), color = Color.White)
                }
            },
            actions = {
                ControlButton(
                    solid = false,
                    icon = MiuixIcons.Symbol.ScreenCasting,
                    description = castLabel,
                    backdrop = null,
                    onClick = {
                        interaction++
                        showCast = true
                    },
                )
                Spacer(Modifier.width(8.dp))
                VideoTopActions(
                    backdrop = null,
                    solid = false,
                    listenOnly = state.audioOnly,
                    onListenOnly = { state.audioOnly = true },
                    onChannels = if (live != null) onChannels else null,
                )
            },
            sideButton = if (live != null || hasPlaylist) {
                { forward ->
                    if (live != null) {
                        Spacer(Modifier.size(PlayerSeekButtonSize))
                    } else {
                        val target = videoQueue.neighbor(if (forward) 1 else -1)?.key?.toInt()
                        PlaylistSideButton(
                            forward = forward,
                            enabled = target != null,
                            backdrop = null,
                            solid = false,
                            onClick = {
                                interaction++
                                if (target != null) playback.playIndex(target)
                            },
                        )
                    }
                }
            } else {
                null
            },
            showProgress = live == null,
            aboveProgress = {
                if (live != null) {
                    LiveBadgeRow(
                        group = live.channel?.group.orEmpty(),
                        sourceIndex = live.sourceIndex,
                        sourceCount = live.channel?.urls?.size ?: 0,
                    )
                }
            },
            bottomActions = {
                VideoBottomActions(
                    backdrop = null,
                    solid = false,
                    volume = playback.volume,
                    onVolumeClick = {
                        interaction++
                        showVolume = !showVolume
                    },
                    speed = if (live == null) playback.speed else null,
                    speedAnchor = speedAnchor,
                    onSpeedClick = onSpeed,
                    landscape = landscape,
                    onRotate = {
                        interaction++
                        rotated = !landscape
                        PlayerEngineBridge.video?.setLandscape(!landscape)
                    },
                    trailing = {
                        val video = PlayerEngineBridge.video
                        if (video != null && video.pictureInPictureSupported()) {
                            Spacer(Modifier.width(8.dp))
                            ControlButton(
                                solid = false,
                                icon = MiuixIcons.Symbol.SmallWindow,
                                description = pipLabel,
                                backdrop = null,
                                onClick = {
                                    interaction++
                                    video.startPictureInPicture(
                                        object : PictureInPictureListener {
                                            override fun onFailed() {
                                                state.toast = IosToast(pipFailed)
                                            }
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            },
            overlay = {
                VideoVolumePanel(showVolume, playback.volume, null) { playback.setVolume(it) }
            },
            backdrop = null,
            moreModifier = Modifier.glassPopupAnchor(moreAnchor, cornerRadius = PlayerChromeButtonSize / 2, floating = true),
            moreContentModifier = Modifier.glassPopupAnchorContent(moreAnchor),
            skipIntroLabel = if (canSkipIntro) skipIntroLabel else null,
            onSkipIntro = if (canSkipIntro) ({ playback.seekToMs(introEndMs) }) else null,
            skipOutroLabel = if (canSkipOutro) skipOutroLabel else null,
            onSkipOutro = if (canSkipOutro) ({ playback.seekToMs(playback.durationMs) }) else null,
            )
            IosCastSheet(state, track, playback, showCast) { showCast = false }
            gestureState.hud?.let { current ->
                GestureHudPill(
                    hud = current,
                    backdrop = null,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(top = 72.dp),
                )
            }
            },
        )
    }
}

@Composable
private fun IosSharedVideoPage(
    state: IosAppState,
    track: PlayerItem,
    local: MediaEntry?,
    onBack: () -> Unit,
) {
    val playback = state.playback
    val page = remember { PlayerPageController() }
    val gestureState = rememberVideoGestureState()
    val gestureSettings = remember { GestureSettings.read(state.store) }
    val brightness = rememberIosBrightness()
    val gestureHost = remember(playback, brightness) {
        IosGestureHost(
            playback,
            brightness,
            onToggleControls = { page.toggleControls() },
            interaction = { page.touch() },
        )
    }
    DisposableEffect(Unit) { onDispose { gestureState.reset { playback.setSpeed(it) } } }
    IosPictureTransform(gestureState)
    var rotated by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (rotated) PlayerEngineBridge.video?.setLandscape(false) } }
    var showQueue by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    val shareAnchor = rememberGlassPopupAnchor()
    val shareUrl = videoShareUrl(playback.loadedAddress ?: track.url)
    val shareCopiedLabel = stringResource(Res.string.share_link_copied)
    val videoDownloads = LocalVideoDownloads.current
    var danmakuSettings by remember { mutableStateOf(DanmakuSettings.read(state.store)) }
    val videoQueue = rememberVideoQueue(playback)
    val live = track.live
    val backdrop = rememberLayerBackdrop()
    val castLabel = stringResource(Res.string.cast_title)
    val pipLabel = stringResource(Res.string.player_pip)
    val pipFailed = stringResource(Res.string.ios_pip_failed)
    val proLocked = stringResource(Res.string.pro_locked_toast)
    val info = PlayerInfo(
        title = track.title,
        artist = track.artist ?: stringResource(Res.string.ios_no_metadata),
        album = track.album ?: stringResource(Res.string.ios_no_metadata),
        duration = formatDuration(if (playback.durationMs > 0L) playback.durationMs else track.durationMs),
        source = if (local != null) local.folderPath.ifEmpty { local.folderName } else stringResource(Res.string.ios_stream_title),
        size = local?.let { formatFileSize(it.sizeBytes) },
        fileName = local?.fileName,
    )
    BoxWithConstraints(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
        val landscape = maxWidth > maxHeight
        val liftFraction = if (page.controlsVisible) 88.dp / maxHeight else 0f
        LaunchedEffect(playback.subtitleStyle, liftFraction, track.id) {
            PlayerEngineBridge.video?.setProperties(playback.subtitleStyle.mpvOptions(liftFraction))
        }
        Box(modifier = Modifier.fillMaxSize()) {
            SharedVideoPlayerPage(
                playback = playback,
                track = track,
                gestureState = gestureState,
                gestureSettings = gestureSettings,
                gestureHost = gestureHost,
                page = page,
                landscape = landscape,
                onRotate = {
                    page.touch()
                    rotated = !landscape
                    PlayerEngineBridge.video?.setLandscape(!landscape)
                },
                onBack = onBack,
                playlist = videoQueue,
                onPlaylistSelect = { entry -> entry.key.toIntOrNull()?.let(playback::playIndex) },
                videoSurface = { aspect ->
                    val ratio = aspect.ratio
                    if (ratio == null) {
                        IosVideoSurface(aspect = aspect.gravity, modifier = Modifier.fillMaxSize())
                    } else {
                        Box(modifier = Modifier.aspectRatio(ratio), contentAlignment = Alignment.Center) {
                            IosVideoSurface(aspect = 0, modifier = Modifier.fillMaxSize())
                        }
                    }
                },
                extraTopActions = {
                    ControlButton(
                        solid = false,
                        icon = MiuixIcons.Symbol.ScreenCasting,
                        description = castLabel,
                        backdrop = null,
                        onClick = {
                            page.touch()
                            showCast = true
                        },
                    )
                },
                bottomLeading = {
                    if (shareUrl != null) {
                        Spacer(Modifier.width(8.dp))
                        ControlButton(
                            solid = false,
                            icon = MiuixIcons.Symbol.Send,
                            description = stringResource(Res.string.share_button),
                            backdrop = null,
                            onClick = {
                                page.touch()
                                showShare = !showShare
                            },
                            modifier = Modifier.glassPopupAnchor(shareAnchor, cornerRadius = ButtonSize / 2, floating = true),
                        )
                    }
                },
                bottomTrailing = {
                    val video = PlayerEngineBridge.video
                    if (video != null && video.pictureInPictureSupported()) {
                        Spacer(Modifier.width(8.dp))
                        ControlButton(
                            solid = false,
                            icon = MiuixIcons.Symbol.SmallWindow,
                            description = pipLabel,
                            backdrop = null,
                            onClick = {
                                page.touch()
                                video.startPictureInPicture(
                                    object : PictureInPictureListener {
                                        override fun onFailed() {
                                            state.toast = IosToast(pipFailed)
                                        }
                                    },
                                )
                            },
                        )
                    }
                },
                livePanel = { dismiss ->
                    if (live != null) {
                        com.rosenii.player.ui.LiveChannelPanel(
                            session = live,
                            onSelect = { index ->
                                page.touch()
                                playback.selectLive(index)
                                dismiss()
                            },
                            onNextSource = {
                                val count = live.channel?.urls?.size ?: 0
                                if (count > 1) playback.selectLive(live.index, (live.sourceIndex + 1) % count)
                            },
                            onDismiss = dismiss,
                        )
                    }
                },
                audioOnly = state.audioOnly,
                onListenOnly = { want ->
                    if (want && !state.proUnlocked) {
                        state.toast = IosToast(proLocked)
                    } else {
                        state.audioOnly = want
                    }
                },
                proUnlocked = state.misc.proUnlocked,
                onProLocked = { state.toast = IosToast(proLocked) },
                keepScreenOn = state.playbackSettings.keepScreenOn,
                onKeepScreenOnChange = {
                    state.updatePlaybackSettings(state.playbackSettings.copy(keepScreenOn = it))
                },
                loopVideo = state.playbackSettings.loopVideo,
                onLoopVideoChange = {
                    state.updatePlaybackSettings(state.playbackSettings.copy(loopVideo = it))
                },
                onQueueClick = { showQueue = true },
                onAddToPlaylist = if (track.localFileName != null) { { showPlaylistPicker = true } } else null,
                info = info,
                defaultAspect = state.playbackSettings.defaultAspect,
                onSaveChannelMode = { state.store.edit().putInt(PREF_CHANNEL_MODE, it).apply() },
                onSaveSkipSwitch = { state.store.edit().putBoolean(PREF_SKIP_INTRO_OUTRO, it).apply() },
                onSaveSubtitleStyle = { it.save(state.store) },
                onSaveVideoColor = { it.save(state.store) },
                onSavePlayMode = { PlaybackModes.writeVideo(state.store, it) },
                danmakuSettings = danmakuSettings,
                onSaveDanmakuSettings = {
                    danmakuSettings = it
                    it.save(state.store)
                },
                dragPreview = DragPreview.entries[state.misc.dragPreview.coerceIn(0, 2)],
                videoRatio = playback.videoInfo?.let {
                    if (it.width > 0 && it.height > 0) it.width.toFloat() / it.height else 16f / 9f
                } ?: (16f / 9f),
            )
            if (shareUrl != null) {
                val url = shareUrl
                val shareTask = videoDownloads?.taskFor(url)
                val shareDownloadLabel = stringResource(Res.string.share_download)
                val shareDownloadStartedLabel = stringResource(Res.string.share_download_started)
                val entries = listOf(
                    DropdownEntry(
                        listOf(
                            DropdownItem(
                                text = stringResource(Res.string.share_copy_link),
                                onClick = {
                                    UIPasteboard.generalPasteboard.string = url
                                    state.toast = IosToast(shareCopiedLabel)
                                    showShare = false
                                },
                            ),
                            DropdownItem(
                                text = when (shareTask?.state) {
                                    VideoDownloadState.Downloading ->
                                        if (shareTask.progress >= 0f) {
                                            stringResource(Res.string.share_downloading, (shareTask.progress * 100).toInt())
                                        } else {
                                            stringResource(Res.string.share_download_started)
                                        }
                                    VideoDownloadState.Failed -> stringResource(Res.string.share_download_retry)
                                    VideoDownloadState.Done -> stringResource(Res.string.share_download_done)
                                    null -> shareDownloadLabel
                                },
                                onClick = {
                                    if (shareTask?.state != VideoDownloadState.Downloading && shareTask?.state != VideoDownloadState.Done) {
                                        videoDownloads?.start(url, track.title, track.headers + IosPlayHeaders.forUrl(url))
                                        state.toast = IosToast(shareDownloadStartedLabel)
                                    }
                                    showShare = false
                                },
                            ),
                            DropdownItem(
                                text = stringResource(Res.string.share_share),
                                onClick = {
                                    PlayerEngineBridge.cast?.share(url)
                                    showShare = false
                                },
                            ),
                        ),
                    ),
                )
                GlassIconDropdownMenu(
                    show = showShare,
                    onDismissRequest = { showShare = false },
                    anchor = shareAnchor,
                    anchorContent = {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Send.toImageVector(),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(PlayerChromeIconSize).glassPopupAnchorContent(shareAnchor),
                        )
                    },
                    entries = entries,
                    backdrop = backdrop,
                    visuals = GlassPopupDefaults.visuals(style = AppGlass.style(true)),
                    collapseOnSelection = true,
                )
            }
            IosQueueSheet(
                show = showQueue && live == null,
                backdrop = backdrop,
                playback = playback,
                onDismiss = { showQueue = false },
            )
            IosCastSheet(state, track, playback, showCast) { showCast = false }
            IosAddToPlaylist(
                state = state,
                song = (track.favoriteItem ?: track.localFileName?.let {
                    state.collections.localFavoriteItem(it, track.title, track.isVideo)
                })?.takeIf {
                    showPlaylistPicker && (it.kind == FavoriteKind.NetworkSong || it.kind == FavoriteKind.LocalMedia)
                },
                backdrop = backdrop,
                onDismiss = { showPlaylistPicker = false },
            )
        }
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
    metaKey: String?,
    onArtistClick: (() -> Unit)? = null,
    artistSourceRoute: Route? = null,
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
    onMode: () -> Unit,
    remainingSleep: Int,
    onlineLyrics: LyricsState?,
    lyricsOffsetMs: Long,
    onSpeed: () -> Unit,
    speedAnchor: GlassPopupAnchor,
    modeAnchor: GlassPopupAnchor,
    sleepAnchor: GlassPopupAnchor,
    moreAnchor: GlassPopupAnchor,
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
    val metaVersion = state.songMetaVersion
    LaunchedEffect(track.id, metaKey, metaVersion) {
        val key = metaKey
        val cached = key?.let {
            withContext(Dispatchers.Default) {
                iosSongMeta.readCover(it)?.let { bytes -> runCatching { decodeArtwork(bytes) }.getOrNull() }
            }
        }
        if (cached != null) {
            remoteCover = cached
            return@LaunchedEffect
        }
        val url = track.artworkUrl ?: return@LaunchedEffect
        remoteCover = runCatching {
            val bytes = state.network.fetchData(url)?.toByteArray() ?: return@runCatching null
            decodeArtwork(bytes)?.also {
                if (key != null) withContext(Dispatchers.Default) { iosSongMeta.writeCover(key, bytes) }
            }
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
        playback.queue.map {
            QueueEntry(key = it.id, uri = it.url, title = it.title, artist = it.artist, artwork = it.artworkUrl)
        }
    }
    val localFile = track.localFileName
    val favoriteSong = track.favoriteItem ?: localFile?.let {
        state.collections.localFavoriteItem(it, track.title, track.isVideo)
    }
    val isFavorite = favoriteSong?.let { state.collections.isFavorite(it) } == true
    val toggleFavorite: (() -> Unit)? = favoriteSong?.let { song ->
        { state.collections.toggleFavorite(song) }
    }
    val speedLabel = remember(playback.speed) {
        if (playback.speed % 1f == 0f) "${playback.speed.toInt()}x" else "${playback.speed}x"
    }
    val playMode = playback.playMode.toSharedPlayMode()
    val qualityLevels = SettingsKeys.QUALITY_LEVELS
    val qualityLabels = listOf(
        Res.string.music_quality_low,
        Res.string.music_quality_standard,
        Res.string.music_quality_high,
        Res.string.music_quality_super,
        Res.string.music_quality_lossless,
    ).map { stringResource(it) }
    val qualitySwitchable = track.resolveQuality != null
    val qualityAnchor = rememberGlassPopupAnchor()
    var chosenLevel by remember(track.id) {
        mutableStateOf(qualityLevels.getOrElse(state.misc.netMusicQuality) { SettingsKeys.DEFAULT_QUALITY })
    }
    var showQuality by remember(track.id) { mutableStateOf(false) }
    var qualityBusy by remember(track.id) { mutableStateOf(false) }
    var showComments by remember(track.id) { mutableStateOf(false) }
    val commentLoader = track.pluginComments
    val commentDate = remember {
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterMediumStyle
            timeStyle = NSDateFormatterNoStyle
        }
    }
    val qualityFailed = stringResource(Res.string.music_quality_failed)
    val qualityScope = rememberCoroutineScope()
    val downloadScope = rememberCoroutineScope()
    val downloadUrl = playback.loadedAddress?.takeIf {
        playback.currentTrack?.id == track.id && track.localPath == null && track.lanRequest == null &&
            (it.startsWith("http://", true) || it.startsWith("https://", true))
    }
    val castDevice = IosMusicCast.device
    val castScope = rememberCoroutineScope()
    val castUnsupported = stringResource(Res.string.music_cast_unsupported)
    // A different song while casting goes to the renderer; the phone stays paused.
    LaunchedEffect(castDevice, track.id, playback.loadedAddress) {
        val target = castDevice ?: return@LaunchedEffect
        val address = playback.loadedAddress ?: track.url
        if (IosMusicCast.lastAddress == address) return@LaunchedEffect
        val wasPlaying = playback.status == PlayStatus.Playing || IosMusicCast.playing
        if (wasPlaying) playback.pause()
        if (!IosMusicCast.push(target, track, address)) {
            state.toast = IosToast(castUnsupported)
            IosMusicCast.stop()
            if (wasPlaying) playback.play()
        }
    }
    // Follow the renderer's state and position, and move on to the next song when one finishes.
    LaunchedEffect(castDevice) {
        val target = castDevice ?: return@LaunchedEffect
        var wasPlaying = false
        while (true) {
            delay(1000)
            val transport = IosMusicCast.poll() ?: continue
            if (transport == "PLAYING") wasPlaying = true
            if ((transport == "STOPPED" || transport == "NO_MEDIA_PRESENT") && wasPlaying && !IosMusicCast.justPushed) {
                wasPlaying = false
                val address = playback.loadedAddress ?: track.url
                when {
                    playback.playMode == QueueMode.RepeatOne -> {
                        wasPlaying = IosMusicCast.push(target, track, address)
                    }
                    playback.queue.size == 1 && playback.playMode == QueueMode.RepeatAll -> {
                        wasPlaying = IosMusicCast.push(target, track, address)
                    }
                    playback.currentIndex < playback.queue.lastIndex -> playback.next()
                    else -> {
                        playback.pause()
                        playback.seekToMs(0L)
                    }
                }
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
    MusicPlayerScreen(
        title = track.title,
        info = info,
        lyrics = lyrics,
        lyricsOffsetMs = lyricsOffsetMs,
        effects = state.layout.musicEffects,
        isPlaying = if (castDevice != null) IosMusicCast.playing else playback.status == PlayStatus.Playing,
        loading = playback.status == PlayStatus.Loading,
        castDeviceName = castDevice?.name,
        positionMs = if (castDevice != null) IosMusicCast.positionMs else playback.positionMs,
        durationMs = if (castDevice != null && IosMusicCast.durationMs > 0L) IosMusicCast.durationMs else duration,
        knownDuration = (if (castDevice != null && IosMusicCast.durationMs > 0L) IosMusicCast.durationMs else duration) > 0L,
        dragFraction = scrubbing,
        onSeekDrag = onScrubbing,
        onSeekFinished = {
            val fraction = scrubbing
            if (fraction != null && duration > 0L) {
                val position = (fraction * duration).toLong()
                if (castDevice != null) castScope.launch { IosMusicCast.seek(position) } else playback.seekToMs(position)
            }
            onScrubbing(null)
        },
        onSeekTo = { if (castDevice != null) castScope.launch { IosMusicCast.seek(it) } else playback.seekToMs(it) },
        onTogglePlay = {
            if (castDevice != null) {
                castScope.launch { IosMusicCast.toggle(track, playback.loadedAddress ?: track.url) }
            } else {
                playback.toggle()
            }
        },
        hasNext = playback.hasNext,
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
        onArtistClick = onArtistClick,
        artistSourceRoute = artistSourceRoute,
        onDownload = downloadUrl?.let { url ->
            {
                downloadScope.launch {
                    state.toast = IosToast(getString(Res.string.music_download_started))
                    val saved = IosSongDownloader.download(
                        key = track.id,
                        url = url,
                        headers = track.headers + IosPlayHeaders.forUrl(url),
                        title = track.title,
                        state = state,
                    )
                    state.toast = IosToast(
                        getString(if (saved) Res.string.music_download_done else Res.string.music_download_failed),
                    )
                }
            }
        },
        downloadStatus = IosSongDownloader.statusOf(track.id),
        playMode = playMode,
        onPlayModeChange = {
            playback.playMode = it.toIosPlayMode()
            playback.savePlayMode(state.store, music = true)
        },
        speedText = speedLabel,
        onSpeedClick = onSpeed,
        speedButtonModifier = Modifier.glassPopupAnchor(speedAnchor, cornerRadius = ButtonSize / 2, floating = true),
        speedContentModifier = Modifier.glassPopupAnchorContent(speedAnchor),
        commentVisible = commentLoader != null,
        onCommentClick = { showComments = true },
        quality = null,
        qualityLabel = qualityLabels.getOrNull(qualityLevels.indexOf(chosenLevel)),
        qualityAlways = qualitySwitchable,
        onQualityClick = { if (!qualityBusy) showQuality = !showQuality },
        qualityButtonModifier = Modifier.glassPopupAnchor(qualityAnchor, cornerRadius = QualityCapsuleHeight / 2, floating = true),
        qualityContentModifier = Modifier.glassPopupAnchorContent(qualityAnchor),
        sleepTimerVisible = remainingSleep > 0,
        onSleepTimerClick = onSleep,
        sleepButtonModifier = Modifier.glassPopupAnchor(sleepAnchor, cornerRadius = QualityCapsuleHeight / 2, floating = true),
        sleepContentModifier = Modifier.glassPopupAnchorContent(sleepAnchor),
        onModeClick = onMode,
        modeButtonModifier = Modifier.glassPopupAnchor(modeAnchor, cornerRadius = QualityCapsuleHeight / 2, floating = true),
        modeContentModifier = Modifier.glassPopupAnchorContent(modeAnchor),
        onMoreClick = onMore,
        moreButtonModifier = Modifier.glassPopupAnchor(moreAnchor, cornerRadius = ButtonSize / 2, floating = true),
        moreContentModifier = Modifier.glassPopupAnchorContent(moreAnchor),
        backdrop = backdrop,
        backdropModifier = Modifier.layerBackdrop(backdrop),
        darkTheme = isDark,
        onClose = onBack,
    )
    if (qualitySwitchable) {
        GlassIconDropdownMenu(
            show = showQuality,
            onDismissRequest = { showQuality = false },
            anchor = qualityAnchor,
            anchorContent = {
                QualityButtonLabel(
                    quality = null,
                    onColor = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.glassPopupAnchorContent(qualityAnchor),
                    labelOverride = qualityLabels.getOrNull(qualityLevels.indexOf(chosenLevel)),
                )
            },
            entries = choiceEntries(qualityLabels, qualityLevels.indexOf(chosenLevel).coerceAtLeast(0)) { index ->
                val level = qualityLevels.getOrNull(index) ?: return@choiceEntries
                if (level == chosenLevel) {
                    showQuality = false
                    return@choiceEntries
                }
                if (!qualityBusy) {
                    qualityBusy = true
                    qualityScope.launch {
                        val next = try {
                            track.resolveQuality?.invoke(level)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        qualityBusy = false
                        if (next != null) {
                            if (playback.currentTrack?.id == track.id) {
                                chosenLevel = level
                                showQuality = false
                                playback.replaceCurrent(next, playback.positionMs)
                            }
                        } else {
                            state.toast = IosToast(qualityFailed)
                        }
                    }
                }
            },
            backdrop = backdrop,
            visuals = GlassPopupDefaults.visuals(style = AppGlass.style(isDark)),
            horizontalAlignment = Alignment.CenterHorizontally,
            collapseOnSelection = true,
        )
    }
    if (commentLoader != null) {
        MusicCommentsSheet(
            show = showComments,
            onDismiss = { showComments = false },
            backdrop = backdrop,
            sourceKey = track.id,
            loadComments = commentLoader,
            formatDate = { ms -> commentDate.stringFromDate(NSDate.dateWithTimeIntervalSince1970(ms / 1000.0)) },
        )
    }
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
                    com.rosenii.player.ui.QueueEntry(
                        "${track.id}#$nth", track.localPath, track.title, track.artist, artwork = track.artworkUrl,
                    )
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
