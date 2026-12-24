package com.rosenii.player.player

/** One playable item in the queue. [id] is the local file name, or the stream URL for a remote item. */
data class PlayerItem(
    val id: String,
    val url: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val isVideo: Boolean,
    val localFileName: String? = null,
    val localPath: String? = null,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val folder: String = "",
    val remote: Boolean = false,
    val live: com.rosenii.player.network.LiveSession? = null,
    /** Set for SMB / FTP items: the request the platform range reader is opened with. */
    val lanRequest: String? = null,
    /** Extra HTTP headers ("Name: value") sent with the media request. */
    val headers: List<String> = emptyList(),
    /** Emby identity of this queue item, used to report playback progress back to the server. */
    /** Identity under which the position of a VOD video is kept, stable while its stream address changes. */
    val resumeKey: String? = null,
    val embySourceId: Long = 0L,
    val embyItemId: String? = null,
    /** Intro / credits markers read from the Emby server for this episode. */
    val skipIntroStartMs: Long? = null,
    val skipIntroEndMs: Long? = null,
    val creditsStartMs: Long? = null,
    /** Cover address of an online (plugin) song. */
    val artworkUrl: String? = null,
    /** Stable identity of an online song, under which its lyrics and cover are cached. */
    val metaKey: String? = null,
    /** Fetches the lyrics text of an online (plugin) song. */
    val pluginLyric: (suspend () -> String?)? = null,
    /** Set on a queued online song whose stream address is only asked for when it is played. */
    val resolve: (suspend () -> String)? = null,
    /** Resolves the same online song at another quality level ("low" / "standard" / "high" / "super" / "lossless"). */
    val resolveQuality: (suspend (level: String) -> PlayerItem?)? = null,
)
