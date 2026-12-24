package com.rosenii.player.ui.pages

import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.PluginTag

/** Kept while the app runs, so coming back to the page does not ask the plugin again. */
object DiscoverCache {
    var sourceKey: String? = null
    val topLists = HashMap<String, List<PluginSheet>>()
    val sheets = HashMap<String, List<PluginSheet>>()
    val artists = HashMap<String, List<PluginSheet>>()
    val tags = HashMap<String, List<PluginTag>>()
    private val openedSheets = HashMap<String, PluginSheet>()

    fun open(sheet: PluginSheet) {
        openedSheets["${sheet.source.key}|${sheet.isTopList}|${sheet.isArtist}|${sheet.isAlbum}|${sheet.id}"] = sheet
    }

    fun opened(sourceKey: String, topList: Boolean, id: String, artist: Boolean = false, album: Boolean = false): PluginSheet? =
        openedSheets["$sourceKey|$topList|$artist|$album|$id"]
}

