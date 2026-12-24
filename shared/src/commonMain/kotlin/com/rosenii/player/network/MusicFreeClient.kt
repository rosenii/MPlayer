package com.rosenii.player.network

import com.rosenii.player.library.MediaEntry
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.*

/** A resolved stream of a plugin song. */
data class PluginMedia(val url: String, val headers: Map<String, String>)

class MusicFreeClient(private val runtime: MusicFreeRuntime, private val fetch: suspend (String) -> String) {
    data class Song(val id: String, val entry: MediaEntry, val raw: JsonObject)
    data class Page(val songs: List<Song>, val end: Boolean)
    class Source(val key: String, val script: String)

    suspend fun load(subscription: Subscription, plugin: MusicPlugin): Source {
        require(subscription.enabled && plugin in subscription.plugins && plugin.pluginKey !in subscription.disabledPlugins)
        val script = if (plugin.url.isBlank()) subscription.address else {
            require(SubscriptionContent.remote(plugin.url))
            fetch(plugin.url)
        }
        require(script.isNotBlank() && script.length <= 4_194_304)
        return Source("${subscription.id}:${plugin.pluginKey}", script)
    }

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /** The script of [source] as listed by [AudioSources]. */
    suspend fun load(source: AudioSource): Source {
        val url = source.plugin.url
        val script = if (url.isBlank()) source.subscriptionAddress else {
            require(SubscriptionContent.remote(url))
            fetch(url)
        }
        require(script.isNotBlank() && script.length <= 4_194_304)
        return Source(source.key, script)
    }

    suspend fun search(source: Source, query: String, page: Int): Page {
        require(query.isNotBlank() && page > 0)
        val payload = runtime.invoke(source.script, "search", buildJsonArray { add(query.trim()); add(page); add("music") })
        check((payload as? JsonPrimitive)?.contentOrNull != MusicFreeInvocation.UNSUPPORTED) { "Plugin cannot search" }
        val data = payload as? JsonArray ?: (payload as? JsonObject)?.get("data") as? JsonArray ?: JsonArray(emptyList())
        val songs = data.filterIsInstance<JsonObject>().mapNotNull { raw ->
            val (id, entry) = pluginSongEntry(source.key, "", raw) ?: return@mapNotNull null
            Song(id, entry.copy(artwork = pluginCoverUrl(raw.text("artwork").orEmpty())), raw)
        }.distinctBy { it.id }
        return Page(songs, songs.isEmpty() || (payload as? JsonObject)?.text("isEnd") == "true")
    }

    /**
     * `importMusicSheet`: the songs of a shared playlist link, read by the plugin itself. Null when it cannot import
     * playlists or the answer has no list; empty when the link is not one of its platform or the playlist is empty.
     */
    suspend fun importSheet(source: Source, urlLike: String): List<Song>? {
        val answer = runtime.invoke(source.script, "importMusicSheet", buildJsonArray { add(urlLike) }) ?: return null
        val data = when (answer) {
            is JsonArray -> answer
            is JsonObject -> answer["data"] as? JsonArray ?: answer["songs"] as? JsonArray
            else -> null
        } ?: return null
        return data.filterIsInstance<JsonObject>().mapNotNull { raw ->
            val (id, entry) = pluginSongEntry(source.key, "", raw) ?: return@mapNotNull null
            Song(id, entry.copy(artwork = pluginCoverUrl(raw.text("artwork").orEmpty())), raw)
        }.distinctBy { it.id }
    }

    /** Lyrics of the song whose own item is [item] (with the plugin's translation), or null when there are none. */
    suspend fun lyric(source: Source, item: JsonObject): String? = pluginLyrics(
        itemRawLrc = item.text("rawLrc"),
        itemLrc = item.text("lrc"),
        itemTranslation = item.text("translation"),
        ask = {
            try {
                (runtime.invoke(source.script, "getLyric", buildJsonArray { add(item) }) as? JsonObject)?.let {
                    PluginLyricAnswer(it.text("rawLrc"), it.text("lrc"), it.text("translation"))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        },
        download = { fetch(it) },
    )

    suspend fun lyric(source: Source, song: Song): String? = lyric(source, song.raw)

    suspend fun catalogTopLists(source: Source): List<PluginSheetItem>? =
        MusicFreeCatalog(runtime, source.script).topLists()

    suspend fun catalogRecommendSheets(source: Source, tag: String? = null): List<PluginSheetItem>? =
        MusicFreeCatalog(runtime, source.script).recommendSheets(tag)

    suspend fun catalogRecommendTags(source: Source): List<PluginTag>? =
        MusicFreeCatalog(runtime, source.script).recommendTags()

    suspend fun catalogSheetSongs(source: Source, raw: String, isTopList: Boolean, page: Int): PluginItemPage? =
        MusicFreeCatalog(runtime, source.script).sheetSongs(raw, isTopList, page)

    suspend fun catalogAlbumSongs(source: Source, raw: String, page: Int): PluginItemPage? =
        MusicFreeCatalog(runtime, source.script).albumSongs(raw, page)

    suspend fun catalogArtistWorks(source: Source, raw: String, page: Int): PluginItemPage? =
        MusicFreeCatalog(runtime, source.script).artistWorks(raw, page)

    suspend fun catalogFindArtist(source: Source, name: String): PluginSheetItem? =
        MusicFreeCatalog(runtime, source.script).findArtist(name)

    suspend fun catalogFindAlbum(source: Source, title: String, artist: String?): PluginSheetItem? =
        MusicFreeCatalog(runtime, source.script).findAlbum(title, artist)

    /** One page (1-based) of the comments of the song whose own item is [item]; null when the plugin has no comments. */
    suspend fun comments(source: Source, item: JsonObject, page: Int): CommentPage? =
        MusicFreeCatalog(runtime, source.script).comments(item.toString(), page)

    /** The cover the plugin's `getMusicInfo` knows for [item]; null when it has none. */
    suspend fun artwork(source: Source, item: JsonObject): String? =
        (runtime.invoke(source.script, "getMusicInfo", buildJsonArray { add(item) }) as? JsonObject)
            ?.let { pluginCoverUrl(it.text("artwork").orEmpty()) }

    /** The stream of [item] at the first of [qualities] the plugin has; null when it has none. */
    suspend fun media(source: Source, item: JsonObject, qualities: List<String>): PluginMedia? {
        val args = buildJsonArray {
            add(item)
            add(buildJsonArray { qualities.forEach { add(it) } })
        }
        val result = runtime.invoke(source.script, MusicFreeInvocation.RESOLVE_MEDIA, args) as? JsonObject ?: return null
        val url = result.text("url")?.trim() ?: return null
        val headers = LinkedHashMap<String, String>()
        (result["headers"] as? JsonObject)?.forEach { (name, value) ->
            (value as? JsonPrimitive)?.contentOrNull?.let { headers[name] = it }
        }
        result.text("userAgent")?.let { headers["User-Agent"] = it }
        return PluginMedia(if (url.startsWith("//")) "https:$url" else url, headers)
    }

    /** The stream address only, for players that take no request headers. */
    suspend fun resolve(source: Source, song: Song, quality: String = "standard"): String = resolve(source, song.raw, quality)

    suspend fun resolve(source: Source, item: JsonObject, quality: String = "standard"): String {
        val order = listOf(quality) + listOf("standard", "high", "low", "super").filter { it != quality }
        val url = media(source, item, order)?.url ?: error("Missing stream")
        require(SubscriptionContent.remote(url))
        return url
    }
}
