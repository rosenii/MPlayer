package com.rosenii.player.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.action_search
import com.rosenii.player.resources.network_help
import com.rosenii.player.ui.pages.NetworkAddButton
import com.rosenii.player.ui.pages.NetworkMoreButton
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The add and "more" buttons of the Network tab's top bar. */
class ShellNetworkActions(
    val addAnchor: GlassPopupAnchor,
    val onAdd: () -> Unit,
    val moreAnchor: GlassPopupAnchor,
    val onMore: () -> Unit,
)

/**
 * The main shell's top bar. [onSort] is null on pages without a sort menu. [onOpenSearch] is set only while the
 * cover button has taken the bottom search button's place; on the Network tab it then sits at the start.
 */
@Composable
fun ShellTopBar(
    destination: Destination,
    isContentScrolled: Boolean,
    backdrop: Backdrop,
    scrollBehavior: ScrollBehavior,
    progressiveBlur: Boolean,
    sortAnchor: GlassPopupAnchor,
    onSort: (() -> Unit)?,
    onOpenSearch: (() -> Unit)?,
    network: ShellNetworkActions,
    onNetworkHelp: (() -> Unit)? = null,
    contentModifier: Modifier = Modifier,
    bottomContent: @Composable () -> Unit = {},
) {
    val onNetwork = destination == Destination.Network
    GlassTopAppBar(
        // The capsule of a wide window sits where the title would be.
        title = if (LocalWideNav.current == WideNav.Capsule) "" else stringResource(destination.label),
        isContentScrolled = isContentScrolled,
        contentModifier = contentModifier,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        progressiveBlur = progressiveBlur,
        style = AppGlass.style(MiuixTheme.colorScheme.background.luminance() < 0.5f),
        navigationIcon = {
            if (onNetwork) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onNetworkHelp != null) {
                        GlassIconButton(onClick = onNetworkHelp) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Help.toImageVector(),
                                contentDescription = stringResource(Res.string.network_help),
                                modifier = Modifier.size(28.dp),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (onOpenSearch != null) {
                        if (onNetworkHelp != null) Spacer(Modifier.width(4.dp))
                        ShellSearchButton(onOpenSearch)
                    }
                }
            }
        },
        actions = {
            if (onSort != null) {
                PageSortButton(sortAnchor, onSort)
                if (onNetwork) Spacer(Modifier.width(4.dp))
            }
            if (onOpenSearch != null && !onNetwork) {
                if (onSort != null) Spacer(Modifier.width(4.dp))
                ShellSearchButton(onOpenSearch)
            }
            if (onNetwork) {
                NetworkAddButton(network.addAnchor, network.onAdd)
                Spacer(Modifier.width(4.dp))
                NetworkMoreButton(network.moreAnchor, network.onMore)
            }
        },
        bottomContent = { bottomContent() },
        material = AppGlass.buttonMaterial(),
        stroke = AppGlass.buttonStroke(),
        buttonShadow = AppGlass.buttonShadow(),
        buttonShape = AppGlass.buttonShape(),
    )
}

@Composable
private fun ShellSearchButton(onClick: () -> Unit) {
    GlassIconButton(onClick = onClick) {
        Icon(
            imageVector = MiuixIcons.Symbol.Search.toImageVector(),
            contentDescription = stringResource(Res.string.action_search),
            modifier = Modifier.size(28.dp),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}
