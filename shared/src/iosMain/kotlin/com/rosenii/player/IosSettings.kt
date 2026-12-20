package com.rosenii.player

import androidx.compose.runtime.Immutable

/** Playback options that are particular to the iOS build; layout and appearance live in [com.rosenii.player.ui.LayoutSettings]. */
@Immutable
data class IosPlaybackSettings(
    /** Continue a video or song from where it stopped last time. */
    val resumePlayback: Boolean = true,
    /** Keep the audio of a video playing when the app is sent to the background. */
    val backgroundPlayback: Boolean = true,
    /** Leave audio files shorter than 60 seconds out of the library (voice messages, ring tones). */
    val filterShortAudio: Boolean = false,
    /** Playback speed a player starts with. */
    val defaultSpeed: Float = 1f,
    /** 0 original, 1 fill, 2 crop. */
    val defaultAspect: Int = 0,
    /** Move on to the next item when one ends. */
    val autoPlayNext: Boolean = true,
    /** Start a single video from the beginning again at the end. */
    val loopVideo: Boolean = false,
    val keepScreenOn: Boolean = true,
    /** Seconds skipped by the intro/outro buttons of the video player; 0 hides the button. */
    val skipIntroSec: Int = 0,
    val skipOutroSec: Int = 0,
) {
    companion object {
        const val KEY_RESUME = "resume_playback"
        const val KEY_BACKGROUND = "background_playback"
        const val KEY_FILTER_SHORT = "filter_short_audio"
        const val KEY_SPEED = "ios_default_speed"
        const val KEY_ASPECT = "default_aspect_mode"
        const val KEY_AUTO_NEXT = "ios_auto_play_next"
        const val KEY_LOOP_VIDEO = "ios_loop_video"
        const val KEY_KEEP_SCREEN = "ios_keep_screen_on"
        const val KEY_SKIP_INTRO = "ios_skip_intro"
        const val KEY_SKIP_OUTRO = "ios_skip_outro"

        fun read(store: KeyValueStore): IosPlaybackSettings = IosPlaybackSettings(
            resumePlayback = store.getBoolean(KEY_RESUME, true),
            backgroundPlayback = store.getBoolean(KEY_BACKGROUND, true),
            filterShortAudio = store.getBoolean(KEY_FILTER_SHORT, false),
            defaultSpeed = store.getFloat(KEY_SPEED, 1f).coerceIn(0.25f, 3f),
            defaultAspect = store.getInt(KEY_ASPECT, 0).coerceIn(0, 2),
            autoPlayNext = store.getBoolean(KEY_AUTO_NEXT, true),
            loopVideo = store.getBoolean(KEY_LOOP_VIDEO, false),
            keepScreenOn = store.getBoolean(KEY_KEEP_SCREEN, true),
            skipIntroSec = store.getInt(KEY_SKIP_INTRO, 0).coerceIn(0, 300),
            skipOutroSec = store.getInt(KEY_SKIP_OUTRO, 0).coerceIn(0, 300),
        )

        fun write(store: KeyValueStore, settings: IosPlaybackSettings) {
            store.edit()
                .putBoolean(KEY_RESUME, settings.resumePlayback)
                .putBoolean(KEY_BACKGROUND, settings.backgroundPlayback)
                .putBoolean(KEY_FILTER_SHORT, settings.filterShortAudio)
                .putFloat(KEY_SPEED, settings.defaultSpeed)
                .putInt(KEY_ASPECT, settings.defaultAspect)
                .putBoolean(KEY_AUTO_NEXT, settings.autoPlayNext)
                .putBoolean(KEY_LOOP_VIDEO, settings.loopVideo)
                .putBoolean(KEY_KEEP_SCREEN, settings.keepScreenOn)
                .putInt(KEY_SKIP_INTRO, settings.skipIntroSec)
                .putInt(KEY_SKIP_OUTRO, settings.skipOutroSec)
                .apply()
        }
    }
}
