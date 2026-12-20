package com.rosenii.player.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.rosenii.player.formatFixed
import com.rosenii.player.rememberSettingsStore
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.GlassFields
import com.rosenii.player.ui.GlassGroup
import com.rosenii.player.ui.GlassParams
import com.rosenii.player.ui.GlassPreset
import com.rosenii.player.ui.GlassTemplates
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.glass_bg_brightness
import com.rosenii.player.resources.glass_bg_saturation
import com.rosenii.player.resources.glass_blur
import com.rosenii.player.resources.glass_brightness
import com.rosenii.player.resources.glass_contrast
import com.rosenii.player.resources.glass_custom_params
import com.rosenii.player.resources.glass_dispersion
import com.rosenii.player.resources.glass_edge_pow
import com.rosenii.player.resources.glass_edge_width
import com.rosenii.player.resources.glass_fields_title
import com.rosenii.player.resources.glass_footer
import com.rosenii.player.resources.glass_glow
import com.rosenii.player.resources.glass_group_collapse
import com.rosenii.player.resources.glass_group_count
import com.rosenii.player.resources.glass_group_expand
import com.rosenii.player.resources.glass_group_reset
import com.rosenii.player.resources.glass_light_angle
import com.rosenii.player.resources.glass_light_intensity
import com.rosenii.player.resources.glass_opacity
import com.rosenii.player.resources.glass_preset_bright
import com.rosenii.player.resources.glass_preset_bright_summary
import com.rosenii.player.resources.glass_preset_clear
import com.rosenii.player.resources.glass_preset_clear_summary
import com.rosenii.player.resources.glass_preset_custom
import com.rosenii.player.resources.glass_preset_custom_summary
import com.rosenii.player.resources.glass_preset_default
import com.rosenii.player.resources.glass_preset_default_summary
import com.rosenii.player.resources.glass_preset_frosted
import com.rosenii.player.resources.glass_preset_frosted_summary
import com.rosenii.player.resources.glass_preset_mist
import com.rosenii.player.resources.glass_preset_mist_summary
import com.rosenii.player.resources.glass_preset_solid
import com.rosenii.player.resources.glass_preset_solid_summary
import com.rosenii.player.resources.glass_preview_dialog
import com.rosenii.player.resources.glass_preview_item_a
import com.rosenii.player.resources.glass_preview_item_b
import com.rosenii.player.resources.glass_preview_menu
import com.rosenii.player.resources.glass_refraction
import com.rosenii.player.resources.glass_reset_all
import com.rosenii.player.resources.glass_reset_all_summary
import com.rosenii.player.resources.glass_rim_light
import com.rosenii.player.resources.glass_rim_width
import com.rosenii.player.resources.glass_style_templates
import com.rosenii.player.resources.glass_templates
import com.rosenii.player.resources.glass_title
import com.rosenii.player.resources.glass_tpl_auto
import com.rosenii.player.resources.glass_tpl_off
import com.rosenii.player.resources.glass_tpl_shadow
import com.rosenii.player.resources.glass_tpl_shadow_extra
import com.rosenii.player.resources.glass_tpl_shadow_float
import com.rosenii.player.resources.glass_tpl_shadow_high
import com.rosenii.player.resources.glass_tpl_shadow_low
import com.rosenii.player.resources.glass_tpl_shadow_regular
import com.rosenii.player.resources.glass_tpl_stroke
import com.rosenii.player.resources.glass_tpl_stroke_big
import com.rosenii.player.resources.glass_tpl_stroke_middle
import com.rosenii.player.resources.glass_tpl_stroke_small
import com.rosenii.player.resources.glass_tpl_style
import com.rosenii.player.resources.glass_tpl_style_summary
import com.rosenii.player.resources.player_back

/** Settings → 外观 → 高级材质: a live preview on top, the templates below, and the sliders of 自定义. */
@Composable
fun GlassAppearanceScreen(onBack: () -> Unit) {
    val context = rememberSettingsStore()
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val cardModifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)
    val preset = AppGlass.preset
    val base = AppGlass.displayBase(isDark)
    var expanded by remember { mutableStateOf(setOf<GlassGroup>()) }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(Res.string.glass_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(Res.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "glass-preview") {
                            GlassPreview(
                                isDark = isDark,
                                modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(top = 6.dp, bottom = 12.dp),
                            )
                        }
                        item(key = "glass-presets-title") { SmallTitle(text = stringResource(Res.string.glass_templates)) }
                        item(key = "glass-presets") {
                            Card(modifier = cardModifier) {
                                GlassPreset.entries.forEach { entry ->
                                    BasicComponent(
                                        title = stringResource(presetTitle(entry)),
                                        summary = stringResource(presetSummary(entry)),
                                        endActions = {
                                            if (entry == preset) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(10.dp)
                                                        .clip(CircleShape)
                                                        .background(MiuixTheme.colorScheme.primary),
                                                )
                                            }
                                        },
                                        onClick = { AppGlass.select(context, entry) },
                                    )
                                }
                            }
                        }
                        item(key = "glass-style-title") { SmallTitle(text = stringResource(Res.string.glass_style_templates)) }
                        item(key = "glass-style-templates") {
                            val styleIds = GlassTemplates.styles.map { it.id }
                            val strokeIds = GlassTemplates.strokeIds
                            val shadowIds = GlassTemplates.shadowIds
                            val auto = stringResource(Res.string.glass_tpl_auto)
                            val off = stringResource(Res.string.glass_tpl_off)
                            val strokeLabels = strokeIds.map { id ->
                                when (id) {
                                    "auto" -> auto
                                    "off" -> off
                                    "big" -> stringResource(Res.string.glass_tpl_stroke_big)
                                    "middle" -> stringResource(Res.string.glass_tpl_stroke_middle)
                                    else -> stringResource(Res.string.glass_tpl_stroke_small)
                                }
                            }
                            val shadowLabels = shadowIds.map { id ->
                                when (id) {
                                    "auto" -> auto
                                    "off" -> off
                                    "low" -> stringResource(Res.string.glass_tpl_shadow_low)
                                    "regular" -> stringResource(Res.string.glass_tpl_shadow_regular)
                                    "high" -> stringResource(Res.string.glass_tpl_shadow_high)
                                    "extra" -> stringResource(Res.string.glass_tpl_shadow_extra)
                                    else -> stringResource(Res.string.glass_tpl_shadow_float)
                                }
                            }
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(Res.string.glass_tpl_style),
                                    summary = stringResource(Res.string.glass_tpl_style_summary),
                                    items = styleIds.map { if (it == "auto") auto else it },
                                    selectedIndex = styleIds.indexOf(AppGlass.styleTemplate).coerceAtLeast(0),
                                    onSelectedIndexChange = { AppGlass.selectStyleTemplate(context, styleIds[it]) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(Res.string.glass_tpl_stroke),
                                    items = strokeLabels,
                                    selectedIndex = strokeIds.indexOf(AppGlass.strokeTemplate).coerceAtLeast(0),
                                    onSelectedIndexChange = { AppGlass.selectStrokeTemplate(context, strokeIds[it]) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(Res.string.glass_tpl_shadow),
                                    items = shadowLabels,
                                    selectedIndex = shadowIds.indexOf(AppGlass.shadowTemplate).coerceAtLeast(0),
                                    onSelectedIndexChange = { AppGlass.selectShadowTemplate(context, shadowIds[it]) },
                                    backdrop = backdrop,
                                )
                            }
                        }
                        if (preset == GlassPreset.Custom) {
                            item(key = "glass-custom-title") { SmallTitle(text = stringResource(Res.string.glass_custom_params)) }
                            item(key = "glass-custom") {
                                val p = AppGlass.custom
                                fun change(block: GlassParams.() -> GlassParams) = AppGlass.updateCustom(context, p.block())
                                Card(modifier = cardModifier) {
                                    Param(Res.string.glass_blur, p.blur, 0.1f..5f) { v -> change { copy(blur = v) } }
                                    Param(Res.string.glass_brightness, p.brightness, -0.3f..0.6f) { v -> change { copy(brightness = v) } }
                                    Param(Res.string.glass_contrast, p.contrast, 0.5f..2f) { v -> change { copy(contrast = v) } }
                                    Param(Res.string.glass_opacity, p.opacity, 0.1f..1f) { v -> change { copy(opacity = v) } }
                                    Param(Res.string.glass_refraction, p.refraction, 0f..2.5f) { v -> change { copy(refraction = v) } }
                                    Param(Res.string.glass_dispersion, p.dispersion, 0f..2.5f) { v -> change { copy(dispersion = v) } }
                                    Param(Res.string.glass_light_angle, p.lightAngle, 0f..360f, suffix = "°") { v -> change { copy(lightAngle = v) } }
                                    Param(Res.string.glass_light_intensity, p.lightIntensity, 0f..2.5f) { v -> change { copy(lightIntensity = v) } }
                                    Param(Res.string.glass_edge_width, p.edgeWidth, 0.3f..3f) { v -> change { copy(edgeWidth = v) } }
                                    Param(Res.string.glass_edge_pow, p.edgePow, 0.4f..2f) { v -> change { copy(edgePow = v) } }
                                    Param(Res.string.glass_rim_width, p.rimWidth, 0f..3f) { v -> change { copy(rimWidth = v) } }
                                    Param(Res.string.glass_rim_light, p.rimLight, 0f..3f) { v -> change { copy(rimLight = v) } }
                                    Param(Res.string.glass_glow, p.glow, 0f..0.6f) { v -> change { copy(glow = v) } }
                                    Param(Res.string.glass_bg_saturation, p.bgSaturation, 0f..2.5f) { v -> change { copy(bgSaturation = v) } }
                                    Param(Res.string.glass_bg_brightness, p.bgBrightness, -0.3f..0.3f) { v -> change { copy(bgBrightness = v) } }
                                }
                            }
                            item(key = "glass-fields-title") { SmallTitle(text = stringResource(Res.string.glass_fields_title)) }
                            GlassGroup.entries.forEach { group ->
                                val open = group in expanded
                                item(key = "glass-group-${group.id}") {
                                    Card(modifier = cardModifier) {
                                        BasicComponent(
                                            title = stringResource(group.title),
                                            summary = if (open) null else stringResource(Res.string.glass_group_count, GlassFields.byGroup[group].orEmpty().size),
                                            endActions = {
                                                Text(
                                                    text = stringResource(if (open) Res.string.glass_group_collapse else Res.string.glass_group_expand),
                                                    color = MiuixTheme.colorScheme.primary,
                                                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                                                )
                                            },
                                            onClick = { expanded = if (open) expanded - group else expanded + group },
                                        )
                                        if (open) {
                                            GlassFields.byGroup[group].orEmpty().forEach { field ->
                                                val value = AppGlass.overrides[field.key] ?: field.read(base)
                                                val labels = field.enumLabels
                                                if (labels != null) {
                                                    GlassDropdownPreference(
                                                        title = stringResource(field.label),
                                                        items = labels.map { stringResource(it) },
                                                        selectedIndex = value.toInt().coerceIn(0, labels.lastIndex),
                                                        onSelectedIndexChange = { AppGlass.setOverride(context, field.key, it.toFloat()) },
                                                        backdrop = backdrop,
                                                    )
                                                } else {
                                                    SliderPreference(
                                                        title = stringResource(field.label),
                                                        value = value.coerceIn(field.min, field.max),
                                                        onValueChange = { v -> AppGlass.setOverride(context, field.key, v) },
                                                        valueRange = field.min..field.max,
                                                        valueText = if (field.max >= 50f) formatFixed(value, 0) else formatFixed(value, 2),
                                                    )
                                                }
                                            }
                                            BasicComponent(
                                                title = stringResource(Res.string.glass_group_reset),
                                                onClick = { AppGlass.resetOverrides(context, group) },
                                            )
                                        }
                                    }
                                }
                            }
                            item(key = "glass-reset-all") {
                                Card(modifier = cardModifier) {
                                    BasicComponent(
                                        title = stringResource(Res.string.glass_reset_all),
                                        summary = stringResource(Res.string.glass_reset_all_summary),
                                        onClick = {
                                            AppGlass.resetOverrides(context)
                                            AppGlass.updateCustom(context, GlassParams())
                                        },
                                    )
                                }
                            }
                        }
                        item(key = "glass-footer") {
                            Text(
                                text = stringResource(Res.string.glass_footer),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                modifier = Modifier.padding(start = PageHorizontalPadding + 12.dp, end = PageHorizontalPadding, top = 4.dp, bottom = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Param(
    title: StringResource,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String = "",
    onChange: (Float) -> Unit,
) {
    SliderPreference(
        title = stringResource(title),
        value = value,
        onValueChange = onChange,
        valueRange = range,
        valueText = if (suffix.isEmpty()) formatFixed(value, 2) else formatFixed(value, 0) + suffix,
    )
}

private fun presetTitle(preset: GlassPreset): StringResource = when (preset) {
    GlassPreset.Default -> Res.string.glass_preset_default
    GlassPreset.Clear -> Res.string.glass_preset_clear
    GlassPreset.Mist -> Res.string.glass_preset_mist
    GlassPreset.Bright -> Res.string.glass_preset_bright
    GlassPreset.Frosted -> Res.string.glass_preset_frosted
    GlassPreset.Solid -> Res.string.glass_preset_solid
    GlassPreset.Custom -> Res.string.glass_preset_custom
}

private fun presetSummary(preset: GlassPreset): StringResource = when (preset) {
    GlassPreset.Default -> Res.string.glass_preset_default_summary
    GlassPreset.Clear -> Res.string.glass_preset_clear_summary
    GlassPreset.Mist -> Res.string.glass_preset_mist_summary
    GlassPreset.Bright -> Res.string.glass_preset_bright_summary
    GlassPreset.Frosted -> Res.string.glass_preset_frosted_summary
    GlassPreset.Solid -> Res.string.glass_preset_solid_summary
    GlassPreset.Custom -> Res.string.glass_preset_custom_summary
}

/**
 * A colourful scene with a menu, a few buttons and a bottom bar floating over it, all drawn with the app's current
 * glass, so every change shows at once. The scene is its own backdrop layer; the glass samples it.
 */
@Composable
private fun GlassPreview(isDark: Boolean, modifier: Modifier = Modifier) {
    val style = AppGlass.style(isDark)
    val popupMaterial = AppGlass.popupMaterial()
    val sheetMaterial = AppGlass.sheetMaterial()
    val layer = rememberLayerBackdrop()
    val shape = RoundedCornerShape(24.dp)
    val onSurface = MiuixTheme.colorScheme.onSurface
    Box(modifier = modifier.fillMaxWidth().height(260.dp).clip(shape)) {
        // The scene: gradient, blobs and stripes, so blur, refraction and tint are all visible.
        Canvas(modifier = Modifier.fillMaxSize().layerBackdrop(layer)) {
            drawRect(Brush.linearGradient(listOf(Color(0xFF3A7BFF), Color(0xFFB04CFF), Color(0xFFFF7A59)), Offset.Zero, Offset(size.width, size.height)))
            drawCircle(Color(0xFFFFE066), radius = size.minDimension * 0.22f, center = Offset(size.width * 0.78f, size.height * 0.28f))
            drawCircle(Color(0xFF29E6B5), radius = size.minDimension * 0.18f, center = Offset(size.width * 0.18f, size.height * 0.72f))
            drawCircle(Color.White.copy(alpha = 0.85f), radius = size.minDimension * 0.08f, center = Offset(size.width * 0.5f, size.height * 0.5f))
            val stripe = size.height / 14f
            for (i in 0 until 14 step 2) {
                drawRect(Color.Black.copy(alpha = 0.18f), Offset(0f, i * stripe), androidx.compose.ui.geometry.Size(size.width, stripe * 0.5f))
            }
        }
        // 菜单 / 弹窗
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 14.dp, top = 14.dp)
                .width(150.dp)
                .glassPanel(layer, AppGlass.shape(20.dp), style = style, material = popupMaterial, stroke = AppGlass.popupStroke(), shadow = AppGlass.shadow(GlassShadows.Regular))
                .padding(vertical = 10.dp, horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(Res.string.glass_preview_menu), color = onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(stringResource(Res.string.glass_preview_item_a), color = onSurface.copy(alpha = 0.8f), fontSize = 14.sp)
            Text(stringResource(Res.string.glass_preview_item_b), color = onSurface.copy(alpha = 0.8f), fontSize = 14.sp)
        }
        // 按钮
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassIconButton(onClick = {}, backdrop = layer, inheritTopBarMaterial = false, style = style,
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
        ) {
                Icon(MiuixIcons.Symbol.Search.toImageVector(), null, tint = onSurface, modifier = Modifier.size(26.dp))
            }
            GlassIconButton(onClick = {}, backdrop = layer, inheritTopBarMaterial = false, style = style,
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
        ) {
                Icon(MiuixIcons.Symbol.Settings.toImageVector(), null, tint = onSurface, modifier = Modifier.size(26.dp))
            }
        }
        // 弹窗 / 底部面板
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp, top = 24.dp)
                .width(120.dp)
                .height(70.dp)
                .glassPanel(layer, AppGlass.shape(18.dp), style = style, material = sheetMaterial, stroke = AppGlass.sheetStroke(), shadow = AppGlass.shadow(GlassShadows.Regular)),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(Res.string.glass_preview_dialog), color = onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        // 底栏
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .width(240.dp)
                .height(56.dp)
                .glassPanel(layer, AppGlass.shape(28.dp), style = style, material = null, stroke = AppGlass.stroke(isDark, null), shadow = AppGlass.shadow(GlassShadows.Float)),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MiuixIcons.Symbol.HomeScreen.toImageVector(), null, tint = onSurface, modifier = Modifier.size(26.dp))
            Icon(MiuixIcons.Symbol.Music1.toImageVector(), null, tint = onSurface, modifier = Modifier.size(26.dp))
            Icon(MiuixIcons.Symbol.Settings.toImageVector(), null, tint = onSurface, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.size(0.dp))
    }
}
