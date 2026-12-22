package com.rosenii.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class SharedVideoControlsState(
    val positionMs: Long, val durationMs: Long, val playing: Boolean,
    val loading: Boolean = false, val live: Boolean = false,
    val skipIntroMs: Long = 0L, val skipOutroMs: Long = 0L,
)

/** Common video transport row matching the Android centered 10-second controls. */
@Composable
fun SharedVideoControls(
    state: SharedVideoControlsState,
    onToggle: () -> Unit, onSeekBy: (Long) -> Unit,
    onPrevious: (() -> Unit)? = null, onNext: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null, onQueue: (() -> Unit)? = null,
    onSkipIntro: (() -> Unit)? = null, onSkipOutro: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            if (state.live) Spacer(Modifier.size(48.dp)) else GlassIconButton(onClick = { onSeekBy(-10_000L) }) {
                Icon(MiuixIcons.Symbol.PlaybackSpeed.toImageVector(), stringResource(Res.string.player_seek_back), tint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(30.dp))
            }
            GlassIconButton(onClick = onToggle) {
                Icon((if (state.playing || state.loading) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play).toImageVector(),
                    stringResource(if (state.playing) Res.string.player_pause else Res.string.player_play), tint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(40.dp))
            }
            if (state.live) Spacer(Modifier.size(48.dp)) else GlassIconButton(onClick = { onSeekBy(10_000L) }) {
                Icon(MiuixIcons.Symbol.PlaybackSpeed.toImageVector(), stringResource(Res.string.player_seek_forward), tint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(30.dp))
            }
        }
        if (!state.live) {
            PlaybackSeekBar(state.positionMs, state.durationMs, null, state.durationMs > 0,
                { }, {}, null, AppGlass.style(true), MiuixTheme.colorScheme.primary, MiuixTheme.colorScheme.onSurface.copy(alpha = .15f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (onPrevious != null) TextButton(stringResource(Res.string.music_previous), onPrevious)
            if (onSkipIntro != null && state.skipIntroMs > 0) TextButton(stringResource(Res.string.skip_intro), onSkipIntro)
            if (onQueue != null) TextButton(stringResource(Res.string.live_channels), onQueue)
            if (onSkipOutro != null && state.skipOutroMs > 0) TextButton(stringResource(Res.string.skip_outro), onSkipOutro)
            if (onNext != null) TextButton(stringResource(Res.string.music_next), onNext)
            if (onMore != null) TextButton(stringResource(Res.string.player_more), onMore)
        }
    }
}
