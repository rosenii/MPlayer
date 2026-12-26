package com.rosenii.player.player

enum class TrackKind { Audio, Subtitle }

data class PlayerTrack(
    val trackId: Int,
    val label: String,
    val kind: TrackKind,
    val selected: Boolean,
    val language: String?,
    val codec: String?,
    /** Facts about the selected audio stream, for quality badges; 0 where the engine does not say. */
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val bitrate: Int = 0,
    val bitDepth: Int = 0,
) {
    val isSubtitle: Boolean get() = kind == TrackKind.Subtitle
}
