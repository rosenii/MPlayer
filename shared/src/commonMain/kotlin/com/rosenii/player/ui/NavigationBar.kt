package com.rosenii.player.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.blur.Backdrop

/** One pixel-identical navigation renderer for both applications. */
@Composable
fun SharedNavigationBar(
    items: List<GlassNavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop?,
    style: GlassStyle,
    material: GlassMaterial?,
    shadow: GlassShadow?,
    shape: GlassShape,
    stroke: EdgeStroke?,
    trailingAction: (@Composable (() -> Unit))? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    GlassNavigationBar(items = items, selectedIndex = selectedIndex, onSelect = onSelect,
        backdrop = backdrop, style = style, material = material, shadow = shadow,
        shape = shape, stroke = stroke, trailingAction = trailingAction, modifier = modifier)
}
