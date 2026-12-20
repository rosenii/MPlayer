package com.rosenii.player.spike

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Video
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private class Sample(val title: String, val url: String)

// Public test media. Replace or type your own URL (a LAN WebDAV / Emby / plain HTTP file works too).
private val videoSamples = listOf(
    Sample("Apple HLS (bipbop, HEVC)", "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_adv_example_hevc/master.m3u8"),
    Sample("Big Buck Bunny (MP4)", "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"),
)
private val musicSamples = listOf(
    Sample("SoundHelix Song 1 (MP3)", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"),
    Sample("SoundHelix Song 2 (MP3)", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3"),
)

private fun clock(seconds: Double): String {
    val s = seconds.toInt().coerceAtLeast(0)
    val m = s / 60
    val r = s % 60
    return "$m:${r.toString().padStart(2, '0')}"
}

/**
 * Spike screen: checks that Miuix (theme, backdrop, glass navigation bar, glass surface, slider) renders on iOS and that
 * the system AVPlayer can play an HTTP / HLS URL behind it.
 */
@Composable
fun App() {
    val themeController = remember { ThemeController(ColorSchemeMode.System) }
    MiuixTheme(controller = themeController) {
        Spike()
    }
}

@Composable
private fun Spike() {
    val player = rememberPlayerController()
    val backdrop = rememberLayerBackdrop()
    var tab by remember { mutableStateOf(0) }
    var custom by remember { mutableStateOf(TextFieldValue("")) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    val state = player.state
    val samples = if (tab == 0) videoSamples else musicSamples

    Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background)) {
        // Everything the glass should sample is inside this layer. A UIKit-hosted video view is NOT captured by it;
        // that is one of the things this spike is here to show.
        Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(Color(0xFF3A7BD5), Color(0xFF9B59B6), Color(0xFFE67E22))),
                ),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "MPlayer iOS spike",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 12.dp),
                )
                VideoSurface(controller = player, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))

                // Glass transport panel.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(backdrop = backdrop, shape = GlassShape(24.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = when (state.status) {
                            PlayStatus.Idle -> "Pick something to play"
                            PlayStatus.Loading -> "Loading…"
                            PlayStatus.Playing -> "Playing"
                            PlayStatus.Paused -> "Paused"
                            PlayStatus.Ended -> "Ended"
                            PlayStatus.Failed -> "Failed: ${state.error ?: "unknown error"}"
                        },
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                    )
                    val duration = state.durationSec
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
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${clock(state.positionSec)} / ${clock(duration)}",
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                        )
                        TextButton(
                            text = if (state.status == PlayStatus.Playing) "Pause" else "Play",
                            onClick = { if (state.status == PlayStatus.Playing) player.pause() else player.play() },
                        )
                    }
                }

                // Sources.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(backdrop = backdrop, shape = GlassShape(24.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    samples.forEach { sample ->
                        TextButton(text = sample.title, onClick = { player.load(sample.url) }, modifier = Modifier.fillMaxWidth())
                    }
                    TextField(
                        value = custom,
                        onValueChange = { custom = it },
                        label = "Custom URL (http / https)",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        text = "Play URL",
                        onClick = { custom.text.trim().takeIf { it.isNotEmpty() }?.let(player::load) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = custom.text.isNotBlank(),
                    )
                }
                // Room for the floating navigation bar.
                Box(modifier = Modifier.padding(bottom = 96.dp))
            }
        }

        GlassNavigationBar(
            items = listOf(
                GlassNavigationItem(MiuixIcons.Symbol.Video.toImageVector(), "Video"),
                GlassNavigationItem(MiuixIcons.Symbol.Music1.toImageVector(), "Music"),
            ),
            selectedIndex = tab,
            onSelect = { tab = it },
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
