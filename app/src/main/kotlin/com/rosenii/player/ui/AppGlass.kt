package com.rosenii.player.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupVisuals
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgePeak
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassBackground
import top.yukonga.miuix.kmp.material.GlassBlend
import top.yukonga.miuix.kmp.material.GlassBlur
import top.yukonga.miuix.kmp.material.GlassEdge
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassInner
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyles
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassLight
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassRefract
import top.yukonga.miuix.kmp.material.GlassReflect
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

/** 高级材质 templates. [Default] is Miuix's own look; [Custom] uses the values the person tuned. */
enum class GlassPreset(val params: GlassParams, val solid: Boolean = false) {
    Default(GlassParams()),
    Clear(GlassParams(blur = 0.35f, refraction = 1.5f, dispersion = 1.3f)),
    Mist(GlassParams(blur = 2.3f, refraction = 1.9f, dispersion = 1.2f, opacity = 0.92f)),
    Bright(GlassParams(brightness = 0.22f, contrast = 1.4f, lightIntensity = 1.3f)),
    Frosted(GlassParams(blur = 2.4f, refraction = 0.2f, dispersion = 0.4f)),
    Solid(GlassParams(), solid = true),
    Custom(GlassParams()),
}

/**
 * The tunable values of the glass. 1 (or 0 for [brightness]) is Miuix's default for each.
 *
 * @property blur Multiplier of the backdrop blur.
 * @property brightness Added brightness.
 * @property contrast Multiplier of the colour contrast / saturation.
 * @property opacity Opacity of the glass body.
 * @property refraction Multiplier of how strongly the rim bends the backdrop.
 * @property dispersion Multiplier of the reflection spread at the rim (the colour fringe).
 * @property lightAngle Direction of the light source in degrees.
 * @property lightIntensity Multiplier of the light's strength.
 */
@Immutable
data class GlassParams(
    val blur: Float = 1f,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val opacity: Float = 1f,
    val refraction: Float = 1f,
    val dispersion: Float = 1f,
    val lightAngle: Float = DEFAULT_LIGHT_ANGLE,
    val lightIntensity: Float = 1f,
)

private const val DEFAULT_LIGHT_ANGLE = 124f

/**
 * The app-wide glass look (设置 → 外观 → 高级材质). Every glass surface of the app takes its [GlassStyle] / material from
 * here instead of from [GlassDefaults] directly, so a change applies to the buttons, bars, menus, dialogs and sheets.
 */
object AppGlass {
    private const val PREFS = "settings"
    private const val KEY_PRESET = "glass_preset"
    private const val KEY_PREFIX = "glass_custom_"

    private var presetState by mutableStateOf(GlassPreset.Default)
    private var customState by mutableStateOf(GlassParams())
    private const val KEY_OV = "glass_ov_"
    private const val KEY_STYLE_TPL = "glass_style_tpl"
    private const val KEY_STROKE_TPL = "glass_stroke_tpl"
    private const val KEY_SHADOW_TPL = "glass_shadow_tpl"

    private var overridesState by mutableStateOf<Map<String, Float>>(emptyMap())
    private var styleTplState by mutableStateOf("auto")
    private var strokeTplState by mutableStateOf("auto")
    private var shadowTplState by mutableStateOf("auto")
    private var loaded = false

    /** The values the person set in 自定义, by [GlassField.key]; a missing key means "as the template has it". */
    val overrides: Map<String, Float> get() = overridesState
    val styleTemplate: String get() = styleTplState
    val strokeTemplate: String get() = strokeTplState
    val shadowTemplate: String get() = shadowTplState

    /** The overrides in effect: only while the template is 自定义. */
    private val ov: Map<String, Float> get() = if (presetState == GlassPreset.Custom) overridesState else emptyMap()

    val preset: GlassPreset get() = presetState
    val custom: GlassParams get() = customState

    /** What is in effect now. */
    val params: GlassParams get() = if (presetState == GlassPreset.Custom) customState else presetState.params
    val solid: Boolean get() = presetState.solid

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        presetState = p.getString(KEY_PRESET, null)?.let { name -> GlassPreset.entries.firstOrNull { it.name == name } }
            ?: GlassPreset.Default
        val d = GlassParams()
        customState = GlassParams(
            blur = p.getFloat(KEY_PREFIX + "blur", d.blur),
            brightness = p.getFloat(KEY_PREFIX + "brightness", d.brightness),
            contrast = p.getFloat(KEY_PREFIX + "contrast", d.contrast),
            opacity = p.getFloat(KEY_PREFIX + "opacity", d.opacity),
            refraction = p.getFloat(KEY_PREFIX + "refraction", d.refraction),
            dispersion = p.getFloat(KEY_PREFIX + "dispersion", d.dispersion),
            lightAngle = p.getFloat(KEY_PREFIX + "angle", d.lightAngle),
            lightIntensity = p.getFloat(KEY_PREFIX + "intensity", d.lightIntensity),
        )
        overridesState = buildMap {
            GlassFields.all.forEach { field -> if (p.contains(KEY_OV + field.key)) put(field.key, p.getFloat(KEY_OV + field.key, 0f)) }
        }
        styleTplState = p.getString(KEY_STYLE_TPL, null) ?: "auto"
        strokeTplState = p.getString(KEY_STROKE_TPL, null) ?: "auto"
        shadowTplState = p.getString(KEY_SHADOW_TPL, null) ?: "auto"
    }

    private fun saveOverrides(context: Context) {
        val e = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        GlassFields.all.forEach { field ->
            val v = overridesState[field.key]
            if (v == null) e.remove(KEY_OV + field.key) else e.putFloat(KEY_OV + field.key, v)
        }
        e.apply()
    }

    /** Sets one 自定义 value; the template switches to 自定义. */
    fun setOverride(context: Context, key: String, value: Float) {
        load(context)
        overridesState = overridesState + (key to value)
        saveOverrides(context)
        if (presetState != GlassPreset.Custom) select(context, GlassPreset.Custom)
    }

    /** Puts a group (or, with null, everything) back to what the template has. */
    fun resetOverrides(context: Context, group: GlassGroup? = null) {
        load(context)
        val drop = GlassFields.all.filter { group == null || it.group == group }.map { it.key }.toSet()
        overridesState = overridesState - drop
        saveOverrides(context)
    }

    fun selectStyleTemplate(context: Context, id: String) {
        load(context)
        styleTplState = id
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STYLE_TPL, id).apply()
    }

    fun selectStrokeTemplate(context: Context, id: String) {
        load(context)
        strokeTplState = id
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STROKE_TPL, id).apply()
    }

    fun selectShadowTemplate(context: Context, id: String) {
        load(context)
        shadowTplState = id
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SHADOW_TPL, id).apply()
    }

    /** Picks a template. The first time 自定义 is chosen it starts from the values that were in effect. */
    fun select(context: Context, preset: GlassPreset) {
        load(context)
        if (preset == GlassPreset.Custom && presetState != GlassPreset.Custom && customState == GlassParams()) {
            customState = params
            saveCustom(context)
        }
        presetState = preset
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PRESET, preset.name).apply()
    }

    /** Changes the 自定义 values; the template switches to 自定义. */
    fun updateCustom(context: Context, params: GlassParams) {
        load(context)
        customState = params
        saveCustom(context)
        if (presetState != GlassPreset.Custom) select(context, GlassPreset.Custom)
    }

    private fun saveCustom(context: Context) {
        val c = customState
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_PREFIX + "blur", c.blur)
            .putFloat(KEY_PREFIX + "brightness", c.brightness)
            .putFloat(KEY_PREFIX + "contrast", c.contrast)
            .putFloat(KEY_PREFIX + "opacity", c.opacity)
            .putFloat(KEY_PREFIX + "refraction", c.refraction)
            .putFloat(KEY_PREFIX + "dispersion", c.dispersion)
            .putFloat(KEY_PREFIX + "angle", c.lightAngle)
            .putFloat(KEY_PREFIX + "intensity", c.lightIntensity)
            .apply()
    }

    // ---- Style ----------------------------------------------------------------------------------

    /** The glass style for buttons, bars, tab rows… in place of `GlassDefaults.style(isDark)`. */
    fun style(isDark: Boolean): GlassStyle {
        val base = baseStyle(isDark)
        return transformStyle(if (solid) base else applyStyleOverrides(base, ov), params, solid, isDark)
    }

    /** The template style in effect: Miuix's pick for the theme, or the one chosen in 基础样式. */
    fun baseStyle(isDark: Boolean): GlassStyle =
        GlassTemplates.styles.firstOrNull { it.id == styleTplState }?.style ?: GlassDefaults.style(isDark)

    internal fun transformStyle(base: GlassStyle, p: GlassParams, solid: Boolean, isDark: Boolean): GlassStyle {
        if (solid) {
            val tint = if (isDark) Color(0.13f, 0.13f, 0.14f) else Color(0.97f, 0.97f, 0.98f)
            return base.copy(
                blur = GlassBlur(small = 1f, big = 1f),
                refract = GlassRefract(ior = 1f),
                edge = base.edge.copy(thickness = 0f, reflectOffset = 0f),
                reflect = GlassReflect(lighten = 0f, strength = 0f),
                inner = base.inner.copy(tint = tint, tintStrength = 1f, colorMix = 1f, colorPow = 1f, alpha = 1f),
            )
        }
        if (p == GlassParams()) return base
        val angle = Math.toRadians(p.lightAngle.toDouble())
        val magnitude = 0.72f
        return base.copy(
            blur = GlassBlur(
                small = (base.blur.small * p.blur).coerceAtLeast(1f),
                big = (base.blur.big * p.blur).coerceAtLeast(1f),
            ),
            blend = base.blend.copy(
                brightness = base.blend.brightness + p.brightness,
                amount = (base.blend.amount * p.contrast).coerceIn(0f, 1.5f),
                saturation = base.blend.saturation * (1f + (p.contrast - 1f) * 0.5f),
            ),
            inner = base.inner.copy(alpha = p.opacity.coerceIn(0.05f, 1f)),
            edge = base.edge.copy(
                thickness = base.edge.thickness * p.refraction,
                reflectOffset = base.edge.reflectOffset * p.dispersion,
            ),
            refract = GlassRefract(ior = 1f + (base.refract.ior - 1f) * p.refraction.coerceAtLeast(0f)),
            reflect = GlassReflect(
                lighten = base.reflect.lighten * p.dispersion,
                strength = (base.reflect.strength * p.dispersion).coerceIn(0f, 1.5f),
            ),
            light = GlassLight(
                directionX = (cos(angle) * magnitude).toFloat(),
                directionY = (sin(angle) * magnitude).toFloat(),
                directionZ = base.light.directionZ,
                intensity = base.light.intensity * p.lightIntensity,
                oppositeIntensity = base.light.oppositeIntensity * p.lightIntensity,
                angleRange = base.light.angleRange,
            ),
        )
    }

    // ---- Materials (dialogs, sheets, menus) ------------------------------------------------------

    @Composable
    private fun adapt(base: GlassMaterial): GlassMaterial {
        val surface = MiuixTheme.colorScheme.surfaceContainerHigh
        val p = params
        val isSolid = solid
        val o = ov
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        // Bars, buttons, menus, dialogs and sheets are drawn from a material, not from the style, so a chosen
        // 基础样式 is turned into the material's blur and colour layers.
        val template = GlassTemplates.styles.firstOrNull { it.id == styleTplState }?.style
        return remember(base, p, isSolid, surface, o, template, isDark) {
            if (isSolid) {
                GlassMaterial(0.dp, GlassColorLayer(surface.copy(alpha = 1f), GlassColorBlendMode.SrcOver))
            } else {
                val from = if (template != null) materialFromStyle(applyStyleOverrides(template, o)) else base
                applyMaterialOverrides(scaleMaterial(from, p), o)
            }
        }
    }

    /**
     * The material that stands in for [style] on surfaces Miuix draws from a material: blur from the small blur
     * radius, then the tint, a white lift and the dark-part pressing as colour layers.
     */
    private fun materialFromStyle(style: GlassStyle): GlassMaterial {
        val tint = style.inner.tint.copy(alpha = (style.inner.tintStrength * 0.6f).coerceIn(0f, 0.9f))
        val white = Color.White.copy(alpha = (style.inner.colorWhite * 0.4f + style.blend.brightness * 0.2f).coerceIn(0f, 0.6f))
        val dark = Color.Black.copy(alpha = (style.blend.darker * 0.35f).coerceIn(0f, 0.5f))
        return GlassMaterial(
            blurRadius = (style.blur.small / 3f).coerceIn(4f, 60f).dp,
            first = GlassColorLayer(tint, GlassColorBlendMode.SrcOver),
            second = GlassColorLayer(white, GlassColorBlendMode.PlusLighter),
            third = GlassColorLayer(dark, GlassColorBlendMode.SrcOver),
        )
    }

    private fun scaleMaterial(base: GlassMaterial, p: GlassParams): GlassMaterial {
        if (p == GlassParams()) return base
        fun GlassColorLayer.faded() = copy(color = color.copy(alpha = (color.alpha * p.opacity).coerceIn(0f, 1f)))
        val layers = buildList {
            add(base.first.faded())
            base.second?.let { add(it.faded()) }
            base.third?.let { add(it.faded()) }
            val b = p.brightness * 0.6f
            if (size < 3 && b > 0.01f) add(GlassColorLayer(Color.White.copy(alpha = b.coerceAtMost(1f)), GlassColorBlendMode.PlusLighter))
            if (size < 3 && b < -0.01f) add(GlassColorLayer(Color.Black.copy(alpha = (-b).coerceAtMost(1f)), GlassColorBlendMode.SrcOver))
        }
        return GlassMaterial(
            blurRadius = base.blurRadius * p.blur,
            first = layers[0],
            second = layers.getOrNull(1),
            third = layers.getOrNull(2),
        )
    }

    /** Material of the glass buttons and top bars, in place of `GlassTopAppBarDefaults.buttonMaterial()`. */
    @Composable
    fun buttonMaterial(): GlassMaterial = adapt(GlassTopAppBarDefaults.buttonMaterial())

    /** Material of the bottom navigation bar. */
    @Composable
    fun navMaterial(): GlassMaterial = adapt(GlassNavigationBarDefaults.material())

    @Composable
    fun sheetMaterial(): GlassMaterial = adapt(GlassBottomSheetDefaults.material())

    @Composable
    fun dialogMaterial(): GlassMaterial = adapt(GlassDialogDefaults.material())

    @Composable
    fun popupMaterial(): GlassMaterial = adapt(GlassPopupDefaults.material())

    /** Menu appearance: the app style and the adapted popup material. */
    @Composable
    fun popupVisuals(): GlassPopupVisuals {
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        return GlassPopupDefaults.visuals(
            style = style(isDark),
            stroke = popupStroke(),
            shadow = shadow(GlassShadows.Regular),
            material = popupMaterial(),
        )
    }

    // ---- Edge highlight, shadow and shape ---------------------------------------------------------

    private fun themedStroke(id: String, isDark: Boolean): EdgeStroke? = when (id) {
        "big" -> GlassEdgeStrokes.forTheme(isDark, GlassEdgeStrokes.BigLight, GlassEdgeStrokes.BigDark)
        "middle" -> GlassEdgeStrokes.forTheme(isDark, GlassEdgeStrokes.MiddleLight, GlassEdgeStrokes.MiddleDark)
        "small" -> GlassEdgeStrokes.forTheme(isDark, GlassEdgeStrokes.SmallLight, GlassEdgeStrokes.SmallDark)
        else -> null
    }

    /** The edge highlight for a surface whose own default is [site]; null draws none. */
    fun stroke(isDark: Boolean, site: EdgeStroke?): EdgeStroke? {
        if (solid) return site
        val tpl = strokeTplState
        if (tpl == "off") return null
        val s = (if (tpl == "auto") site else themedStroke(tpl, isDark)) ?: return null
        return applyStrokeOverrides(s, ov)
    }

    /** The stroke the preview / displays start from. */
    fun baseStroke(isDark: Boolean): EdgeStroke =
        themedStroke(strokeTplState, isDark) ?: GlassEdgeStrokes.forTheme(isDark)

    @Composable
    private fun darkTheme(): Boolean = MiuixTheme.colorScheme.background.luminance() < 0.5f

    @Composable
    fun dialogStroke(): EdgeStroke? = stroke(darkTheme(), GlassDialogDefaults.stroke())

    @Composable
    fun sheetStroke(): EdgeStroke? = stroke(darkTheme(), GlassBottomSheetDefaults.stroke())

    /** Edge highlight of the glass buttons and top bars. */
    @Composable
    fun buttonStroke(): EdgeStroke? = stroke(darkTheme(), GlassTopAppBarDefaults.buttonStroke())

    fun buttonShadow(): GlassShadow? = shadow(GlassShadows.Regular)

    fun buttonShape(): GlassShape = shape(GlassTopAppBarDefaults.ButtonSize / 2)

    /** Edge highlight of the bottom navigation bar. */
    @Composable
    fun navStroke(): EdgeStroke? = stroke(darkTheme(), GlassNavigationBarDefaults.stroke())

    @Composable
    fun popupStroke(): EdgeStroke? = stroke(darkTheme(), GlassPopupDefaults.stroke())

    /** The shadow for a surface whose own default is [site]; null draws none. */
    fun shadow(site: GlassShadow?): GlassShadow? {
        if (solid) return site
        val tpl = shadowTplState
        if (tpl == "off") return null
        val s = (if (tpl == "auto") site else GlassTemplates.shadowOf(tpl)) ?: return null
        return applyShadowOverrides(s, ov)
    }

    fun baseShadow(): GlassShadow = GlassTemplates.shadowOf(shadowTplState) ?: GlassShadows.Regular

    /** A glass shape of [radius]; 自定义 scales each corner and sets the smoothing. */
    fun shape(radius: Dp): GlassShape {
        val o = ov
        if (o.keys.none { it.startsWith("shape.") }) return GlassShape(radius)
        return GlassShape(
            topStart = radius * (o["shape.tl"] ?: 1f),
            topEnd = radius * (o["shape.tr"] ?: 1f),
            bottomEnd = radius * (o["shape.br"] ?: 1f),
            bottomStart = radius * (o["shape.bl"] ?: 1f),
            smoothing = o["shape.smooth"] ?: GlassDefaults.Smoothing,
        )
    }

    /** A shape whose corners are [percent] of the shorter side (50 is a capsule), scaled like [shape]. */
    fun shapePercent(percent: Int): GlassShape {
        val o = ov
        fun c(key: String) = CornerSize((percent * (o[key] ?: 1f)).toInt().coerceIn(0, 50))
        return GlassShape(c("shape.tl"), c("shape.tr"), c("shape.br"), c("shape.bl"), o["shape.smooth"] ?: GlassDefaults.Smoothing)
    }

    /** What the custom sliders show for untouched values. */
    @Composable
    fun displayBase(isDark: Boolean): GlassBase = GlassBase(
        style = baseStyle(isDark),
        stroke = baseStroke(isDark),
        shadow = baseShadow(),
        material = GlassPopupDefaults.material(),
    )

    // ---- Applying the 自定义 values ----------------------------------------------------------------

    private fun Map<String, Float>.v(key: String, default: Float): Float = this[key] ?: default

    private fun Map<String, Float>.color(prefix: String, default: Color, withAlpha: Boolean = true): Color {
        if (listOf(".r", ".g", ".b", ".a").none { containsKey(prefix + it) }) return default
        return Color(
            red = v("$prefix.r", default.red).coerceIn(0f, 1f),
            green = v("$prefix.g", default.green).coerceIn(0f, 1f),
            blue = v("$prefix.b", default.blue).coerceIn(0f, 1f),
            alpha = if (withAlpha) v("$prefix.a", default.alpha).coerceIn(0f, 1f) else default.alpha,
        )
    }

    private fun applyStyleOverrides(s: GlassStyle, o: Map<String, Float>): GlassStyle {
        if (o.isEmpty()) return s
        return GlassStyle(
            blend = GlassBlend(
                curveA = o.v("blend.curveA", s.blend.curveA),
                curveB = o.v("blend.curveB", s.blend.curveB),
                curveC = o.v("blend.curveC", s.blend.curveC),
                curveD = o.v("blend.curveD", s.blend.curveD),
                amount = o.v("blend.amount", s.blend.amount),
                saturation = o.v("blend.saturation", s.blend.saturation),
                brightness = o.v("blend.brightness", s.blend.brightness),
                darker = o.v("blend.darker", s.blend.darker),
                darkerStart = o.v("blend.darkerStart", s.blend.darkerStart),
                darkerEnd = o.v("blend.darkerEnd", s.blend.darkerEnd),
            ),
            inner = GlassInner(
                bottom = o.v("inner.bottom", s.inner.bottom),
                tint = o.color("inner.tint", s.inner.tint, withAlpha = false),
                tintStrength = o.v("inner.tintStrength", s.inner.tintStrength),
                colorWhite = o.v("inner.colorWhite", s.inner.colorWhite),
                colorMix = o.v("inner.colorMix", s.inner.colorMix),
                colorPow = o.v("inner.colorPow", s.inner.colorPow),
                alpha = o.v("inner.alpha", s.inner.alpha),
            ),
            edge = GlassEdge(
                width = o.v("edge.width", s.edge.width),
                pow = o.v("edge.pow", s.edge.pow),
                thickness = o.v("edge.thickness", s.edge.thickness),
                reflectOffset = o.v("edge.reflectOffset", s.edge.reflectOffset),
            ),
            reflect = GlassReflect(
                lighten = o.v("reflect.lighten", s.reflect.lighten),
                strength = o.v("reflect.strength", s.reflect.strength),
            ),
            light = GlassLight(
                directionX = o.v("light.dirX", s.light.directionX),
                directionY = o.v("light.dirY", s.light.directionY),
                directionZ = o.v("light.dirZ", s.light.directionZ),
                intensity = o.v("light.intensity", s.light.intensity),
                oppositeIntensity = o.v("light.opposite", s.light.oppositeIntensity),
                angleRange = o.v("light.angleRange", s.light.angleRange),
            ),
            refract = GlassRefract(ior = o.v("refract.ior", s.refract.ior)),
            background = GlassBackground(
                saturation = o.v("bg.saturation", s.background.saturation),
                brightness = o.v("bg.brightness", s.background.brightness),
                burn = o.v("bg.burn", s.background.burn),
                unShade = o.v("bg.unShade", s.background.unShade),
            ),
            blur = GlassBlur(
                small = o.v("blur.small", s.blur.small),
                big = o.v("blur.big", s.blur.big),
            ),
        )
    }

    private fun applyMaterialOverrides(m: GlassMaterial, o: Map<String, Float>): GlassMaterial {
        if (o.keys.none { it.startsWith("mat.") }) return m
        fun layer(n: Int, cur: GlassColorLayer?): GlassColorLayer? {
            val p = "mat.l$n"
            if (listOf(".r", ".g", ".b", ".a", ".mode").none { o.containsKey(p + it) }) return cur
            val c = cur?.color ?: Color.Transparent
            val mode = o["$p.mode"]?.let { GlassColorBlendMode.entries.getOrNull(it.toInt()) }
                ?: cur?.mode ?: GlassColorBlendMode.SrcOver
            return GlassColorLayer(o.color(p, c), mode)
        }
        val first = layer(1, m.first) ?: m.first
        val third = layer(3, m.third)
        // A third layer needs a second one under it.
        val second = layer(2, m.second) ?: if (third != null) GlassColorLayer(Color.Transparent, GlassColorBlendMode.SrcOver) else null
        return GlassMaterial(o["mat.blur"]?.coerceAtLeast(0f)?.dp ?: m.blurRadius, first, second, third)
    }

    private fun applyStrokeOverrides(s: EdgeStroke, o: Map<String, Float>): EdgeStroke {
        if (o.keys.none { it.startsWith("stroke.") }) return s
        fun source(p: String, c: EdgeLightSource) = EdgeLightSource(
            x = o.v("stroke.$p.x", c.x),
            y = o.v("stroke.$p.y", c.y),
            z = o.v("stroke.$p.z", c.z),
            color = o.color("stroke.$p.c", c.color),
            intensity = o.v("stroke.$p.i", c.intensity).coerceAtLeast(0f),
        )
        val blendModes = listOf(BlendMode.Plus, BlendMode.SrcOver, BlendMode.Screen, BlendMode.Lighten, BlendMode.Overlay, BlendMode.Softlight)
        return EdgeStroke(
            width = o.v("stroke.width", s.width.value).coerceAtLeast(0f).dp,
            bevel = o.v("stroke.bevel", s.bevel.value).coerceAtLeast(0f).dp,
            color = o.color("stroke.color", s.color),
            primary = source("p", s.primary),
            secondary = source("s", s.secondary),
            blendMode = o["stroke.blend"]?.let { blendModes.getOrNull(it.toInt()) } ?: s.blendMode,
            peak = o["stroke.peak"]?.let { EdgePeak.entries.getOrNull(it.toInt()) } ?: s.peak,
        )
    }

    private fun applyShadowOverrides(s: GlassShadow, o: Map<String, Float>): GlassShadow {
        if (o.keys.none { it.startsWith("shadow.") }) return s
        return GlassShadow(
            color = o.color("shadow.color", s.color),
            offsetX = o.v("shadow.x", s.offsetX),
            offsetY = o.v("shadow.y", s.offsetY),
            radius = o.v("shadow.radius", s.radius).coerceAtLeast(0f),
            dispersion = o.v("shadow.dispersion", s.dispersion).coerceIn(0f, 1f),
        )
    }
}

/** 样式模板: the Miuix styles, edge highlights and shadows that can be picked as the starting point. */
object GlassTemplates {
    class StyleTemplate(val id: String, val style: GlassStyle?)

    /** "auto" follows the theme (Miuix's own pick); the rest are Miuix's presets from [GlassStyles]. */
    val styles: List<StyleTemplate> = listOf(
        StyleTemplate("auto", null),
        StyleTemplate("CommonMediumRegularLowLight", GlassStyles.CommonMediumRegularLowLight),
        StyleTemplate("CommonMediumRegularHighLight", GlassStyles.CommonMediumRegularHighLight),
        StyleTemplate("CommonMediumRegularDark", GlassStyles.CommonMediumRegularDark),
        StyleTemplate("CommonMediumBoldLight", GlassStyles.CommonMediumBoldLight),
        StyleTemplate("CommonMediumBoldDark", GlassStyles.CommonMediumBoldDark),
        StyleTemplate("CommonMediumBoldLow", GlassStyles.CommonMediumBoldLow),
        StyleTemplate("CommonMediumThinLow", GlassStyles.CommonMediumThinLow),
        StyleTemplate("CommonMediumThinHigh", GlassStyles.CommonMediumThinHigh),
        StyleTemplate("CommonSmallThin", GlassStyles.CommonSmallThin),
        StyleTemplate("CommonSmallNormal", GlassStyles.CommonSmallNormal),
        StyleTemplate("CommonSmallRegular", GlassStyles.CommonSmallRegular),
        StyleTemplate("CommonSmallSemibold", GlassStyles.CommonSmallSemibold),
        StyleTemplate("CommonSmallBold", GlassStyles.CommonSmallBold),
        StyleTemplate("CommonLargeRegular", GlassStyles.CommonLargeRegular),
        StyleTemplate("CommonLargeDemibold", GlassStyles.CommonLargeDemibold),
        StyleTemplate("BionicMediumThin", GlassStyles.BionicMediumThin),
        StyleTemplate("BionicMediumNormal", GlassStyles.BionicMediumNormal),
        StyleTemplate("BionicMediumRegular", GlassStyles.BionicMediumRegular),
        StyleTemplate("BionicMediumNormalMotion", GlassStyles.BionicMediumNormalMotion),
        StyleTemplate("BionicMediumDemiboldMotion", GlassStyles.BionicMediumDemiboldMotion),
        StyleTemplate("BionicMediumSemiboldMotion", GlassStyles.BionicMediumSemiboldMotion),
        StyleTemplate("TintPurple", GlassStyles.TintPurple),
        StyleTemplate("TintOrange", GlassStyles.TintOrange),
        StyleTemplate("TintBlue", GlassStyles.TintBlue),
        StyleTemplate("TintYellow", GlassStyles.TintYellow),
        StyleTemplate("TintBrown", GlassStyles.TintBrown),
        StyleTemplate("TintBlackThin", GlassStyles.TintBlackThin),
        StyleTemplate("TintBlackNormal", GlassStyles.TintBlackNormal),
        StyleTemplate("TintBlackRegular", GlassStyles.TintBlackRegular),
        StyleTemplate("TintBlackDemibold", GlassStyles.TintBlackDemibold),
        StyleTemplate("TintBlackHeavy", GlassStyles.TintBlackHeavy),
        StyleTemplate("TintRedMotion", GlassStyles.TintRedMotion),
        StyleTemplate("TintGreenMotion", GlassStyles.TintGreenMotion),
        StyleTemplate("TintBlueMotion", GlassStyles.TintBlueMotion),
        StyleTemplate("TintBlueNormal", GlassStyles.TintBlueNormal),
    )

    /** Edge highlight templates: "auto" keeps each surface's own, "off" draws none, the rest are Miuix's three sizes. */
    val strokeIds: List<String> = listOf("auto", "off", "big", "middle", "small")

    /** Shadow templates: "auto" keeps each surface's own, "off" draws none, the rest are Miuix's presets. */
    val shadowIds: List<String> = listOf("auto", "off", "low", "regular", "high", "extra", "float")

    fun shadowOf(id: String): GlassShadow? = when (id) {
        "low" -> GlassShadows.Low
        "regular" -> GlassShadows.Regular
        "high" -> GlassShadows.High
        "extra" -> GlassShadows.ExtraHigh
        "float" -> GlassShadows.Float
        else -> null
    }
}
