package com.rosenii.player.player

import android.content.SharedPreferences

/**
 * State of "M Pro": whether the user ticked "I donated in good faith" and the on/off state of each Pro feature.
 * Stored in the shared "settings" prefs. This is an honour system (no server check), like the donate flow itself.
 */
data class ProSettings(
    val unlocked: Boolean = false,
    val enabledFeatures: Set<String> = emptySet(),
) {
    fun isEnabled(feature: ProFeature): Boolean = unlocked && feature.key in enabledFeatures

    fun withFeature(feature: ProFeature, on: Boolean): ProSettings =
        copy(enabledFeatures = if (on) enabledFeatures + feature.key else enabledFeatures - feature.key)

    companion object {
        private const val KEY_UNLOCKED = "pro_unlocked"
        private const val KEY_FEATURES = "pro_features"

        fun read(prefs: SharedPreferences) = ProSettings(
            unlocked = prefs.getBoolean(KEY_UNLOCKED, false),
            enabledFeatures = prefs.getStringSet(KEY_FEATURES, emptySet()).orEmpty().toSet(),
        )

        fun write(prefs: SharedPreferences, value: ProSettings) {
            prefs.edit()
                .putBoolean(KEY_UNLOCKED, value.unlocked)
                .putStringSet(KEY_FEATURES, value.enabledFeatures)
                .apply()
        }
    }
}

/**
 * The features listed on the M Pro page. Add an entry here (plus its two strings) and read
 * `proSettings.isEnabled(ProFeature.X)` where the feature is implemented.
 */
enum class ProFeature(val key: String) {
    Equalizer("equalizer"),
    StatusBarLyrics("status_bar_lyrics"),
    PremiumMaterial("premium_material"),
}
