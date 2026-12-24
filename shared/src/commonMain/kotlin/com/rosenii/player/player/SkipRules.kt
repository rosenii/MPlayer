package com.rosenii.player.player

/** The intro start / end and outro start of a video, resolved from [SkipSettings] and its own markers. */
data class SkipWindows(val introStartMs: Long, val introEndMs: Long, val outroAtMs: Long?)

/** The skip intro / outro rules shared by the controller and the player screens (Android is the reference). */
object SkipRules {
    /**
     * Source markers (Emby chapters) win while [SkipSettings.preferSource] is on; the fixed durations only cover
     * videos without markers and only leave clips shorter than [SkipSettings.MIN_DURATION_MS] alone.
     */
    fun windows(track: PlayerItem, settings: SkipSettings, durationMs: Long): SkipWindows {
        val prefer = settings.preferSource
        val longEnough = durationMs >= SkipSettings.MIN_DURATION_MS
        val introStart = if (prefer) track.skipIntroStartMs ?: 0L else 0L
        val introEnd = when {
            prefer && track.skipIntroEndMs != null -> track.skipIntroEndMs
            longEnough -> settings.introSeconds * 1000L
            else -> 0L
        }
        val outroAt = when {
            prefer && track.creditsStartMs != null -> track.creditsStartMs
            longEnough && settings.outroSeconds > 0 -> durationMs - settings.outroSeconds * 1000L
            else -> null
        }
        return SkipWindows(introStart, introEnd, outroAt)
    }

    /** The "Skip intro" chip shows while playback is inside the intro of a video that lasts past it. */
    fun canSkipIntro(positionMs: Long, durationMs: Long, windows: SkipWindows): Boolean =
        windows.introEndMs > 0L && positionMs >= windows.introStartMs && positionMs < windows.introEndMs &&
            durationMs > windows.introEndMs + 1_000L

    /** The "Skip outro" chip shows while playback approaches the credits of a video that lasts past them. */
    fun canSkipOutro(positionMs: Long, durationMs: Long, windows: SkipWindows): Boolean {
        val outro = windows.outroAtMs ?: return false
        return durationMs > outro + 1_000L && positionMs < outro
    }
}
