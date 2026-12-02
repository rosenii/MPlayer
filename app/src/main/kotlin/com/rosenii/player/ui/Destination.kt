package com.rosenii.player.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.rosenii.player.R
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.toImageVector

/** Top-level destinations shown in the glass navigation bar. Search is a separate overlay. */
enum class Destination(
    @StringRes val label: Int,
    val icon: ImageVector,
) {
    Home(R.string.nav_home, MiuixIcons.Symbol.HomeScreen.toImageVector()),
    Browse(R.string.nav_browse, MiuixIcons.Symbol.Folder.toImageVector()),
    Settings(R.string.nav_settings, MiuixIcons.Symbol.Settings.toImageVector()),
}
