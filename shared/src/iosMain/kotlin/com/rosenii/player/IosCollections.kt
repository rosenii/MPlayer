package com.rosenii.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One favorite of the local iOS library (the files live in Documents/Media, identified by their file name). */
@Immutable
data class LocalFavorite(
    val fileName: String,
    val addedAtMs: Long,
)

/** A user playlist of local files, newest first. Songs are file names, so a renamed file keeps its place. */
@Immutable
data class LocalPlaylist(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val fileNames: List<String> = emptyList(),
)

/**
 * Favorites and playlists for the imported library. Kept in UserDefaults as escaped line lists: a user-curated set is
 * small, and plain text needs no JSON implementation in common code (the Android app uses the same model with JSON).
 */
@Stable
class IosCollections(private val store: KeyValueStore) {
    var favorites by mutableStateOf(readFavorites())
        private set

    var playlists by mutableStateOf(readPlaylists())
        private set

    fun isFavorite(fileName: String): Boolean = favorites.any { it.fileName == fileName }

    fun toggleFavorite(fileName: String, nowMs: Long) {
        favorites = if (isFavorite(fileName)) {
            favorites.filterNot { it.fileName == fileName }
        } else {
            listOf(LocalFavorite(fileName, nowMs)) + favorites
        }
        writeFavorites()
    }

    fun removeFavorite(fileName: String) {
        val next = favorites.filterNot { it.fileName == fileName }
        if (next.size != favorites.size) {
            favorites = next
            writeFavorites()
        }
    }

    fun createPlaylist(name: String, nowMs: Long): LocalPlaylist {
        var id = nowMs
        while (playlists.any { it.id == id }) id++
        val playlist = LocalPlaylist(id, name.trim().ifEmpty { "Playlist" }, nowMs, nowMs)
        playlists = listOf(playlist) + playlists
        writePlaylists()
        return playlist
    }

    fun renamePlaylist(id: Long, name: String, nowMs: Long) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        playlists = playlists.map {
            if (it.id == id) it.copy(name = clean, updatedAtMs = nowMs) else it
        }
        writePlaylists()
    }

    fun deletePlaylist(id: Long) {
        val next = playlists.filterNot { it.id == id }
        if (next.size != playlists.size) {
            playlists = next
            writePlaylists()
        }
    }

    fun addToPlaylist(id: Long, fileNames: List<String>, nowMs: Long) {
        val fresh = fileNames.filter { it.isNotBlank() }.distinct()
        if (fresh.isEmpty()) return
        var changed = false
        playlists = playlists.map { playlist ->
            if (playlist.id != id) return@map playlist
            val known = playlist.fileNames.toMutableSet()
            val added = fresh.filter { known.add(it) }
            if (added.isEmpty()) return@map playlist
            changed = true
            playlist.copy(fileNames = playlist.fileNames + added, updatedAtMs = nowMs)
        }
        if (changed) writePlaylists()
    }

    fun removeFromPlaylist(id: Long, fileName: String, nowMs: Long) {
        var changed = false
        playlists = playlists.map { playlist ->
            if (playlist.id != id || fileName !in playlist.fileNames) return@map playlist
            changed = true
            playlist.copy(fileNames = playlist.fileNames.filterNot { it == fileName }, updatedAtMs = nowMs)
        }
        if (changed) writePlaylists()
    }

    fun playlistsContaining(fileName: String): List<LocalPlaylist> = playlists.filter { fileName in it.fileNames }

    /** Keeps favorites and playlists pointing at a renamed file. */
    fun renameFile(oldName: String, newName: String) {
        if (oldName == newName) return
        var changed = false
        val nextFavorites = favorites.map {
            if (it.fileName == oldName) {
                changed = true
                it.copy(fileName = newName)
            } else {
                it
            }
        }
        if (nextFavorites != favorites) favorites = nextFavorites
        val nextPlaylists = playlists.map { playlist ->
            if (oldName !in playlist.fileNames) return@map playlist
            changed = true
            playlist.copy(fileNames = playlist.fileNames.map { if (it == oldName) newName else it })
        }
        if (nextPlaylists != playlists) playlists = nextPlaylists
        if (changed) {
            writeFavorites()
            writePlaylists()
        }
    }

    /** Drops a deleted file from favorites and every playlist. */
    fun removeFile(fileName: String) {
        var changed = false
        val nextFavorites = favorites.filterNot { it.fileName == fileName }
        if (nextFavorites.size != favorites.size) {
            favorites = nextFavorites
            changed = true
        }
        val nextPlaylists = playlists.map { playlist ->
            if (fileName !in playlist.fileNames) return@map playlist
            changed = true
            playlist.copy(fileNames = playlist.fileNames.filterNot { it == fileName })
        }
        if (nextPlaylists != playlists) playlists = nextPlaylists
        if (changed) {
            writeFavorites()
            writePlaylists()
        }
    }

    /** Drops everything that points at the local library (used when all imported media is removed). */
    fun clearAll() {
        favorites = emptyList()
        playlists = playlists.map { it.copy(fileNames = emptyList()) }
        writeFavorites()
        writePlaylists()
    }

    private fun readFavorites(): List<LocalFavorite> =
        (store.getString(KEY_FAVORITES, null) ?: "").lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 2) return@mapNotNull null
            val name = unescape(p[0]).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            LocalFavorite(name, p[1].toLongOrNull() ?: 0L)
        }

    private fun writeFavorites() {
        val text = favorites.joinToString("\n") { "${escape(it.fileName)}\t${it.addedAtMs}" }
        store.edit().putString(KEY_FAVORITES, text).apply()
    }

    private fun readPlaylists(): List<LocalPlaylist> =
        (store.getString(KEY_PLAYLISTS, null) ?: "").lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) return@mapNotNull null
            val id = p[0].toLongOrNull() ?: return@mapNotNull null
            LocalPlaylist(
                id = id,
                name = unescape(p[1]),
                createdAtMs = p[2].toLongOrNull() ?: 0L,
                updatedAtMs = p[3].toLongOrNull() ?: 0L,
                fileNames = p.drop(4).map { unescape(it) }.filter { it.isNotEmpty() },
            )
        }

    private fun writePlaylists() {
        val text = playlists.joinToString("\n") { playlist ->
            buildList {
                add(playlist.id.toString())
                add(escape(playlist.name))
                add(playlist.createdAtMs.toString())
                add(playlist.updatedAtMs.toString())
                playlist.fileNames.forEach { add(escape(it)) }
            }.joinToString("\t")
        }
        store.edit().putString(KEY_PLAYLISTS, text).apply()
    }

    private fun escape(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '%' -> append("%25")
                '\t' -> append("%09")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(ch)
            }
        }
    }

    private fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            if (value[i] == '%' && i + 2 < value.length) {
                val code = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (code != null) {
                    append(code.toChar())
                    i += 3
                    continue
                }
            }
            append(value[i])
            i++
        }
    }

    private companion object {
        const val KEY_FAVORITES = "local_favorites_v1"
        const val KEY_PLAYLISTS = "local_playlists_v1"
    }
}
