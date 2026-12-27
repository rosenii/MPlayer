package com.rosenii.player.player

import com.rosenii.player.KeyValueStore

/**
 * How the player draws subtitles. Saved in the "settings" prefs and read again every time a video opens.
 *
 * [sizeDelta] is in -1..1 (0 = the default size, drawn as 0.5x..1.5x). [position] is in 0..1 and is the distance
 * of the subtitles from the bottom edge, as a fraction of half the screen height.
 */
data class SubtitleStyle(
    val primaryOn: Boolean = true,
    val secondaryOn: Boolean = false,
    val forceOverride: Boolean = false,
    val textColor: Int = DEFAULT_TEXT_COLOR,
    val borderColor: Int = DEFAULT_BORDER_COLOR,
    val borderWidth: Float = 0f,
    val sizeDelta: Float = 0f,
    val position: Float = DEFAULT_POSITION,
    val secondaryTextColor: Int = DEFAULT_TEXT_COLOR,
    val secondaryBorderColor: Int = DEFAULT_BORDER_COLOR,
    val secondaryBorderWidth: Float = 0f,
    val secondarySizeDelta: Float = DEFAULT_SECONDARY_SIZE,
    val secondaryPosition: Float = DEFAULT_SECONDARY_POSITION,
) {
    /** -1..1 draws 0.5x..1.5x as before; beyond that up to 3.5x, and down to 0.1x at -5. */
    val sizeScale: Float get() {
        val d = sizeDelta.coerceIn(-5f, 5f)
        return if (d >= -1f) 1f + d * 0.5f else 0.5f + (d + 1f) * 0.1f
    }

    /** The secondary track's look, in the primary fields. */
    fun secondaryView() = copy(
        textColor = secondaryTextColor,
        borderColor = secondaryBorderColor,
        borderWidth = secondaryBorderWidth,
        sizeDelta = secondarySizeDelta,
        position = secondaryPosition,
    )

    /** Takes an edited [secondaryView] back. */
    fun withSecondary(view: SubtitleStyle) = copy(
        forceOverride = view.forceOverride,
        secondaryTextColor = view.textColor,
        secondaryBorderColor = view.borderColor,
        secondaryBorderWidth = view.borderWidth,
        secondarySizeDelta = view.sizeDelta,
        secondaryPosition = view.position,
    )

    fun save(prefs: KeyValueStore) {
        prefs.edit()
            .putBoolean(K_PRIMARY_ON, primaryOn)
            .putBoolean(K_SECONDARY_ON, secondaryOn)
            .putBoolean(K_FORCE, forceOverride)
            .putInt(K_TEXT_COLOR, textColor)
            .putInt(K_BORDER_COLOR, borderColor)
            .putFloat(K_BORDER_WIDTH, borderWidth)
            .putFloat(K_SIZE, sizeDelta)
            .putFloat(K_POSITION, position)
            .putInt("${K_TEXT_COLOR}_2", secondaryTextColor)
            .putInt("${K_BORDER_COLOR}_2", secondaryBorderColor)
            .putFloat("${K_BORDER_WIDTH}_2", secondaryBorderWidth)
            .putFloat("${K_SIZE}_below", secondarySizeDelta)
            .putFloat("${K_POSITION}_below", secondaryPosition)
            .apply()
    }

    companion object {
        const val DEFAULT_TEXT_COLOR = 0xFFFFFFFF.toInt()
        const val DEFAULT_BORDER_COLOR = 0xFF000000.toInt()
        const val DEFAULT_POSITION = 0.1f
        /** 0.75x: two sizes below the primary. */
        const val DEFAULT_SECONDARY_SIZE = -0.5f
        /** Just under the primary. */
        const val DEFAULT_SECONDARY_POSITION = 0.04f

        /** The colours offered in the style dialog. */
        val Palette = listOf(
            0xFFFFFFFF.toInt(), 0xFFFFEB3B.toInt(), 0xFF4DD0E1.toInt(), 0xFF69F0AE.toInt(),
            0xFFFFA726.toInt(), 0xFFF48FB1.toInt(), 0xFFBDBDBD.toInt(), 0xFF000000.toInt(),
        )

        private const val K_PRIMARY_ON = "subtitle_primary_on"
        private const val K_SECONDARY_ON = "subtitle_secondary_on"
        private const val K_FORCE = "subtitle_force_override"
        private const val K_TEXT_COLOR = "subtitle_text_color"
        private const val K_BORDER_COLOR = "subtitle_border_color"
        private const val K_BORDER_WIDTH = "subtitle_border_width"
        private const val K_SIZE = "subtitle_size_delta"
        private const val K_POSITION = "subtitle_position"

        fun read(prefs: KeyValueStore) = SubtitleStyle(
            primaryOn = prefs.getBoolean(K_PRIMARY_ON, true),
            secondaryOn = prefs.getBoolean(K_SECONDARY_ON, false),
            forceOverride = prefs.getBoolean(K_FORCE, false),
            textColor = prefs.getInt(K_TEXT_COLOR, DEFAULT_TEXT_COLOR),
            borderColor = prefs.getInt(K_BORDER_COLOR, DEFAULT_BORDER_COLOR),
            borderWidth = prefs.getFloat(K_BORDER_WIDTH, 0f),
            sizeDelta = prefs.getFloat(K_SIZE, 0f),
            position = prefs.getFloat(K_POSITION, DEFAULT_POSITION),
            secondaryTextColor = prefs.getInt("${K_TEXT_COLOR}_2", DEFAULT_TEXT_COLOR),
            secondaryBorderColor = prefs.getInt("${K_BORDER_COLOR}_2", DEFAULT_BORDER_COLOR),
            secondaryBorderWidth = prefs.getFloat("${K_BORDER_WIDTH}_2", 0f),
            secondarySizeDelta = prefs.getFloat("${K_SIZE}_below", DEFAULT_SECONDARY_SIZE),
            secondaryPosition = prefs.getFloat("${K_POSITION}_below", DEFAULT_SECONDARY_POSITION),
        )
    }
}
