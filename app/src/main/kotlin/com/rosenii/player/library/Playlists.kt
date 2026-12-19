package com.rosenii.player.library

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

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

/**
 * Persistent playlists. A playlist can hold thousands of songs (each with the plugin's own item), too much for
 * SharedPreferences, so they live in one JSON file that is rewritten on a background thread after every change.
 * Newest playlists come first.
 */
@Stable
class PlaylistStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, FILE_NAME)

    /**
     * Empty until the file has been read: it can hold thousands of songs, and reading it on the main thread delayed
     * the cold start. Playlists made before that moment are kept and joined with the stored ones ([merge]).
     */
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set

    /** False until [merge] ran; nothing is written before, so the stored playlists cannot be overwritten. */
    @Volatile
    private var loaded = false

    init {
        writer.execute {
            val stored = load()
            Handler(Looper.getMainLooper()).post { merge(stored) }
        }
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
        val now = System.currentTimeMillis()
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

    fun removeSong(id: Long, songKey: String) = update(id) { playlist ->
        playlist.copy(songs = playlist.songs.filterNot { it.key == songKey })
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
                    next.copy(updatedAt = System.currentTimeMillis())
                }
            }
        }
        if (!changed) return
        playlists = updated
        persist()
    }

    private fun load(): List<Playlist> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(file.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val id = json.optLong(KEY_ID, 0L)
                    if (id == 0L) continue
                    val songs = json.optJSONArray(KEY_SONGS)
                    add(
                        Playlist(
                            id = id,
                            name = json.optString(KEY_NAME, ""),
                            coverUrl = json.optString(KEY_COVER, "").takeIf { it.isNotEmpty() },
                            createdAt = json.optLong(KEY_CREATED, 0L),
                            updatedAt = json.optLong(KEY_UPDATED, 0L),
                            sourceUrl = json.optString(KEY_SOURCE_URL, ""),
                            songs = buildList {
                                if (songs != null) {
                                    for (j in 0 until songs.length()) {
                                        val song = songs.optJSONObject(j)?.let { songOf(it) } ?: continue
                                        add(song)
                                    }
                                }
                            },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        if (!loaded) return
        val snapshot = playlists
        // One writer thread keeps the writes in order; the file is replaced as a whole, so a crash never leaves half of it.
        writer.execute {
            runCatching {
                val array = JSONArray()
                snapshot.forEach { playlist ->
                    val songs = JSONArray()
                    playlist.songs.forEach { songs.put(songJson(it)) }
                    array.put(
                        JSONObject()
                            .put(KEY_ID, playlist.id)
                            .put(KEY_NAME, playlist.name)
                            .put(KEY_COVER, playlist.coverUrl.orEmpty())
                            .put(KEY_CREATED, playlist.createdAt)
                            .put(KEY_UPDATED, playlist.updatedAt)
                            .put(KEY_SOURCE_URL, playlist.sourceUrl)
                            .put(KEY_SONGS, songs),
                    )
                }
                val temp = File(file.parentFile, "$FILE_NAME.tmp")
                temp.writeText(array.toString())
                if (!temp.renameTo(file)) {
                    file.writeText(array.toString())
                    temp.delete()
                }
            }
        }
    }

    private fun songJson(item: FavoriteItem): JSONObject = JSONObject()
        .put(KEY_KIND, item.kind.name)
        .put(KEY_NAME, item.name)
        .put(KEY_TARGET, item.target)
        .put(KEY_SITE, item.siteKey)
        .put(KEY_ARTIST, item.artist.orEmpty())
        .put(KEY_THUMB, item.thumbnailUri.orEmpty())
        .put(KEY_EXTRA, item.extra)
        .put(KEY_ADDED, item.addedAt)

    private fun songOf(json: JSONObject): FavoriteItem? {
        val kind = FavoriteKind.entries.firstOrNull { it.name == json.optString(KEY_KIND) } ?: return null
        val target = json.optString(KEY_TARGET, "")
        if (target.isEmpty()) return null
        return FavoriteItem(
            kind = kind,
            name = json.optString(KEY_NAME, target),
            target = target,
            siteKey = json.optString(KEY_SITE, ""),
            artist = json.optString(KEY_ARTIST, "").takeIf { it.isNotEmpty() },
            thumbnailUri = json.optString(KEY_THUMB, "").takeIf { it.isNotEmpty() },
            extra = json.optString(KEY_EXTRA, ""),
            addedAt = json.optLong(KEY_ADDED, 0L),
        )
    }

    private companion object {
        const val FILE_NAME = "playlists.json"
        val writer = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "playlist-writer").apply { isDaemon = true } }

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
