package com.rosenii.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.action_confirm
import com.rosenii.player.resources.audio_usb
import com.rosenii.player.resources.music_cast
import com.rosenii.player.resources.network_tab_subscriptions
import com.rosenii.player.resources.player_audio_only
import com.rosenii.player.resources.player_back
import com.rosenii.player.resources.private_title
import com.rosenii.player.resources.pro_banner_locked
import com.rosenii.player.resources.pro_banner_locked_summary
import com.rosenii.player.resources.pro_banner_unlocked
import com.rosenii.player.resources.pro_banner_unlocked_summary
import com.rosenii.player.resources.pro_donate_confirm
import com.rosenii.player.resources.pro_donate_confirm_countdown
import com.rosenii.player.resources.pro_donate_hint
import com.rosenii.player.resources.pro_donate_qr
import com.rosenii.player.resources.pro_donate_title
import com.rosenii.player.resources.pro_enable_switch
import com.rosenii.player.resources.pro_feature_blur_summary
import com.rosenii.player.resources.pro_feature_home_summary
import com.rosenii.player.resources.pro_feature_home_title
import com.rosenii.player.resources.pro_feature_listen_summary
import com.rosenii.player.resources.pro_feature_music_cast_summary
import com.rosenii.player.resources.pro_feature_private_summary
import com.rosenii.player.resources.pro_feature_subscriptions_summary
import com.rosenii.player.resources.pro_feature_subtitle_summary
import com.rosenii.player.resources.pro_feature_usb_summary
import com.rosenii.player.resources.pro_title
import com.rosenii.player.resources.settings_music_lyrics_blur
import com.rosenii.player.resources.subtitle_style
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.pages.SettingsGoldEnd
import com.rosenii.player.ui.pages.SettingsGoldStart
import com.rosenii.player.ui.pages.SettingsGoldText
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val IOS_DONATE_COUNTDOWN_SECONDS = 15

/** M Pro on iOS: the same banner, feature list and 15 s "I donated" flow as Android's ProScreen. */
@Composable
fun IosProScreen(
    settings: IosMiscSettings,
    onChange: (IosMiscSettings) -> Unit,
    onBack: () -> Unit,
) {
    var showDonate by remember { mutableStateOf(false) }
    val unlocked = settings.proUnlocked
    val features = listOf(
        stringResource(Res.string.player_audio_only) to stringResource(Res.string.pro_feature_listen_summary),
        stringResource(Res.string.settings_music_lyrics_blur) to stringResource(Res.string.pro_feature_blur_summary),
        stringResource(Res.string.subtitle_style) to stringResource(Res.string.pro_feature_subtitle_summary),
        stringResource(Res.string.network_tab_subscriptions) to stringResource(Res.string.pro_feature_subscriptions_summary),
        stringResource(Res.string.pro_feature_home_title) to stringResource(Res.string.pro_feature_home_summary),
        stringResource(Res.string.private_title) to stringResource(Res.string.pro_feature_private_summary),
        stringResource(Res.string.music_cast) to stringResource(Res.string.pro_feature_music_cast_summary),
        stringResource(Res.string.audio_usb) to stringResource(Res.string.pro_feature_usb_summary),
    )
    IosSubPage(title = stringResource(Res.string.pro_title), onBack = onBack) { padding, backdrop, listState, scrollBehavior ->
        PageList(listState, scrollBehavior, padding) {
            item(key = "banner") {
                Column(
                    modifier = Modifier
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.horizontalGradient(listOf(SettingsGoldStart, SettingsGoldEnd)))
                        .clickable(enabled = !unlocked) { showDonate = true }
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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
            if (unlocked) {
                item(key = "master") {
                    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                        SwitchPreference(
                            title = stringResource(Res.string.pro_enable_switch),
                            checked = true,
                            onCheckedChange = { if (!it) onChange(settings.copy(proUnlocked = false)) },
                        )
                    }
                }
            }
            item(key = "features") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    features.forEach { (title, summary) ->
                        BasicComponent(title = title, summary = summary)
                    }
                }
            }
        }
        IosDonateSheet(
            show = showDonate,
            backdrop = backdrop,
            onDismiss = { showDonate = false },
            onConfirm = {
                onChange(settings.copy(proUnlocked = true))
                showDonate = false
            },
        )
    }
}

@Composable
private fun IosDonateSheet(show: Boolean, backdrop: top.yukonga.miuix.kmp.blur.Backdrop, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var remaining by remember { mutableIntStateOf(IOS_DONATE_COUNTDOWN_SECONDS) }
    LaunchedEffect(show) {
        if (show) {
            remaining = IOS_DONATE_COUNTDOWN_SECONDS
            while (remaining > 0) {
                delay(1000)
                remaining--
            }
        }
    }
    GlassBottomSheet(
        material = com.rosenii.player.ui.AppGlass.sheetMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.pro_donate_title),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(16.dp)).background(MiuixTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.pro_donate_qr) + "\n(Android build / project page)",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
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
                modifier = Modifier.fillMaxWidth(),
                colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}
