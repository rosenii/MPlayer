package com.rosenii.player

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.player_back
import com.rosenii.player.spike.PlayStatus
import com.rosenii.player.spike.VideoSurface
import com.rosenii.player.spike.rememberPlayerController
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.formatDuration
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSURL
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Plain full-screen player for an imported file: the system AVPlayer, a seek bar and play / pause. */
@Composable
fun IosPlayerScreen(media: LocalMedia, onBack: () -> Unit) {
    val player = rememberPlayerController()
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(media.path) {
        player.load(NSURL.fileURLWithPath(media.path).absoluteString ?: media.path)
    }
    val state = player.state
    val duration = state.durationSec

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(onClick = onBack) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                        contentDescription = stringResource(Res.string.player_back),
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Text(
                    text = media.title,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (media.isVideo) {
                    VideoSurface(controller = player, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Music1.toImageVector(),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(96.dp),
                    )
                }
            }
            if (state.status == PlayStatus.Failed) {
                Text(
                    text = state.error ?: "",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
            }
            Slider(
                value = scrubbing ?: if (duration > 0) (state.positionSec / duration).toFloat().coerceIn(0f, 1f) else 0f,
                onValueChange = { scrubbing = it },
                onValueChangeFinished = {
                    scrubbing?.let { player.seekTo(it * duration) }
                    scrubbing = null
                },
                enabled = duration > 0,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${formatDuration((state.positionSec * 1000).toLong())} / ${formatDuration((duration * 1000).toLong())}",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
                TextButton(
                    text = if (state.status == PlayStatus.Playing) "❚❚" else "▶",
                    onClick = { if (state.status == PlayStatus.Playing) player.pause() else player.play() },
                )
            }
        }
    }
}
