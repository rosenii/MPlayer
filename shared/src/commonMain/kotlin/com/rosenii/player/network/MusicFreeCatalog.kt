package com.rosenii.player.network

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.*

/** A tag of the recommended playlists (`getRecommendSheetTags`); [raw] is the plugin's own item. */
data class PluginTag(val id: String, val title: String, val raw: String)

/** One comment of a song (a MusicFree `IComment`); [createAt] is epoch milliseconds, 0 when unknown. */
data class PluginComment(
    val id: String,
    val nickName: String,
    val avatar: String?,
    val text: String,
    val likes: Long,
    val createAt: Long,
    val location: String?,
    val replies: List<PluginComment>,
)

/** One page of a song's comments; [isEnd] is the plugin saying there is no further page. */
data class CommentPage(val comments: List<PluginComment>, val isEnd: Boolean)

/** A chart, playlist, album or artist as the plugin describes it; [raw] is the plugin's own item. */
data class PluginSheetItem(
    val id: String,
    val title: String,
    val group: String,
    val author: String?,
    val coverUrl: String?,
    val playCount: Long,
    val raw: String,
    val worksNum: Long = 0L,
)

/** One page of the plugin's own song items; each platform maps them onto its song model. */
data class PluginItemPage(val items: List<JsonObject>, val isEnd: Boolean)

/** The artist names of a song's artist text ("A、B" gives A and B). */
fun pluginArtistNames(artist: String?): List<String> =
    artist.orEmpty().split(Regex("[、/&,，;；+]|\\s+feat\\.?\\s+", RegexOption.IGNORE_CASE))
        .map { it.trim() }.filter { it.isNotEmpty() && it != "null" }

/**
 * The browsing calls of one MusicFree plugin [script] (everything besides searching songs and playing them, see
 * [MusicFreeClient]), with the answers tolerantly read the same way on every platform. A method the plugin does
 * not have gives null. Failures of [runtime] are thrown as they are.
 */
class MusicFreeCatalog(private val runtime: MusicFreeRuntime, private val script: String) {
    private suspend fun invoke(method: String, vararg args: JsonElement): JsonElement? {
        val answer = runtime.invoke(script, method, JsonArray(args.toList()))
        val unsupported = answer is JsonPrimitive && answer.isString && answer.content == MusicFreeInvocation.UNSUPPORTED
        return if (unsupported) null else answer
    }

    private fun item(raw: String): JsonElement = Json.parseToJsonElement(raw.ifBlank { "{}" })

    /** `getTopLists`, group after group. */
    suspend fun topLists(): List<PluginSheetItem>? {
        val answer = invoke("getTopLists") ?: return null
        return objects(answer as? JsonArray).flatMap { group ->
            objects(group["data"] as? JsonArray).mapNotNull { sheet(it, group.str("title")) }
        }.distinctBy { it.id }
    }

    /** The first page of recommended playlists under [tag] (a [PluginTag.raw]); the default tag without one. */
    suspend fun recommendSheets(tag: String? = null): List<PluginSheetItem>? {
        val chosen = if (tag != null) item(tag) else buildJsonObject { put("id", ""); put("title", "默认") }
        val answer = invoke("getRecommendSheetsByTag", chosen, JsonPrimitive(1)) ?: return null
        return objects(list(answer)).mapNotNull { sheet(it) }.distinctBy { it.id }
    }

    /** The playlist tags, pinned ones first, then each group. */
    suspend fun recommendTags(): List<PluginTag>? {
        val answer = invoke("getRecommendSheetTags") ?: return null
        val root = answer as? JsonObject ?: return emptyList()
        val items = objects(root["pinned"] as? JsonArray) +
            objects(root["data"] as? JsonArray).flatMap { objects(it["data"] as? JsonArray) }
        return items.mapNotNull { o ->
            val id = o.str("id").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
            val title = o.str("title").trim().ifEmpty { o.str("name").trim() }
            if (title.isEmpty()) null else PluginTag(id, title, o.toString())
        }.distinctBy { it.id }
    }

    /** `importMusicSheet`: the song items of a shared playlist link; empty when the link is not one it knows. */
    suspend fun importSheet(urlLike: String): List<JsonObject>? {
        val answer = invoke("importMusicSheet", JsonPrimitive(urlLike)) ?: return null
        return objects(list(answer))
    }

    /** One page of a chart (`getTopListDetail`) or a playlist (`getMusicSheetInfo`). */
    suspend fun sheetSongs(raw: String, isTopList: Boolean, page: Int): PluginItemPage? =
        musicList(if (isTopList) "getTopListDetail" else "getMusicSheetInfo", raw, page)

    /** One page of an album (`getAlbumInfo`). */
    suspend fun albumSongs(raw: String, page: Int): PluginItemPage? = musicList("getAlbumInfo", raw, page)

    private suspend fun musicList(method: String, raw: String, page: Int): PluginItemPage? {
        val answer = invoke(method, item(raw), JsonPrimitive(page)) ?: return null
        val root = answer as? JsonObject ?: return PluginItemPage(emptyList(), true)
        val items = root["musicList"] as? JsonArray ?: return PluginItemPage(emptyList(), true)
        return PluginItemPage(objects(items), root.flag("isEnd", true))
    }

    /** One page of `getArtistWorks`. */
    suspend fun artistWorks(raw: String, page: Int): PluginItemPage? {
        val answer = invoke("getArtistWorks", item(raw), JsonPrimitive(page), JsonPrimitive("music")) ?: return null
        if (answer is JsonNull) return PluginItemPage(emptyList(), true)
        return PluginItemPage(objects(list(answer)), (answer as? JsonObject)?.flag("isEnd", false) == true)
    }

    /**
     * The plugin's artist search for [name]: the matching artist, else the first artist item; null when there is
     * none or the search fails.
     */
    suspend fun findArtist(name: String): PluginSheetItem? {
        val answer = try {
            invoke("search", JsonPrimitive(name), JsonPrimitive(1), JsonPrimitive("artist"))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return null
        // A plugin without artist search may answer with songs; those carry a title, an artist has only a name.
        val artists = objects(list(answer)).filter { "title" !in it && it.str("name").isNotBlank() && "id" in it }
        val hit = artists.firstOrNull { it.str("name").trim().equals(name, ignoreCase = true) }
            ?: artists.firstOrNull() ?: return null
        return PluginSheetItem(
            id = hit.str("id"),
            title = hit.text("name") ?: name,
            group = "",
            author = null,
            coverUrl = hit.cover("avatar", "artwork", "coverImg"),
            playCount = 0L,
            raw = hit.toString(),
            worksNum = hit.number("worksNum"),
        )
    }

    /** The plugin's `supportedSearchType`; null when it does not say. */
    suspend fun searchTypes(): List<String>? =
        (invoke(MusicFreeInvocation.SEARCH_TYPES) as? JsonArray)?.map { (it as? JsonPrimitive)?.content.orEmpty() }

    /** The album [title] by [artist] found with the plugin's album search; null when it has none. */
    suspend fun findAlbum(title: String, artist: String?): PluginSheetItem? {
        val types = try {
            searchTypes()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (types != null && "album" !in types) return null
        val answer = invoke("search", JsonPrimitive(title), JsonPrimitive(1), JsonPrimitive("album")) ?: return null
        val items = objects(list(answer)).filter {
            "id" in it && (it.str("title").isNotBlank() || it.str("name").isNotBlank())
        }
        fun nameOf(o: JsonObject) = o.str("title").ifBlank { o.str("name") }.trim()
        val sameTitle = items.filter { nameOf(it).equals(title, ignoreCase = true) }
        val hit = sameTitle.firstOrNull { o ->
            artist != null && pluginArtistNames(artist).any { o.str("artist").contains(it, ignoreCase = true) }
        } ?: sameTitle.firstOrNull()
            ?: items.firstOrNull { nameOf(it).contains(title, ignoreCase = true) }
            ?: return null
        return sheet(hit)
    }

    /** One page (1-based) of the comments of the song whose own item is [raw]. */
    suspend fun comments(raw: String, page: Int): CommentPage? {
        val answer = invoke("getMusicComments", item(raw), JsonPrimitive(page)) ?: return null
        val root = answer as? JsonObject ?: return CommentPage(emptyList(), true)
        val items = root["data"] as? JsonArray ?: return CommentPage(emptyList(), true)
        val list = objects(items).mapNotNull(::comment)
        return CommentPage(list, root.flag("isEnd", false) || list.isEmpty())
    }

    private fun comment(o: JsonObject): PluginComment? {
        val body = o.text("comment") ?: return null
        // `createAt` is milliseconds in MusicFree, but some plugins give seconds.
        val at = o.number("createAt").let { if (it in 1..99_999_999_999L) it * 1000 else it }
        return PluginComment(
            id = o.str("id"),
            nickName = o.text("nickName").orEmpty(),
            avatar = o.cover("avatar"),
            text = body,
            likes = o.number("like"),
            createAt = at,
            location = o.text("location"),
            replies = objects(o["replies"] as? JsonArray).mapNotNull(::comment),
        )
    }

    private fun sheet(o: JsonObject, group: String = ""): PluginSheetItem? {
        val id = o.str("id").takeIf { it.isNotBlank() } ?: return null
        val title = o.text("title") ?: o.text("name") ?: return null
        return PluginSheetItem(
            id = id,
            title = title,
            group = group,
            author = o.text("artist"),
            coverUrl = o.cover("coverImg", "artwork", "cover"),
            playCount = o.number("playCount"),
            raw = o.toString(),
        )
    }

    /** Answers are either the list itself or `{ data: [...] }`. */
    private fun list(answer: JsonElement): JsonArray? = answer as? JsonArray ?: (answer as? JsonObject)?.get("data") as? JsonArray

    private fun objects(array: JsonArray?): List<JsonObject> = array?.filterIsInstance<JsonObject>().orEmpty()

    // Like Android's org.json opt* calls: missing is "", a number or boolean reads as its text.
    private fun JsonObject.str(key: String): String = when (val value = get(key)) {
        null -> ""
        is JsonPrimitive -> value.content
        else -> value.toString()
    }

    private fun JsonObject.text(key: String): String? = str(key).trim().takeIf { it.isNotEmpty() && it != "null" }

    private fun JsonObject.number(key: String): Long =
        str(key).let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() } ?: 0L

    private fun JsonObject.flag(key: String, default: Boolean): Boolean = str(key).lowercase().toBooleanStrictOrNull() ?: default

    /** The first of [keys] with a value, as an http(s) address; null when that value is not one. */
    private fun JsonObject.cover(vararg keys: String): String? = keys.firstNotNullOfOrNull { text(it) }
        ?.let { if (it.startsWith("//")) "https:$it" else it }
        ?.takeIf { it.startsWith("http", ignoreCase = true) }
}
