package com.rosenii.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class SharedPlayerState(
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    val loading: Boolean = false,
    val playMode: String = "",
    val isVideo: Boolean = false,
)

/** The transport row used by both platform players; rendering engines only supply state/callbacks. */
@Composable
fun SharedTransportControls(
    state: SharedPlayerState,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onQueue: (() -> Unit)? = null,
    onSleep: (() -> Unit)? = null,
    onInfo: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    Column(modifier.fillMaxWidth()) {
        PlaybackSeekBar(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            dragFraction = dragging,
            enabled = state.durationMs > 0L,
            onSeekDrag = { dragging = it },
            onSeekFinished = { dragging?.let { onSeek((it * state.durationMs).toLong()) }; dragging = null },
            backdrop = null,
            style = AppGlass.style(true),
            accentLight = MiuixTheme.colorScheme.primary,
            trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = .15f),
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly) {
            GlassIconButton(onClick = onPrevious) { Icon(MiuixIcons.Symbol.ChevronBackward.toImageVector(), stringResource(Res.string.music_previous), tint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(26.dp)) }
            GlassIconButton(onClick = onToggle) { Icon((if (state.playing || state.loading) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play).toImageVector(), stringResource(if (state.playing) Res.string.player_pause else Res.string.player_play), tint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(34.dp)) }
            GlassIconButton(onClick = onNext) { Icon(MiuixIcons.Symbol.ChevronForward.toImageVector(), stringResource(Res.string.music_next), tint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(26.dp)) }
        }
        if (onQueue != null || onSleep != null || onInfo != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            onQueue?.let { TextButton(stringResource(Res.string.music_queue), it) }
            onSleep?.let { TextButton(stringResource(Res.string.music_sleep_timer), it) }
            onInfo?.let { TextButton(stringResource(Res.string.music_info), it) }
        }
        Text(text = "${formatDuration(state.positionMs)} / ${formatDuration(state.durationMs)}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}
