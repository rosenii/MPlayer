package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.rosenii.player.player.SubtitleStyle

/** mpv draws its own subtitles into the picture. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun SubtitleOverlay(style: SubtitleStyle, lift: Dp, modifier: Modifier = Modifier) = Unit

const val SECONDARY_STYLABLE = false
