package com.rosenii.player.ui

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.network.SearchSongInfo
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * The network song that is being started: what the search result already knows about it, so the music screen can be
 * shown at once (title, artist, cover) while its stream is still being resolved.
 */
internal data class PendingMusic(val title: String, val info: SearchSongInfo)

/**
 * The music player as it looks before the stream of a network song is known: the real [MusicPlayerScreen] with
 * the song's title / artist / cover, no progress, and a spinner in place of the play button. It is replaced by the
 * live player page as soon as playback has been handed to the service (which keeps showing the same cover and the
 * same spinner until the stream has buffered), so nothing but the controls' state changes.
 */
@Composable
internal fun MusicLoadingScreen(
    pending: PendingMusic,
    appDark: Boolean,
    effects: MusicEffects,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Same keys as the live page, so the cover that is loaded here is reused there.
    val trackInfo = rememberTrackInfo(Uri.EMPTY, pending.info)
    val backdrop = rememberLayerBackdrop()
    val controller = remember(appDark) {
        ThemeController(if (appDark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
    }
    val volume = remember {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
        if (audio == null || max <= 0) 0.5f else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }
    MiuixTheme(controller = controller) {
        ShellHost(
            modifier = modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
            containerColor = Color.Transparent,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                MusicPlayerScreen(
                    title = pending.title,
                    info = trackInfo,
                    lyrics = LyricsState.Loading,
                    effects = effects,
                    isPlaying = false,
                    loading = true,
                    positionMs = 0L,
                    durationMs = 0L,
                    knownDuration = false,
                    dragFraction = null,
                    onSeekDrag = {},
                    onSeekFinished = {},
                    onSeekTo = {},
                    onTogglePlay = {},
                    hasNext = false,
                    onPrevious = {},
                    onNext = {},
                    volume = volume,
                    onVolumeChange = {},
                    onVolumeFinished = {},
                    queueSize = 0,
                    queueMode = false,
                    onQueueClick = {},
                    queue = emptyList(),
                    queueIndex = 0,
                    onQueueItemClick = {},
                    onQueueMove = { _, _ -> },
                    onQueueRemove = {},
                    isFavorite = false,
                    onToggleFavorite = {},
                    playMode = PlayMode.Sequential,
                    onPlayModeChange = {},
                    speedText = "1x",
                    onSpeedClick = {},
                    speedButtonModifier = Modifier,
                    speedContentModifier = Modifier,
                    onMoreClick = {},
                    moreButtonModifier = Modifier,
                    moreContentModifier = Modifier,
                    backdrop = backdrop,
                    backdropModifier = Modifier.layerBackdrop(backdrop),
                    darkTheme = appDark,
                    onClose = onClose,
                )
            }
        }
    }
}
