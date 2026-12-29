package com.rosenii.player.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.rosenii.player.KeyValueStore
import java.awt.GraphicsEnvironment

/** Window keys belong to this PC's screens and are left out of backups. */
internal const val WINDOW_KEY_PREFIX = "window_"

internal fun loadWindowState(store: KeyValueStore): WindowState {
    val width = store.getFloat("window_width", 960f).coerceAtLeast(480f)
    val height = store.getFloat("window_height", 720f).coerceAtLeast(360f)
    val x = store.getFloat("window_x", Float.NaN)
    val y = store.getFloat("window_y", Float.NaN)
    // A monitor may have been unplugged since: the title bar must land on one that is there.
    val visible = !x.isNaN() && !y.isNaN() && GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any {
        it.defaultConfiguration.bounds.contains((x + width / 2).toInt(), (y + 16).toInt())
    }
    return WindowState(
        placement = if (store.getBoolean("window_maximized", false)) WindowPlacement.Maximized else WindowPlacement.Floating,
        position = if (visible) WindowPosition(x.dp, y.dp) else WindowPosition.PlatformDefault,
        size = DpSize(width.dp, height.dp),
    )
}

internal fun saveWindowState(store: KeyValueStore, state: WindowState) {
    // Fullscreen belongs to the video page, and a minimised window reports an off-screen position.
    if (MiniWindow.active || state.isMinimized || state.placement == WindowPlacement.Fullscreen) return
    val editor = store.edit()
    editor.putBoolean("window_maximized", state.placement == WindowPlacement.Maximized)
    // The size and place kept are those of the normal window, so un-maximising goes back to them.
    if (state.placement == WindowPlacement.Floating) {
        editor.putFloat("window_width", state.size.width.value)
        editor.putFloat("window_height", state.size.height.value)
        val position = state.position
        if (position is WindowPosition.Absolute) {
            editor.putFloat("window_x", position.x.value)
            editor.putFloat("window_y", position.y.value)
        }
    }
    editor.apply()
}
