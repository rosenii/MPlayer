package com.rosenii.player.network

import com.rosenii.player.library.MediaEntry
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.*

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
        val data = payload as? JsonArray ?: (payload as? JsonObject)?.get("data") as? JsonArray ?: JsonArray(emptyList())
        val songs = data.filterIsInstance<JsonObject>().mapNotNull { raw ->
            val id = raw.text("id") ?: return@mapNotNull null
            val title = raw.text("title") ?: raw.text("name") ?: id
            val key = "${source.key}:$id"
            val entry = MediaEntry(id = key.hashCode().toLong(), uri = "audiosrc:$key", fileName = title, title = title,
                artist = raw.text("artist"), album = raw.text("album"),
                durationMs = ((raw.text("duration")?.toDoubleOrNull() ?: 0.0) * 1000).toLong().coerceAtLeast(0L),
                dateAddedMs = 0, sizeBytes = 0, mimeType = null, folderPath = "", folderName = "", isVideo = false,
                artwork = raw.text("artwork")?.let { if (it.startsWith("//")) "https:$it" else it })
            Song(id, entry, raw)
        }.distinctBy { it.id }
        return Page(songs, songs.isEmpty() || (payload as? JsonObject)?.text("isEnd") == "true")
    }

    /** Lyrics of [song] (with the plugin's translation behind the marker line), or null when there are none. */
    suspend fun lyric(source: Source, song: Song): String? = pluginLyrics(
        itemRawLrc = song.raw.text("rawLrc"),
        itemLrc = song.raw.text("lrc"),
        itemTranslation = song.raw.text("translation"),
        ask = {
            try {
                (runtime.invoke(source.script, "getLyric", buildJsonArray { add(song.raw) }) as? JsonObject)?.let {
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

    suspend fun resolve(source: Source, song: Song, quality: String = "standard"): String {
        val result = runtime.invoke(source.script, "getMediaSource", buildJsonArray { add(song.raw); add(quality) })
        val url = (result as? JsonObject)?.text("url") ?: (result as? JsonPrimitive)?.contentOrNull ?: error("Missing stream")
        return url.trim().let { if (it.startsWith("//")) "https:$it" else it }.also { require(SubscriptionContent.remote(it)) }
    }
}
