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

    suspend fun search(source: Source, query: String, page: Int): Page {
        require(query.isNotBlank() && page > 0)
        val payload = runtime.invoke(source.script, "search", buildJsonArray { add(query.trim()); add(page); add("music") })
        check((payload as? JsonPrimitive)?.contentOrNull != MusicFreeInvocation.UNSUPPORTED) { "Plugin cannot search" }
        val data = payload as? JsonArray ?: (payload as? JsonObject)?.get("data") as? JsonArray ?: JsonArray(emptyList())
        val songs = data.filterIsInstance<JsonObject>().mapNotNull { raw ->
            val id = raw.text("id") ?: return@mapNotNull null
            val title = raw.text("title") ?: raw.text("name") ?: id
            val key = "${source.key}:$id"
            val entry = MediaEntry(id = key.hashCode().toLong(), uri = "audiosrc:$key", fileName = title, title = title,
                artist = raw.text("artist")?.takeIf { it != "null" }, album = raw.text("album")?.takeIf { it != "null" },
                durationMs = ((raw.text("duration")?.toDoubleOrNull() ?: 0.0) * 1000).toLong().coerceAtLeast(0L),
                dateAddedMs = 0, sizeBytes = 0, mimeType = null, folderPath = "", folderName = "", isVideo = false,
                artwork = coverUrl(raw.text("artwork")))
            Song(id, entry, raw)
        }.distinctBy { it.id }
        return Page(songs, songs.isEmpty() || (payload as? JsonObject)?.text("isEnd") == "true")
    }

    private fun coverUrl(value: String?): String? = value?.trim()
        ?.takeIf { it.startsWith("http") || it.startsWith("//") }
        ?.let { if (it.startsWith("//")) "https:$it" else it }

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

    /** The cover the plugin's `getMusicInfo` knows for [item]; null when it has none. */
    suspend fun artwork(source: Source, item: JsonObject): String? =
        (runtime.invoke(source.script, "getMusicInfo", buildJsonArray { add(item) }) as? JsonObject)
            ?.let { coverUrl(it.text("artwork")) }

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
    suspend fun resolve(source: Source, song: Song, quality: String = "standard"): String {
        val order = listOf(quality) + listOf("standard", "high", "low", "super").filter { it != quality }
        val url = media(source, song.raw, order)?.url ?: error("Missing stream")
        require(SubscriptionContent.remote(url))
        return url
    }
}
