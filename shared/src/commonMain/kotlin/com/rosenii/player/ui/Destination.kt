package com.rosenii.player.ui

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Video
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.nav_home
import com.rosenii.player.resources.nav_media
import com.rosenii.player.resources.nav_network
import com.rosenii.player.resources.nav_settings
import org.jetbrains.compose.resources.StringResource

/** Top-level destinations shown in the glass navigation bar. Search is a separate overlay. */
enum class Destination(
    val label: StringResource,
    val icon: ImageVector,
) {
    Home(Res.string.nav_home, MiuixIcons.Symbol.HomeScreen.toImageVector()),
    Browse(Res.string.nav_media, MiuixIcons.Symbol.Video.toImageVector()),
    Network(Res.string.nav_network, MiuixIcons.Symbol.GlobalVpn.toImageVector()),
    Settings(Res.string.nav_settings, MiuixIcons.Symbol.Settings.toImageVector()),
}
