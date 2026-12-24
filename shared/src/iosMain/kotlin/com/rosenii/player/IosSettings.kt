package com.rosenii.player

import com.rosenii.player.player.DragPreviewSetting
import com.rosenii.player.player.SkipSettings
import com.rosenii.player.player.ProSettings
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.PREF_AUTO_PIP
import com.rosenii.player.player.PREF_ASPECT_MODE
import androidx.compose.runtime.Immutable
import com.rosenii.player.player.PlayerSettings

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
    override val autoPlayNext: Boolean = true,
    /** Start a single video from the beginning again at the end. */
    override val loopVideo: Boolean = false,
    val keepScreenOn: Boolean = true,
    /** Seconds skipped by the intro/outro buttons of the video player; 0 hides the button. */
    val skipIntroSec: Int = SkipSettings.DEFAULT_SECONDS,
    val skipOutroSec: Int = SkipSettings.DEFAULT_SECONDS,
    /** Prefer skip times marked by the network source (Emby chapters), as on Android. */
    val skipPreferSource: Boolean = true,
) : PlayerSettings {
    companion object {
        const val KEY_RESUME = "resume_playback"
        const val KEY_BACKGROUND = "background_playback"
        const val KEY_FILTER_SHORT = "filter_short_audio"
        const val KEY_SPEED = SettingsKeys.DEFAULT_SPEED
        const val KEY_ASPECT = PREF_ASPECT_MODE
        const val KEY_AUTO_NEXT = SettingsKeys.AUTO_PLAY_NEXT
        const val KEY_LOOP_VIDEO = SettingsKeys.LOOP_VIDEO
        const val KEY_KEEP_SCREEN = SettingsKeys.KEEP_SCREEN_ON
        const val KEY_SKIP_INTRO = SettingsKeys.SKIP_INTRO
        const val KEY_SKIP_OUTRO = SettingsKeys.SKIP_OUTRO
        const val KEY_SKIP_PREFER_SOURCE = SkipSettings.K_PREFER_SOURCE

        fun read(store: KeyValueStore): IosPlaybackSettings = IosPlaybackSettings(
            resumePlayback = store.getBoolean(KEY_RESUME, true),
            backgroundPlayback = store.getBoolean(KEY_BACKGROUND, true),
            filterShortAudio = store.getBoolean(KEY_FILTER_SHORT, false),
            defaultSpeed = store.getFloat(KEY_SPEED, 1f).coerceIn(0.25f, 4f),
            defaultAspect = store.getInt(KEY_ASPECT, 0).coerceIn(0, 2),
            autoPlayNext = store.getBoolean(KEY_AUTO_NEXT, true),
            loopVideo = store.getBoolean(KEY_LOOP_VIDEO, false),
            keepScreenOn = store.getBoolean(KEY_KEEP_SCREEN, true),
            skipIntroSec = store.getInt(KEY_SKIP_INTRO, SkipSettings.DEFAULT_SECONDS).coerceIn(0, SkipSettings.MAX_SECONDS),
            skipOutroSec = store.getInt(KEY_SKIP_OUTRO, SkipSettings.DEFAULT_SECONDS).coerceIn(0, SkipSettings.MAX_SECONDS),
            skipPreferSource = store.getBoolean(KEY_SKIP_PREFER_SOURCE, true),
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
                .putBoolean(KEY_SKIP_PREFER_SOURCE, settings.skipPreferSource)
                .apply()
        }
    }
}


/**
 * The remaining Settings rows that Android keeps in its "settings" preferences and that do not belong to
 * the player/layout itself. They are persisted here so the shared settings UI shows the same saved choices on iOS.
 */
@Immutable
data class IosMiscSettings(
    val proUnlocked: Boolean = false,
    val renderMode: Int = 0,
    val autoPip: Boolean = true,
    val defaultChannel: Int = 0,
    val autoFetchSongMeta: Boolean = true,
    /** 0 off, 1 time, 2 thumbnail and time. */
    val dragPreview: Int = 0,
    val searchQueueMode: Int = 0,
    val netMusicQuality: Int = 1,
    val netMusicCacheMb: Int = 0,
    val spiderPopupMode: Int = 1,
    val customDnsChoice: Int = 0,
    val customDnsUrl: String = "",
    val privateHideMode: Int = 0,
    val media3Enabled: Boolean = false,
    val debugEnabled: Boolean = true,
    /** Page chosen as the app's Home (same choices as Android's HomePages), or null for the normal Home. */
    val homePage: String = "",
) {
    companion object {
        private const val KEY_PRO = ProSettings.KEY_UNLOCKED
        private const val KEY_RENDER = SettingsKeys.RENDER_MODE
        private const val KEY_AUTO_PIP = PREF_AUTO_PIP
        private const val KEY_CHANNEL = PREF_CHANNEL_MODE
        private const val KEY_AUTO_META = SettingsKeys.AUTO_FETCH_SONG_META
        private const val KEY_DRAG_PREVIEW = DragPreviewSetting.KEY
        private const val KEY_SEARCH_QUEUE = "search_queue_mode"
        private const val KEY_QUALITY = SettingsKeys.NET_MUSIC_QUALITY
        private const val KEY_CACHE_MB = SettingsKeys.NET_MUSIC_CACHE_MB
        private const val KEY_SPIDER = "spider_popup_mode"
        private const val KEY_DNS_CHOICE = "custom_dns_choice"
        private const val KEY_DNS_URL = "custom_dns_url"
        private const val KEY_PRIVATE_HIDE = "private_hide_mode"
        private const val KEY_MEDIA3 = SettingsKeys.MEDIA3_ENABLED
        private const val KEY_DEBUG = "debug_log_enabled"
        private const val KEY_HOME_PAGE = SettingsKeys.HOME_PAGE

        fun read(store: KeyValueStore): IosMiscSettings = IosMiscSettings(
            proUnlocked = store.getBoolean(KEY_PRO, false),
            renderMode = store.getInt(KEY_RENDER, 0).coerceIn(0, 1),
            autoPip = store.getBoolean(KEY_AUTO_PIP, true),
            defaultChannel = store.getInt(KEY_CHANNEL, 0).coerceIn(0, 2),
            autoFetchSongMeta = store.getBoolean(KEY_AUTO_META, true),
            dragPreview = store.getInt(KEY_DRAG_PREVIEW, 0).coerceIn(0, 2),
            searchQueueMode = store.getInt(KEY_SEARCH_QUEUE, 0).coerceIn(0, 2),
            netMusicQuality = SettingsKeys.QUALITY_LEVELS
                .indexOf(store.getString(KEY_QUALITY, SettingsKeys.DEFAULT_QUALITY))
                .let { if (it < 0) 1 else it },
            netMusicCacheMb = store.getInt(KEY_CACHE_MB, 0).coerceIn(0, 1000),
            spiderPopupMode = store.getInt(KEY_SPIDER, 1).coerceIn(0, 2),
            customDnsChoice = store.getInt(KEY_DNS_CHOICE, 0).coerceIn(0, 6),
            customDnsUrl = store.getString(KEY_DNS_URL, "").orEmpty(),
            privateHideMode = store.getInt(KEY_PRIVATE_HIDE, 0).coerceIn(0, 1),
            media3Enabled = store.getBoolean(KEY_MEDIA3, false),
            debugEnabled = store.getBoolean(KEY_DEBUG, true),
            homePage = store.getString(KEY_HOME_PAGE, "").orEmpty(),
        )

        fun write(store: KeyValueStore, settings: IosMiscSettings) {
            store.edit()
                .putBoolean(KEY_PRO, settings.proUnlocked)
                .putInt(KEY_RENDER, settings.renderMode)
                .putBoolean(KEY_AUTO_PIP, settings.autoPip)
                .putInt(KEY_CHANNEL, settings.defaultChannel)
                .putBoolean(KEY_AUTO_META, settings.autoFetchSongMeta)
                .putInt(KEY_DRAG_PREVIEW, settings.dragPreview.coerceIn(0, 2))
                .putInt(KEY_SEARCH_QUEUE, settings.searchQueueMode)
                .putString(KEY_QUALITY, SettingsKeys.QUALITY_LEVELS[settings.netMusicQuality.coerceIn(0, 4)])
                .putInt(KEY_CACHE_MB, settings.netMusicCacheMb)
                .putInt(KEY_SPIDER, settings.spiderPopupMode)
                .putInt(KEY_DNS_CHOICE, settings.customDnsChoice)
                .putString(KEY_DNS_URL, settings.customDnsUrl)
                .putInt(KEY_PRIVATE_HIDE, settings.privateHideMode)
                .putBoolean(KEY_MEDIA3, settings.media3Enabled)
                .putBoolean(KEY_DEBUG, settings.debugEnabled)
                .putString(KEY_HOME_PAGE, settings.homePage)
                .apply()
        }
    }
}
