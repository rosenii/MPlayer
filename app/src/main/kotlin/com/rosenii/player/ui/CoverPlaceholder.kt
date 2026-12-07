package com.rosenii.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme

// The artwork is authored in a 124 x 134 unit box centred on the screen (x -62..62, y -57..77), so the
// layout below reads like the design sheet: antennas, screen with play button and sound bars, playlist rows.
private const val DesignWidth = 124f
private const val DesignHeight = 134f
private const val DesignCenterY = 10f

/**
 * The default cover, drawn when artwork is missing or has not loaded (Emby, VOD, IPTV, songs): an abstract
 * line-art TV whose screen carries a play button and sound bars, with three playlist rows underneath.
 * Everything is one colour (the theme's on-container colour) in different opacities, so it follows light and
 * dark themes and needs no resources.
 */
@Composable
internal fun CoverPlaceholder(modifier: Modifier = Modifier) {
    val ink = MiuixTheme.colorScheme.onSecondaryContainer
    Canvas(modifier = modifier) {
        val maxWidth = 150.dp.toPx()
        val s = minOf(
            size.width * 0.56f / DesignWidth,
            size.height * 0.60f / DesignHeight,
            maxWidth / DesignWidth,
        )
        if (s <= 0f) return@Canvas
        val detailed = size.minDimension >= 44.dp.toPx()
        translate(left = size.width / 2f, top = size.height / 2f - DesignCenterY * s) {
            scale(scaleX = s, scaleY = s, pivot = Offset.Zero) {
                drawTv(ink, detailed)
            }
        }
    }
}

private fun DrawScope.drawTv(ink: Color, detailed: Boolean) {
    val line = ink.copy(alpha = 0.55f)
    val play = ink.copy(alpha = 0.92f)
    fun stroke(width: Float) = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

    // Screen: faint fill plus outline.
    val bodyTopLeft = Offset(-60f, -41f)
    val bodySize = Size(120f, 82f)
    val bodyRadius = CornerRadius(16f, 16f)
    drawRoundRect(ink.copy(alpha = 0.05f), bodyTopLeft, bodySize, bodyRadius, style = Fill)
    drawRoundRect(line, bodyTopLeft, bodySize, bodyRadius, style = stroke(4.5f))

    // Short, thin antennas at half strength so they stay part of the outline.
    val antenna = line.copy(alpha = line.alpha * 0.55f)
    drawLine(antenna, Offset(-11f, -42f), Offset(-20f, -53f), strokeWidth = 3.5f, cap = StrokeCap.Round)
    drawLine(antenna, Offset(11f, -42f), Offset(20f, -53f), strokeWidth = 3.5f, cap = StrokeCap.Round)

    // Play button: soft disc, ring and a solid triangle (the brightest element).
    drawCircle(ink.copy(alpha = 0.10f), radius = 22f, center = Offset.Zero, style = Fill)
    drawCircle(line, radius = 22f, center = Offset.Zero, style = stroke(4.5f))
    val triangle = Path().apply {
        moveTo(-6f, -10f)
        lineTo(-6f, 10f)
        lineTo(11f, 0f)
        close()
    }
    drawPath(triangle, play, style = Fill)
    drawPath(triangle, play, style = stroke(4f))

    if (!detailed) return

    // Sound bars fading outwards on both sides.
    fun bar(x: Float, half: Float, alpha: Float) {
        val color = line.copy(alpha = line.alpha * alpha)
        drawLine(color, Offset(-x, -half), Offset(-x, half), strokeWidth = 3.6f, cap = StrokeCap.Round)
        drawLine(color, Offset(x, -half), Offset(x, half), strokeWidth = 3.6f, cap = StrokeCap.Round)
    }
    bar(33f, 7f, 1f)
    bar(42f, 13f, 0.7f)
    bar(51f, 6f, 0.45f)

    // Playlist rows: dot plus line, each row fainter than the one above.
    fun row(y: Float, end: Float, alpha: Float) {
        val color = line.copy(alpha = line.alpha * alpha)
        drawCircle(color, radius = 2.4f, center = Offset(-38f, y), style = Fill)
        drawLine(color, Offset(-30f, y), Offset(end, y), strokeWidth = 3.5f, cap = StrokeCap.Round)
    }
    row(56f, 38f, 1f)
    row(65f, 20f, 0.6f)
    row(74f, -2f, 0.38f)
}
