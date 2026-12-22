package com.rosenii.player.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.emby_search_hint
import com.rosenii.player.resources.manage_favorite
import com.rosenii.player.resources.network_refresh
import com.rosenii.player.resources.player_back
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.StarFillIcon
import com.rosenii.player.ui.StarOutlineIcon
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun EmbyHeroChrome(
    backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop,
    listState: androidx.compose.foundation.lazy.LazyListState,
    background: Color,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSearch: (() -> Unit)? = null,
    searchExpanded: Boolean = false,
    favorited: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    embedded: Boolean = false,
    /** Extra control right of the back button (Android: the site switcher). */
    navigationExtra: @Composable () -> Unit = {},
    /** Replaces the refresh button (Android: the「更多」button). */
    moreButton: (@Composable () -> Unit)? = null,
    /** Popup menus of the two slots, drawn outside the page content layer. */
    menus: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val contentUnderTopBar = remember(listState) { computedStateOf { listState.canScrollBackward } }
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    // The menu has to share a box with its capsule's popup layer, outside the layer that holds the page content.
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = searchBarAlpha.value }
                .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
            topBar = {
                GlassTopAppBar(
                    contentModifier = Modifier.glassSearchBarTransition(searchExpanded, blurEnabled) { 1f },
                    title = "",
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!embedded) {
                                GlassIconButton(onClick = onBack) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                        contentDescription = stringResource(Res.string.player_back),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                            navigationExtra()
                        }
                    },
                    actions = {
                        if (onSearch != null) GlassIconButton(onClick = onSearch) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                contentDescription = stringResource(Res.string.emby_search_hint),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        if (onToggleFavorite != null) {
                            GlassIconButton(onClick = onToggleFavorite) {
                                Icon(
                                    imageVector = if (favorited) StarFillIcon else StarOutlineIcon,
                                    contentDescription = stringResource(Res.string.manage_favorite),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        if (moreButton != null) {
                            moreButton()
                        } else {
                            GlassIconButton(onClick = onRefresh) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                                    contentDescription = stringResource(Res.string.network_refresh),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { _ ->
            // The layer holds the page colour as well as the content, as on the category page; a layer with only the
            // list in it has holes where the bar and the buttons sample, which showed as dark blotches.
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(background)) { content() }
            }
        }
        menus()
    }
}

