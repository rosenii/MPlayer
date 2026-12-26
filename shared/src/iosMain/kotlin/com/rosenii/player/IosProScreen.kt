package com.rosenii.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.network_tab_subscriptions
import com.rosenii.player.resources.player_audio_only
import com.rosenii.player.resources.pro_donate_qr
import com.rosenii.player.resources.pro_feature_home_summary
import com.rosenii.player.resources.pro_feature_home_title
import com.rosenii.player.resources.pro_feature_listen_summary
import com.rosenii.player.resources.pro_feature_blur_summary
import com.rosenii.player.resources.pro_feature_music_cast_summary
import com.rosenii.player.resources.pro_feature_subtitle_summary
import com.rosenii.player.resources.pro_feature_subscriptions_summary
import com.rosenii.player.resources.private_title
import com.rosenii.player.resources.pro_feature_private_summary
import com.rosenii.player.resources.music_cast
import com.rosenii.player.resources.settings_music_lyrics_blur
import com.rosenii.player.resources.subtitle_style
import com.rosenii.player.resources.wechat_reward_qr
import com.rosenii.player.ui.pages.ProPage
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** M Pro on iOS: the shared [ProPage] with the iOS feature list. */
@Composable
fun IosProScreen(
    settings: IosMiscSettings,
    onChange: (IosMiscSettings) -> Unit,
    onBack: () -> Unit,
) {
    val features = listOf(
        stringResource(Res.string.player_audio_only) to stringResource(Res.string.pro_feature_listen_summary),
        stringResource(Res.string.settings_music_lyrics_blur) to stringResource(Res.string.pro_feature_blur_summary),
        stringResource(Res.string.subtitle_style) to stringResource(Res.string.pro_feature_subtitle_summary),
        stringResource(Res.string.network_tab_subscriptions) to stringResource(Res.string.pro_feature_subscriptions_summary),
        stringResource(Res.string.pro_feature_home_title) to stringResource(Res.string.pro_feature_home_summary),
        stringResource(Res.string.private_title) to stringResource(Res.string.pro_feature_private_summary),
        stringResource(Res.string.music_cast) to stringResource(Res.string.pro_feature_music_cast_summary),
    )
    ProPage(
        unlocked = settings.proUnlocked,
        features = features,
        onUnlockedChange = { onChange(settings.copy(proUnlocked = it)) },
        onBack = onBack,
    ) {
        Image(
            painter = painterResource(Res.drawable.wechat_reward_qr),
            contentDescription = stringResource(Res.string.pro_donate_qr),
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(240.dp).clip(RoundedCornerShape(16.dp)),
        )
    }
}
