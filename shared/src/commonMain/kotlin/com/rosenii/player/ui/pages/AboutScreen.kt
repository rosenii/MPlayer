package com.rosenii.player.ui.pages

import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalUriHandler
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.AppInfo
import com.rosenii.player.rememberAppIcon
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.effect.BgEffectBackground
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.about_components
import com.rosenii.player.resources.about_feedback
import com.rosenii.player.resources.about_full_texts
import com.rosenii.player.resources.about_license
import com.rosenii.player.resources.about_third_party
import com.rosenii.player.resources.about_view_source
import com.rosenii.player.resources.app_name
import com.rosenii.player.resources.player_back
import com.rosenii.player.resources.update_check
import com.rosenii.player.resources.update_checking

/** This project's repository. */
const val PROJECT_URL = "https://github.com/rosenii/mplayer"
private const val PROJECT_ADDRESS = "github.com/rosenii/mplayer"
private const val LICENSE_URL = "$PROJECT_URL/blob/HEAD/LICENSE"
private const val THIRD_PARTY_FILE_URL = "$PROJECT_URL/blob/HEAD/THIRD-PARTY-LICENSES.md"

/** One component the app is built with: its version comes from [AppInfo.dependencyVersions] under [versionKey]. */
data class AboutLib(val name: String, val versionKey: String, val license: String, val url: String)

/** The components every platform build contains. A platform adds its own (Android: Media3, OkHttp …) to the list it passes in. */
val CommonAboutLibs = listOf(
    AboutLib("Miuix for Compose", "miuix", "Apache-2.0", "https://github.com/compose-miuix-ui/miuix"),
    AboutLib("Compose Multiplatform", "compose-multiplatform", "Apache-2.0", "https://github.com/JetBrains/compose-multiplatform"),
    AboutLib("Kotlin", "kotlin", "Apache-2.0", "https://github.com/JetBrains/kotlin"),
)

/** Parses the `key=version;key=version` text Android's BuildConfig carries into [AppInfo.dependencyVersions]. */
fun parseDependencyVersions(text: String): Map<String, String> = text.split(';')
    .mapNotNull { pair -> pair.split('=', limit = 2).takeIf { it.size == 2 && it[0].isNotBlank() }?.let { it[0] to it[1] } }
    .toMap()

/**
 * Settings → About: the app icon, name and version on a soft gradient, the project's address, the license and the
 * third-party components ([ThirdPartyLicensesScreen]). Laid out like the about page of the Miuix demo.
 */
@Composable
fun AboutScreen(
    info: AppInfo,
    onBack: () -> Unit,
    onOpenThirdParty: () -> Unit,
    /** Under the version line: Android puts its 检查更新 button here (iOS has no self-update). */
    belowVersion: @Composable ColumnScope.() -> Unit = {},
    /** Drawn above the page, e.g. the update dialogs. */
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val background = Brush.linearGradient(
        if (isDark) {
            listOf(Color(0xFF1C1B2E), Color(0xFF2B1D2C), Color(0xFF1A2038))
        } else {
            listOf(Color(0xFFE8E6FB), Color(0xFFFBE8F4), Color(0xFFD2DCFB))
        },
    )
    // Where runtime shaders are supported (Android 13+) the background is the Miuix demo's dynamic one and the title is its
    // foreground blur (the background blurred and blended into the letters); elsewhere the static gradient is used.
    val shaderSupported = remember { isRuntimeShaderSupported() }
    val backdrop = rememberLayerBackdrop()
    val logoBlend = remember(isDark) {
        if (isDark) {
            listOf(
                BlendColorEntry(Color(0xe6a1a1a1), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x4de6e6e6), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xcc4a4a4a), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xff4f4f4f), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af200), BlurBlendMode.Lab),
            )
        }
    }
    val titleBrush = Brush.horizontalGradient(
        if (isDark) listOf(Color(0xFFB79BE8), Color(0xFFE29BD0)) else listOf(Color(0xFF6F4FB0), Color(0xFFA2569F)),
    )
    val icon = rememberAppIcon()

    ShellHost(modifier = Modifier.fillMaxSize()) {
        BgEffectBackground(
            dynamicBackground = shaderSupported,
            isOs3Effect = true,
            isFullSize = true,
            modifier = Modifier.fillMaxSize().then(if (shaderSupported) Modifier else Modifier.background(background)),
            bgModifier = if (shaderSupported) Modifier.layerBackdrop(backdrop) else Modifier,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(147.dp))
                if (icon != null) {
                    Image(
                        painter = icon,
                        contentDescription = null,
                        modifier = Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)),
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (shaderSupported) {
                    Text(
                        modifier = Modifier
                            .graphicsLayer { }
                            .textureBlur(
                                backdrop = backdrop,
                                shape = RoundedCornerShape(16.dp),
                                blurRadius = 100f,
                                noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                colors = BlurDefaults.blurColors(blendColors = logoBlend),
                                contentBlendMode = ComposeBlendMode.DstIn,
                            ),
                        text = stringResource(Res.string.app_name),
                        color = MiuixTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold,
                        fontSize = 35.sp,
                    )
                } else {
                    Text(
                        text = stringResource(Res.string.app_name),
                        style = MiuixTheme.textStyles.title1.copy(brush = titleBrush, fontSize = 34.sp, fontWeight = FontWeight.Medium),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "v${info.versionName} (${info.buildNumber})",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(24.dp))
                belowVersion()
                Spacer(Modifier.height(48.dp))
                GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    ArrowPreference(
                        title = stringResource(Res.string.about_view_source),
                        summary = PROJECT_ADDRESS,
                        endActions = { AboutEndText("GitHub") },
                        onClick = { open(PROJECT_URL) },
                    )
                    ArrowPreference(
                        title = stringResource(Res.string.about_feedback),
                        endActions = { AboutEndText("GitHub") },
                        onClick = { open("$PROJECT_URL/issues") },
                    )
                }
                GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 12.dp)) {
                    ArrowPreference(
                        title = stringResource(Res.string.about_license),
                        endActions = { AboutEndText("PolyForm NC 1.0.0") },
                        onClick = { open(LICENSE_URL) },
                    )
                    ArrowPreference(
                        title = stringResource(Res.string.about_third_party),
                        onClick = onOpenThirdParty,
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
            overlay()
            IconButton(
                onClick = onBack,
                modifier = Modifier.statusBarsPadding().padding(start = 12.dp, top = 8.dp),
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                    contentDescription = stringResource(Res.string.player_back),
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
internal fun AboutEndText(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        fontSize = 15.sp,
    )
}

/**
 * About → Third-party licenses: every component the app is built with, its version (taken from the version catalog the
 * app was built from), its license and a link to its project. The license texts are in THIRD-PARTY-LICENSES.md.
 */
@Composable
fun ThirdPartyLicensesScreen(libs: List<AboutLib>, versions: Map<String, String>, onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }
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

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(Res.string.about_third_party),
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
                        item(key = "libs-title") { SmallTitle(text = stringResource(Res.string.about_components)) }
                        item(key = "libs") {
                            Card(modifier = cardModifier) {
                                libs.forEach { lib ->
                                    BasicComponent(
                                        title = lib.name,
                                        summary = lib.license,
                                        endActions = { AboutEndText(versions[lib.versionKey] ?: "-") },
                                        onClick = { open(lib.url) },
                                    )
                                }
                            }
                        }
                        item(key = "texts") {
                            Card(modifier = cardModifier) {
                                ArrowPreference(
                                    title = stringResource(Res.string.about_full_texts),
                                    summary = "THIRD-PARTY-LICENSES.md",
                                    onClick = { open(THIRD_PARTY_FILE_URL) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
