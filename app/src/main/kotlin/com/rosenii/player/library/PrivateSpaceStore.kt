package com.rosenii.player.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Parent id of everything that sits directly in the private space (not inside a private folder). */
const val PRIVATE_ROOT = ""

/**
 * A folder / video / music file that was moved into the private space. It reuses [FavoriteItem] (and so its
 * stable [FavoriteItem.key]), which lets every screen ask "is this private?" with the same key it uses for
 * favorites. [parentId] is [PRIVATE_ROOT] or the id of the [PrivateFolder] it was imported into.
 */
@Immutable
data class PrivateItem(
    val item: FavoriteItem,
    val parentId: String = PRIVATE_ROOT,
)

/** A folder created inside the private space; it only exists here and is not a folder on the device. */
@Immutable
data class PrivateFolder(
    val id: String,
    val name: String,
    val parentId: String = PRIVATE_ROOT,
    val addedAt: Long = 0L,
)

/**
 * Persistent private space. Items kept here are hidden from Home, Media, search, favorites and recents (the
 * app filters them out with [keys]); they only show up inside the private space page. Stored in
 * SharedPreferences like [FavoritesStore].
 */
@Stable
class PrivateSpaceStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var items by mutableStateOf(loadItems())
        private set

    var folders by mutableStateOf(loadFolders())
        private set

    fun isPrivate(key: String): Boolean = items.any { it.item.key == key }

    /** Adds [list] to the folder [parentId]; items that are already private are left where they are. */
    fun add(list: List<FavoriteItem>, parentId: String = PRIVATE_ROOT) {
        val known = items.mapTo(HashSet()) { it.item.key }
        val now = System.currentTimeMillis()
        val added = list
            .filter { known.add(it.key) }
            .map { PrivateItem(it.copy(addedAt = now), parentId) }
        if (added.isEmpty()) return
        items = added + items
        persist()
    }

    /** The "Add to private space" switch of the Manage dialog. */
    fun setPrivate(item: FavoriteItem, private: Boolean) {
        if (private) add(listOf(item)) else remove(item.key)
    }

    fun remove(key: String) {
        val updated = items.filterNot { it.item.key == key }
        if (updated.size == items.size) return
        items = updated
        persist()
    }

    fun removeAll(keys: Set<String>) {
        if (keys.isEmpty()) return
        val updated = items.filterNot { it.item.key in keys }
        if (updated.size == items.size) return
        items = updated
        persist()
    }

    fun createFolder(name: String, parentId: String = PRIVATE_ROOT) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        folders = listOf(
            PrivateFolder(
                id = UUID.randomUUID().toString(),
                name = clean,
                parentId = parentId,
                addedAt = System.currentTimeMillis(),
            ),
        ) + folders
        persist()
    }

    fun renameFolder(id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val updated = folders.map { if (it.id == id) it.copy(name = clean) else it }
        if (updated == folders) return
        folders = updated
        persist()
    }

    /** Deletes a private folder with everything in it; its files go back to the normal library. */
    fun removeFolder(id: String) {
        val doomed = HashSet<String>().apply { add(id) }
        var grew = true
        while (grew) {
            grew = false
            folders.forEach { if (it.parentId in doomed && doomed.add(it.id)) grew = true }
        }
        folders = folders.filterNot { it.id in doomed }
        items = items.filterNot { it.parentId in doomed }
        persist()
    }

    /** Drops what was imported from a network source that was deleted. */
    fun removeSource(sourceId: Long) {
        val updated = items.filterNot {
            (it.item.kind == FavoriteKind.RemoteFolder || it.item.kind == FavoriteKind.RemoteFile) &&
                it.item.sourceId == sourceId
        }
        if (updated.size == items.size) return
        items = updated
        persist()
    }

    private fun loadItems(): List<PrivateItem> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val kind = FavoriteKind.entries.firstOrNull { it.name == json.optString(KEY_KIND) } ?: continue
                    val target = json.optString(KEY_TARGET, "")
                    if (target.isEmpty() && kind != FavoriteKind.RemoteFolder) continue
                    add(
                        PrivateItem(
                            item = FavoriteItem(
                                kind = kind,
                                name = json.optString(KEY_NAME, target),
                                target = target,
                                sourceId = json.optLong(KEY_SOURCE, 0L),
                                isVideo = json.optBoolean(KEY_VIDEO, false),
                                thumbnailUri = json.optString(KEY_THUMB, "").takeIf { it.isNotEmpty() },
                                addedAt = json.optLong(KEY_ADDED, 0L),
                                siteKey = json.optString(KEY_SITE, ""),
                                artist = json.optString(KEY_ARTIST, "").takeIf { it.isNotEmpty() },
                            ),
                            parentId = json.optString(KEY_PARENT, PRIVATE_ROOT),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun loadFolders(): List<PrivateFolder> {
        val raw = prefs.getString(KEY_FOLDERS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val id = json.optString(KEY_ID, "")
                    if (id.isEmpty()) continue
                    add(
                        PrivateFolder(
                            id = id,
                            name = json.optString(KEY_NAME, ""),
                            parentId = json.optString(KEY_PARENT, PRIVATE_ROOT),
                            addedAt = json.optLong(KEY_ADDED, 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        val itemArray = JSONArray()
        items.forEach { entry ->
            val item = entry.item
            itemArray.put(
                JSONObject()
                    .put(KEY_KIND, item.kind.name)
                    .put(KEY_NAME, item.name)
                    .put(KEY_TARGET, item.target)
                    .put(KEY_SOURCE, item.sourceId)
                    .put(KEY_VIDEO, item.isVideo)
                    .put(KEY_THUMB, item.thumbnailUri.orEmpty())
                    .put(KEY_ADDED, item.addedAt)
                    .put(KEY_SITE, item.siteKey)
                    .put(KEY_ARTIST, item.artist.orEmpty())
                    .put(KEY_PARENT, entry.parentId),
            )
        }
        val folderArray = JSONArray()
        folders.forEach { folder ->
            folderArray.put(
                JSONObject()
                    .put(KEY_ID, folder.id)
                    .put(KEY_NAME, folder.name)
                    .put(KEY_PARENT, folder.parentId)
                    .put(KEY_ADDED, folder.addedAt),
            )
        }
        prefs.edit()
            .putString(KEY_ITEMS, itemArray.toString())
            .putString(KEY_FOLDERS, folderArray.toString())
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "private_space"
        const val KEY_ITEMS = "items"
        const val KEY_FOLDERS = "folders"
        const val KEY_ID = "id"
        const val KEY_KIND = "kind"
        const val KEY_NAME = "name"
        const val KEY_SITE = "site"
        const val KEY_ARTIST = "artist"
        const val KEY_TARGET = "target"
        const val KEY_SOURCE = "source"
        const val KEY_VIDEO = "video"
        const val KEY_THUMB = "thumb"
        const val KEY_ADDED = "added"
        const val KEY_PARENT = "parent"
    }
}
