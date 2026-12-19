package com.rosenii.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// Miuix ships no filled star symbol, so the favourite button draws its own pair.

/** Filled star: the track is a favourite. */
internal val StarFillIcon: ImageVector by lazy {
    ImageVector.Builder("StarFill", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = SolidColor(Color.Black),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 2.8f)
            lineTo(14.8f, 8.7f)
            lineTo(21.2f, 9.5f)
            lineTo(16.5f, 13.9f)
            lineTo(17.7f, 20.3f)
            lineTo(12f, 17.2f)
            lineTo(6.3f, 20.3f)
            lineTo(7.5f, 13.9f)
            lineTo(2.8f, 9.5f)
            lineTo(9.2f, 8.7f)
            close()
        }
    }.build()
}

/** Outlined star: the track is not a favourite. */
internal val StarOutlineIcon: ImageVector by lazy {
    ImageVector.Builder("StarOutline", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 2.8f)
            lineTo(14.8f, 8.7f)
            lineTo(21.2f, 9.5f)
            lineTo(16.5f, 13.9f)
            lineTo(17.7f, 20.3f)
            lineTo(12f, 17.2f)
            lineTo(6.3f, 20.3f)
            lineTo(7.5f, 13.9f)
            lineTo(2.8f, 9.5f)
            lineTo(9.2f, 8.7f)
            close()
        }
    }.build()
}

/** Download: an arrow into a tray. Miuix has no download symbol, so the music screen draws its own. */
internal val DownloadIcon: ImageVector by lazy {
    ImageVector.Builder("Download", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 4f)
            lineTo(12f, 15f)
            moveTo(7.5f, 10.8f)
            lineTo(12f, 15.3f)
            lineTo(16.5f, 10.8f)
            moveTo(5f, 19f)
            lineTo(19f, 19f)
        }
    }.build()
}

/** Clock with a hand turning back: the listening history entry on the Music page. */
internal val HistoryIcon: ImageVector by lazy {
    ImageVector.Builder("History", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 3f)
            arcTo(9f, 9f, 0f, true, true, 12f, 21f)
            arcTo(9f, 9f, 0f, true, true, 12f, 3f)
            close()
            moveTo(12f, 7.2f)
            lineTo(12f, 12f)
            lineTo(15.4f, 14f)
        }
    }.build()
}
