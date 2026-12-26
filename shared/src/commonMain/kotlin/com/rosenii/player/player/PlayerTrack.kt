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
    /** The stream's MIME type where the engine reports one (Media3); mpv only names the codec. */
    val sampleMime: String? = null,
) {
    val isSubtitle: Boolean get() = kind == TrackKind.Subtitle

    val mimeType: String? get() = sampleMime ?: when {
        codec == null -> null
        codec == "mp3" -> "audio/mpeg"
        codec == "aac" -> "audio/mp4a-latm"
        codec.startsWith("pcm_") -> "audio/raw"
        else -> "audio/$codec"
    }
}
