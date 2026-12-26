package com.rosenii.player.player

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Default build: Media3 plays everything. The -Pmpv build swaps in src/mpv. */
object VideoBackend {
    const val musicOnMpv = false

    val mpvActive: Boolean = false

    fun liftSubtitles(fraction: Float) = Unit

    fun wrap(
        context: Context,
        base: PlayerEngine,
        isVideo: () -> Boolean,
        musicNeedsMedia3: (PlayerMedia) -> Boolean,
    ): PlayerEngine = base

    @Composable
    fun Surface(modifier: Modifier) = Unit
}
