package com.rosenii.player.player

import com.rosenii.player.KeyValueStore
import com.rosenii.player.SettingsKeys

/**
 * Skip intro / outro configuration (Settings > Playback). The on/off switch lives in the player's more menu;
 * this is how much to skip when it is on.
 *
 * [introSeconds] / [outroSeconds]: the fixed stretch skipped at the start / end of long videos (0 = none).
 * [preferSource]: when the network source marks the intro and credits itself (Emby chapter markers), use those
 * instead and fall back to the fixed durations only for videos without markers.
 */
data class SkipSettings(
    val introSeconds: Int = DEFAULT_SECONDS,
    val outroSeconds: Int = DEFAULT_SECONDS,
    val preferSource: Boolean = true,
) {
    fun save(prefs: KeyValueStore) {
        prefs.edit()
            .putInt(K_INTRO, introSeconds)
            .putInt(K_OUTRO, outroSeconds)
            .putBoolean(K_PREFER_SOURCE, preferSource)
            .apply()
    }

    companion object {
        const val DEFAULT_SECONDS = 90
        const val MAX_SECONDS = 300

        /** The fixed durations leave shorter videos (clips, music videos) alone. */
        const val MIN_DURATION_MS = 10 * 60_000L

        private const val K_INTRO = SettingsKeys.SKIP_INTRO
        private const val K_OUTRO = SettingsKeys.SKIP_OUTRO
        const val K_PREFER_SOURCE = "skip_prefer_source"

        fun read(prefs: KeyValueStore) = SkipSettings(
            introSeconds = prefs.getInt(K_INTRO, DEFAULT_SECONDS).coerceIn(0, MAX_SECONDS),
            outroSeconds = prefs.getInt(K_OUTRO, DEFAULT_SECONDS).coerceIn(0, MAX_SECONDS),
            preferSource = prefs.getBoolean(K_PREFER_SOURCE, true),
        )
    }
}

/** The "Skip intro & outro" switch of the video player's more menu; off until the user turns it on. */
const val PREF_SKIP_INTRO_OUTRO = "skip_intro_outro"

/** Shared preference key of the channel mode ([ChannelMode]); the player and Settings > Playback both use it. */
const val PREF_CHANNEL_MODE = "audio_channel_mode"

/**
 * Settings → Video playback → Default aspect ratio: 0 original, 1 stretch to fill, 2 crop to fill. It applies to wide
 * videos only in landscape (fullscreen) and to portrait videos only in portrait; the player menu overrides it per video.
 */
const val PREF_ASPECT_MODE = "default_aspect_mode"

/** Settings → Video playback → Auto picture-in-picture: the player enters PiP by itself when the app goes to the background. */
const val PREF_AUTO_PIP = "auto_pip"
