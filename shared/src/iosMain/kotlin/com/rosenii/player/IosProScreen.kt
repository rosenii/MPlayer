package com.rosenii.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.network_tab_subscriptions
import com.rosenii.player.resources.player_audio_only
import com.rosenii.player.resources.pro_donate_qr
import com.rosenii.player.resources.pro_feature_home_summary
import com.rosenii.player.resources.pro_feature_home_title
import com.rosenii.player.resources.pro_feature_listen_summary
import com.rosenii.player.resources.pro_feature_subscriptions_summary
import com.rosenii.player.resources.private_title
import com.rosenii.player.resources.pro_feature_private_summary
import com.rosenii.player.ui.pages.ProPage
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** M Pro on iOS: the shared [ProPage] with the iOS feature list. */
@Composable
fun IosProScreen(
    settings: IosMiscSettings,
    onChange: (IosMiscSettings) -> Unit,
    onBack: () -> Unit,
) {
    val features = listOf(
        stringResource(Res.string.player_audio_only) to stringResource(Res.string.pro_feature_listen_summary),
        stringResource(Res.string.network_tab_subscriptions) to stringResource(Res.string.pro_feature_subscriptions_summary),
        stringResource(Res.string.pro_feature_home_title) to stringResource(Res.string.pro_feature_home_summary),
        stringResource(Res.string.private_title) to stringResource(Res.string.pro_feature_private_summary),
    )
    ProPage(
        unlocked = settings.proUnlocked,
        features = features,
        onUnlockedChange = { onChange(settings.copy(proUnlocked = it)) },
        onBack = onBack,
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
    }
}
