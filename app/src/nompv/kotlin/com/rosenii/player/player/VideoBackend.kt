package com.rosenii.player.player

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.common.C
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW

/** Default build: Media3 plays everything. The -Pmpv build swaps in src/mpv. */
object VideoBackend {
    const val musicOnMpv = false

    val mpvActive: Boolean = false

    fun liftSubtitles(fraction: Float) = Unit

    /** Media3 runs the effects in its own audio processor. */
    fun setAudioEffects(params: DspParams, replayGain: Boolean) = Unit

    const val audioEffectsSupported = true
    const val usbExclusiveSupported = true

    /** Media3 applies these to its own player. */
    fun setAudioOutput(sampleRate: Int, outputDevice: Int, audioFocus: Boolean) = Unit

    fun wrap(
        context: Context,
        base: PlayerEngine,
        isVideo: () -> Boolean,
        musicNeedsMedia3: (PlayerMedia) -> Boolean,
    ): PlayerEngine = base

    @Composable
    fun Surface(modifier: Modifier, texture: Boolean) {
        val player = AndroidPlayback.player ?: return
        PlayerSurface(
            player = player,
            modifier = modifier,
            surfaceType = if (texture) SURFACE_TYPE_TEXTURE_VIEW else SURFACE_TYPE_SURFACE_VIEW,
        )
    }

    /** "Listen only": stop decoding the picture. */
    fun setVideoDisabled(disabled: Boolean) {
        val player = AndroidPlayback.player ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
            .build()
    }
}
