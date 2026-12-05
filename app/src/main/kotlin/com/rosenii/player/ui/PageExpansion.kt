package com.rosenii.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Where a player page was opened from, in root pixels. The page grows out of these bounds and, when
 * it is closed, shrinks back into the same place (the clicked media card or the spinning cover).
 */
@Immutable
data class PlayerOpenSource(
    val bounds: Rect,
    val cornerRadius: Dp = 16.dp,
)

/** Cards report their bounds here right before they start playback. */
internal val LocalPlayerOpenSource = compositionLocalOf<(PlayerOpenSource) -> Unit> { { _ -> } }

/**
 * A one-shot page expansion modelled on miuix's component-expansion template: the page surface starts
 * as the pressed card (or circular cover button), keeps its rounded outline while growing to the full
 * screen, and scales its content instead of re-laying it out. Closing runs the same geometry backwards,
 * so the page returns exactly to where it was opened from. Reversible from the current spring value.
 */
@Composable
internal fun PageExpansion(
    visible: Boolean,
    source: PlayerOpenSource?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val progress = remember { Animatable(0f) }
    // Stays composed while open or still animating; once fully closed the page leaves the composition.
    var composed by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (visible) {
            composed = true
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 1f, stiffness = 330f, visibilityThreshold = 0.002f),
            )
        } else {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 1f, stiffness = 330f, visibilityThreshold = 0.002f),
            )
            composed = false
        }
    }
    if (!composed) return

    val density = LocalDensity.current
    val sourceCorner = with(density) { (source?.cornerRadius ?: 28.dp).toPx() }
    val startBounds = source?.bounds
    val outline = remember(startBounds, sourceCorner) {
        ExpansionShape(startBounds, sourceCorner) { progress.value }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                // Read the animation here so the rounded outline updates without recomposing the page.
                val p = progress.value
                clip = p < 0.999f
                shape = outline
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val frame = expansionFrame(
                        source = startBounds,
                        width = size.width.toFloat(),
                        height = size.height.toFloat(),
                        corner = sourceCorner,
                        progress = progress.value,
                    )
                    scaleX = frame.scale
                    scaleY = frame.scale
                    transformOrigin = TransformOrigin(0f, 0f)
                    // Centre the page inside the growing container, like miuix's expansion content handoff.
                    translationX = frame.bounds.center.x - size.width * frame.scale / 2f
                    translationY = frame.bounds.center.y - size.height * frame.scale / 2f
                    // Fade the page in over the first part of the growth (and out while returning), so the
                    // card behind stays visible until the expanding surface covers it.
                    alpha = (progress.value * 1.6f).coerceIn(0f, 1f)
                },
            content = content,
        )
    }
}

/** The growing rounded rectangle used as the page's clip. */
private class ExpansionShape(
    private val source: Rect?,
    private val corner: Float,
    private val progress: () -> Float,
) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val frame = expansionFrame(source, size.width, size.height, corner, progress())
        val radius = CornerRadius(frame.cornerRadius)
        val path = Path().apply {
            addRoundRect(
                RoundRect(
                    frame.bounds.left,
                    frame.bounds.top,
                    frame.bounds.right,
                    frame.bounds.bottom,
                    radius,
                    radius,
                    radius,
                    radius,
                ),
            )
        }
        return Outline.Generic(path)
    }
}

private data class ExpansionFrame(
    val bounds: Rect,
    val scale: Float,
    val cornerRadius: Float,
)

private fun expansionFrame(
    source: Rect?,
    width: Float,
    height: Float,
    corner: Float,
    progress: Float,
): ExpansionFrame {
    if (width <= 0f || height <= 0f) return ExpansionFrame(Rect.Zero, 1f, 0f)
    val full = Rect(0f, 0f, width, height)
    val visible = source?.intersect(full)?.takeIf { it.width > 0f && it.height > 0f }
    val start = visible ?: Rect(width * 0.08f, height * 0.12f, width * 0.92f, height * 0.88f)
    val p = progress.coerceIn(0f, 1f)
    fun mix(from: Float, to: Float): Float = from + (to - from) * p
    val bounds = Rect(
        left = mix(start.left, 0f),
        top = mix(start.top, 0f),
        right = mix(start.right, width),
        bottom = mix(start.bottom, height),
    )
    val scale = maxOf(bounds.width / width, bounds.height / height).coerceAtLeast(0.01f)
    return ExpansionFrame(bounds = bounds, scale = scale, cornerRadius = corner * (1f - p))
}
