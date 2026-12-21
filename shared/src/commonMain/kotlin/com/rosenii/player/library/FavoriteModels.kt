package com.rosenii.player.library

import androidx.compose.runtime.Immutable

/** What a favorite points at. */
enum class FavoriteKind {
    /** A folder of the local media library (identified by its MediaStore path). */
    LocalFolder,

    /** A local media file (identified by its content URI). */
    LocalMedia,

    /** A directory of a network source. */
    RemoteFolder,

    /** A media file of a network source. */
    RemoteFile,

    /** A VOD site of the 订阅源 → 站点 tab, identified by its unique display name. */
    VodSite,

    /** An IPTV list of the 订阅源 → IPTV tab, identified by its address. */
    VodLive,

    /** A song found by searching a bound music site: [FavoriteItem.siteKey] is the site, [FavoriteItem.target] the title's id. */
    NetworkSong,

    /**
     * A title page (detail page) of an Emby network source: [FavoriteItem.sourceId] is the source, [FavoriteItem.target]
     * the item id, [FavoriteItem.thumbnailUri] the poster. Listed with the videos, not the folders.
     */
    EmbyTitle,

    /** A title page of a VOD site: [FavoriteItem.siteKey] is the site's display name, [FavoriteItem.target] the item id, [FavoriteItem.thumbnailUri] the poster. */
    VodTitle,

    /**
     * A chart / playlist / album of a music source's Discover page: [FavoriteItem.siteKey] is the source's site key,
     * [FavoriteItem.target] is `<t|p|a>:<id>` (chart, playlist, album), [FavoriteItem.thumbnailUri] the cover and
     * [FavoriteItem.extra] the plugin's own item (JSON) needed to open the page again.
     */
    DiscoverSheet,

    /** An artist page of a music source's Discover page: [FavoriteItem.target] is the artist id (or name), the rest like [DiscoverSheet]. */
    DiscoverArtist,
}

/** Site songs and Discover pages have no file to measure, so their cards carry no audio-quality badge. */
val FavoriteKind.hasQualityBadge: Boolean
    get() = this != FavoriteKind.NetworkSong && this != FavoriteKind.DiscoverSheet && this != FavoriteKind.DiscoverArtist

/**
 * One favorite. [key] is unique and stable, so the same folder/file always maps to the same
 * favorite no matter which screen it is toggled from.
 *
 * - [LocalFolder]: [target] is the folder path.
 * - [LocalMedia]: [target] is the content URI.
 * - [RemoteFolder] / [RemoteFile]: [sourceId] is the network source and [target] the path relative to
 *   its root; [thumbnailUri] is only used for the artwork of remote files.
 * - [VodSite]: [target] is the site's display name. [VodLive]: [target] is the list's address.
 * - [NetworkSong]: [siteKey] is the music site's bind key (or `audio:<source key>` for a music source / plugin),
 *   [target] the search result's id, [thumbnailUri] its cover URL and [artist] the line under its title; the stream
 *   is resolved again when it is played ([extra] is the plugin's own item for a music source).
 */
@Immutable
data class FavoriteItem(
    val kind: FavoriteKind,
    val name: String,
    val target: String,
    val sourceId: Long = 0L,
    val isVideo: Boolean = false,
    val thumbnailUri: String? = null,
    val addedAt: Long = 0L,
    val siteKey: String = "",
    val artist: String? = null,
    /** [NetworkSong] of a music source: the plugin's own item (JSON), needed to resolve the stream again. */
    val extra: String = "",
) {
    val key: String
        get() = if (kind == FavoriteKind.NetworkSong) networkSongKey(siteKey, target) else favoriteKey(kind, sourceId, target, siteKey)

    val isFolder: Boolean
        get() = kind == FavoriteKind.LocalFolder || kind == FavoriteKind.RemoteFolder ||
            kind == FavoriteKind.VodSite || kind == FavoriteKind.VodLive
}

fun favoriteKey(kind: FavoriteKind, sourceId: Long, target: String, siteKey: String = ""): String = when (kind) {
    FavoriteKind.LocalFolder -> "lf:$target"
    FavoriteKind.LocalMedia -> "lm:$target"
    FavoriteKind.RemoteFolder -> "rf:$sourceId:$target"
    FavoriteKind.RemoteFile -> "rm:$sourceId:$target"
    FavoriteKind.VodSite -> "vs:$target"
    FavoriteKind.VodLive -> "vl:$target"
    FavoriteKind.NetworkSong -> "ns:$target"
    FavoriteKind.EmbyTitle -> "et:$sourceId:$target"
    FavoriteKind.VodTitle -> "vt:$siteKey:$target"
    FavoriteKind.DiscoverSheet -> "dp:$siteKey:$target"
    FavoriteKind.DiscoverArtist -> "da:$siteKey:$target"
}

fun networkSongKey(siteKey: String, itemId: String): String = "ns:$siteKey:$itemId"

fun MediaFolder.toFavorite(): FavoriteItem =
    FavoriteItem(kind = FavoriteKind.LocalFolder, name = name, target = path)

fun MediaEntry.toFavorite(): FavoriteItem = FavoriteItem(
    kind = FavoriteKind.LocalMedia,
    name = title,
    target = uri,
    isVideo = isVideo,
)

