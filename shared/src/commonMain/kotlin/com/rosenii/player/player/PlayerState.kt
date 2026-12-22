package com.rosenii.player.player

enum class PlayStatus { Idle, Loading, Playing, Paused, Ended, Failed }

enum class PlayerErrorKind { EngineUnavailable, Network, Source, Unknown }

data class PlayerError(val kind: PlayerErrorKind, val message: String)

data class PlayerState(
    val status: PlayStatus,
    val positionMs: Long,
    val durationMs: Long,
    val speed: Float,
    val volume: Float,
    val tracks: List<PlayerTrack>,
    val error: PlayerError?,
)
