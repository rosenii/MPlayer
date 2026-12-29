package com.rosenii.player.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.*
import com.rosenii.player.ui.pages.ProPage
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** M Pro on Windows: the shared [ProPage], listing only what Windows has. */
@Composable
internal fun DesktopProPage(unlocked: Boolean, onUnlockedChange: (Boolean) -> Unit, onBack: () -> Unit) {
    val features = listOf(
        stringResource(Res.string.settings_music_lyrics_blur) to stringResource(Res.string.pro_feature_blur_summary),
        stringResource(Res.string.subtitle_style) to stringResource(Res.string.pro_feature_subtitle_summary),
        stringResource(Res.string.network_tab_subscriptions) to stringResource(Res.string.pro_feature_subscriptions_summary),
    )
    ProPage(unlocked = unlocked, features = features, onUnlockedChange = onUnlockedChange, onBack = onBack) {
        Image(
            painter = painterResource(Res.drawable.wechat_reward_qr),
            contentDescription = stringResource(Res.string.pro_donate_qr),
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(240.dp).clip(RoundedCornerShape(16.dp)),
        )
    }
}
