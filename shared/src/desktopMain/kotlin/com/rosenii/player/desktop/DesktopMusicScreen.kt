package com.rosenii.player.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.rosenii.player.DesktopStore
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.network.CastDevice
import com.rosenii.player.player.CastSong
import com.rosenii.player.network.CastStatus
import com.rosenii.player.player.MusicCastSession
import com.rosenii.player.player.MusicRenderer
import com.rosenii.player.player.PlayerController
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.LyricsState
import com.rosenii.player.ui.MusicEffects
import com.rosenii.player.ui.MusicPlayerScreen
import com.rosenii.player.ui.PlayMode
import com.rosenii.player.ui.PlayerSpeedChoices
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.SleepTimerMinutes
import com.rosenii.player.ui.TrackInfo
import com.rosenii.player.ui.choiceEntries
import com.rosenii.player.ui.decodeLyricsText
import com.rosenii.player.ui.parseLyrics
import com.rosenii.player.ui.playerSpeedLabel
import com.rosenii.player.ui.queueEntries
import com.rosenii.player.ui.readEmbeddedLyrics
import com.rosenii.player.ui.rememberMusicPageState
import com.rosenii.player.ui.songButtons
import com.rosenii.player.ui.trackInfoOf
import java.io.File
import java.nio.charset.Charset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 音乐流转 is not on Windows yet, so no device is ever picked. */
private object NoRenderer : MusicRenderer {
    override suspend fun send(target: CastDevice, song: CastSong) = false
    override suspend fun pause(target: CastDevice) = false
    override suspend fun resume(target: CastDevice) = false
    override suspend fun seek(target: CastDevice, positionMs: Long) = false
    override suspend fun stop(target: CastDevice) = Unit
    override suspend fun status(target: CastDevice): CastStatus? = null
}

/** The shared music page on the desktop player. Playback continues after it is closed. */
@Composable
internal fun DesktopMusicScreen(
    playback: PlayerController,
    favorites: FavoritesStore,
    effects: MusicEffects,
    onClose: () -> Unit,
) {
    val track = playback.currentTrack ?: return
    val cast = remember { MusicCastSession(NoRenderer) }
    val page = rememberMusicPageState(playback, cast, { DesktopStore }, { null })
    val file = remember(track.url) { localFile(track.url) }
    val cover by produceState<ImageBitmap?>(null, track.url) {
        value = null
        value = withContext(Dispatchers.IO) { file?.let(::songCover) }
    }
    val info: TrackInfo = remember(track.artist, track.album, cover) {
        trackInfoOf(track.artist, track.album, cover, cover?.let { image -> { size -> pixelGrid(image, size) } })
    }
    val lyrics by produceState<LyricsState>(LyricsState.Loading, track.url) {
        value = LyricsState.Loading
        value = withContext(Dispatchers.IO) { file?.let(::loadLyrics) } ?: LyricsState.None
    }
    val queue = remember(playback.queue) { queueEntries(playback.queue, { it.url }, { null }) }
    var queueMode by remember { mutableStateOf(false) }
    var scrubbing by remember(track.id) { mutableStateOf<Float?>(null) }
    var showSpeed by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    val speedAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    val backdrop = rememberLayerBackdrop()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val speedLabel = playerSpeedLabel(playback.speed)
    val visuals = GlassPopupDefaults.visuals(style = AppGlass.style(isDark))
    val timerLabels = SleepTimerMinutes.map { stringResource(Res.string.music_sleep_minutes, it) }
    val timerOff = stringResource(Res.string.subtitle_none)

    // The same record Home's favorites use, so a starred song shows up there.
    val buttons = songButtons(
        favorite = file?.let { FavoriteItem(kind = FavoriteKind.LocalMedia, name = track.title, target = track.url) },
        isFavorite = { favorites.isFavorite(it.key) },
        setFavorite = favorites::setFavorite,
        downloadKey = null,
        onDownload = {},
    )

    // Swallows clicks that would otherwise reach the page underneath.
    ShellHost(modifier = Modifier.fillMaxSize().pointerInput(Unit) {}) {
        MusicPlayerScreen(
            title = track.title,
            info = info,
            lyrics = lyrics,
            effects = effects,
            isPlaying = page.isPlaying,
            loading = page.loading,
            positionMs = page.positionMs,
            durationMs = page.durationMs,
            knownDuration = page.durationMs > 0L,
            dragFraction = scrubbing,
            onSeekDrag = { scrubbing = it },
            onSeekFinished = {
                page.seekToFraction(scrubbing)
                scrubbing = null
            },
            onSeekTo = page::seekTo,
            onTogglePlay = page::togglePlay,
            hasNext = playback.hasNext,
            onPrevious = { page.previous() },
            onNext = { page.next() },
            volume = playback.volume,
            onVolumeChange = { playback.setVolume(it) },
            onVolumeFinished = {},
            queueSize = queue.size,
            queueMode = queueMode,
            onQueueClick = { queueMode = !queueMode },
            queue = queue,
            queueIndex = page.queueIndex,
            onQueueItemClick = { page.playAt(it) },
            onQueueMove = { from, to -> page.move(from, to) },
            onQueueRemove = { page.remove(it) },
            isFavorite = buttons.isFavorite,
            onToggleFavorite = buttons.onToggleFavorite,
            playMode = page.playMode,
            onPlayModeChange = page::selectPlayMode,
            speedText = speedLabel,
            onSpeedClick = { showSpeed = true },
            speedButtonModifier = Modifier.glassPopupAnchor(speedAnchor, cornerRadius = 24.dp, floating = true),
            speedContentModifier = Modifier.glassPopupAnchorContent(speedAnchor),
            onModeClick = {
                page.selectPlayMode(PlayMode.entries[(page.playMode.ordinal + 1) % PlayMode.entries.size])
            },
            onMoreClick = { showMore = true },
            moreButtonModifier = Modifier.glassPopupAnchor(moreAnchor, cornerRadius = 24.dp, floating = true),
            moreContentModifier = Modifier.glassPopupAnchorContent(moreAnchor),
            backdrop = backdrop,
            backdropModifier = Modifier.layerBackdrop(backdrop),
            darkTheme = isDark,
            onClose = onClose,
        )
        GlassIconDropdownMenu(
            show = showSpeed,
            onDismissRequest = { showSpeed = false },
            anchor = speedAnchor,
            anchorContent = { Text(speedLabel, color = MiuixTheme.colorScheme.onSurface) },
            entries = choiceEntries(
                PlayerSpeedChoices.map(::playerSpeedLabel),
                PlayerSpeedChoices.indexOf(playback.speed),
            ) {
                playback.setSpeed(PlayerSpeedChoices[it])
                showSpeed = false
            },
            backdrop = backdrop,
            visuals = visuals,
            collapseOnSelection = true,
        )
        // The "more" menu holds the sleep timer for now.
        GlassIconDropdownMenu(
            show = showMore,
            onDismissRequest = { showMore = false },
            anchor = moreAnchor,
            anchorContent = { Text("⋯", color = MiuixTheme.colorScheme.onSurface) },
            entries = listOf(
                DropdownEntry(
                    timerLabels.mapIndexed { index, label ->
                        DropdownItem(
                            text = label,
                            selected = playback.sleepTimerMinutes == SleepTimerMinutes[index],
                            onClick = {
                                playback.startSleepTimer(SleepTimerMinutes[index])
                                showMore = false
                            },
                        )
                    } + DropdownItem(
                        text = timerOff,
                        selected = playback.sleepTimerMinutes <= 0,
                        onClick = {
                            playback.cancelSleepTimer()
                            showMore = false
                        },
                    ),
                ),
            ),
            backdrop = backdrop,
            visuals = visuals,
            collapseOnSelection = true,
        )
    }
}

private fun pixelGrid(image: ImageBitmap, size: Int): IntArray =
    scaled(image, size).getRGB(0, 0, size, size, null, 0, size)

/** A .lrc file with the song's name wins over lyrics stored in its tags. */
private fun loadLyrics(song: File): LyricsState? = runCatching {
    val sidecar = File(song.parentFile, song.nameWithoutExtension + ".lrc")
    val text = if (sidecar.isFile) {
        decodeLyricsText(sidecar.readBytes()) { String(it, Charset.forName("GB18030")) }
    } else {
        song.inputStream().buffered().use { input ->
            readEmbeddedLyrics(StreamByteSource(input))
        }
    }
    text?.let(::parseLyrics)
}.getOrNull()
