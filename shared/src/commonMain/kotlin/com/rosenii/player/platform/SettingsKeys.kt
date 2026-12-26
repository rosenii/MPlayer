package com.rosenii.player

/** Setting names shared by the platforms. Android already stores these names; iOS used its own `ios_` ones. */
object SettingsKeys {
    const val DEFAULT_SPEED = "default_playback_speed"
    const val AUTO_PLAY_NEXT = "auto_play_next"
    const val LOOP_VIDEO = "loop_video"
    const val KEEP_SCREEN_ON = "keep_screen_on"
    const val SKIP_INTRO = "skip_intro_seconds"
    const val SKIP_OUTRO = "skip_outro_seconds"
    const val RENDER_MODE = "render_mode"
    const val AUTO_FETCH_SONG_META = "auto_fetch_song_meta"
    const val NET_MUSIC_QUALITY = "net_music_default_quality"
    const val NET_MUSIC_CACHE_MB = "net_music_cache_mb"
    const val MEDIA3_ENABLED = "media3_enabled"
    const val HOME_PAGE = "home_page"

    /** Lowest to highest; the stored value of [NET_MUSIC_QUALITY] is one of these names. */
    val QUALITY_LEVELS = listOf("low", "standard", "high", "super", "lossless")
    const val DEFAULT_QUALITY = "standard"

    /** The quality stored at [index], falling back to standard for an unknown value. */
    fun qualityAt(index: Int): String =
        QUALITY_LEVELS.getOrNull(index) ?: DEFAULT_QUALITY

    /** [preferred] first, then the other levels by distance from it (the lower one first on a tie). */
    fun qualityFallbackOrder(preferred: String): List<String> {
        val at = QUALITY_LEVELS.indexOf(preferred).takeIf { it >= 0 } ?: QUALITY_LEVELS.indexOf(DEFAULT_QUALITY)
        return QUALITY_LEVELS.withIndex()
            .sortedWith(compareBy({ kotlin.math.abs(it.index - at) }, { it.index }))
            .map { it.value }
    }
}

/**
 * Moves the old iOS names to the shared ones, once: a value already saved under the new name wins, and the old name is
 * removed either way. `ios_net_music_quality` is only removed: iOS never showed that row, so it holds no user choice.
 */
fun migrateIosSettingsKeys(store: KeyValueStore) {
    val editor = store.edit()
    fun move(old: String, new: String, copy: () -> Unit) {
        if (!store.contains(old)) return
        if (!store.contains(new)) copy()
        editor.remove(old)
    }
    fun int(old: String, new: String) = move(old, new) { editor.putInt(new, store.getInt(old, 0)) }
    fun bool(old: String, new: String) = move(old, new) { editor.putBoolean(new, store.getBoolean(old, false)) }

    move("ios_default_speed", SettingsKeys.DEFAULT_SPEED) {
        editor.putFloat(SettingsKeys.DEFAULT_SPEED, store.getFloat("ios_default_speed", 1f))
    }
    bool("ios_auto_play_next", SettingsKeys.AUTO_PLAY_NEXT)
    bool("ios_loop_video", SettingsKeys.LOOP_VIDEO)
    bool("ios_keep_screen_on", SettingsKeys.KEEP_SCREEN_ON)
    int("ios_skip_intro", SettingsKeys.SKIP_INTRO)
    int("ios_skip_outro", SettingsKeys.SKIP_OUTRO)
    int("ios_render_mode", SettingsKeys.RENDER_MODE)
    bool("ios_auto_fetch_song_meta", SettingsKeys.AUTO_FETCH_SONG_META)
    int("ios_net_music_cache_mb", SettingsKeys.NET_MUSIC_CACHE_MB)
    bool("ios_media3_enabled", SettingsKeys.MEDIA3_ENABLED)
    move("ios_home_page", SettingsKeys.HOME_PAGE) {
        editor.putString(SettingsKeys.HOME_PAGE, store.getString("ios_home_page", "").orEmpty())
    }
    editor.remove("ios_net_music_quality")
    editor.apply()
}
