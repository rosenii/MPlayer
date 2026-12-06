package com.rosenii.player.network

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Persistent cache for the native Emby pages. Pages are stored as JSON under `filesDir` and artwork as
 * files under `cacheDir`, so reopening the source shows the last result instantly while the pages refresh
 * in the background.
 */
object EmbyCache {
    private const val MAX_IMAGE_BYTES = 150L * 1024 * 1024

    @Volatile
    private var jsonDir: File? = null

    @Volatile
    private var imageDir: File? = null

    fun init(context: Context) {
        if (jsonDir != null) return
        val app = context.applicationContext
        jsonDir = File(app.filesDir, "emby_pages").apply { mkdirs() }
        imageDir = File(app.cacheDir, "emby_images").apply { mkdirs() }
    }

    private fun sha(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(40)

    // ---- Pages -----------------------------------------------------------------------------

    // File name = <source hash>_<page hash>, so one source's pages can be cleared without touching others.
    private fun sourcePrefix(source: String): String = sha(source).take(16) + "_"

    private fun pageFile(source: String, page: String): File? =
        jsonDir?.let { File(it, sourcePrefix(source) + sha(page).take(24) + ".json") }

    /** Deletes every saved page (home, libraries, details, item lookups) of one source; artwork is kept. */
    fun clearPages(source: String) {
        val prefix = sourcePrefix(source)
        jsonDir?.listFiles()?.forEach { if (it.name.startsWith(prefix)) it.delete() }
        recentItems.keys.removeAll { it.startsWith(source + "|") }
    }

    // ---- Item lookup (lets a freshly opened page know what kind of page to show without a request) ----

    private val recentItems = java.util.concurrent.ConcurrentHashMap<String, EmbyItem>()

    /** Memory only, instant: call right before navigating to an item. */
    fun rememberItem(source: String, item: EmbyItem) {
        recentItems["$source|${item.id}"] = item
    }

    fun saveItem(source: String, item: EmbyItem) {
        rememberItem(source, item)
        write(source, "item:${item.id}", item.toJson())
    }

    fun loadItem(source: String, id: String): EmbyItem? {
        recentItems["$source|$id"]?.let { return it }
        read(source, "item:$id")?.let(::itemFromJson)?.let { return it }
        loadDetail(source, id)?.let { return it.item }
        val home = loadHome(source) ?: return null
        return home.libraries.firstOrNull { it.id == id }
            ?: home.sections.firstOrNull { it.library.id == id }?.library
    }

    private fun write(source: String, page: String, json: JSONObject) {
        val file = pageFile(source, page) ?: return
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.toString())
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (_: Exception) {
        }
    }

    private fun read(source: String, page: String): JSONObject? {
        val file = pageFile(source, page) ?: return null
        return try {
            if (file.isFile) JSONObject(file.readText()) else null
        } catch (_: Exception) {
            null
        }
    }

    fun saveHome(source: String, home: EmbyHome) = write(
        source, "home",
        JSONObject()
            .put("featured", items(home.featured))
            .put("libraries", items(home.libraries))
            .put(
                "sections",
                JSONArray().also { array ->
                    home.sections.forEach {
                        array.put(JSONObject().put("library", it.library.toJson()).put("items", items(it.items)))
                    }
                },
            ),
    )

    fun loadHome(source: String): EmbyHome? {
        val json = read(source, "home") ?: return null
        return try {
            val sections = json.optJSONArray("sections")
            EmbyHome(
                featured = parseItems(json.optJSONArray("featured")),
                libraries = parseItems(json.optJSONArray("libraries")),
                sections = buildList {
                    if (sections != null) for (i in 0 until sections.length()) {
                        val o = sections.optJSONObject(i) ?: continue
                        val library = o.optJSONObject("library")?.let(::itemFromJson) ?: continue
                        add(EmbySection(library, parseItems(o.optJSONArray("items"))))
                    }
                },
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveChildren(source: String, parentId: String, list: List<EmbyItem>) =
        write(source, "children:$parentId", JSONObject().put("items", items(list)))

    fun loadChildren(source: String, parentId: String): List<EmbyItem>? =
        read(source, "children:$parentId")?.let { parseItems(it.optJSONArray("items")) }

    fun saveDetail(source: String, detail: EmbyDetail) = write(
        source, "detail:${detail.item.id}",
        JSONObject()
            .put("item", detail.item.toJson())
            .put("children", items(detail.children))
            .put("seasons", items(detail.seasons))
            .put("episodes", items(detail.episodes))
            .put("selected", detail.selectedSeason?.toJson() ?: JSONObject.NULL)
            .put("media", detail.media?.toJson() ?: JSONObject.NULL),
    )

    fun loadDetail(source: String, id: String): EmbyDetail? {
        val json = read(source, "detail:$id") ?: return null
        return try {
            EmbyDetail(
                item = itemFromJson(json.getJSONObject("item")) ?: return null,
                children = parseItems(json.optJSONArray("children")),
                seasons = parseItems(json.optJSONArray("seasons")),
                episodes = parseItems(json.optJSONArray("episodes")),
                selectedSeason = json.optJSONObject("selected")?.let(::itemFromJson),
                media = json.optJSONObject("media")?.let(::mediaFromJson),
            )
        } catch (_: Exception) {
            null
        }
    }

    // ---- Artwork ---------------------------------------------------------------------------

    private fun imageFile(url: String): File? = imageDir?.let { File(it, sha(url)) }

    fun readImage(url: String): ByteArray? {
        val file = imageFile(url) ?: return null
        return try {
            if (file.isFile) file.readBytes().also { file.setLastModified(System.currentTimeMillis()) } else null
        } catch (_: Exception) {
            null
        }
    }

    fun writeImage(url: String, bytes: ByteArray) {
        val file = imageFile(url) ?: return
        try {
            file.writeBytes(bytes)
            trimImages()
        } catch (_: Exception) {
        }
    }

    private fun trimImages() {
        val files = imageDir?.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_IMAGE_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_IMAGE_BYTES * 8 / 10) break
            total -= file.length()
            file.delete()
        }
    }

    // ---- JSON ------------------------------------------------------------------------------

    private fun items(list: List<EmbyItem>) = JSONArray().also { array -> list.forEach { array.put(it.toJson()) } }

    private fun parseItems(array: JSONArray?): List<EmbyItem> = buildList {
        if (array != null) for (i in 0 until array.length()) {
            array.optJSONObject(i)?.let(::itemFromJson)?.let(::add)
        }
    }

    private fun EmbyItem.toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("type", type).put("isFolder", isFolder)
        .put("mediaType", mediaType ?: JSONObject.NULL)
        .put("overview", overview ?: JSONObject.NULL)
        .put("genres", JSONArray(genres))
        .put("year", productionYear).put("runtimeMs", runtimeMs)
        .put("officialRating", officialRating ?: JSONObject.NULL)
        .put("rating", communityRating.toDouble())
        .put("imageTag", imageTag ?: JSONObject.NULL)
        .put("backdropTag", backdropTag ?: JSONObject.NULL)
        .put("parentId", parentId ?: JSONObject.NULL)
        .put("seriesName", seriesName ?: JSONObject.NULL)
        .put("season", seasonNumber).put("episode", episodeNumber)
        .put("played", played).put("resumeMs", resumeMs)
        .put("playedPct", playedPercentage.toDouble())
        .put("logoTag", logoTag ?: JSONObject.NULL)
        .put("logoItemId", logoItemId ?: JSONObject.NULL)
        .put("playUrl", playUrl ?: JSONObject.NULL)

    private fun EmbyMediaInfo.toJson(): JSONObject = JSONObject()
        .put("fileName", fileName ?: JSONObject.NULL)
        .put("size", sizeBytes)
        .put("streams", JSONArray().also { array -> streams.forEach { array.put(it.toJson()) } })

    private fun EmbyStream.toJson(): JSONObject = JSONObject()
        .put("type", type).put("title", title ?: JSONObject.NULL).put("language", language ?: JSONObject.NULL)
        .put("codec", codec ?: JSONObject.NULL).put("profile", profile ?: JSONObject.NULL)
        .put("level", level ?: JSONObject.NULL)
        .put("width", width).put("height", height).put("aspect", aspectRatio ?: JSONObject.NULL)
        .put("interlaced", interlaced ?: JSONObject.NULL)
        .put("fps", frameRate.toDouble()).put("bitRate", bitRate)
        .put("range", videoRange ?: JSONObject.NULL).put("primaries", colorPrimaries ?: JSONObject.NULL)
        .put("space", colorSpace ?: JSONObject.NULL).put("transfer", colorTransfer ?: JSONObject.NULL)
        .put("bitDepth", bitDepth).put("pixelFormat", pixelFormat ?: JSONObject.NULL)
        .put("refFrames", refFrames).put("layout", channelLayout ?: JSONObject.NULL)
        .put("channels", channels).put("sampleRate", sampleRate)
        .put("default", isDefault).put("forced", isForced).put("external", isExternal)

    private fun mediaFromJson(o: JSONObject): EmbyMediaInfo? {
        val array = o.optJSONArray("streams") ?: return null
        val streams = buildList {
            for (i in 0 until array.length()) {
                val s = array.optJSONObject(i) ?: continue
                add(
                    EmbyStream(
                        type = s.optString("type"),
                        title = s.str("title"),
                        language = s.str("language"),
                        codec = s.str("codec"),
                        profile = s.str("profile"),
                        level = s.str("level"),
                        width = s.optInt("width"),
                        height = s.optInt("height"),
                        aspectRatio = s.str("aspect"),
                        interlaced = if (s.isNull("interlaced")) null else s.optBoolean("interlaced"),
                        frameRate = s.optDouble("fps", 0.0).toFloat(),
                        bitRate = s.optLong("bitRate"),
                        videoRange = s.str("range"),
                        colorPrimaries = s.str("primaries"),
                        colorSpace = s.str("space"),
                        colorTransfer = s.str("transfer"),
                        bitDepth = s.optInt("bitDepth"),
                        pixelFormat = s.str("pixelFormat"),
                        refFrames = s.optInt("refFrames"),
                        channelLayout = s.str("layout"),
                        channels = s.optInt("channels"),
                        sampleRate = s.optInt("sampleRate"),
                        isDefault = s.optBoolean("default"),
                        isForced = s.optBoolean("forced"),
                        isExternal = s.optBoolean("external"),
                    ),
                )
            }
        }
        return if (streams.isEmpty()) null else EmbyMediaInfo(o.str("fileName"), o.optLong("size"), streams)
    }

    private fun JSONObject.str(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun itemFromJson(o: JSONObject): EmbyItem? {
        val id = o.str("id") ?: return null
        val genres = o.optJSONArray("genres")
        return EmbyItem(
            id = id,
            name = o.optString("name", id),
            type = o.optString("type"),
            isFolder = o.optBoolean("isFolder"),
            mediaType = o.str("mediaType"),
            overview = o.str("overview"),
            genres = buildList { if (genres != null) for (i in 0 until genres.length()) add(genres.optString(i)) },
            productionYear = o.optInt("year"),
            runtimeMs = o.optLong("runtimeMs"),
            officialRating = o.str("officialRating"),
            communityRating = o.optDouble("rating", 0.0).toFloat(),
            imageTag = o.str("imageTag"),
            backdropTag = o.str("backdropTag"),
            parentId = o.str("parentId"),
            seriesName = o.str("seriesName"),
            seasonNumber = o.optInt("season"),
            episodeNumber = o.optInt("episode"),
            played = o.optBoolean("played"),
            resumeMs = o.optLong("resumeMs"),
            playedPercentage = o.optDouble("playedPct", 0.0).toFloat(),
            logoTag = o.str("logoTag"),
            logoItemId = o.str("logoItemId"),
            playUrl = o.str("playUrl"),
        )
    }
}
