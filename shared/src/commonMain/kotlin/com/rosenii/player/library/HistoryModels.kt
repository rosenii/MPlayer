package com.rosenii.player.library

import androidx.compose.runtime.Immutable

/**
 * One played item: the position it was left at (for "continue playing") and, for music, how often it was
 * validly listened to. It is the single record behind both Home's "Recently played" and the "Play history"
 * page, so an item is never listed twice.
 */
@Immutable
data class RecentPlay(
    val uri: String,
    val title: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    /** Last time the item was opened / played. */
    val updatedAt: Long,
    val artist: String? = null,
    /** Valid listens: a play counts once it has been heard for more than [PlaybackHistory.VALID_FRACTION] of the song. Videos stay 0. */
    val listenCount: Int = 0,
    /** Cover address of a streamed song (a small cached file), remembered so the history can show it; null for none. */
    val artwork: String? = null,
    /** Online song identity (music source / bound site) so the history can resolve it again; blank for files and URLs. */
    val siteKey: String = "",
    val itemId: String = "",
    val extra: String = "",
)

/** One row of the Play history page: a [RecentPlay] seen as "how often, and when last". */
@Immutable
data class ListenRecord(
    val uri: String,
    val title: String,
    val artist: String?,
    val count: Int,
    val lastOpenedAt: Long,
    /** Videos are listed too but never counted: [count] stays 0. */
    val isVideo: Boolean = false,
    val artwork: String? = null,
)

fun RecentPlay.toListenRecord() = ListenRecord(
    uri = uri,
    title = title,
    artist = artist,
    count = listenCount,
    lastOpenedAt = updatedAt,
    isVideo = isVideo,
    artwork = artwork,
)
