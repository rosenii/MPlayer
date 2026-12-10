package com.rosenii.player.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Redo
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Thin, hand-drawn slider whose track is a glass capsule. The played part and the optional
 * buffered part are drawn on top of the glass; the track thickens and shows a thumb while dragged.
 */
@Composable
fun GlassSlider(
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    onFractionChangeFinished: () -> Unit,
    backdrop: Backdrop?,
    style: GlassStyle,
    modifier: Modifier = Modifier,
    bufferedFraction: Float = 0f,
    enabled: Boolean = true,
    thickness: Dp = 8.dp,
    draggingThickness: Dp = 14.dp,
    playedColor: Color = Color.White,
    bufferedColor: Color = Color.White.copy(alpha = 0.35f),
    fallbackColor: Color = Color.White.copy(alpha = 0.22f),
) {
    var dragging by remember { mutableStateOf(false) }
    val trackHeight by animateDpAsState(if (dragging) draggingThickness else thickness, label = "glassSliderThickness")
    val shape = remember(trackHeight) { GlassShape(trackHeight / 2) }
    val played = fraction.coerceIn(0f, 1f)
    val buffered = bufferedFraction.coerceIn(played, 1f)

    Box(
        modifier = modifier
            .height(draggingThickness + 24.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    dragging = true
                    onFractionChange((down.position.x / size.width).coerceIn(0f, 1f))
                    drag(down.id) { change ->
                        change.consume()
                        onFractionChange((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                    dragging = false
                    onFractionChangeFinished()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .glassPanel(
                    backdrop = backdrop,
                    shape = shape,
                    style = style,
                    shadow = null,
                    fallback = Modifier.clip(shape).background(fallbackColor),
                ),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val corner = CornerRadius(size.height / 2)
                if (buffered > 0f) {
                    drawRoundRect(
                        color = bufferedColor,
                        size = Size(size.width * buffered, size.height),
                        cornerRadius = corner,
                    )
                }
                if (played > 0f) {
                    drawRoundRect(
                        color = playedColor,
                        size = Size(size.width * played, size.height),
                        cornerRadius = corner,
                    )
                }
            }
        }
        if (dragging) {
            Canvas(modifier = Modifier.fillMaxWidth().height(draggingThickness + 24.dp)) {
                drawCircle(
                    color = playedColor,
                    radius = draggingThickness.toPx() * 0.75f,
                    center = Offset(size.width * played, size.height / 2),
                )
            }
        }
    }
}

/** Small Redo icon placed to the right of a slider; resets that slider to its default value. */
@Composable
fun SliderResetButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Redo.toImageVector(),
            contentDescription = stringResource(R.string.music_reset),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.size(20.dp),
        )
    }
}
