package com.rosenii.player.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.material.GlassShadows

/** Android shell's exact Miuix top-bar primitive, shared without platform decoration. */
@Composable
fun SharedTopBar(
    title: String,
    isContentScrolled: Boolean,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    expandable: Boolean = true,
    progressiveBlur: Boolean = false,
    backdrop: Backdrop? = null,
    largeTitle: String = title,
    subtitle: String = "",
    scrollBehavior: ScrollBehavior? = null,
    bandBrush: Brush? = null,
    bandOverhang: Dp = GlassTopAppBarDefaults.BandOverhang,
    titleBlurRadius: Dp = GlassTopAppBarDefaults.TitleBlurRadius,
    style: GlassStyle = GlassDefaults.Style,
    material: GlassMaterial = GlassTopAppBarDefaults.buttonMaterial(),
    alpha: Float = 1f,
    buttonSize: Dp = GlassTopAppBarDefaults.ButtonSize,
    buttonShape: GlassShape? = null,
    fill: Color = GlassTopAppBarDefaults.buttonFill(),
    stroke: EdgeStroke? = GlassTopAppBarDefaults.buttonStroke(),
    buttonShadow: GlassShadow? = GlassShadows.Regular,
    defaultWindowInsetsPadding: Boolean = true,
    titleAlpha: () -> Float = { 1f },
    backgroundAlpha: () -> Float = { 1f },
    centerObstructionStart: Dp = Dp.Unspecified,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
) {
    val resolvedBand = bandBrush ?: GlassTopAppBarDefaults.bandBrush(top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.surface)
    GlassTopAppBar(
        title = title, isContentScrolled = isContentScrolled, modifier = modifier,
        contentModifier = contentModifier, expandable = expandable, progressiveBlur = progressiveBlur,
        backdrop = backdrop, largeTitle = largeTitle, subtitle = subtitle, scrollBehavior = scrollBehavior,
        bandOverhang = bandOverhang, titleBlurRadius = titleBlurRadius, style = style, material = material,
        alpha = alpha, buttonSize = buttonSize,
        buttonShape = buttonShape ?: AppGlass.buttonShape(), fill = fill, stroke = stroke,
        buttonShadow = buttonShadow, defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        titleAlpha = titleAlpha, backgroundAlpha = backgroundAlpha,
        centerObstructionStart = centerObstructionStart, navigationIcon = navigationIcon,
        actions = actions, bottomContent = bottomContent,
        bandBrush = resolvedBand,
    )
}
