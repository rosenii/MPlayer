package com.rosenii.player.ui

object ThemeMode {
    const val System = 0
    const val Light = 1
    const val Dark = 2
}

/** Video surface used by the player. Values match the order of the settings dropdown. */
object RenderMode {
    const val Surface = 0
    const val Texture = 1
}

/** The theme controller for the stored [ThemeMode], shared by both platforms. */
@androidx.compose.runtime.Composable
fun rememberThemeController(themeMode: Int): top.yukonga.miuix.kmp.theme.ThemeController =
    androidx.compose.runtime.remember(themeMode) {
        top.yukonga.miuix.kmp.theme.ThemeController(
            when (themeMode) {
                ThemeMode.Light -> top.yukonga.miuix.kmp.theme.ColorSchemeMode.Light
                ThemeMode.Dark -> top.yukonga.miuix.kmp.theme.ColorSchemeMode.Dark
                else -> top.yukonga.miuix.kmp.theme.ColorSchemeMode.System
            },
        )
    }
