package com.rosenii.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Window, not hardware: split view, Stage Manager and freeform desktop windows resize live. */
@Composable
fun usableWindowWidth(): Dp {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safe = WindowInsets.safeDrawing
    val px = LocalWindowInfo.current.containerSize.width - safe.getLeft(density, direction) - safe.getRight(density, direction)
    return (with(density) { px.coerceAtLeast(0).toDp() } - LocalSidebarWidth.current).coerceAtLeast(0.dp)
}

fun gridColumnsFor(widthDp: Float, fontScale: Float = 1f): Int {
    if (widthDp <= 0f) return 2
    val width = widthDp / fontScale.coerceIn(1f, 1.5f)
    return when {
        width < 320f -> 1
        width < 600f -> 2
        width < 840f -> 3
        width < 1080f -> 4
        width < 1320f -> 5
        else -> 6
    }
}

@Composable
fun windowGridColumns(): Int = gridColumnsFor(usableWindowWidth().value, LocalDensity.current.fontScale)

/** Extra margin on each side of the floating bar, on top of its normal 24 dp padding. */
@Composable
fun navigationGutter(): Dp = 24.dp + ((usableWindowWidth() - 688.dp) / 2).coerceAtLeast(0.dp)

/** Reserve room for controls even on nearly square foldables and portrait tablets. */
fun splitPlayer(width: Dp, height: Dp): Boolean = width >= 840.dp || (width >= 560.dp && width > height)
fun playerCoverWidth(width: Dp, height: Dp): Dp = minOf(height, width * 0.46f, (width - 336.dp).coerceAtLeast(0.dp))

@Composable
fun AdaptiveMusicBody(
    modifier: Modifier,
    artwork: @Composable (Modifier) -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val w = maxWidth
        val h = maxHeight
        if (splitPlayer(w, h)) {
            val cover = playerCoverWidth(w, h)
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
                artwork(Modifier.size(cover))
                Column(Modifier.weight(1f, fill = false).widthIn(max = 640.dp).fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally, content = controls)
            }
        } else {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                val cover = minOf(w * 0.58f, h * 0.46f, (h - 300.dp).coerceAtLeast(0.dp))
                if (cover > 0.dp) artwork(Modifier.size(cover))
                controls()
            }
        }
    }
}
