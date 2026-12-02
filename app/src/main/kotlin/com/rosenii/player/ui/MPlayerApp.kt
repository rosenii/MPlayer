package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** App root: owns the theme mode and hosts the main shell. */
@Composable
fun MPlayerApp() {
    var themeMode by rememberSaveable { mutableIntStateOf(ThemeMode.System) }
    val controller = remember(themeMode) {
        ThemeController(
            when (themeMode) {
                ThemeMode.Light -> ColorSchemeMode.Light
                ThemeMode.Dark -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.System
            },
        )
    }
    MiuixTheme(controller = controller) {
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        SystemBarsAppearance(isDark)
        MainShell(
            themeMode = themeMode,
            onThemeModeChange = { themeMode = it },
        )
    }
}

/** Keeps status/navigation bar icon colors in sync with the in-app theme. */
@Composable
private fun SystemBarsAppearance(isDark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view, isDark) {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
        onDispose { }
    }
}

object ThemeMode {
    const val System = 0
    const val Light = 1
    const val Dark = 2
}
