package com.rosenii.player.ui.pages

import androidx.compose.foundation.Image
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.player.ProSettings
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val DONATE_COUNTDOWN_SECONDS = 15
internal val GoldStart = Color(0xFFF4DFA9)
internal val GoldEnd = Color(0xFFE6B889)
internal val GoldText = Color(0xFF6B4A1E)

/**
 * Settings → Advanced → M Pro. While not unlocked every feature is greyed out and the gold banner opens a
 * bottom sheet with the WeChat reward code; "I donated in good faith" in that sheet unlocks the features.
 */
@Composable
fun ProScreen(
    settings: ProSettings,
    onChange: (ProSettings) -> Unit,
    onBack: () -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    var showDonate by remember { mutableStateOf(false) }
    val cardModifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)
    val unlocked = settings.unlocked

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.pro_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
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
                        item(key = "banner") {
                            ProBanner(
                                unlocked = unlocked,
                                onClick = { if (!unlocked) showDonate = true },
                                modifier = cardModifier,
                            )
                        }
                        if (unlocked) {
                            item(key = "master") {
                                Card(modifier = cardModifier) {
                                    SwitchPreference(
                                        title = stringResource(R.string.pro_enable_switch),
                                        checked = true,
                                        onCheckedChange = { if (!it) onChange(settings.copy(unlocked = false)) },
                                    )
                                }
                            }
                        }
                        item(key = "features") {
                            Card(modifier = cardModifier.alpha(if (unlocked) 1f else 0.4f)) {
                                proFeatureList().forEach { (title, summary) ->
                                    BasicComponent(title = stringResource(title), summary = stringResource(summary))
                                }
                            }
                        }
                    }
                }
            }
        }

        // The glass sheet renders into ShellHost's popup host, so it has to sit inside it.
        DonateSheet(
            show = showDonate,
            backdrop = backdrop,
            onDismiss = { showDonate = false },
            onConfirm = {
                onChange(settings.copy(unlocked = true))
                showDonate = false
            },
        )
    }
}

@Composable
private fun ProBanner(unlocked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(GoldStart, GoldEnd)))
            .clickable(enabled = !unlocked, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = stringResource(if (unlocked) R.string.pro_banner_unlocked else R.string.pro_banner_locked),
            color = GoldText,
            fontSize = MiuixTheme.textStyles.title3.fontSize,
        )
        Text(
            text = stringResource(if (unlocked) R.string.pro_banner_unlocked_summary else R.string.pro_banner_locked_summary),
            color = GoldText.copy(alpha = 0.7f),
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
    }
}

@Composable
private fun DonateSheet(
    show: Boolean,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    // The confirm button stays disabled for 15 seconds each time the sheet opens.
    var remaining by remember { mutableIntStateOf(DONATE_COUNTDOWN_SECONDS) }
    LaunchedEffect(show) {
        if (show) {
            remaining = DONATE_COUNTDOWN_SECONDS
            while (remaining > 0) {
                delay(1000)
                remaining--
            }
        }
    }
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.pro_donate_title),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.wechat_reward_qr),
                contentDescription = stringResource(R.string.pro_donate_qr),
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(240.dp).clip(RoundedCornerShape(16.dp)),
            )
            Text(
                text = stringResource(R.string.pro_donate_hint),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
            )
            TextButton(
                text = if (remaining > 0) {
                    stringResource(R.string.pro_donate_confirm_countdown, remaining)
                } else {
                    stringResource(R.string.pro_donate_confirm)
                },
                onClick = { if (remaining == 0) onConfirm() },
                enabled = remaining == 0,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The features that need M Pro: title and summary string resources. */
private fun proFeatureList(): List<Pair<Int, Int>> = listOf(
    R.string.player_audio_only to R.string.pro_feature_listen_summary,
    R.string.settings_music_lyrics_blur to R.string.pro_feature_blur_summary,
    R.string.subtitle_style to R.string.pro_feature_subtitle_summary,
    R.string.network_tab_subscriptions to R.string.pro_feature_subscriptions_summary,
    R.string.pro_feature_home_title to R.string.pro_feature_home_summary,
    R.string.private_title to R.string.pro_feature_private_summary,
    R.string.music_cast to R.string.pro_feature_music_cast_summary,
    R.string.audio_usb to R.string.pro_feature_usb_summary,
)
