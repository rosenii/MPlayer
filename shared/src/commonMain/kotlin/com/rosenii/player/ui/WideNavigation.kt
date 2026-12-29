package com.rosenii.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState

/** The main shell's navigation in a wide window: a capsule in the top bar, or a sidebar at the start. */
enum class WideNav { Capsule, Sidebar }

/** Null in a narrow window (bottom bar) and on pages outside the main shell. */
val LocalWideNav = staticCompositionLocalOf<WideNav?> { null }

/** Window width taken by the open sidebar, so pages lay out their grids for what is left. */
val LocalSidebarWidth = staticCompositionLocalOf { 0.dp }

private val WideThreshold = 840.dp

/**
 * Wraps the main shell's page and, in a wide window, lays Miuix's [GlassNavigationRail] over it. The rail fills the
 * window and morphs between a top capsule and a sidebar; the page moves aside along with it. [content] keeps its
 * place in the composition, so pages keep their state when the window is resized.
 */
@Composable
fun AdaptiveNavigation(
    destinations: List<Destination>,
    selected: Destination,
    onSelect: (Destination) -> Unit,
    backdrop: Backdrop,
    content: @Composable () -> Unit,
) {
    val wide = usableWindowWidth() >= WideThreshold
    val rail = rememberGlassNavigationRailState(initialExpanded = false)
    val sidebar by remember(rail) { derivedStateOf { rail.progress > 0.5f } }
    val sidebarWidth = GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth
    val mode = when {
        !wide -> null
        sidebar -> WideNav.Sidebar
        else -> WideNav.Capsule
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                // Read in the layout pass, so the morph moves the page without recomposing it.
                .layout { measurable, constraints ->
                    val start = if (wide) (sidebarWidth.toPx() * rail.progress.coerceIn(0f, 1f)).roundToInt() else 0
                    val placeable = measurable.measure(constraints.offset(horizontal = -start))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(start, 0) }
                }
                .then(
                    if (mode == WideNav.Sidebar) {
                        Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                    } else {
                        Modifier
                    },
                ),
        ) {
            CompositionLocalProvider(
                LocalWideNav provides mode,
                LocalSidebarWidth provides if (mode == WideNav.Sidebar) sidebarWidth else 0.dp,
            ) {
                content()
            }
        }
        if (wide) {
            val labels = destinations.map { stringResource(it.label) }
            val items = remember(labels, destinations) {
                destinations.mapIndexed { index, destination -> GlassNavigationItem(destination.icon, labels[index]) }
            }
            GlassNavigationRail(
                items = items,
                selectedIndex = destinations.indexOf(selected).coerceAtLeast(0),
                onSelect = { onSelect(destinations[it]) },
                backdrop = backdrop,
                modifier = Modifier.fillMaxSize(),
                state = rail,
            )
        }
    }
}
