package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.action_cancel
import com.rosenii.player.resources.player_back
import com.rosenii.player.resources.pro_banner_locked
import com.rosenii.player.resources.pro_banner_locked_summary
import com.rosenii.player.resources.pro_banner_unlocked
import com.rosenii.player.resources.pro_banner_unlocked_summary
import com.rosenii.player.resources.pro_donate_already
import com.rosenii.player.resources.pro_donate_already_confirm
import com.rosenii.player.resources.pro_donate_already_summary
import com.rosenii.player.resources.pro_donate_confirm
import com.rosenii.player.resources.pro_donate_confirm_countdown
import com.rosenii.player.resources.pro_donate_hint
import com.rosenii.player.resources.pro_donate_title
import com.rosenii.player.resources.pro_enable_switch
import com.rosenii.player.resources.pro_title
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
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
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val DONATE_COUNTDOWN_SECONDS = 15

/**
 * Settings → Advanced → M Pro. While not unlocked every feature is greyed out and the gold banner opens a
 * bottom sheet with the WeChat reward code; "I donated in good faith" in that sheet unlocks the features.
 * Someone who donated before can unlock at once from the sheet's Info button.
 */
@Composable
fun ProPage(
    unlocked: Boolean,
    features: List<Pair<String, String>>,
    onUnlockedChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    qrCode: @Composable () -> Unit,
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
    var showDonatedBefore by remember { mutableStateOf(false) }
    val cardModifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(Res.string.pro_title),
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
                                        title = stringResource(Res.string.pro_enable_switch),
                                        checked = true,
                                        onCheckedChange = { if (!it) onUnlockedChange(false) },
                                    )
                                }
                            }
                        }
                        item(key = "features") {
                            Card(modifier = cardModifier.alpha(if (unlocked) 1f else 0.4f)) {
                                features.forEach { (title, summary) ->
                                    BasicComponent(title = title, summary = summary)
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
            qrCode = qrCode,
            onDismiss = { showDonate = false },
            onDonatedBefore = { showDonatedBefore = true },
            onConfirm = {
                onUnlockedChange(true)
                showDonate = false
            },
        )

        // After the sheet, so it opens on top of it. No countdown: this is for an earlier donation.
        GlassDialog(
            material = AppGlass.dialogMaterial(),
            stroke = AppGlass.dialogStroke(),
            show = showDonatedBefore,
            onDismissRequest = { showDonatedBefore = false },
            backdrop = backdrop,
            title = stringResource(Res.string.pro_donate_already),
            summary = stringResource(Res.string.pro_donate_already_summary),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { showDonatedBefore = false }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        showDonatedBefore = false
                        showDonate = false
                        onUnlockedChange(true)
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                ) {
                    Text(text = stringResource(Res.string.pro_donate_already_confirm), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

@Composable
private fun ProBanner(unlocked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(SettingsGoldStart, SettingsGoldEnd)))
            .clickable(enabled = !unlocked, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = stringResource(if (unlocked) Res.string.pro_banner_unlocked else Res.string.pro_banner_locked),
            color = SettingsGoldText,
            fontSize = MiuixTheme.textStyles.title3.fontSize,
        )
        Text(
            text = stringResource(if (unlocked) Res.string.pro_banner_unlocked_summary else Res.string.pro_banner_locked_summary),
            color = SettingsGoldText.copy(alpha = 0.7f),
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
    }
}

@Composable
private fun DonateSheet(
    show: Boolean,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop,
    qrCode: @Composable () -> Unit,
    onDismiss: () -> Unit,
    onDonatedBefore: () -> Unit,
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
        title = stringResource(Res.string.pro_donate_title),
        endAction = {
            GlassIconButton(onClick = onDonatedBefore) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Info.toImageVector(),
                    contentDescription = stringResource(Res.string.pro_donate_already),
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            qrCode()
            Text(
                text = stringResource(Res.string.pro_donate_hint),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                textAlign = TextAlign.Center,
            )
            TextButton(
                text = if (remaining > 0) {
                    stringResource(Res.string.pro_donate_confirm_countdown, remaining)
                } else {
                    stringResource(Res.string.pro_donate_confirm)
                },
                onClick = { if (remaining == 0) onConfirm() },
                enabled = remaining == 0,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
