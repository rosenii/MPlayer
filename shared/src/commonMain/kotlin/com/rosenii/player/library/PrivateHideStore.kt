package com.rosenii.player.library

import com.rosenii.player.KeyValueStore

/**
 * What "hide in this app only" keeps out of the app's lists. Nothing is moved or encrypted. Paths are relative to the
 * media root, so they survive the root itself moving (the iOS app container changes on reinstall).
 */
data class HiddenMedia(val files: Set<String> = emptySet(), val folders: Set<String> = emptySet()) {
    /** Whether the file [name] in [folder] ("" for the root) is hidden, itself or through a parent folder. */
    fun contains(folder: String, name: String): Boolean =
        mediaPath(folder, name) in files || folders.any { folder == it || folder.startsWith("$it/") }

    fun hideFile(folder: String, name: String) = copy(files = files + mediaPath(folder, name))

    /** The root itself cannot be hidden as a folder: everything imported later would vanish. */
    fun hideFolder(folder: String) = if (folder.isEmpty()) this else copy(folders = folders + folder)

    fun unhideFile(path: String) = copy(files = files - path)

    fun unhideFolder(folder: String) = copy(folders = folders - folder)
}

fun mediaPath(folder: String, name: String): String = if (folder.isEmpty()) name else "$folder/$name"

class PrivateHideStore(private val store: KeyValueStore) {
    fun read(): HiddenMedia = HiddenMedia(lines(KEY_FILES), lines(KEY_FOLDERS))

    fun write(hidden: HiddenMedia) {
        store.edit()
            .putString(KEY_FILES, hidden.files.joinToString("\n"))
            .putString(KEY_FOLDERS, hidden.folders.joinToString("\n"))
            .apply()
    }

    private fun lines(key: String): Set<String> =
        store.getString(key, null).orEmpty().split('\n').filter { it.isNotEmpty() }.toSet()

    private companion object {
        const val KEY_FILES = "private_hidden_files"
        const val KEY_FOLDERS = "private_hidden_folders"
    }
}
