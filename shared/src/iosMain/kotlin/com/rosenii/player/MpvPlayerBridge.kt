package com.rosenii.player

import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.VideoColor
import com.rosenii.player.player.audioTweakOptions
import com.rosenii.player.player.mpvOptions
import com.rosenii.player.player.mpvShader

/**
 * The shared player settings translated to mpv properties, for the Swift engine. The mappings live in commonMain
 * (MpvOptions.kt) so Android and iOS use the same meaning for every value.
 */
object MpvPlayerBridge {
    fun audioTweak(channelMode: Int, delayMs: Long): Map<String, String> =
        audioTweakOptions(channelMode, delayMs)

    fun subtitleStyle(style: SubtitleStyle, lift: Float): Map<String, String> =
        style.mpvOptions(lift)

    fun videoShader(color: VideoColor): String? = color.mpvShader()
}
