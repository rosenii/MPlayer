package com.rosenii.player.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.rosenii.player.DesktopStore
import java.awt.Toolkit

private const val MINI_WIDTH = 480
private const val MINI_HEIGHT = 302 // 16:9 picture plus the title bar
private const val MINI_MARGIN = 16

/** The small always-on-top window that stands in for picture-in-picture. */
internal object MiniWindow {
    var active by mutableStateOf(false)
        private set

    private var restore: (() -> Unit)? = null

    /** Shrinks the window into the bottom right corner of its screen. [placement] is what [exit] goes back to. */
    fun enter(window: ComposeWindow, state: WindowState, placement: WindowPlacement = state.placement) {
        if (active) return
        // A maximised window's current bounds are not its normal ones; those are the saved ones.
        val normal = if (placement == WindowPlacement.Maximized) loadWindowState(DesktopStore) else null
        val size = normal?.size ?: state.size
        val position = normal?.position ?: state.position
        val onTop = window.isAlwaysOnTop
        restore = {
            window.isAlwaysOnTop = onTop
            state.placement = WindowPlacement.Floating
            state.size = size
            state.position = position
            state.placement = placement
        }
        // Set first, so the small bounds are never saved as the window's own.
        active = true
        val screen = window.graphicsConfiguration.bounds
        val insets = Toolkit.getDefaultToolkit().getScreenInsets(window.graphicsConfiguration)
        state.placement = WindowPlacement.Floating
        state.size = DpSize(MINI_WIDTH.dp, MINI_HEIGHT.dp)
        state.position = WindowPosition(
            (screen.x + screen.width - insets.right - MINI_WIDTH - MINI_MARGIN).dp,
            (screen.y + screen.height - insets.bottom - MINI_HEIGHT - MINI_MARGIN).dp,
        )
        window.isAlwaysOnTop = true
    }

    fun exit() {
        if (!active) return
        restore?.invoke()
        restore = null
        active = false
    }
}
