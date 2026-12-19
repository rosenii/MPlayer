package com.rosenii.player.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupVisuals
import top.yukonga.miuix.kmp.material.GlassBlur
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
    private var loaded = false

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
    fun style(isDark: Boolean): GlassStyle = transformStyle(GlassDefaults.style(isDark), params, solid, isDark)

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
        return remember(base, p, isSolid, surface) {
            if (isSolid) {
                GlassMaterial(0.dp, GlassColorLayer(surface.copy(alpha = 1f), GlassColorBlendMode.SrcOver))
            } else if (p == GlassParams()) {
                base
            } else {
                fun GlassColorLayer.faded() = copy(color = color.copy(alpha = (color.alpha * p.opacity).coerceIn(0f, 1f)))
                val layers = buildList {
                    add(base.first.faded())
                    base.second?.let { add(it.faded()) }
                    base.third?.let { add(it.faded()) }
                    val b = p.brightness * 0.6f
                    if (size < 3 && b > 0.01f) add(GlassColorLayer(Color.White.copy(alpha = b.coerceAtMost(1f)), GlassColorBlendMode.PlusLighter))
                    if (size < 3 && b < -0.01f) add(GlassColorLayer(Color.Black.copy(alpha = (-b).coerceAtMost(1f)), GlassColorBlendMode.SrcOver))
                }
                GlassMaterial(
                    blurRadius = base.blurRadius * p.blur,
                    first = layers[0],
                    second = layers.getOrNull(1),
                    third = layers.getOrNull(2),
                )
            }
        }
    }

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
        return GlassPopupDefaults.visuals(style = style(isDark), material = popupMaterial())
    }
}
