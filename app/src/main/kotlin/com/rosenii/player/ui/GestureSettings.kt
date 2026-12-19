package com.rosenii.player.ui

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable

/** What a tap / double-tap on a screen region does. */
enum class GestureAction {
    None,
    ToggleControls,
    PlayPause,
    SeekStep,
    Speed,
}

/** Sensitivity of swipe gestures. */
enum class Sensitivity { Low, Medium, High }

/** Speeds offered for long-press / double-tap speed-up. The player supports up to 4x. */
val GestureSpeeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f)

/** Speeds offered as the default playback speed of videos: 0.5x to 4x. */
val DefaultSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 3.5f, 4f)

val CenterTapActions = listOf(GestureAction.None, GestureAction.ToggleControls, GestureAction.PlayPause)
val SideTapActions = listOf(GestureAction.None, GestureAction.ToggleControls, GestureAction.PlayPause)
val CenterDoubleTapActions = listOf(GestureAction.None, GestureAction.ToggleControls, GestureAction.PlayPause)
val SideDoubleTapActions = listOf(
    GestureAction.None,
    GestureAction.ToggleControls,
    GestureAction.PlayPause,
    GestureAction.SeekStep,
    GestureAction.Speed,
)

/** Player gesture preferences, persisted in the shared "settings" SharedPreferences file. */
@Immutable
data class GestureSettings(
    val pinchZoom: Boolean = false,
    val twoFingerPan: Boolean = false,
    val twoFingerTapReset: Boolean = true,
    val horizontalSeek: Boolean = true,
    val horizontalSensitivity: Sensitivity = Sensitivity.Medium,
    val leftBrightness: Boolean = true,
    val rightVolume: Boolean = true,
    val centerSwitchMedia: Boolean = false,
    val verticalSensitivity: Sensitivity = Sensitivity.Medium,
    /** The speed every video starts at. */
    val defaultSpeed: Float = 1f,
    val leftSpeed: Float = 0.5f,
    val rightSpeed: Float = 3f,
    val tapCenter: GestureAction = GestureAction.ToggleControls,
    val tapSides: GestureAction = GestureAction.ToggleControls,
    val doubleTapCenter: GestureAction = GestureAction.PlayPause,
    val doubleTapSides: GestureAction = GestureAction.SeekStep,
    val hapticLongPress: Boolean = true,
    val hapticSwipeSeek: Boolean = true,
    val hapticSliderDrag: Boolean = true,
) {
    companion object {
        private const val P = "gesture_"

        private fun speed(prefs: SharedPreferences, key: String, default: Float, allowed: List<Float> = GestureSpeeds): Float {
            val v = prefs.getFloat(key, default)
            return allowed.firstOrNull { it == v } ?: default
        }

        private fun action(prefs: SharedPreferences, key: String, default: GestureAction, allowed: List<GestureAction>): GestureAction {
            val a = GestureAction.entries.getOrElse(prefs.getInt(key, default.ordinal)) { default }
            return if (a in allowed) a else default
        }

        private fun sens(prefs: SharedPreferences, key: String): Sensitivity =
            Sensitivity.entries.getOrElse(prefs.getInt(key, Sensitivity.Medium.ordinal)) { Sensitivity.Medium }

        fun read(prefs: SharedPreferences): GestureSettings {
            val d = GestureSettings()
            return GestureSettings(
                pinchZoom = prefs.getBoolean(P + "pinch_zoom", d.pinchZoom),
                twoFingerPan = prefs.getBoolean(P + "two_finger_pan", d.twoFingerPan),
                twoFingerTapReset = prefs.getBoolean(P + "two_finger_reset", d.twoFingerTapReset),
                horizontalSeek = prefs.getBoolean(P + "h_seek", d.horizontalSeek),
                horizontalSensitivity = sens(prefs, P + "h_sens"),
                leftBrightness = prefs.getBoolean(P + "left_brightness", d.leftBrightness),
                rightVolume = prefs.getBoolean(P + "right_volume", d.rightVolume),
                centerSwitchMedia = prefs.getBoolean(P + "center_switch", d.centerSwitchMedia),
                verticalSensitivity = sens(prefs, P + "v_sens"),
                defaultSpeed = speed(prefs, P + "default_speed", d.defaultSpeed, DefaultSpeeds),
                leftSpeed = speed(prefs, P + "left_speed", d.leftSpeed),
                rightSpeed = speed(prefs, P + "right_speed", d.rightSpeed),
                tapCenter = action(prefs, P + "tap_center", d.tapCenter, CenterTapActions),
                tapSides = action(prefs, P + "tap_sides", d.tapSides, SideTapActions),
                doubleTapCenter = action(prefs, P + "dtap_center", d.doubleTapCenter, CenterDoubleTapActions),
                doubleTapSides = action(prefs, P + "dtap_sides", d.doubleTapSides, SideDoubleTapActions),
                hapticLongPress = prefs.getBoolean(P + "haptic_long_press", d.hapticLongPress),
                hapticSwipeSeek = prefs.getBoolean(P + "haptic_swipe", d.hapticSwipeSeek),
                hapticSliderDrag = prefs.getBoolean(P + "haptic_slider", d.hapticSliderDrag),
            )
        }

        fun write(prefs: SharedPreferences, s: GestureSettings) {
            prefs.edit()
                .putBoolean(P + "pinch_zoom", s.pinchZoom)
                .putBoolean(P + "two_finger_pan", s.twoFingerPan)
                .putBoolean(P + "two_finger_reset", s.twoFingerTapReset)
                .putBoolean(P + "h_seek", s.horizontalSeek)
                .putInt(P + "h_sens", s.horizontalSensitivity.ordinal)
                .putBoolean(P + "left_brightness", s.leftBrightness)
                .putBoolean(P + "right_volume", s.rightVolume)
                .putBoolean(P + "center_switch", s.centerSwitchMedia)
                .putInt(P + "v_sens", s.verticalSensitivity.ordinal)
                .putFloat(P + "default_speed", s.defaultSpeed)
                .putFloat(P + "left_speed", s.leftSpeed)
                .putFloat(P + "right_speed", s.rightSpeed)
                .putInt(P + "tap_center", s.tapCenter.ordinal)
                .putInt(P + "tap_sides", s.tapSides.ordinal)
                .putInt(P + "dtap_center", s.doubleTapCenter.ordinal)
                .putInt(P + "dtap_sides", s.doubleTapSides.ordinal)
                .putBoolean(P + "haptic_long_press", s.hapticLongPress)
                .putBoolean(P + "haptic_swipe", s.hapticSwipeSeek)
                .putBoolean(P + "haptic_slider", s.hapticSliderDrag)
                .apply()
        }
    }
}
