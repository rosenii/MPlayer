package com.rosenii.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Shared player frame: platform supplies AVPlayer/Media3 surface and the same common control content. */
@Composable
fun SharedPlayerFrame(
    modifier: Modifier = Modifier,
    video: Boolean,
    videoSurface: (@Composable BoxScope.() -> Unit)? = null,
    musicContent: @Composable BoxScope.() -> Unit,
    videoContent: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        if (video) videoContent() else musicContent()
        videoSurface?.invoke(this)
    }
}
