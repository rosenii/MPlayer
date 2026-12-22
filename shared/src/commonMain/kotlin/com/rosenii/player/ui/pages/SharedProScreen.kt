package com.rosenii.player.ui.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.computedStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.ui.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val DONATE_COUNTDOWN_SECONDS = 15

/** Android's complete M Pro screen; both platforms provide only the unlock persistence callback. */
@Composable
fun SharedProScreen(unlocked: Boolean, onUnlockedChange: (Boolean) -> Unit, onBack: () -> Unit) {
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scroll = MiuixScrollBehavior()
    val scrolled by remember(listState, scroll) { computedStateOf { listState.canScrollBackward || scroll.state.overscrollOffset < -1f } }
    var showDonate by remember { mutableStateOf(false) }
    val features = listOf(
        Res.string.player_audio_only to Res.string.pro_feature_listen_summary,
        Res.string.settings_music_lyrics_blur to Res.string.pro_feature_blur_summary,
        Res.string.subtitle_style to Res.string.pro_feature_subtitle_summary,
        Res.string.network_tab_subscriptions to Res.string.pro_feature_subscriptions_summary,
        Res.string.pro_feature_home_title to Res.string.pro_feature_home_summary,
        Res.string.private_title to Res.string.pro_feature_private_summary,
        Res.string.music_cast to Res.string.pro_feature_music_cast_summary,
        Res.string.audio_usb to Res.string.pro_feature_usb_summary,
    )
    val goldStart = Color(0xFFF4DFA9)
    val goldEnd = Color(0xFFE6B889)
    val goldText = Color(0xFF6B4A1E)
    ShellHost(Modifier.fillMaxSize()) {
        Scaffold(modifier = Modifier.fillMaxSize(), topBar = {
            SharedTopBar(title = stringResource(Res.string.pro_title), isContentScrolled = scrolled,
                backdrop = backdrop, scrollBehavior = scroll, progressiveBlur = isRuntimeShaderSupported(),
                style = AppGlass.style(MiuixTheme.colorScheme.background.luminance() < 0.5f),
                navigationIcon = { GlassIconButton(onClick = onBack) {
                    Icon(MiuixIcons.Symbol.Back.toImageVector(), stringResource(Res.string.player_back), tint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
                } }, material = AppGlass.buttonMaterial(), stroke = AppGlass.buttonStroke(),
                buttonShadow = AppGlass.buttonShadow(), buttonShape = AppGlass.buttonShape())
        }) { padding ->
            PageList(listState, scroll, padding) {
                val card = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)
                item("banner") { Column(card.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Brush.horizontalGradient(listOf(goldStart, goldEnd)))
                    .clickable(enabled = !unlocked) { showDonate = true }.padding(horizontal = 24.dp, vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(if (unlocked) Res.string.pro_banner_unlocked else Res.string.pro_banner_locked), color = goldText, fontSize = MiuixTheme.textStyles.title3.fontSize)
                    Text(stringResource(if (unlocked) Res.string.pro_banner_unlocked_summary else Res.string.pro_banner_locked_summary), color = goldText.copy(alpha = .7f), fontSize = MiuixTheme.textStyles.body2.fontSize)
                } }
                if (unlocked) item("master") { Card(card) {
                    SwitchPreference(title = stringResource(Res.string.pro_enable_switch), checked = true, onCheckedChange = { if (!it) onUnlockedChange(false) })
                } }
                item("features") { Card(card.alpha(if (unlocked) 1f else .4f)) {
                    features.forEach { (title, summary) -> BasicComponent(title = stringResource(title), summary = stringResource(summary)) }
                } }
            }
        }
        SharedProDonate(showDonate, backdrop, { showDonate = false }, { showDonate = false; onUnlockedChange(true) })
    }
}

@Composable
private fun SharedProDonate(show: Boolean, backdrop: top.yukonga.miuix.kmp.blur.Backdrop,
                            dismiss: () -> Unit, confirm: () -> Unit) {
    var remaining by remember(show) { mutableIntStateOf(DONATE_COUNTDOWN_SECONDS) }
    LaunchedEffect(show) { if (show) while (remaining > 0) { delay(1000); remaining-- } }
    GlassBottomSheet(material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(), show = show,
        onDismissRequest = dismiss, backdrop = backdrop, title = stringResource(Res.string.pro_donate_title)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Image(painterResource(Res.drawable.wechat_reward_qr), stringResource(Res.string.pro_donate_qr), contentScale = ContentScale.Fit, modifier = Modifier.size(240.dp).clip(RoundedCornerShape(16.dp)))
            Text(stringResource(Res.string.pro_donate_hint), color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = MiuixTheme.textStyles.body2.fontSize)
            TextButton(text = if (remaining > 0) stringResource(Res.string.pro_donate_confirm_countdown, remaining) else stringResource(Res.string.pro_donate_confirm),
                onClick = confirm, enabled = remaining == 0, colors = ButtonDefaults.textButtonColorsPrimary(), modifier = Modifier.fillMaxWidth())
        }
    }
}
