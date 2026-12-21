package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.music_info
import com.rosenii.player.resources.music_lyrics_empty
import com.rosenii.player.resources.music_queue
import com.rosenii.player.resources.music_sleep_timer
import com.rosenii.player.resources.player_back
import com.rosenii.player.resources.player_more
import com.rosenii.player.resources.player_play_mode
import com.rosenii.player.resources.player_loading
import com.rosenii.player.ui.effect.BgEffectBackground
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.PlaybackSpeed
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The shared music player page, following the Android layout: artwork with a lyric column, seek bar and
 * elapsed / remaining time, the shared transport buttons, and the queue / sleep / play-mode / info row.
 * iOS supplies its AVPlayer state, artwork view and lyric lines; the controls themselves are the same code
 * as Android's player widgets.
 */
@Composable
fun SharedMusicPlayerContent(
    title: String,
    artist: String?,
    isDark: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    error: String?,
    positionMs: Long,
    durationMs: Long,
    knownDuration: Boolean,
    dragFraction: Float?,
    lyrics: List<TimedTextLine>,
    onLyricClick: (Long) -> Unit,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onMore: () -> Unit,
    onQueue: () -> Unit,
    onSleep: () -> Unit,
    onInfo: () -> Unit,
    onCyclePlayMode: () -> Unit,
    remainingSleepMinutes: Int,
    flowBackground: Boolean,
    miniLyrics: Boolean,
    artwork: @Composable (Modifier) -> Unit,
) {
    val topColor = if (isDark) Color(0xFF1B1B2F) else Color(0xFFE8E5FF)
    val background = Brush.verticalGradient(listOf(topColor, MiuixTheme.colorScheme.background))
    val lyricIndex = remember(lyrics, positionMs) { TimedText.indexAt(lyrics, positionMs) }
    val lyricsState = rememberLazyListState()
    LaunchedEffect(lyricIndex, lyrics) {
        if (lyricIndex >= 0) lyricsState.animateScrollToItem((lyricIndex - 2).coerceAtLeast(0))
    }
    val shownPosition = if (dragFraction != null && knownDuration) (dragFraction * durationMs).toLong() else positionMs
    val onSurface = MiuixTheme.colorScheme.onSurface

    Box(modifier = Modifier.fillMaxSize().background(background)) {
        BgEffectBackground(dynamicBackground = flowBackground, modifier = Modifier.fillMaxSize()) {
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
                    PlayerGlassButton(onClick = onBack, backdrop = null, style = AppGlass.style(isDark)) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                            contentDescription = stringResource(Res.string.player_back),
                            tint = onSurface,
                            modifier = Modifier.size(PlayerChromeIconSize),
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(
                            text = title,
                            color = onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        artist?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                text = it,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    PlayerGlassButton(onClick = onMore, backdrop = null, style = AppGlass.style(isDark)) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.More.toImageVector(),
                            contentDescription = stringResource(Res.string.player_more),
                            tint = onSurface,
                            modifier = Modifier.size(PlayerChromeIconSize),
                        )
                    }
                }
                AdaptiveMusicBody(
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp),
                    artwork = { modifier -> artwork(modifier) },
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (lyrics.isNotEmpty()) {
                            LazyColumn(
                                state = lyricsState,
                                modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                itemsIndexed(lyrics) { index, line ->
                                    Text(
                                        text = line.text,
                                        color = if (index == lyricIndex) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        fontSize = if (index == lyricIndex) 17.sp else 14.sp,
                                        fontWeight = if (index == lyricIndex) FontWeight.SemiBold else FontWeight.Normal,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onLyricClick(line.startMs) }
                                            .padding(vertical = 6.dp),
                                    )
                                }
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (isLoading) stringResource(Res.string.player_loading) else stringResource(Res.string.music_lyrics_empty),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    fontSize = 14.sp,
                                )
                            }
                        }
                        if (miniLyrics) {
                            val mini = lyrics.getOrNull(lyricIndex)?.text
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
                        if (error != null) {
                            Text(
                                text = error,
                                color = MiuixTheme.colorScheme.error,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = formatDuration(shownPosition),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 13.sp,
                            )
                            Box(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                PlaybackSeekBar(
                                    positionMs = positionMs,
                                    durationMs = durationMs,
                                    dragFraction = dragFraction,
                                    enabled = knownDuration,
                                    onSeekDrag = onScrub,
                                    onSeekFinished = onScrubFinished,
                                    backdrop = null,
                                    style = AppGlass.style(isDark),
                                    accentLight = MiuixTheme.colorScheme.primary,
                                    trackColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.25f),
                                )
                            }
                            Text(
                                text = if (knownDuration) "-" + formatDuration((durationMs - shownPosition).coerceAtLeast(0L)) else "--:--",
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 13.sp,
                            )
                        }
                        SharedMusicTransport(
                            isPlaying = isPlaying,
                            isLoading = isLoading,
                            onPrevious = onPrevious,
                            onTogglePlay = onTogglePlay,
                            onNext = onNext,
                            modifier = Modifier.padding(top = 10.dp),
                            backdrop = null,
                            tint = onSurface,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayerGlassButton(onClick = onQueue, backdrop = null, style = AppGlass.style(isDark)) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Playlist.toImageVector(),
                                    contentDescription = stringResource(Res.string.music_queue),
                                    tint = onSurface,
                                    modifier = Modifier.size(PlayerChromeIconSize),
                                )
                            }
                            PlayerGlassButton(onClick = onSleep, backdrop = null, style = AppGlass.style(isDark)) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Timer.toImageVector(),
                                    contentDescription = stringResource(Res.string.music_sleep_timer),
                                    tint = if (remainingSleepMinutes > 0) MiuixTheme.colorScheme.primary else onSurface,
                                    modifier = Modifier.size(PlayerChromeIconSize),
                                )
                            }
                            PlayerGlassButton(onClick = onCyclePlayMode, backdrop = null, style = AppGlass.style(isDark)) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(),
                                    contentDescription = stringResource(Res.string.player_play_mode),
                                    tint = onSurface,
                                    modifier = Modifier.size(PlayerChromeIconSize),
                                )
                            }
                            PlayerGlassButton(onClick = onInfo, backdrop = null, style = AppGlass.style(isDark)) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Info.toImageVector(),
                                    contentDescription = stringResource(Res.string.music_info),
                                    tint = onSurface,
                                    modifier = Modifier.size(PlayerChromeIconSize),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
