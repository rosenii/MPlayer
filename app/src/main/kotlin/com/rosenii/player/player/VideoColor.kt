package com.rosenii.player.player

import android.content.SharedPreferences

/**
 * Colour equalizer for video. Every channel is in -1..1 with 0 meaning "unchanged"; the playback service
 * turns the values into Media3 video effects (see PlaybackService.applyVideoColor).
 */
data class VideoColor(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val red: Float = 0f,
    val green: Float = 0f,
    val blue: Float = 0f,
) {
    val isNeutral: Boolean
        get() = brightness == 0f && contrast == 0f && saturation == 0f && red == 0f && green == 0f && blue == 0f

    fun save(prefs: SharedPreferences) {
        prefs.edit()
            .putFloat(K_BRIGHTNESS, brightness)
            .putFloat(K_CONTRAST, contrast)
            .putFloat(K_SATURATION, saturation)
            .putFloat(K_RED, red)
            .putFloat(K_GREEN, green)
            .putFloat(K_BLUE, blue)
            .apply()
    }

    companion object {
        private const val K_BRIGHTNESS = "video_color_brightness"
        private const val K_CONTRAST = "video_color_contrast"
        private const val K_SATURATION = "video_color_saturation"
        private const val K_RED = "video_color_red"
        private const val K_GREEN = "video_color_green"
        private const val K_BLUE = "video_color_blue"

        fun read(prefs: SharedPreferences) = VideoColor(
            brightness = prefs.getFloat(K_BRIGHTNESS, 0f),
            contrast = prefs.getFloat(K_CONTRAST, 0f),
            saturation = prefs.getFloat(K_SATURATION, 0f),
            red = prefs.getFloat(K_RED, 0f),
            green = prefs.getFloat(K_GREEN, 0f),
            blue = prefs.getFloat(K_BLUE, 0f),
        )
    }
}
