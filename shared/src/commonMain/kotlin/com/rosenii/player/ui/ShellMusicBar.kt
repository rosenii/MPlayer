package com.rosenii.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults

/** How the floating player bar above the navigation bar folds into the cover button while the list scrolls down. */
class ShellMusicBar(
    /** False while the floating bar is shown: the navigation bar then has no round button. */
    val coverInNavBar: Boolean,
    /** Goes on the page content, so its scrolling folds and restores the bar. */
    val contentModifier: Modifier,
    /** Goes on the floating player bar. */
    val barModifier: Modifier,
)

@Composable
fun rememberShellMusicBar(shown: Boolean): ShellMusicBar {
    var collapsed by remember { mutableStateOf(false) }
    LaunchedEffect(shown) { if (!shown) collapsed = false }
    // The navigation bar animates its trailing button with this same spring, so the two move as one.
    val progress = animateFloatAsState(
        targetValue = if (shown && collapsed) 1f else 0f,
        animationSpec = GlassMotion.navShowHide(),
        label = "musicBarCollapse",
    )
    val threshold = with(LocalDensity.current) { 24.dp.toPx() }
    val connection = remember(threshold) {
        object : NestedScrollConnection {
            // Distance dragged in one direction; turning around starts over, so a jittery finger does not flicker.
            private var travel = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Only what the list really scrolled under the finger: not flings, not pulls past an edge.
                if (source == NestedScrollSource.UserInput && consumed.y != 0f) {
                    if (travel * consumed.y < 0f) travel = 0f
                    travel += consumed.y
                    if (travel <= -threshold) collapsed = true
                    if (travel >= threshold) collapsed = false
                }
                return Offset.Zero
            }
        }
    }
    return ShellMusicBar(
        coverInNavBar = !shown || collapsed,
        contentModifier = if (shown) Modifier.nestedScroll(connection) else Modifier,
        barModifier = Modifier.collapseIntoCover { progress.value },
    )
}

/**
 * Shrinks the floating player bar into the spot of the cover button at the right end of the navigation bar below it
 * ([progress] 0 = shown, 1 = gone). The bar keeps its layout height, so the list above never jumps; once gone it is
 * not placed, so it takes no touches.
 */
private fun Modifier.collapseIntoCover(progress: () -> Float): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (progress() < 0.99f) placeable.place(0, 0)
        }
    }
    .graphicsLayer {
        val p = progress().coerceIn(0f, 1f)
        val coverRadius = GlassNavigationBarDefaults.Height.toPx() / 2f
        transformOrigin = TransformOrigin(if (size.width > 0f) 1f - coverRadius / size.width else 1f, 0.5f)
        scaleX = 1f - 0.84f * p
        scaleY = scaleX
        // From this bar's centre to the cover's: half this bar, the 12 dp gap, half the navigation bar.
        translationY = p * (size.height / 2f + 12.dp.toPx() + coverRadius)
        alpha = (1f - 1.25f * p).coerceAtLeast(0f)
        // Keeps the glass buttons' shadows from being clipped by an offscreen layer while fading.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
