package com.rosenii.player.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.rosenii.player.ui.decodeArtwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.rosenii.player.DesktopStore
import com.rosenii.player.SettingsKeys
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.network.SongMetaFetcher
import com.rosenii.player.network.SongMetaKeys
import com.rosenii.player.network.PlayHeaders
import com.rosenii.player.network.downloadableAddress
import com.rosenii.player.ui.SongDownload
import com.rosenii.player.ui.SongDownloads
import com.rosenii.player.ui.SongSaver
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.rosenii.player.player.PlayerController
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.LyricsState
import com.rosenii.player.ui.MusicCommentsSheet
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
import com.rosenii.player.ui.rememberSongMetaFetch
import com.rosenii.player.ui.rememberMusicPageState
import com.rosenii.player.ui.songButtons
import com.rosenii.player.ui.trackInfoOf
import java.io.File
import java.nio.charset.Charset
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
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

/** A finished cover lookup; [image] is null when the song has none. */
private class LoadedCover(val image: ImageBitmap?)

/** The shared music page on the desktop player. Playback continues after it is closed. */
@Composable
internal fun DesktopMusicScreen(
    playback: PlayerController,
    favorites: FavoritesStore,
    effects: MusicEffects,
    songMeta: SongMetaFetcher,
    proUnlocked: Boolean,
    saver: SongSaver,
    onMessage: (String) -> Unit,
    onClose: () -> Unit,
) {
    val track = playback.currentTrack ?: return
    val page = rememberMusicPageState(playback, desktopMusicCast, { DesktopStore }, { desktopCastSong(playback) })
    val file = remember(track.url) { localFile(track.url) }
    // Fetched lyrics and covers are kept for files (and songs that carry a key of their own).
    val metaKey = track.metaKey ?: file?.let { SongMetaKeys.local(track.url) }
    val metaVersion = desktopSongMetaVersion
    // Order: what was fetched again by hand, the song's own, what was fetched for it, its address.
    var loadedCover by remember(track.url) { mutableStateOf<LoadedCover?>(null) }
    LaunchedEffect(track.url, metaVersion) {
        loadedCover = withContext(Dispatchers.IO) {
            fun decode(bytes: ByteArray?) = bytes?.let { runCatching { decodeArtwork(it) }.getOrNull() }
            LoadedCover(
                decode(metaKey?.let(songMeta::readPickedCover))
                    ?: file?.let(::songCover)
                    ?: decode(metaKey?.let(songMeta::readCover))
                    ?: decode(track.artworkUrl?.let { coverBytes(it) }),
            )
        }
    }
    val cover = loadedCover?.image
    val info: TrackInfo = remember(track.artist, track.album, cover) {
        trackInfoOf(track.artist, track.album, cover, cover?.let { image -> { size -> pixelGrid(image, size) } })
    }
    var lyrics by remember(track.url) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    LaunchedEffect(track.url, metaVersion) {
        lyrics = withContext(Dispatchers.IO) {
            metaKey?.let(songMeta::readPickedLyrics)?.let(::parseLyrics)
                ?: file?.let(::loadLyrics)
                ?: metaKey?.let(songMeta::readLyrics)?.let(::parseLyrics)
                ?: track.pluginLyric?.invoke()?.let(::parseLyrics)
        } ?: LyricsState.None
    }
    val queue = remember(playback.queue) { queueEntries(playback.queue, { it.url }, { null }) }
    var queueMode by remember { mutableStateOf(false) }
    var scrubbing by remember(track.id) { mutableStateOf<Float?>(null) }
    var showSpeed by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    var switching by remember { mutableStateOf(false) }
    var showComments by remember(track.id) { mutableStateOf(false) }
    val commentLoader = track.pluginComments
    val commentDate = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()) }
    val scope = rememberCoroutineScope()
    val qualityAnchor = rememberGlassPopupAnchor()
    val levels = listOf("low", "standard", "high", "super", "lossless")
    val levelLabels = listOf(
        stringResource(Res.string.music_quality_low),
        stringResource(Res.string.music_quality_standard),
        stringResource(Res.string.music_quality_high),
        stringResource(Res.string.music_quality_super),
        stringResource(Res.string.music_quality_lossless),
    )
    val level = levels.indexOf(track.onlineLevel()).coerceAtLeast(0)
    val switchable = track.resolveQuality != null
    val switchFailed = stringResource(Res.string.remote_play_failed)
    val speedAnchor = rememberGlassPopupAnchor()
    val moreAnchor = rememberGlassPopupAnchor()
    val backdrop = rememberLayerBackdrop()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val speedLabel = playerSpeedLabel(playback.speed)
    val visuals = GlassPopupDefaults.visuals(style = AppGlass.style(isDark))
    val timerLabels = SleepTimerMinutes.map { stringResource(Res.string.music_sleep_minutes, it) }
    val timerOff = stringResource(Res.string.subtitle_none)

    val fetchMeta = rememberSongMetaFetch(
        key = metaKey,
        title = track.title,
        artist = track.artist,
        durationMs = page.durationMs,
        lyrics = lyrics,
        coverLoading = loadedCover == null,
        hasCover = cover != null,
        autoEnabled = { DesktopStore.getBoolean(SettingsKeys.AUTO_FETCH_SONG_META, true) },
        shouldAutoTry = songMeta::shouldAutoTry,
        markTried = songMeta::markTried,
        fetch = {
            withContext(Dispatchers.Default) {
                songMeta.fetch(it.key, it.title, it.artist, it.durationMs, it.needLyrics, it.needCover, it.replace)
            }
        },
        toast = { message, _ -> onMessage(message) },
    )
    val fetchLabel = stringResource(
        if (fetchMeta.refetch) Res.string.music_refetch_meta else Res.string.music_fetch_meta,
    )

    // A stream can be kept; a file is here already and a playlist (HLS) is not one file.
    val downloadUrl = downloadableAddress(desktopCastSong(playback)?.address, localFile = file != null, viaLan = false)
        ?.takeUnless { it.substringBefore('?').endsWith(".m3u8", ignoreCase = true) || track.live != null }
    val downloadStarted = stringResource(Res.string.music_download_started)
    val downloadDone = stringResource(Res.string.music_download_done)
    val downloadFailed = stringResource(Res.string.music_download_failed)

    // The same record Home's favorites use, so a starred song shows up there.
    val buttons = songButtons(
        favorite = track.favoriteItem
            ?: file?.let { FavoriteItem(kind = FavoriteKind.LocalMedia, name = track.title, target = track.url) },
        isFavorite = { favorites.isFavorite(it.key) },
        setFavorite = favorites::setFavorite,
        downloadKey = downloadUrl?.let { track.id },
        onDownload = {
            if (downloadUrl != null) {
                val headers = downloadUrl.toHttpUrlOrNull()
                    ?.let { PlayHeaders.headersFor(it.host) }
                    .orEmpty()
                    .map { (name, value) -> "$name: $value" }
                SongDownloads.start(
                    scope = desktopDownloadScope,
                    key = track.id,
                    song = SongDownload(downloadUrl, track.title, track.artist, headers + track.headers),
                    saver = saver,
                    onStarted = { onMessage(downloadStarted) },
                    onFinished = { saved -> onMessage(if (saved) downloadDone else downloadFailed) },
                )
            }
        },
    )

    val castItem = desktopMusicCastItem(playback, showMore, proUnlocked, { showMore = false }, onMessage)

    // Swallows clicks that would otherwise reach the page underneath.
    ShellHost(modifier = Modifier.fillMaxSize().pointerInput(Unit) {}) {
        MusicPlayerScreen(
            title = track.title,
            info = info,
            castDeviceName = desktopMusicCast.device?.name,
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
            downloadStatus = buttons.downloadStatus,
            onDownload = buttons.onDownload,
            isFavorite = buttons.isFavorite,
            onToggleFavorite = buttons.onToggleFavorite,
            playMode = page.playMode,
            onPlayModeChange = page::selectPlayMode,
            speedText = speedLabel,
            onSpeedClick = { showSpeed = true },
            speedButtonModifier = Modifier.glassPopupAnchor(speedAnchor, cornerRadius = 24.dp, floating = true),
            speedContentModifier = Modifier.glassPopupAnchorContent(speedAnchor),
            commentVisible = commentLoader != null,
            onCommentClick = { showComments = true },
            onModeClick = {
                page.selectPlayMode(PlayMode.entries[(page.playMode.ordinal + 1) % PlayMode.entries.size])
            },
            qualityLabel = if (switchable) levelLabels[level] else null,
            qualityAlways = switchable,
            onQualityClick = { if (switchable && !switching) showQuality = true },
            qualityButtonModifier = Modifier.glassPopupAnchor(qualityAnchor, cornerRadius = 24.dp, floating = true),
            qualityContentModifier = Modifier.glassPopupAnchorContent(qualityAnchor),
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
        GlassIconDropdownMenu(
            show = showQuality,
            onDismissRequest = { showQuality = false },
            anchor = qualityAnchor,
            anchorContent = { Text(levelLabels[level], color = MiuixTheme.colorScheme.onSurface) },
            entries = choiceEntries(levelLabels, level) { index ->
                showQuality = false
                val resolve = track.resolveQuality
                if (resolve != null && index != level) {
                    switching = true
                    scope.launch {
                        try {
                            val next = resolve(levels[index])
                            // The song may have changed while the address was asked for.
                            if (next != null && playback.currentTrack?.id == next.id) {
                                playback.replaceCurrent(next, playback.positionMs)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            onMessage(e.message ?: switchFailed)
                        } finally {
                            switching = false
                        }
                    }
                }
            },
            backdrop = backdrop,
            visuals = visuals,
            collapseOnSelection = true,
        )
        if (commentLoader != null) {
            MusicCommentsSheet(
                show = showComments,
                onDismiss = { showComments = false },
                backdrop = backdrop,
                sourceKey = track.id,
                loadComments = commentLoader,
                formatDate = { commentDate.format(Instant.ofEpochMilli(it)) },
            )
        }
        // The "more" menu: casting, cover & lyrics for songs that can keep them, and the sleep timer.
        GlassIconDropdownMenu(
            show = showMore,
            onDismissRequest = { showMore = false },
            anchor = moreAnchor,
            anchorContent = { Text("⋯", color = MiuixTheme.colorScheme.onSurface) },
            entries = listOfNotNull(
                DropdownEntry(listOf(castItem)),
                metaKey?.let {
                    DropdownEntry(
                        listOf(
                            DropdownItem(
                                text = fetchLabel,
                                onClick = {
                                    showMore = false
                                    fetchMeta.run()
                                },
                            ),
                        ),
                    )
                },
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
