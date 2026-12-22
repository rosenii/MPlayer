package com.rosenii.player.ui.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.player.ProSettings

/** Settings → Advanced → M Pro: the shared [ProPage] with Android's feature list and WeChat reward code. */
@Composable
fun ProScreen(
    settings: ProSettings,
    onChange: (ProSettings) -> Unit,
    onBack: () -> Unit,
) {
    ProPage(
        unlocked = settings.unlocked,
        features = proFeatureList().map { (title, summary) -> stringResource(title) to stringResource(summary) },
        onUnlockedChange = { onChange(settings.copy(unlocked = it)) },
        onBack = onBack,
    ) {
        Image(
            painter = painterResource(R.drawable.wechat_reward_qr),
            contentDescription = stringResource(R.string.pro_donate_qr),
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(240.dp).clip(RoundedCornerShape(16.dp)),
        )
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
