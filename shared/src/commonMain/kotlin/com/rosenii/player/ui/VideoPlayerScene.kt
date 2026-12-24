package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * The common video player scene: a black full-screen box with the gesture target, the picture (or the loading /
 * listen-only placeholder) and the control/overlay layers above it. Android and iOS supply their own surface,
 * gesture host and platform-only overlays/menus; layout and stacking stay in one place.
 */
@Composable
fun SharedVideoPlayerScene(
    modifier: Modifier = Modifier,
    sceneModifier: Modifier = Modifier,
    background: Color = Color.Black,
    surface: @Composable BoxScope.() -> Unit,
    overlays: @Composable BoxWithConstraintsScope.() -> Unit = {},
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize().background(background)) {
        Box(
            modifier = Modifier.fillMaxSize().then(sceneModifier),
            contentAlignment = Alignment.Center,
        ) {
            surface()
        }
        overlays()
        content()
    }
}
