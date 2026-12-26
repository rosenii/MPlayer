package com.rosenii.player.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.rosenii.player.player.AudioOutputSettings

/** Never shown: the mpv build has no exclusive output. */
@Composable
fun usbExclusiveStatus(): String = ""

/** USB exclusive output is built on Media3; the mpv build hides its entry, so a restored route just goes back. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun UsbExclusiveScreen(
    settings: AudioOutputSettings,
    onChange: (AudioOutputSettings) -> Unit,
    onOpenPro: () -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(Unit) { onBack() }
}
