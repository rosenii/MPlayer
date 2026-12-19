package com.rosenii.player.network

import android.content.Context

/**
 * The default quality of network (music-source) songs, chosen in Settings → Music playback → Default network
 * music quality. A song starts at this level; when its plugin has no stream at that level, the nearest levels are
 * tried (lower ones first on a tie). The player's own quality menu still switches a single song to any level.
 */
object NetMusicQuality {
    const val PREF = "net_music_default_quality"

    /** The choices of Settings, lowest to highest: smooth / standard / high / ultra / lossless. */
    val LEVELS = MusicPluginEngine.QUALITY_LEVELS

    private const val STANDARD = "standard"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun level(context: Context): String =
        prefs(context).getString(PREF, STANDARD)?.takeIf { it in LEVELS } ?: STANDARD

    fun index(context: Context): Int = LEVELS.indexOf(level(context)).coerceAtLeast(0)

    fun setIndex(context: Context, index: Int) {
        prefs(context).edit().putString(PREF, LEVELS[index.coerceIn(0, LEVELS.lastIndex)]).apply()
    }

    /** [preferred] first, then every other level by distance from it (the lower one first when two are equally far). */
    fun fallbackOrder(preferred: String): List<String> {
        val at = LEVELS.indexOf(preferred).takeIf { it >= 0 } ?: LEVELS.indexOf(STANDARD)
        return LEVELS.withIndex()
            .sortedWith(compareBy({ kotlin.math.abs(it.index - at) }, { it.index }))
            .map { it.value }
    }
}
