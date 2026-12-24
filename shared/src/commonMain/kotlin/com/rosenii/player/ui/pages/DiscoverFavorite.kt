package com.rosenii.player.ui.pages

import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.audioSiteKeyOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** The favorite of a Discover page (chart, playlist, album or artist): enough to open the same page again later. */
fun PluginSheet.toDiscoverFavorite(): FavoriteItem {
    val extra = buildJsonObject {
        put("group", group)
        put("plays", playCount)
        put("works", worksNum)
        put("raw", raw)
        author?.let { put("author", it) }
    }.toString()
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
        siteKey = audioSiteKeyOf(source),
        artist = author,
        extra = extra,
    )
}

/** Rebuilds the page a [FavoriteKind.DiscoverSheet] / [FavoriteKind.DiscoverArtist] favorite points at, on [source]. */
fun FavoriteItem.toPluginSheet(source: AudioSource): PluginSheet {
    val saved = runCatching { Json.parseToJsonElement(extra) as? JsonObject }.getOrNull()
    fun text(key: String): String = when (val value = saved?.get(key)) {
        null -> ""
        is JsonPrimitive -> value.contentOrNull.orEmpty()
        else -> value.toString()
    }
    fun number(key: String): Long = text(key).toLongOrNull() ?: 0L
    val artist = kind == FavoriteKind.DiscoverArtist
    val flag = if (artist) "" else target.substringBefore(':')
    return PluginSheet(
        source = source,
        id = if (artist) target else target.substringAfter(':'),
        title = name,
        group = text("group"),
        author = text("author").takeIf { it.isNotEmpty() },
        coverUrl = thumbnailUri,
        playCount = number("plays"),
        isTopList = flag == "t",
        raw = text("raw"),
        isArtist = artist,
        worksNum = number("works"),
        isAlbum = flag == "a",
    )
}
