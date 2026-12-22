package com.rosenii.player.ui.pages

import androidx.compose.runtime.Composable
import com.rosenii.player.player.ProSettings

@Composable
fun ProScreen(settings: ProSettings, onChange: (ProSettings) -> Unit, onBack: () -> Unit) {
    com.rosenii.player.ui.pages.SharedProScreen(
        unlocked = settings.unlocked,
        onUnlockedChange = { onChange(settings.copy(unlocked = it)) },
        onBack = onBack,
    )
}
