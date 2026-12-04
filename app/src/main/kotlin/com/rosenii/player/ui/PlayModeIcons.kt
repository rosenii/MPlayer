package com.rosenii.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// Miuix ships no shuffle / repeat / infinity symbols, so the play-mode pill draws its own.

private fun ImageVector.Builder.line(width: Float = 2f, block: PathBuilder.() -> Unit) {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

/** Shuffle: two crossing arrows. */
internal val ShuffleIcon: ImageVector by lazy {
    ImageVector.Builder("Shuffle", 24.dp, 24.dp, 24f, 24f).apply {
        line {
            moveTo(3f, 7f); lineTo(6f, 7f)
            curveTo(12f, 7f, 11f, 17f, 17f, 17f); lineTo(20f, 17f)
            moveTo(17.5f, 14.5f); lineTo(20f, 17f); lineTo(17.5f, 19.5f)
        }
        line {
            moveTo(3f, 17f); lineTo(6f, 17f)
            curveTo(12f, 17f, 11f, 7f, 17f, 7f); lineTo(20f, 7f)
            moveTo(17.5f, 4.5f); lineTo(20f, 7f); lineTo(17.5f, 9.5f)
        }
    }.build()
}

/** Repeat: a loop made of two arrows. */
internal val RepeatIcon: ImageVector by lazy {
    ImageVector.Builder("Repeat", 24.dp, 24.dp, 24f, 24f).apply {
        line {
            moveTo(5f, 12f); curveTo(5f, 9.8f, 6.8f, 8f, 9f, 8f); lineTo(19f, 8f)
            moveTo(16.5f, 5.5f); lineTo(19f, 8f); lineTo(16.5f, 10.5f)
        }
        line {
            moveTo(19f, 12f); curveTo(19f, 14.2f, 17.2f, 16f, 15f, 16f); lineTo(5f, 16f)
            moveTo(7.5f, 13.5f); lineTo(5f, 16f); lineTo(7.5f, 18.5f)
        }
    }.build()
}

/** Infinity sign. */
internal val InfinityIcon: ImageVector by lazy {
    ImageVector.Builder("Infinity", 24.dp, 24.dp, 24f, 24f).apply {
        line(width = 2.4f) {
            moveTo(12f, 12f)
            curveTo(10f, 9f, 8.5f, 8f, 7f, 8f)
            curveTo(4.8f, 8f, 3.5f, 9.8f, 3.5f, 12f)
            curveTo(3.5f, 14.2f, 4.8f, 16f, 7f, 16f)
            curveTo(8.5f, 16f, 10f, 15f, 12f, 12f)
            curveTo(14f, 9f, 15.5f, 8f, 17f, 8f)
            curveTo(19.2f, 8f, 20.5f, 9.8f, 20.5f, 12f)
            curveTo(20.5f, 14.2f, 19.2f, 16f, 17f, 16f)
            curveTo(15.5f, 16f, 14f, 15f, 12f, 12f)
        }
    }.build()
}
