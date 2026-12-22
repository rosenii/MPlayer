package com.rosenii.player

import androidx.compose.runtime.Composable
import com.rosenii.player.ui.pages.SharedProScreen

@Composable
fun IosProScreen(settings: IosMiscSettings, onChange: (IosMiscSettings) -> Unit, onBack: () -> Unit) {
    SharedProScreen(unlocked = settings.proUnlocked,
        onUnlockedChange = { onChange(settings.copy(proUnlocked = it)) }, onBack = onBack)
}
