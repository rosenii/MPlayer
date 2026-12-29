package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.action_search
import com.rosenii.player.resources.now_playing_open
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The main shell's bottom area: whatever [above] stacks (selection actions, floating player bar), then the glass
 * navigation bar with its round trailing button. That button is the spinning cover while audio plays, else the
 * search button when the page has a search, and is left out when [showTrailing] is false.
 */
@Composable
fun ShellBottomBar(
    backdrop: Backdrop,
    destinations: List<Destination>,
    selected: Destination,
    onSelect: (Destination) -> Unit,
    nowPlaying: NowPlaying?,
    searchAvailable: Boolean,
    showTrailing: Boolean,
    onOpenPlayer: () -> Unit,
    onOpenSearch: () -> Unit,
    /** Holding the first item (Home) calls [onSwitchHome]. */
    homeSwitchEnabled: Boolean,
    onSwitchHome: () -> Unit,
    /** Extra modifier of the cover button, such as the source of the player's expand transition. */
    coverModifier: @Composable () -> Modifier = { Modifier },
    above: @Composable ColumnScope.() -> Unit = {},
) {
    val style = AppGlass.style(MiuixTheme.colorScheme.background.luminance() < 0.5f)
    val labels = destinations.map { stringResource(it.label) }
    val items = remember(labels, destinations) {
        destinations.mapIndexed { index, destination -> GlassNavigationItem(destination.icon, labels[index]) }
    }
    val trailing: (@Composable () -> Unit)? = when {
        !showTrailing -> null
        nowPlaying != null -> ({
            GlassIconButton(
                onClick = onOpenPlayer,
                backdrop = backdrop,
                size = GlassNavigationBarDefaults.Height,
                style = style,
                shadow = AppGlass.shadow(GlassShadows.Float),
                modifier = coverModifier(),
                stroke = AppGlass.buttonStroke(),
                material = AppGlass.buttonMaterial(),
                shape = AppGlass.shape(GlassNavigationBarDefaults.Height / 2),
            ) {
                SpinningCover(
                    nowPlaying = nowPlaying,
                    size = GlassNavigationBarDefaults.Height - 14.dp,
                    contentDescription = stringResource(Res.string.now_playing_open),
                )
            }
        })
        searchAvailable -> ({
            GlassIconButton(
                onClick = onOpenSearch,
                backdrop = backdrop,
                size = GlassNavigationBarDefaults.Height,
                style = style,
                shadow = AppGlass.shadow(GlassShadows.Float),
                stroke = AppGlass.buttonStroke(),
                material = AppGlass.buttonMaterial(),
                shape = AppGlass.shape(GlassNavigationBarDefaults.Height / 2),
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                    contentDescription = stringResource(Res.string.action_search),
                    modifier = Modifier.size(28.dp),
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            }
        })
        else -> null
    }
    val wide = LocalWideNav.current != null
    Column(
        // The navigation bar brings its own system-bar inset; without it this column has to.
        modifier = Modifier.fillMaxWidth()
            .then(if (wide) Modifier.navigationBarsPadding().padding(bottom = 12.dp) else Modifier)
            .padding(horizontal = if (wide) 24.dp else navigationGutter()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        above()
        if (LocalWideNav.current == null) {
            GlassNavigationBar(
                items = items,
                selectedIndex = destinations.indexOf(selected).coerceAtLeast(0),
                onSelect = { onSelect(destinations[it]) },
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth().navFirstItemLongPress(
                    enabled = homeSwitchEnabled && destinations.firstOrNull() == Destination.Home,
                    itemCount = items.size,
                    hasTrailingAction = trailing != null,
                    onLongPress = onSwitchHome,
                ),
                style = style,
                trailingAction = trailing,
                stroke = AppGlass.navStroke(),
                shadow = AppGlass.shadow(GlassShadows.Float),
                material = AppGlass.navMaterial(),
                shape = AppGlass.shapePercent(50),
            )
        } else if (trailing != null) {
            // Navigation is at the top or the side; only the round button stays down here.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { trailing() }
        }
    }
}
