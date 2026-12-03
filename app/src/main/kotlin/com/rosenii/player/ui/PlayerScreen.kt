package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import com.rosenii.player.R
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.toImageVector

/** Full-screen player: video surface (or title for audio), seek bar and play/pause. */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    player: Player,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var hasVideo by remember { mutableStateOf(player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) }
    var videoSize by remember { mutableStateOf(player.videoSize) }
    var title by remember { mutableStateOf(player.mediaMetadata.title?.toString().orEmpty()) }
    var duration by remember { mutableLongStateOf(player.duration) }
    var position by remember { mutableLongStateOf(player.currentPosition) }
    var dragging by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                hasVideo = tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                videoSize = size
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                title = mediaMetadata.title?.toString().orEmpty()
            }

            override fun onEvents(source: Player, events: Player.Events) {
                isPlaying = source.isPlaying
                duration = source.duration
                position = source.currentPosition
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player, isPlaying) {
        while (isPlaying) {
            position = player.currentPosition
            delay(250)
        }
    }

    val knownDuration = duration > 0 && duration != C.TIME_UNSET
    val sliderMax = if (knownDuration) duration.toFloat() else 1f
    val sliderValue = dragging ?: position.coerceIn(0L, if (knownDuration) duration else 0L).toFloat()

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (hasVideo) {
            val ratio = if (videoSize.width > 0 && videoSize.height > 0) {
                videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            } else {
                16f / 9f
            }
            PlayerSurface(
                player = player,
                modifier = Modifier.align(Alignment.Center).aspectRatio(ratio),
            )
        } else {
            Text(
                text = title,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
            )
        }

        Row(
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                contentDescription = stringResource(R.string.player_back),
                tint = Color.White,
                modifier = Modifier
                    .size(48.dp)
                    .clickable(role = Role.Button, onClick = onClose)
                    .padding(10.dp),
            )
            if (hasVideo) {
                Text(text = title, color = Color.White, modifier = Modifier.padding(start = 4.dp))
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Slider(
                value = sliderValue,
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { player.seekTo(it.toLong()) }
                    dragging = null
                },
                valueRange = 0f..sliderMax,
                enabled = knownDuration,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = formatTime(sliderValue.toLong()), color = Color.White)
                Text(text = if (knownDuration) formatTime(duration) else "--:--", color = Color.White)
            }
            val playPauseIcon = if (isPlaying) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play
            Icon(
                imageVector = playPauseIcon.toImageVector(),
                contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                tint = Color.White,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(64.dp)
                    .clickable(role = Role.Button) {
                        if (player.isPlaying) {
                            player.pause()
                        } else {
                            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
                            player.play()
                        }
                    }
                    .padding(14.dp),
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
