package com.rosenii.player.player

enum class TrackKind { Audio, Subtitle }

data class PlayerTrack(
    val trackId: Int,
    val label: String,
    val kind: TrackKind,
    val selected: Boolean,
    val language: String?,
    val codec: String?,
) {
    val isSubtitle: Boolean get() = kind == TrackKind.Subtitle
}
