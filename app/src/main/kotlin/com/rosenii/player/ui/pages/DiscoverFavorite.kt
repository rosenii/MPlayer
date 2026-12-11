package com.rosenii.player.ui.pages

import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.PluginSheet
import org.json.JSONObject

/** The favorite of a Discover page (chart, playlist, album or artist): enough to open the same page again later. */
fun PluginSheet.toDiscoverFavorite(): FavoriteItem {
    val extra = JSONObject()
        .put("group", group)
        .put("plays", playCount)
        .put("works", worksNum)
        .put("raw", raw)
    author?.let { extra.put("author", it) }
    val flag = when {
        isTopList -> "t"
        isAlbum -> "a"
        else -> "p"
    }
    return FavoriteItem(
        kind = if (isArtist) FavoriteKind.DiscoverArtist else FavoriteKind.DiscoverSheet,
        name = title,
        target = if (isArtist) id else "$flag:$id",
        thumbnailUri = coverUrl,
        siteKey = MusicPluginEngine.siteKeyOf(source),
        artist = author,
        extra = extra.toString(),
    )
}

/** Rebuilds the page a [FavoriteKind.DiscoverSheet] / [FavoriteKind.DiscoverArtist] favorite points at, on [source]. */
fun FavoriteItem.toPluginSheet(source: AudioSource): PluginSheet {
    val saved = runCatching { JSONObject(extra) }.getOrNull() ?: JSONObject()
    val artist = kind == FavoriteKind.DiscoverArtist
    val flag = if (artist) "" else target.substringBefore(':')
    return PluginSheet(
        source = source,
        id = if (artist) target else target.substringAfter(':'),
        title = name,
        group = saved.optString("group"),
        author = saved.optString("author").takeIf { it.isNotEmpty() },
        coverUrl = thumbnailUri,
        playCount = saved.optLong("plays"),
        isTopList = flag == "t",
        raw = saved.optString("raw"),
        isArtist = artist,
        worksNum = saved.optLong("works"),
        isAlbum = flag == "a",
    )
}
