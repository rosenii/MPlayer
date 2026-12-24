package com.rosenii.player.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * JSON codec of the Emby browse cache, shared by platforms that keep the cache on disk (iOS today). The Android
 * cache has its own org.json writer with the same field names, so both can read each other's files.
 */
object EmbyCacheCodec {
    fun encodeItem(item: EmbyItem): String = itemJson(item).toString()

    fun decodeItem(raw: String): EmbyItem? = runCatching {
        itemFrom(Json.parseToJsonElement(raw).jsonObject)
    }.getOrNull()

    fun encodeChildren(items: List<EmbyItem>): String = buildJsonObject {
        put("items", JsonArray(items.map(::itemJson)))
    }.toString()

    fun decodeChildren(raw: String): List<EmbyItem>? = runCatching {
        val array = Json.parseToJsonElement(raw).jsonObject["items"] as? JsonArray ?: return@runCatching null
        itemsFrom(array)
    }.getOrNull()

    fun encodeHome(home: EmbyHome): String = buildJsonObject {
        put("featured", JsonArray(home.featured.map(::itemJson)))
        put("libraries", JsonArray(home.libraries.map(::itemJson)))
        put("sections", JsonArray(home.sections.map { section ->
            buildJsonObject {
                put("library", itemJson(section.library))
                put("items", JsonArray(section.items.map(::itemJson)))
            }
        }))
    }.toString()

    fun decodeHome(raw: String): EmbyHome? = runCatching {
        val root = Json.parseToJsonElement(raw).jsonObject
        val sections = (root["sections"] as? JsonArray)?.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val library = (o["library"] as? JsonObject)?.let(::itemFrom) ?: return@mapNotNull null
            val items = (o["items"] as? JsonArray)?.let(::itemsFrom).orEmpty()
            EmbySection(library, items)
        }.orEmpty()
        EmbyHome(
            featured = (root["featured"] as? JsonArray)?.let(::itemsFrom).orEmpty(),
            libraries = (root["libraries"] as? JsonArray)?.let(::itemsFrom).orEmpty(),
            sections = sections,
        )
    }.getOrNull()

    fun encodeDetail(detail: EmbyDetail): String = buildJsonObject {
        put("item", itemJson(detail.item))
        put("children", JsonArray(detail.children.map(::itemJson)))
        put("seasons", JsonArray(detail.seasons.map(::itemJson)))
        put("episodes", JsonArray(detail.episodes.map(::itemJson)))
        put("selected", detail.selectedSeason?.let(::itemJson) ?: JsonNull)
        put("media", detail.media?.let(::mediaJson) ?: JsonNull)
    }.toString()

    fun decodeDetail(raw: String): EmbyDetail? = runCatching {
        val root = Json.parseToJsonElement(raw).jsonObject
        val item = (root["item"] as? JsonObject)?.let(::itemFrom) ?: return@runCatching null
        EmbyDetail(
            item = item,
            children = (root["children"] as? JsonArray)?.let(::itemsFrom).orEmpty(),
            seasons = (root["seasons"] as? JsonArray)?.let(::itemsFrom).orEmpty(),
            episodes = (root["episodes"] as? JsonArray)?.let(::itemsFrom).orEmpty(),
            selectedSeason = (root["selected"] as? JsonObject)?.let(::itemFrom),
            media = (root["media"] as? JsonObject)?.let(::mediaFrom),
        )
    }.getOrNull()

    private fun itemsFrom(array: JsonArray): List<EmbyItem> =
        array.mapNotNull { (it as? JsonObject)?.let(::itemFrom) }

    private fun itemJson(item: EmbyItem): JsonObject = buildJsonObject {
        put("id", item.id)
        put("name", item.name)
        put("type", item.type)
        put("isFolder", item.isFolder)
        item.mediaType?.let { put("mediaType", it) }
        item.overview?.let { put("overview", it) }
        put("genres", JsonArray(item.genres.map(::JsonPrimitive)))
        put("year", item.productionYear)
        put("runtimeMs", item.runtimeMs)
        item.officialRating?.let { put("officialRating", it) }
        put("rating", item.communityRating.toDouble())
        item.imageTag?.let { put("imageTag", it) }
        item.backdropTag?.let { put("backdropTag", it) }
        item.parentId?.let { put("parentId", it) }
        item.seriesName?.let { put("seriesName", it) }
        put("season", item.seasonNumber)
        put("episode", item.episodeNumber)
        put("played", item.played)
        put("resumeMs", item.resumeMs)
        put("playedPct", item.playedPercentage.toDouble())
        item.logoTag?.let { put("logoTag", it) }
        item.logoItemId?.let { put("logoItemId", it) }
        item.playUrl?.let { put("playUrl", it) }
    }

    private fun itemFrom(o: JsonObject): EmbyItem? {
        val id = o.str("id") ?: return null
        val genres = (o["genres"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
        return EmbyItem(
            id = id,
            name = o.str("name") ?: id,
            type = o.str("type").orEmpty(),
            isFolder = o.bool("isFolder"),
            mediaType = o.str("mediaType"),
            overview = o.str("overview"),
            genres = genres,
            productionYear = o.int("year"),
            runtimeMs = o.long("runtimeMs"),
            officialRating = o.str("officialRating"),
            communityRating = o.double("rating").toFloat(),
            imageTag = o.str("imageTag"),
            backdropTag = o.str("backdropTag"),
            parentId = o.str("parentId"),
            seriesName = o.str("seriesName"),
            seasonNumber = o.int("season"),
            episodeNumber = o.int("episode"),
            played = o.bool("played"),
            resumeMs = o.long("resumeMs"),
            playedPercentage = o.double("playedPct").toFloat(),
            logoTag = o.str("logoTag"),
            logoItemId = o.str("logoItemId"),
            playUrl = o.str("playUrl"),
        )
    }

    private fun mediaJson(media: EmbyMediaInfo): JsonObject = buildJsonObject {
        media.fileName?.let { put("fileName", it) }
        put("size", media.sizeBytes)
        put("streams", JsonArray(media.streams.map(::streamJson)))
    }

    private fun streamJson(stream: EmbyStream): JsonObject = buildJsonObject {
        put("type", stream.type)
        stream.title?.let { put("title", it) }
        stream.language?.let { put("language", it) }
        stream.codec?.let { put("codec", it) }
        stream.profile?.let { put("profile", it) }
        stream.level?.let { put("level", it) }
        put("width", stream.width)
        put("height", stream.height)
        stream.aspectRatio?.let { put("aspect", it) }
        stream.interlaced?.let { put("interlaced", it) }
        put("fps", stream.frameRate.toDouble())
        put("bitRate", stream.bitRate)
        stream.videoRange?.let { put("range", it) }
        stream.colorPrimaries?.let { put("primaries", it) }
        stream.colorSpace?.let { put("space", it) }
        stream.colorTransfer?.let { put("transfer", it) }
        put("bitDepth", stream.bitDepth)
        stream.pixelFormat?.let { put("pixelFormat", it) }
        put("refFrames", stream.refFrames)
        stream.channelLayout?.let { put("layout", it) }
        put("channels", stream.channels)
        put("sampleRate", stream.sampleRate)
        put("default", stream.isDefault)
        put("forced", stream.isForced)
        put("external", stream.isExternal)
    }

    private fun mediaFrom(o: JsonObject): EmbyMediaInfo? {
        val array = o["streams"] as? JsonArray ?: return null
        val streams = array.mapNotNull { (it as? JsonObject)?.let(::streamFrom) }
        if (streams.isEmpty()) return null
        return EmbyMediaInfo(o.str("fileName"), o.long("size"), streams)
    }

    private fun streamFrom(o: JsonObject): EmbyStream = EmbyStream(
        type = o.str("type").orEmpty(),
        title = o.str("title"),
        language = o.str("language"),
        codec = o.str("codec"),
        profile = o.str("profile"),
        level = o.str("level"),
        width = o.int("width"),
        height = o.int("height"),
        aspectRatio = o.str("aspect"),
        interlaced = o.boolOrNull("interlaced"),
        frameRate = o.double("fps").toFloat(),
        bitRate = o.long("bitRate"),
        videoRange = o.str("range"),
        colorPrimaries = o.str("primaries"),
        colorSpace = o.str("space"),
        colorTransfer = o.str("transfer"),
        bitDepth = o.int("bitDepth"),
        pixelFormat = o.str("pixelFormat"),
        refFrames = o.int("refFrames"),
        channelLayout = o.str("layout"),
        channels = o.int("channels"),
        sampleRate = o.int("sampleRate"),
        isDefault = o.bool("default"),
        isForced = o.bool("forced"),
        isExternal = o.bool("external"),
    )

    private fun JsonObject.primitive(key: String): JsonPrimitive? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun JsonObject.str(key: String): String? =
        primitive(key)?.content?.takeIf { it.isNotBlank() }

    private fun JsonObject.int(key: String): Int = primitive(key)?.content?.toIntOrNull() ?: 0
    private fun JsonObject.long(key: String): Long = primitive(key)?.content?.toLongOrNull() ?: 0L
    private fun JsonObject.double(key: String): Double = primitive(key)?.content?.toDoubleOrNull() ?: 0.0
    private fun JsonObject.bool(key: String): Boolean = primitive(key)?.content.equals("true", ignoreCase = true)
    private fun JsonObject.boolOrNull(key: String): Boolean? =
        primitive(key)?.content?.let { it.equals("true", ignoreCase = true) }
}
