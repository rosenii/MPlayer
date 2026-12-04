package com.rosenii.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/**
 * Full-screen page that grows out of a circle (the bottom bar's round button) and shrinks back into it.
 *
 * One spring-driven progress value drives both directions. Because [Animatable.animateTo] continues from
 * the current value and velocity, tapping the button again or pressing back in the middle of the animation
 * simply reverses it from where it is, so it can be interrupted at any moment.
 *
 * Miuix has no circular-reveal transition, so this is written by hand: the content is clipped to a circle
 * whose radius goes from [startRadius] to the distance to the farthest screen corner.
 *
 * @param origin centre of the circle in window pixels; null falls back to the bottom-right corner area.
 */
@Composable
fun CircularReveal(
    visible: Boolean,
    origin: Offset?,
    modifier: Modifier = Modifier,
    startRadius: Dp = 32.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        progress.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = spring(dampingRatio = 1f, stiffness = 330f, visibilityThreshold = 0.002f),
        )
    }
    // Composed while open or still animating; once fully closed the page leaves the composition.
    if (!visible && progress.value <= 0f) return

    val density = LocalDensity.current
    val startPx = with(density) { startRadius.toPx() }
    val fallbackInset = with(density) { 56.dp.toPx() }
    val shape = remember(origin, startPx, fallbackInset) {
        RevealShape(origin, startPx, fallbackInset) { progress.value }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                this.shape = shape
                clip = true
                // Fades in over the first part of the growth so the small disc doesn't show a squeezed page.
                alpha = (progress.value * 4f).coerceIn(0f, 1f)
            },
        content = content,
    )
}

private class RevealShape(
    private val origin: Offset?,
    private val startRadius: Float,
    private val fallbackInset: Float,
    private val progress: () -> Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val centre = origin ?: Offset(size.width - fallbackInset, size.height - fallbackInset)
        val maxRadius = maxOf(
            hypot(centre.x, centre.y),
            hypot(size.width - centre.x, centre.y),
            hypot(centre.x, size.height - centre.y),
            hypot(size.width - centre.x, size.height - centre.y),
        )
        val radius = startRadius + (maxRadius - startRadius) * progress().coerceIn(0f, 1f)
        return Outline.Generic(
            Path().apply {
                addOval(Rect(centre.x - radius, centre.y - radius, centre.x + radius, centre.y + radius))
            },
        )
    }
}
