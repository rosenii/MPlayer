package com.rosenii.player.ui

import com.rosenii.player.library.LibraryKind
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavKey

/**
 * Pages in the miuix-nav back stack. [Main] is the root (the tabbed shell); the others are pushed on top
 * of it and get the built-in slide transition and the system predictive back gesture.
 *
 * Data classes/objects on purpose: miuix-nav derives each entry's saveable-state key from `toString()`.
 */
@Serializable
sealed interface Route : NavKey {
    @Serializable
    data object Main : Route

    /**
     * Full-screen player. Pushed like any other page so it expands out of the clicked media card (or the
     * bottom bar's cover button) with the same miuix expansion as folders, and returns there on close.
     */
    @Serializable
    data object Player : Route

    /**
     * Second-level library page opened from Home or Browse. A favorite folder opens it directly inside
     * [folderPath] (a MediaStore folder path); null shows the normal top level.
     */
    @Serializable
    data class Library(val kind: LibraryKind, val folderPath: String? = null) : Route

    /** The device's pictures ("图像和写真"), opened from Browse → Media library. */
    @Serializable
    data object Images : Route

    /** Full-screen picture viewer; what it shows lives in MPlayerApp, because a picture list cannot travel in a route key. */
    @Serializable
    data object ImageViewer : Route

    /**
     * A network source listing, opened at [path] (relative to the source root, "" for the root; a favorite
     * folder opens deeper). Only the id travels in the route; the source itself lives in MPlayerApp.
     */
    @Serializable
    data class Remote(val sourceId: Long, val path: String = "") : Route

    /**
     * One Emby title's detail page (poster/text data, progress, Play and its seasons/episodes).
     * Currently pushed by the iOS Emby browser; Android's Emby browser keeps its own expanded detail route.
     */
    @Serializable
    data class EmbyDetail(val sourceId: Long, val itemId: String) : Route

    /**
     * A VOD site (订阅源 → 站点) in the Emby-style pages, opened at [path] (an item id; "" is the home page).
     * [site] is the site's unique display name; the site itself lives in MPlayerApp.
     */
    @Serializable
    data class Vod(val site: String, val path: String = "") : Route

    /**
     * An IPTV list (订阅源 → IPTV) in the Emby-style pages, opened at [path] (a group id; "" is the home page).
     * [key] identifies the list (`name|url`); the list itself lives in MPlayerApp.
     */
    @Serializable
    data class Iptv(val key: String, val path: String = "") : Route

    /** All favorites, sorted into Music / Videos / Folders tabs; opened from "View all" on Home's Favorites title. */
    @Serializable
    data class Favorites(val tab: Int = 0) : Route

    /** Play history with a Music (0, with listen counts) and a Videos (1) tab; opened from the Music page and from Home's Recent title. */
    @Serializable
    data class ListenHistory(val tab: Int = 0) : Route

    /** 歌单: the user's playlists, opened from the floating player bar of the Music page. */
    @Serializable
    data object Playlists : Route

    /** One playlist's songs; only the id travels in the route, the playlist itself lives in the playlist store. */
    @Serializable
    data class PlaylistDetail(val id: Long) : Route

    /** Online discovery (recommendations, playlists, artists, music videos), opened from the Music page. */
    @Serializable
    data object Discover : Route

    /** The artist directory (preset artists by region, with search), opened from "查看全部" of the Discover page's artist row. */
    @Serializable
    data object DiscoverArtists : Route

    /** The songs of one chart, playlist or artist on the Discover page; the item itself stays in [DiscoverCache]. */
    @Serializable
    data class DiscoverList(val sourceKey: String, val topList: Boolean, val id: String, val artist: Boolean = false, val album: Boolean = false) : Route

    /** 高级材质: the glass templates and their custom values, opened from Settings → 外观. */
    @Serializable
    data object GlassAppearance : Route

    /** Player gesture configuration, opened from Settings → Playback. */
    @Serializable
    data object PlayerGestures : Route

    /** Media3 engine configuration, opened from Settings → Advanced. */
    @Serializable
    data object Media3Config : Route

    /** Advanced mpv options, opened from Settings → Advanced. */
    @Serializable
    data object MpvConfig : Route

    /** Audio output (focus, replay gain, equalizer …), opened from Settings → Advanced. */
    @Serializable
    data object AudioOutput : Route

    /** USB exclusive mode configuration (device, format, volume, buffers, diagnostics), opened from Audio output. */
    @Serializable
    data object AudioUsb : Route

    /** About page (version, project address, license), opened from Settings → About. */
    @Serializable
    data object About : Route

    /** Third-party components, their versions and licenses, opened from the About page. */
    @Serializable
    data object ThirdPartyLicenses : Route

    /** Downloaded videos and cached network music; opened from Settings → Advanced. [tab]: 0 downloads, 1 cache. */
    @Serializable
    data class CacheDownloads(val tab: Int = 0) : Route

    /** Debug log (recording switch, crash / playback failure / other records), opened from Settings → Advanced. */
    @Serializable
    data object Debug : Route

    /** Backup and restore (WebDAV sync, backup files), opened from Settings → Advanced. */
    @Serializable
    data object Backup : Route

    /** M Pro (donation unlock), opened from Settings → Advanced. */
    @Serializable
    data object ProConfig : Route

    /**
     * The private space, opened by pulling Home down and verifying with biometrics / the screen lock.
     * [location] is null at the root, `v:<id>` for a private folder and `l:<path>` for an imported device folder.
     */
    @Serializable
    data class Private(val location: String? = null) : Route
}
