package com.rosenii.player.library

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.KeyValueStore
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A user playlist. Its songs are [FavoriteItem]s ([FavoriteKind.LocalMedia] for a file of the library,
 * [FavoriteKind.NetworkSong] for a song of a music source), so a playlist plays through exactly the same code as the
 * Music tab of "My favorites".
 *
 * [coverUrl] is the cover the playlist came with (an imported one); null means the cover is made of the first four
 * songs' covers. [sourceUrl] is the share link an imported playlist came from, blank for one made by hand.
 */
@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val sourceUrl: String = "",
    val songs: List<FavoriteItem> = emptyList(),
)

/** Where the playlists' JSON lives. [save] calls must be written in order. */
interface PlaylistStorage {
    /** Reads and [parse]s the stored text, possibly off the main thread, then [deliver]s on the main thread. */
    fun <T> load(parse: (String?) -> T, deliver: (T) -> Unit)

    fun save(produce: () -> String)
}

/**
 * Persistent playlists. A playlist can hold thousands of songs (each with the plugin's own item), too much for
 * SharedPreferences, so they live in one JSON file that is rewritten on a background thread after every change.
 * Newest playlists come first.
 */
@Stable
class PlaylistStore(private val storage: PlaylistStorage) {
    /**
     * Empty until the file has been read: it can hold thousands of songs, and reading it on the main thread delayed
     * the cold start. Playlists made before that moment are kept and joined with the stored ones ([merge]).
     */
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set

    /** False until [merge] ran; nothing is written before, so the stored playlists cannot be overwritten. */
    private var loaded = false

    init {
        storage.load(::parse, ::merge)
    }

    private fun merge(stored: List<Playlist>) {
        val known = stored.mapTo(HashSet()) { it.id }
        val madeMeanwhile = playlists.filter { it.id !in known }
        playlists = madeMeanwhile + stored
        loaded = true
        if (madeMeanwhile.isNotEmpty()) persist()
    }

    fun get(id: Long): Playlist? = playlists.firstOrNull { it.id == id }

    /** An empty playlist called [name]. */
    fun create(name: String): Playlist = add(name = name, coverUrl = null, songs = emptyList(), sourceUrl = "")

    /** A playlist with [songs], e.g. an imported one; [coverUrl] null lets the cover be made of the songs' covers. */
    fun add(name: String, coverUrl: String?, songs: List<FavoriteItem>, sourceUrl: String): Playlist {
        val now = epochMillis()
        var id = now
        while (playlists.any { it.id == id }) id++
        val playlist = Playlist(
            id = id,
            name = name.trim(),
            coverUrl = coverUrl?.takeIf { it.isNotBlank() },
            createdAt = now,
            updatedAt = now,
            sourceUrl = sourceUrl,
            songs = songs.distinctBy { it.key },
        )
        playlists = listOf(playlist) + playlists
        persist()
        return playlist
    }

    fun rename(id: Long, name: String) = update(id) { it.copy(name = name.trim()) }

    fun delete(id: Long) {
        val updated = playlists.filterNot { it.id == id }
        if (updated.size == playlists.size) return
        playlists = updated
        persist()
    }

    /** Appends [songs] that the playlist does not hold yet. */
    fun addSongs(id: Long, songs: List<FavoriteItem>) = update(id) { playlist ->
        val known = playlist.songs.mapTo(HashSet()) { it.key }
        val fresh = songs.filter { known.add(it.key) }
        if (fresh.isEmpty()) playlist else playlist.copy(songs = playlist.songs + fresh)
    }

    /**
     * Replaces the songs that came from [sourceUrl] with a fresh import while keeping songs the user added by hand
     * (local files / favorites) and the playlist's own name and id.
     */
    fun refreshImported(id: Long, coverUrl: String?, songs: List<FavoriteItem>, sourceUrl: String): Playlist? {
        update(id) { playlist ->
            val local = playlist.songs.filter { it.kind != FavoriteKind.NetworkSong }
            playlist.copy(
                coverUrl = coverUrl?.takeIf { it.isNotBlank() } ?: playlist.coverUrl,
                sourceUrl = sourceUrl.ifBlank { playlist.sourceUrl },
                songs = (songs + local).distinctBy { it.key },
            )
        }
        return get(id)
    }

    fun removeSong(id: Long, songKey: String) = update(id) { playlist ->
        playlist.copy(songs = playlist.songs.filterNot { it.key == songKey })
    }

    /** Points every playlist at a new target of a renamed file (iOS identifies files by name). */
    fun retargetSong(oldKey: String, newTarget: String, newName: String) {
        playlists.filter { list -> list.songs.any { it.key == oldKey } }.forEach { list ->
            update(list.id) { playlist ->
                playlist.copy(
                    songs = playlist.songs.map { if (it.key == oldKey) it.copy(target = newTarget, name = newName) else it },
                )
            }
        }
    }

    fun removeSongsWhere(predicate: (FavoriteItem) -> Boolean) {
        playlists.forEach { list -> update(list.id) { it.copy(songs = it.songs.filterNot(predicate)) } }
    }

    /** Adds already stored playlists (data migration), keeping their ids and dates. */
    fun restore(stored: List<Playlist>) {
        val known = playlists.mapTo(HashSet()) { it.id }
        playlists = playlists + stored.filter { known.add(it.id) }
        persist()
    }

    private fun update(id: Long, change: (Playlist) -> Playlist) {
        var changed = false
        val updated = playlists.map { playlist ->
            if (playlist.id != id) {
                playlist
            } else {
                val next = change(playlist)
                if (next == playlist) {
                    playlist
                } else {
                    changed = true
                    next.copy(updatedAt = epochMillis())
                }
            }
        }
        if (!changed) return
        playlists = updated
        persist()
    }

    private fun parse(raw: String?): List<Playlist> {
        if (raw == null) return emptyList()
        return runCatching {
            parseJsonObjects(raw).mapNotNull { json ->
                val id = json.long(KEY_ID)
                if (id == 0L) return@mapNotNull null
                Playlist(
                    id = id,
                    name = json.str(KEY_NAME),
                    coverUrl = json.str(KEY_COVER).takeIf { it.isNotEmpty() },
                    createdAt = json.long(KEY_CREATED),
                    updatedAt = json.long(KEY_UPDATED),
                    sourceUrl = json.str(KEY_SOURCE_URL),
                    songs = (json[KEY_SONGS] as? JsonArray)?.filterIsInstance<JsonObject>()?.mapNotNull(::songOf).orEmpty(),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        if (!loaded) return
        val snapshot = playlists
        storage.save {
            JsonArray(
                snapshot.map { playlist ->
                    buildJsonObject {
                        put(KEY_ID, playlist.id)
                        put(KEY_NAME, playlist.name)
                        put(KEY_COVER, playlist.coverUrl.orEmpty())
                        put(KEY_CREATED, playlist.createdAt)
                        put(KEY_UPDATED, playlist.updatedAt)
                        put(KEY_SOURCE_URL, playlist.sourceUrl)
                        put(KEY_SONGS, JsonArray(playlist.songs.map(::songJson)))
                    }
                },
            ).toString()
        }
    }

    private fun songJson(item: FavoriteItem): JsonObject = buildJsonObject {
        put(KEY_KIND, item.kind.name)
        put(KEY_NAME, item.name)
        put(KEY_TARGET, item.target)
        put(KEY_SITE, item.siteKey)
        put(KEY_ARTIST, item.artist.orEmpty())
        put(KEY_THUMB, item.thumbnailUri.orEmpty())
        put(KEY_EXTRA, item.extra)
        put(KEY_ADDED, item.addedAt)
    }

    private fun songOf(json: JsonObject): FavoriteItem? {
        val kind = FavoriteKind.entries.firstOrNull { it.name == json.str(KEY_KIND) } ?: return null
        val target = json.str(KEY_TARGET)
        if (target.isEmpty()) return null
        return FavoriteItem(
            kind = kind,
            name = json.str(KEY_NAME, target),
            target = target,
            siteKey = json.str(KEY_SITE),
            artist = json.str(KEY_ARTIST).takeIf { it.isNotEmpty() },
            thumbnailUri = json.str(KEY_THUMB).takeIf { it.isNotEmpty() },
            extra = json.str(KEY_EXTRA),
            addedAt = json.long(KEY_ADDED),
        )
    }

    private companion object {
        const val KEY_ID = "id"
        const val KEY_NAME = "name"
        const val KEY_COVER = "cover"
        const val KEY_CREATED = "created"
        const val KEY_UPDATED = "updated"
        const val KEY_SOURCE_URL = "sourceUrl"
        const val KEY_SONGS = "songs"
        const val KEY_KIND = "kind"
        const val KEY_TARGET = "target"
        const val KEY_SITE = "site"
        const val KEY_ARTIST = "artist"
        const val KEY_THUMB = "thumb"
        const val KEY_EXTRA = "extra"
        const val KEY_ADDED = "added"
    }
}
