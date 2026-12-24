package com.rosenii.player.network

/** A chart or playlist of a plugin; [group] is the chart group's name, [raw] the plugin's own item. */
data class PluginSheet(
    val source: AudioSource,
    val id: String,
    val title: String,
    val group: String,
    val author: String?,
    val coverUrl: String?,
    val playCount: Long,
    val isTopList: Boolean,
    val raw: String,
    /** An artist (title = name, coverUrl = avatar); [raw] is empty for one that was only named, not found by the plugin. */
    val isArtist: Boolean = false,
    /** Number of works the plugin reports for an artist; 0 = unknown. */
    val worksNum: Long = 0L,
    /** An album ([raw] is the plugin's album item, handed to `getAlbumInfo`). */
    val isAlbum: Boolean = false,
)
