package com.rosenii.player.network

/** Which Emby image endpoint to load. */
enum class EmbyImageType(val apiValue: String) {
    Primary("Primary"),
    Backdrop("Backdrop"),
    Logo("Logo"),
}

/** One Emby library item with the metadata the native browser cards need. */
data class EmbyItem(
    val id: String,
    val name: String,
    val type: String,
    val isFolder: Boolean,
    val mediaType: String?,
    val overview: String?,
    val genres: List<String>,
    val productionYear: Int,
    val runtimeMs: Long,
    val officialRating: String?,
    val communityRating: Float,
    val imageTag: String?,
    val backdropTag: String?,
    val parentId: String?,
    val seriesName: String?,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val played: Boolean,
    val resumeMs: Long,
    val playedPercentage: Float,
    val logoTag: String? = null,
    /** Item that owns the logo when it is inherited (a season or episode shows its series' logo). */
    val logoItemId: String? = null,
    /** Direct stream URL carried by the item itself (VOD episodes); Emby items build theirs from the id. */
    val playUrl: String? = null,
) {
    /** True when the item can be handed to the player directly. */
    val isPlayable: Boolean
        get() = !isFolder && (
            mediaType.equals("Audio", ignoreCase = true) ||
                mediaType.equals("Video", ignoreCase = true) ||
                type in PLAYABLE_TYPES
            )

    /** "S01E02 Name" for episodes, otherwise [name]. */
    val displayTitle: String
        get() = when {
            type.equals("Episode", ignoreCase = true) && seasonNumber > 0 && episodeNumber > 0 ->
                "S${seasonNumber.twoDigits()}E${episodeNumber.twoDigits()} $name"

            type.equals("Episode", ignoreCase = true) && episodeNumber > 0 ->
                "E${episodeNumber.twoDigits()} $name"

            else -> name
        }

    private companion object {
        val PLAYABLE_TYPES = setOf("Movie", "Episode", "Video", "MusicVideo", "Trailer", "Recording", "Audio", "AudioBook")
    }
}

/** A home shelf for one library. */
data class EmbySection(val library: EmbyItem, val items: List<EmbyItem>)

/** What the native Emby home needs: hero candidates, libraries and one shelf per library. */
data class EmbyHome(
    val featured: List<EmbyItem>,
    val libraries: List<EmbyItem>,
    val sections: List<EmbySection>,
)

/** One video, audio or subtitle stream of the file behind a playable item; unknown values are null / 0. */
data class EmbyStream(
    /** "Video", "Audio" or "Subtitle". */
    val type: String,
    val title: String? = null,
    val language: String? = null,
    val codec: String? = null,
    val profile: String? = null,
    val level: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val aspectRatio: String? = null,
    val interlaced: Boolean? = null,
    val frameRate: Float = 0f,
    val bitRate: Long = 0L,
    val videoRange: String? = null,
    val colorPrimaries: String? = null,
    val colorSpace: String? = null,
    val colorTransfer: String? = null,
    val bitDepth: Int = 0,
    val pixelFormat: String? = null,
    val refFrames: Int = 0,
    val channelLayout: String? = null,
    val channels: Int = 0,
    val sampleRate: Int = 0,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
)

/** The file behind a playable item: its name, size and streams. */
data class EmbyMediaInfo(
    val fileName: String?,
    val sizeBytes: Long,
    val streams: List<EmbyStream>,
)

/** One item plus its direct children, the series seasons and the episodes/tracks to show. */
data class EmbyDetail(
    val item: EmbyItem,
    val children: List<EmbyItem>,
    val seasons: List<EmbyItem>,
    val episodes: List<EmbyItem>,
    val selectedSeason: EmbyItem?,
    /** Audio / video / subtitle info of a playable item; null for folders or when the server sent none. */
    val media: EmbyMediaInfo? = null,
)

private fun Int.twoDigits(): String = toString().padStart(2, '0')
