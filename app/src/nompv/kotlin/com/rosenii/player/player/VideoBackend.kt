package com.rosenii.player.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW

/** Default build: Media3 plays everything. The -Pmpv build swaps in src/mpv. */
object VideoBackend {
    const val musicOnMpv = false

    /**
     * The Media3 player the service built around the controller (the one the MediaSession uses), for the video surface
     * and track selection. Null while the service is not running.
     */
    var player: Player? by mutableStateOf(null)
        internal set

    val mpvActive: Boolean = false

    fun liftSubtitles(fraction: Float) = Unit

    const val audioEffectsSupported = true
    const val usbExclusiveSupported = true
    const val systemEqualizerSupported = true

    @Composable
    fun Surface(modifier: Modifier, texture: Boolean) {
        val player = player ?: return
        PlayerSurface(
            player = player,
            modifier = modifier,
            surfaceType = if (texture) SURFACE_TYPE_TEXTURE_VIEW else SURFACE_TYPE_SURFACE_VIEW,
        )
    }

    /** "Listen only": stop decoding the picture. */
    fun setVideoDisabled(disabled: Boolean) {
        val player = player ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
            .build()
    }
}
