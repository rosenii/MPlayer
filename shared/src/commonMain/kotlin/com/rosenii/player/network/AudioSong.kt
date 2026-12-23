package com.rosenii.player.network

import com.rosenii.player.library.MediaEntry
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One song found by a music-source (MusicFree) plugin; [raw] is the plugin's own item, handed back to it to resolve the stream. */
data class AudioSong(
    val source: AudioSource,
    val id: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val coverUrl: String?,
    val durationMs: Long,
    val raw: String,
    /** Only carries what a card shows; its uri is a unique list key (the real stream is resolved when played). */
    val entry: MediaEntry,
)

/** One plugin item as a song; null when it has no id. */
fun audioSongOf(source: AudioSource, item: JsonObject): AudioSong? {
    val (id, entry) = pluginSongEntry(source.key, source.name, item) ?: return null
    return AudioSong(
        source = source,
        id = id,
        title = entry.title,
        artist = entry.artist,
        album = entry.album,
        coverUrl = pluginCoverUrl(item.field("artwork")),
        durationMs = entry.durationMs,
        raw = item.toString(),
        entry = entry,
    )
}

/** The songs of one search page of the source [source]. */
fun MusicFreeClient.Page.audioSongs(source: AudioSource): List<AudioSong> = songs.mapNotNull { audioSongOf(source, it.raw) }

/** The plugin's id of [item] and the card entry it makes; null when it has no id. */
internal fun pluginSongEntry(sourceKey: String, folder: String, item: JsonObject): Pair<String, MediaEntry>? {
    val id = item.field("id").takeIf { it.isNotBlank() } ?: return null
    val title = item.field("title").ifBlank { item.field("name") }.ifBlank { id }
    val key = "$sourceKey:$id"
    return id to MediaEntry(
        id = key.hashCode().toLong(),
        uri = "audiosrc:$key",
        fileName = title,
        title = title,
        artist = item.field("artist").takeIf { it.isNotBlank() && it != "null" },
        album = item.field("album").takeIf { it.isNotBlank() && it != "null" },
        durationMs = ((item.field("duration").toDoubleOrNull() ?: 0.0) * 1000).toLong().coerceAtLeast(0L),
        dateAddedMs = 0L,
        sizeBytes = 0L,
        mimeType = null,
        folderPath = folder,
        folderName = folder,
        isVideo = false,
    )
}

internal fun pluginCoverUrl(value: String): String? = value.trim()
    .takeIf { it.startsWith("http") || it.startsWith("//") }
    ?.let { if (it.startsWith("//")) "https:$it" else it }

/** Like org.json's `optString`: a number reads as its text; a missing or null value is "". */
private fun JsonObject.field(key: String): String = when (val value = get(key)) {
    null, JsonNull -> ""
    is JsonPrimitive -> value.content
    else -> value.toString()
}
